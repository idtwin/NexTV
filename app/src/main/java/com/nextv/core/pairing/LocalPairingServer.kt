package com.nextv.core.pairing

import com.nextv.core.crypto.IptvMode
import com.nextv.core.crypto.PairingSubmission
import com.nextv.core.crypto.VaultRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class PairingSession(
    val host: String,
    val port: Int,
    val pin: String,
    val url: String,
)

sealed interface PairingServerState {
    data object Idle : PairingServerState
    data class WaitingForPhone(val session: PairingSession) : PairingServerState
    data class Received(val session: PairingSession) : PairingServerState
}

/**
 * Temporary LAN HTTP/1.1 server opened only while the "Pair via Phone" modal is visible.
 */
@Singleton
class LocalPairingServer internal constructor(
    private val vaultRepository: VaultRepository,
    private val lanAddressResolver: LanAddressResolver,
    private val ioDispatcher: CoroutineDispatcher,
) {
    @Inject
    constructor(vaultRepository: VaultRepository) : this(
        vaultRepository = vaultRepository,
        lanAddressResolver = LanAddressResolver,
        ioDispatcher = Dispatchers.IO,
    )

    private val _state = MutableStateFlow<PairingServerState>(PairingServerState.Idle)
    val state: StateFlow<PairingServerState> = _state.asStateFlow()

    @Volatile
    private var activeSocket: ServerSocket? = null

    @Volatile
    private var acceptJob: Job? = null

    private val stateLock = Any()

    fun start(
        scope: CoroutineScope,
        bindHost: String? = null,
    ): PairingSession {
        stop()

        val serverSocket = if (bindHost != null) {
            ServerSocket(0, 16, InetAddress.getByName(bindHost))
        } else {
            ServerSocket(0)
        }
        val displayHost = bindHost ?: lanAddressResolver.resolveLanIpv4()
        val pin = PairingPinGenerator.generatePin()
        val port = serverSocket.localPort
        val session = PairingSession(
            host = displayHost,
            port = port,
            pin = pin,
            url = "http://$displayHost:$port/?token=$pin",
        )

        synchronized(stateLock) {
            activeSocket = serverSocket
            _state.value = PairingServerState.WaitingForPhone(session)
            acceptJob = scope.launch(ioDispatcher) {
                acceptLoop(serverSocket, session)
            }
        }
        return session
    }

    fun stop() {
        synchronized(stateLock) {
            acceptJob?.cancel()
            acceptJob = null
            runCatching { activeSocket?.close() }
            activeSocket = null
            _state.value = PairingServerState.Idle
        }
    }

    private suspend fun acceptLoop(
        serverSocket: ServerSocket,
        session: PairingSession,
    ) {
        while (serverSocket.isClosed.not() && kotlin.coroutines.coroutineContext.isActive) {
            val client = try {
                serverSocket.accept()
            } catch (_: SocketException) {
                break
            } catch (_: Throwable) {
                break
            }

            val completed = handleClient(client, session)
            if (completed) {
                synchronized(stateLock) {
                    runCatching { serverSocket.close() }
                    if (activeSocket === serverSocket) {
                        activeSocket = null
                    }
                }
                break
            }
        }
    }

    private suspend fun handleClient(
        socket: Socket,
        session: PairingSession,
    ): Boolean = withContext(ioDispatcher) {
        socket.use { client ->
            client.soTimeout = SOCKET_TIMEOUT_MS
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()

            val requestLine = readAsciiLine(input) ?: return@withContext false
            val parts = requestLine.split(' ')
            if (parts.size < 2) {
                writeResponse(output, 400, "Bad Request", "text/plain", "Bad Request")
                return@withContext false
            }

            val method = parts[0].uppercase()
            val rawTarget = parts[1]
            val qIdx = rawTarget.indexOf('?')
            val path = if (qIdx >= 0) rawTarget.substring(0, qIdx) else rawTarget
            val queryString = if (qIdx >= 0) rawTarget.substring(qIdx + 1) else ""
            val queryParams = parseUrlEncoded(queryString)

            val headers = mutableMapOf<String, String>()
            while (true) {
                val headerLine = readAsciiLine(input) ?: break
                if (headerLine.isEmpty()) break
                val colon = headerLine.indexOf(':')
                if (colon > 0) {
                    val name = headerLine.substring(0, colon).trim().lowercase()
                    val value = headerLine.substring(colon + 1).trim()
                    headers[name] = value
                }
            }

            val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, MAX_BODY_BYTES) ?: 0
            val bodyBytes = if (contentLength > 0) readExactBytes(input, contentLength) else ByteArray(0)

            when {
                method == "GET" && path == "/" -> {
                    val candidateToken = queryParams["token"].orEmpty()
                    if (!isPinValid(session.pin, candidateToken)) {
                        writeResponse(
                            output = output,
                            statusCode = 401,
                            statusText = "Unauthorized",
                            contentType = "text/html",
                            body = PairingHtmlPage.renderUnauthorized(),
                        )
                        return@withContext false
                    }
                    val currentSecrets = vaultRepository.currentSecrets()
                    writeResponse(
                        output = output,
                        statusCode = 200,
                        statusText = "OK",
                        contentType = "text/html",
                        body = PairingHtmlPage.renderForm(session.pin, currentSecrets),
                    )
                    false
                }

                method == "POST" && path == "/save" -> {
                    val formParams = parseUrlEncoded(bodyBytes.toString(Charsets.UTF_8))
                    val candidateToken = formParams["token"] ?: queryParams["token"].orEmpty()
                    if (!isPinValid(session.pin, candidateToken)) {
                        writeResponse(
                            output = output,
                            statusCode = 401,
                            statusText = "Unauthorized",
                            contentType = "text/html",
                            body = PairingHtmlPage.renderUnauthorized(),
                        )
                        return@withContext false
                    }

                    val submission = PairingSubmission(
                        iptvMode = parseRequestedMode(formParams["iptvMode"]),
                        serverUrl = formParams["serverUrl"].orEmpty(),
                        username = formParams["username"].orEmpty(),
                        password = formParams["password"].orEmpty(),
                        m3uUrl = formParams["m3uUrl"].orEmpty(),
                        xmltvUrl = formParams["xmltvUrl"].orEmpty(),
                        realDebridToken = formParams["realDebridToken"].orEmpty(),
                        tmdbApiKey = formParams["tmdbApiKey"].orEmpty(),
                        addonManifestUrlsRaw = formParams["addonManifestUrls"].orEmpty(),
                    )
                    vaultRepository.applyPairingUpdate(submission)
                    synchronized(stateLock) {
                        _state.value = PairingServerState.Received(session)
                    }

                    writeResponse(
                        output = output,
                        statusCode = 200,
                        statusText = "OK",
                        contentType = "text/html",
                        body = PairingHtmlPage.renderSavedConfirmation(),
                    )
                    true
                }

                else -> {
                    writeResponse(output, 404, "Not Found", "text/plain", "Not Found")
                    false
                }
            }
        }
    }

    private fun parseRequestedMode(raw: String?): IptvMode? =
        when (raw?.trim()?.uppercase()) {
            "XTREAM" -> IptvMode.XTREAM
            "M3U" -> IptvMode.M3U
            else -> null
        }

    private fun isPinValid(expectedPin: String, providedPin: String): Boolean {
        val expectedBytes = expectedPin.toByteArray(Charsets.UTF_8)
        val providedBytes = providedPin.trim().uppercase().toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(expectedBytes, providedBytes)
    }

    private fun parseUrlEncoded(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        raw.split('&').forEach { pair ->
            if (pair.isEmpty()) return@forEach
            val eqIdx = pair.indexOf('=')
            val rawKey = if (eqIdx >= 0) pair.substring(0, eqIdx) else pair
            val rawValue = if (eqIdx >= 0) pair.substring(eqIdx + 1) else ""
            val key = URLDecoder.decode(rawKey, Charsets.UTF_8.name())
            val value = URLDecoder.decode(rawValue, Charsets.UTF_8.name())
            result[key] = value
        }
        return result
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val buffer = ByteArrayOutputStream()
        var sawAny = false
        while (buffer.size() < MAX_HEADER_LINE_BYTES) {
            val next = input.read()
            if (next == -1) {
                return if (sawAny) buffer.toString(Charsets.US_ASCII.name()) else null
            }
            sawAny = true
            if (next == '\n'.code) break
            if (next != '\r'.code) {
                buffer.write(next)
            }
        }
        return buffer.toString(Charsets.US_ASCII.name())
    }

    private fun readExactBytes(input: BufferedInputStream, length: Int): ByteArray {
        val out = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(out, offset, length - offset)
            if (read <= 0) break
            offset += read
        }
        return if (offset == length) out else out.copyOf(offset)
    }

    private fun writeResponse(
        output: java.io.OutputStream,
        statusCode: Int,
        statusText: String,
        contentType: String,
        body: String,
    ) {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 ").append(statusCode).append(' ').append(statusText).append("\r\n")
            append("Content-Type: ").append(contentType).append("; charset=utf-8\r\n")
            append("Content-Length: ").append(bodyBytes.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }
        output.write(headers.toByteArray(Charsets.US_ASCII))
        output.write(bodyBytes)
        output.flush()
    }

    private companion object {
        const val SOCKET_TIMEOUT_MS = 5_000
        const val MAX_BODY_BYTES = 64 * 1024
        const val MAX_HEADER_LINE_BYTES = 8 * 1024
    }
}

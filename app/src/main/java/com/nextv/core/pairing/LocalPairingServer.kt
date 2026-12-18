package com.nextv.core.pairing

import com.nextv.core.crypto.IptvMode
import com.nextv.core.crypto.PairingSubmission
import com.nextv.core.crypto.SecretMasker
import com.nextv.core.crypto.VaultRepository
import com.nextv.data.addons.AddonRepository
import com.nextv.data.db.dao.AddonDao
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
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

enum class PairingFocusSection {
    ALL,
    ADDONS,
}

data class PairingSession(
    val host: String,
    val port: Int,
    val pin: String,
    val url: String,
)

sealed interface PairingServerState {
    data object Idle : PairingServerState
    data class WaitingForPhone(
        val session: PairingSession,
        val lastEvent: String? = null,
        val changeCount: Int = 0,
    ) : PairingServerState

    data class Received(
        val session: PairingSession,
        val summary: String? = null,
    ) : PairingServerState
}

/**
 * Temporary LAN HTTP/1.1 companion server opened while the "Pair via Phone" modal is visible.
 * Supports full-settings POST /save as well as live authenticated /api/addons endpoints.
 */
@Singleton
class LocalPairingServer internal constructor(
    private val vaultRepository: VaultRepository,
    private val lanAddressResolver: LanAddressResolver,
    private val ioDispatcher: CoroutineDispatcher,
    private val addonDao: AddonDao? = null,
    private val addonRepository: AddonRepository? = null,
) {
    @Inject
    constructor(
        vaultRepository: VaultRepository,
        addonDao: AddonDao,
        addonRepository: AddonRepository,
    ) : this(
        vaultRepository = vaultRepository,
        lanAddressResolver = LanAddressResolver,
        ioDispatcher = Dispatchers.IO,
        addonDao = addonDao,
        addonRepository = addonRepository,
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
        focusSection: PairingFocusSection = PairingFocusSection.ALL,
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
        val tabQuery = if (focusSection == PairingFocusSection.ADDONS) "&tab=addons" else ""
        val session = PairingSession(
            host = displayHost,
            port = port,
            pin = pin,
            url = "http://$displayHost:$port/?token=$pin$tabQuery",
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
        try {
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
                val formParams = if (method == "POST") {
                    parseUrlEncoded(bodyBytes.toString(Charsets.UTF_8))
                } else {
                    emptyMap()
                }
                val candidateToken = formParams["token"]
                    ?: queryParams["token"]
                    ?: headers["x-pairing-token"].orEmpty()

                when {
                    method == "GET" && path == "/favicon.ico" -> {
                        writeResponse(output, 204, "No Content", "text/plain", "")
                        false
                    }

                    method == "GET" && path == "/" -> {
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
                            body = PairingHtmlPage.renderForm(
                                pin = session.pin,
                                currentSecrets = currentSecrets,
                                initialTab = queryParams["tab"],
                            ),
                        )
                        false
                    }

                    method == "POST" && path == "/save" -> {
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
                        if (submission.addonManifestUrlsRaw.isNotBlank()) {
                            runCatching { addonRepository?.refreshAllManifests() }
                        }
                        synchronized(stateLock) {
                            _state.value = PairingServerState.Received(
                                session = session,
                                summary = "Settings sent to TV",
                            )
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

                    path.startsWith("/api/") -> handleApiRoute(
                        method = method,
                        path = path,
                        candidateToken = candidateToken,
                        formParams = formParams,
                        session = session,
                        output = output,
                    )

                    else -> {
                        writeResponse(output, 404, "Not Found", "text/plain", "Not Found")
                        false
                    }
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Throwable) {
            false
        }
    }

    private suspend fun handleApiRoute(
        method: String,
        path: String,
        candidateToken: String,
        formParams: Map<String, String>,
        session: PairingSession,
        output: java.io.OutputStream,
    ): Boolean {
        if (!isPinValid(session.pin, candidateToken)) {
            writeJson(
                output = output,
                statusCode = 401,
                statusText = "Unauthorized",
                payload = buildJsonObject {
                    put("ok", false)
                    put("error", "Invalid or expired pairing PIN.")
                },
            )
            return false
        }

        return when {
            method == "GET" && path == "/api/addons" -> {
                val addonsJson = buildAddonsJsonArray()
                writeJson(
                    output = output,
                    statusCode = 200,
                    statusText = "OK",
                    payload = buildJsonObject {
                        put("ok", true)
                        put("addons", addonsJson)
                    },
                )
                false
            }

            method == "POST" && path == "/api/addons/test" -> {
                val rawUrl = formParams["url"].orEmpty()
                val normalized = SecretMasker.normalizeAddonUrl(rawUrl)
                val preview = addonRepository?.previewManifest(rawUrl)
                val payload = when {
                    preview != null && preview.ok && preview.manifest != null -> buildJsonObject {
                        put("ok", true)
                        put("name", preview.manifest.name)
                        put("version", preview.manifest.version)
                        put("description", preview.manifest.description.orEmpty())
                        put("host", preview.maskedHost)
                        put("resources", JsonArray(preview.manifest.resources.map { JsonPrimitive(it) }))
                        put("types", JsonArray(preview.manifest.types.map { JsonPrimitive(it) }))
                        put("catalogCount", preview.manifest.catalogs.size)
                    }
                    preview != null -> buildJsonObject {
                        put("ok", false)
                        put("host", preview.maskedHost)
                        put("error", preview.errorMessage ?: "Unable to load manifest.")
                    }
                    normalized.isEmpty() -> buildJsonObject {
                        put("ok", false)
                        put("error", "Enter a valid http://, https://, or stremio:// add-on URL.")
                    }
                    else -> buildJsonObject {
                        put("ok", true)
                        put("name", SecretMasker.addonDisplayNameFromUrl(normalized))
                        put("version", "pending")
                        put("description", "")
                        put("host", SecretMasker.maskUrlForDisplay(normalized))
                        put("resources", JsonArray(emptyList()))
                        put("types", JsonArray(emptyList()))
                        put("catalogCount", 0)
                    }
                }
                writeJson(output, 200, "OK", payload)
                false
            }

            method == "POST" && path == "/api/addons/add" -> {
                val rawBlock = formParams["urls"] ?: formParams["url"].orEmpty()
                val parsedUrls = SecretMasker.parseAddonUrls(rawBlock)
                if (parsedUrls.isEmpty()) {
                    writeJson(
                        output = output,
                        statusCode = 200,
                        statusText = "OK",
                        payload = buildJsonObject {
                            put("ok", false)
                            put("error", "No valid http://, https://, or stremio:// add-on URLs found.")
                        },
                    )
                    return false
                }
                parsedUrls.forEach { url ->
                    vaultRepository.addAddonManifestUrl(url)
                }
                val summary = runCatching {
                    addonRepository?.refreshManifestsForUrls(parsedUrls)
                }.getOrNull()
                val updatedCount = summary?.updatedCount ?: 0
                val failedCount = summary?.failedCount ?: 0
                recordWaitingMutation(
                    session = session,
                    event = if (parsedUrls.size == 1) "Synced 1 add-on" else "Synced ${parsedUrls.size} add-ons",
                )
                val addonsJson = buildAddonsJsonArray()
                val resultsJson = buildJsonArray {
                    summary?.items?.forEach { item ->
                        add(
                            buildJsonObject {
                                put("id", item.addonId)
                                put("name", item.addonName)
                                put("ok", item.succeeded)
                                put("error", item.errorMessage.orEmpty())
                            },
                        )
                    }
                }
                writeJson(
                    output = output,
                    statusCode = 200,
                    statusText = "OK",
                    payload = buildJsonObject {
                        put("ok", true)
                        put("addedCount", parsedUrls.size)
                        put("updatedCount", updatedCount)
                        put("failedCount", failedCount)
                        put("results", resultsJson)
                        put("addons", addonsJson)
                    },
                )
                false
            }

            method == "POST" && path == "/api/addons/toggle" -> {
                val id = formParams["id"].orEmpty().trim()
                val enabled = formParams["enabled"]?.equals("true", ignoreCase = true) ?: true
                if (id.isNotEmpty()) {
                    vaultRepository.setAddonEnabled(id, enabled)
                    recordWaitingMutation(
                        session = session,
                        event = if (enabled) "Enabled add-on" else "Disabled add-on",
                    )
                }
                val addonsJson = buildAddonsJsonArray()
                writeJson(
                    output = output,
                    statusCode = 200,
                    statusText = "OK",
                    payload = buildJsonObject {
                        put("ok", id.isNotEmpty())
                        put("addons", addonsJson)
                    },
                )
                false
            }

            method == "POST" && path == "/api/addons/reorder" -> {
                val id = formParams["id"].orEmpty().trim()
                val dir = formParams["direction"].orEmpty().trim().lowercase()
                val delta = if (dir == "up") -1 else 1
                if (id.isNotEmpty()) {
                    vaultRepository.moveAddon(id, delta)
                    recordWaitingMutation(session, "Updated add-on priority")
                }
                val addonsJson = buildAddonsJsonArray()
                writeJson(
                    output = output,
                    statusCode = 200,
                    statusText = "OK",
                    payload = buildJsonObject {
                        put("ok", id.isNotEmpty())
                        put("addons", addonsJson)
                    },
                )
                false
            }

            method == "POST" && path == "/api/addons/remove" -> {
                val id = formParams["id"].orEmpty().trim()
                val manifestUrl = resolveManifestUrlById(id)
                if (id.isNotEmpty() && manifestUrl != null) {
                    vaultRepository.removeAddon(id, manifestUrl)
                    recordWaitingMutation(session, "Removed add-on")
                }
                val addonsJson = buildAddonsJsonArray()
                writeJson(
                    output = output,
                    statusCode = 200,
                    statusText = "OK",
                    payload = buildJsonObject {
                        put("ok", manifestUrl != null)
                        put("addons", addonsJson)
                    },
                )
                false
            }

            method == "POST" && path == "/api/addons/refresh" -> {
                val id = formParams["id"].orEmpty().trim()
                var ok = true
                var updated = 0
                var failed = 0
                var errMsg: String? = null
                if (id.isNotEmpty()) {
                    val item = runCatching { addonRepository?.refreshManifestById(id) }.getOrNull()
                    ok = item?.succeeded == true
                    updated = if (ok) 1 else 0
                    failed = if (ok) 0 else 1
                    errMsg = item?.errorMessage
                    recordWaitingMutation(session, "Checked add-on manifest")
                } else {
                    val summary = runCatching { addonRepository?.refreshAllManifests() }.getOrNull()
                    updated = summary?.updatedCount ?: 0
                    failed = summary?.failedCount ?: 0
                    errMsg = summary?.items?.firstOrNull { !it.succeeded }?.errorMessage
                    recordWaitingMutation(session, "Refreshed $updated add-on(s)")
                }
                val addonsJson = buildAddonsJsonArray()
                writeJson(
                    output = output,
                    statusCode = 200,
                    statusText = "OK",
                    payload = buildJsonObject {
                        put("ok", ok)
                        put("updatedCount", updated)
                        put("failedCount", failed)
                        put("error", errMsg.orEmpty())
                        put("addons", addonsJson)
                    },
                )
                false
            }

            method == "POST" && path == "/api/finish" -> {
                val current = synchronized(stateLock) { _state.value }
                val changes = (current as? PairingServerState.WaitingForPhone)?.changeCount ?: 0
                val summary = if (changes > 0) "$changes update(s) synced" else "Pairing complete"
                synchronized(stateLock) {
                    _state.value = PairingServerState.Received(session = session, summary = summary)
                }
                writeJson(
                    output = output,
                    statusCode = 200,
                    statusText = "OK",
                    payload = buildJsonObject {
                        put("ok", true)
                        put("summary", summary)
                    },
                )
                true
            }

            else -> {
                writeJson(
                    output = output,
                    statusCode = 404,
                    statusText = "Not Found",
                    payload = buildJsonObject {
                        put("ok", false)
                        put("error", "Unknown API route.")
                    },
                )
                false
            }
        }
    }

    private fun recordWaitingMutation(session: PairingSession, event: String) {
        synchronized(stateLock) {
            val current = _state.value
            val nextCount = if (current is PairingServerState.WaitingForPhone) {
                current.changeCount + 1
            } else {
                1
            }
            _state.value = PairingServerState.WaitingForPhone(
                session = session,
                lastEvent = event,
                changeCount = nextCount,
            )
        }
    }

    private suspend fun resolveManifestUrlById(id: String): String? {
        if (id.isEmpty()) return null
        addonDao?.getById(id)?.manifestUrl?.let { return it }
        return vaultRepository.currentSecrets().addonManifestUrls.firstOrNull {
            SecretMasker.addonIdFromUrl(it) == id
        }
    }

    private suspend fun buildAddonsJsonArray(): JsonArray {
        val entities = addonDao?.getAllOnce()
        if (entities != null) {
            return buildJsonArray {
                entities.forEach { entity ->
                    val resources = parseResourcesList(entity.resourcesJson)
                    val verified = entity.version.isNotBlank() &&
                        !entity.version.equals("pending", ignoreCase = true)
                    add(
                        buildJsonObject {
                            put("id", entity.id)
                            put("name", entity.name)
                            put("version", entity.version)
                            put("description", entity.description.orEmpty())
                            put("host", SecretMasker.maskUrlForDisplay(entity.manifestUrl))
                            put("resources", JsonArray(resources.map { JsonPrimitive(it) }))
                            put("enabled", entity.isEnabled)
                            put("priority", entity.priority)
                            put("status", if (verified) "verified" else "pending")
                        },
                    )
                }
            }
        }
        val urls = vaultRepository.currentSecrets().addonManifestUrls
        return buildJsonArray {
            urls.forEachIndexed { index, url ->
                add(
                    buildJsonObject {
                        put("id", SecretMasker.addonIdFromUrl(url))
                        put("name", SecretMasker.addonDisplayNameFromUrl(url))
                        put("version", "pending")
                        put("description", "")
                        put("host", SecretMasker.maskUrlForDisplay(url))
                        put("resources", JsonArray(emptyList()))
                        put("enabled", true)
                        put("priority", index)
                        put("status", "pending")
                    },
                )
            }
        }
    }

    private fun parseResourcesList(resourcesJson: String?): List<String> {
        addonRepository?.let { return it.parseResources(resourcesJson) }
        val raw = resourcesJson?.trim().orEmpty()
        if (raw.isEmpty()) return emptyList()
        return runCatching { Json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    private fun writeJson(
        output: java.io.OutputStream,
        statusCode: Int,
        statusText: String,
        payload: JsonObject,
    ) {
        writeResponse(
            output = output,
            statusCode = statusCode,
            statusText = statusText,
            contentType = "application/json",
            body = payload.toString(),
        )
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
        const val SOCKET_TIMEOUT_MS = 10_000
        const val MAX_BODY_BYTES = 128 * 1024
        const val MAX_HEADER_LINE_BYTES = 8 * 1024
    }
}

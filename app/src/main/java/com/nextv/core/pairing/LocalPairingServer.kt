package com.nextv.core.pairing

import com.nextv.core.crypto.AutoPlayNextMode
import com.nextv.core.crypto.IptvMode
import com.nextv.core.crypto.IptvProfileSecret
import com.nextv.core.crypto.LiveStreamFormat
import com.nextv.core.crypto.PairingSubmission
import com.nextv.core.crypto.SecretMasker
import com.nextv.core.crypto.SkipIntroMode
import com.nextv.core.crypto.SmartQualityPref
import com.nextv.core.crypto.SubtitleScale
import com.nextv.core.crypto.VaultRepository
import com.nextv.data.addons.AddonRepository
import com.nextv.data.addons.StremioAccountImporter
import com.nextv.data.backup.InvalidBackupException
import com.nextv.data.backup.VigilBackupManager
import com.nextv.data.cache.LiveLineupExportPayload
import com.nextv.data.cache.LiveLineupOrganizerStore
import com.nextv.data.db.dao.AddonDao
import com.nextv.data.db.dao.CategoryDao
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.debrid.RealDebridAccountManager
import com.nextv.data.debrid.RealDebridAccountState
import com.nextv.data.iptv.CategoryPrefixExtractor
import com.nextv.data.iptv.EpgXmltvChannelIndex
import com.nextv.data.iptv.IptvSyncManager
import com.nextv.data.iptv.IptvSyncState
import com.nextv.data.iptv.LocalM3uPlaylistStore
import com.nextv.data.iptv.LocalM3uUploadException
import com.nextv.data.metadata.TmdbApiClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

enum class PairingFocusSection {
    ALL,
    ADDONS,
    BACKUP,
}

data class PairingSession(
    val host: String,
    val port: Int,
    val pin: String,
    val url: String,
    val baseUrl: String = "http://$host:$port",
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
 * Temporary LAN HTTP/1.1 companion server opened while the "Setup via Computer or Phone"
 * modal is visible. Supports:
 * - Easy computer PIN login at `GET /` -> `POST /api/auth/login` (HttpOnly session cookie + bearer token)
 * - Direct phone QR login at `GET /?token=<PIN>`
 * - 5 companion dashboard tabs (Accounts & Keys, Stremio & Add-ons + ephemeral account import,
 *   Live TV Profiles, EPG & Channel Editor, Playback Settings)
 * - Legacy `POST /save` form compatibility
 */
@Singleton
class LocalPairingServer internal constructor(
    private val vaultRepository: VaultRepository,
    private val lanAddressResolver: LanAddressResolver,
    private val ioDispatcher: CoroutineDispatcher,
    private val addonDao: AddonDao? = null,
    private val addonRepository: AddonRepository? = null,
    private val iptvSourceDao: IptvSourceDao? = null,
    private val categoryDao: CategoryDao? = null,
    private val channelDao: ChannelDao? = null,
    private val iptvSyncManager: IptvSyncManager? = null,
    private val realDebridAccountManager: RealDebridAccountManager? = null,
    private val tmdbApiClient: TmdbApiClient? = null,
    private val stremioAccountImporter: StremioAccountImporter? = null,
    private val backupManager: VigilBackupManager? = null,
    private val localM3uPlaylistStore: LocalM3uPlaylistStore? = null,
    private val epgProgramDao: EpgProgramDao? = null,
    private val epgChannelIndex: EpgXmltvChannelIndex? = null,
    private val liveLineupOrganizerStore: LiveLineupOrganizerStore? = null,
) {
    @Inject
    constructor(
        vaultRepository: VaultRepository,
        addonDao: AddonDao,
        addonRepository: AddonRepository,
        iptvSourceDao: IptvSourceDao,
        categoryDao: CategoryDao,
        channelDao: ChannelDao,
        iptvSyncManager: IptvSyncManager,
        realDebridAccountManager: RealDebridAccountManager,
        tmdbApiClient: TmdbApiClient,
        stremioAccountImporter: StremioAccountImporter,
        backupManager: VigilBackupManager,
        localM3uPlaylistStore: LocalM3uPlaylistStore,
        epgProgramDao: EpgProgramDao,
        epgChannelIndex: EpgXmltvChannelIndex,
        liveLineupOrganizerStore: LiveLineupOrganizerStore,
    ) : this(
        vaultRepository = vaultRepository,
        lanAddressResolver = LanAddressResolver,
        ioDispatcher = Dispatchers.IO,
        addonDao = addonDao,
        addonRepository = addonRepository,
        iptvSourceDao = iptvSourceDao,
        categoryDao = categoryDao,
        channelDao = channelDao,
        iptvSyncManager = iptvSyncManager,
        realDebridAccountManager = realDebridAccountManager,
        tmdbApiClient = tmdbApiClient,
        stremioAccountImporter = stremioAccountImporter,
        backupManager = backupManager,
        localM3uPlaylistStore = localM3uPlaylistStore,
        epgProgramDao = epgProgramDao,
        epgChannelIndex = epgChannelIndex,
        liveLineupOrganizerStore = liveLineupOrganizerStore,
    )

    private val _state = MutableStateFlow<PairingServerState>(PairingServerState.Idle)
    val state: StateFlow<PairingServerState> = _state.asStateFlow()

    @Volatile
    private var activeSocket: ServerSocket? = null

    @Volatile
    private var acceptJob: Job? = null

    @Volatile
    private var activeSessionToken: String = ""

    private val stateLock = Any()
    private val secureRandom = SecureRandom()
    private val lenientJson = Json { ignoreUnknownKeys = true }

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
        val baseUrl = "http://$displayHost:$port"
        val tabQuery = when (focusSection) {
            PairingFocusSection.ADDONS -> "&tab=addons"
            PairingFocusSection.BACKUP -> "&tab=backup"
            PairingFocusSection.ALL -> ""
        }
        val session = PairingSession(
            host = displayHost,
            port = port,
            pin = pin,
            url = "$baseUrl/?token=$pin$tabQuery",
            baseUrl = baseUrl,
        )
        val newSessionToken = generateSessionToken()

        synchronized(stateLock) {
            activeSocket = serverSocket
            activeSessionToken = newSessionToken
            _state.value = PairingServerState.WaitingForPhone(session)
            acceptJob = scope.launch(ioDispatcher) {
                acceptLoop(serverSocket, session, newSessionToken)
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
            activeSessionToken = ""
            _state.value = PairingServerState.Idle
        }
    }

    private suspend fun acceptLoop(
        serverSocket: ServerSocket,
        session: PairingSession,
        sessionToken: String,
    ) {
        while (serverSocket.isClosed.not() && kotlin.coroutines.coroutineContext.isActive) {
            val client = try {
                serverSocket.accept()
            } catch (_: SocketException) {
                break
            } catch (_: Throwable) {
                break
            }

            val completed = handleClient(client, session, sessionToken)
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
        sessionToken: String,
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
                        headers[headerLine.substring(0, colon).trim().lowercase()] =
                            headerLine.substring(colon + 1).trim()
                    }
                }

                val cookieToken = parseCookies(headers["cookie"].orEmpty())[SESSION_COOKIE_NAME].orEmpty()
                val bearerToken = headers["authorization"]
                    ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
                    ?.substring(7)
                    ?.trim()
                    .orEmpty()
                val headerToken = headers["x-pairing-token"].orEmpty()
                val sessionHeaderToken = headers["x-session-token"].orEmpty()

                val isStreamingM3uUpload = method == "POST" && path == "/api/iptv/profiles/upload-m3u"
                if (isStreamingM3uUpload) {
                    val uploadAuthorized = isAuthorized(
                        expectedPin = session.pin,
                        expectedSessionToken = sessionToken,
                        cookieToken = cookieToken,
                        bearerToken = bearerToken,
                        headerToken = headerToken,
                        sessionHeaderToken = sessionHeaderToken,
                        providedToken = queryParams["token"].orEmpty(),
                    )
                    if (!uploadAuthorized) {
                        writeJson(
                            output = output,
                            statusCode = 401,
                            statusText = "Unauthorized",
                            payload = buildJsonObject {
                                put("ok", false)
                                put("error", "Authentication required.")
                            },
                        )
                        return@withContext false
                    }

                    val rawUploadLength = headers["content-length"]?.toLongOrNull() ?: -1L
                    if (rawUploadLength <= 0L) {
                        writeJson(
                            output = output,
                            statusCode = 400,
                            statusText = "Bad Request",
                            payload = buildJsonObject {
                                put("ok", false)
                                put("error", "Uploaded M3U file is empty or missing Content-Length.")
                            },
                        )
                        return@withContext false
                    }
                    if (rawUploadLength > LocalM3uPlaylistStore.MAX_UPLOAD_BYTES) {
                        writeJson(
                            output = output,
                            statusCode = 413,
                            statusText = "Payload Too Large",
                            payload = buildJsonObject {
                                put("ok", false)
                                put("error", "Uploaded M3U file exceeds the ${LocalM3uPlaylistStore.MAX_UPLOAD_BYTES / (1024L * 1024L)} MB limit.")
                            },
                        )
                        return@withContext false
                    }

                    client.soTimeout = UPLOAD_SOCKET_TIMEOUT_MS
                    handleM3uUpload(
                        input = input,
                        output = output,
                        queryParams = queryParams,
                        contentLength = rawUploadLength,
                        session = session,
                    )
                    return@withContext false
                }

                val maxBodyBytes = if (path == "/api/backup/import" || path == "/api/iptv/lineup/import") {
                    MAX_BACKUP_BODY_BYTES
                } else {
                    MAX_BODY_BYTES
                }
                val rawContentLength = headers["content-length"]?.toIntOrNull() ?: 0
                if (rawContentLength < 0 || rawContentLength > maxBodyBytes) {
                    writeJson(
                        output = output,
                        statusCode = 413,
                        statusText = "Payload Too Large",
                        payload = buildJsonObject {
                            put("ok", false)
                            put("error", "Payload exceeds maximum allowed size.")
                        },
                    )
                    return@withContext false
                }
                val bodyBytes = if (rawContentLength > 0) readExactBytes(input, rawContentLength) else ByteArray(0)
                val bodyText = bodyBytes.toString(Charsets.UTF_8)
                val contentType = headers["content-type"].orEmpty().lowercase()

                val jsonBody = if (method == "POST" && contentType.contains("application/json")) {
                    runCatching { lenientJson.parseToJsonElement(bodyText) as? JsonObject }.getOrNull()
                } else {
                    null
                }
                val formParams = if (method == "POST" && jsonBody == null) {
                    parseUrlEncoded(bodyText)
                } else {
                    emptyMap()
                }
                val req = RequestPayload(queryParams, formParams, jsonBody)

                val explicitQueryOrFormToken = req.string("token").orEmpty()

                val sessionAuthorized =
                    (cookieToken.isNotEmpty() && isConstantTimeEqual(sessionToken, cookieToken)) ||
                        (sessionHeaderToken.isNotEmpty() && isConstantTimeEqual(sessionToken, sessionHeaderToken)) ||
                        (bearerToken.isNotEmpty() && isConstantTimeEqual(sessionToken, bearerToken))

                val authorized = isAuthorized(
                    expectedPin = session.pin,
                    expectedSessionToken = sessionToken,
                    cookieToken = cookieToken,
                    bearerToken = bearerToken,
                    headerToken = headerToken,
                    sessionHeaderToken = sessionHeaderToken,
                    providedToken = explicitQueryOrFormToken,
                )

                when {
                    method == "GET" && (path == "/favicon.ico" || path == "/brand/vigil-emblem.png") -> {
                        writeBinaryResponse(
                            output = output,
                            statusCode = 200,
                            statusText = "OK",
                            contentType = "image/png",
                            body = VigilWebBrandAsset.emblemPngBytes,
                            extraHeaders = listOf("Cache-Control: public, max-age=3600"),
                        )
                        false
                    }

                    method == "GET" && path == "/" -> {
                        val hasQueryToken = queryParams.containsKey("token")
                        when {
                            hasQueryToken && !isPinValid(session.pin, queryParams["token"].orEmpty()) -> {
                                writeResponse(
                                    output = output,
                                    statusCode = 401,
                                    statusText = "Unauthorized",
                                    contentType = "text/html",
                                    body = PairingHtmlPage.renderUnauthorized(),
                                )
                            }

                            hasQueryToken -> {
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
                                        sessionToken = sessionToken,
                                    ),
                                    extraHeaders = listOf(buildSessionCookieHeader(sessionToken)),
                                )
                            }

                            cookieToken.isNotEmpty() && isConstantTimeEqual(sessionToken, cookieToken) -> {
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
                                        sessionToken = sessionToken,
                                    ),
                                )
                            }

                            else -> {
                                // Computer browser visiting http://<lan-ip>:<port> without ?token= gets PIN login screen.
                                writeResponse(
                                    output = output,
                                    statusCode = 200,
                                    statusText = "OK",
                                    contentType = "text/html",
                                    body = PairingHtmlPage.renderPinLogin(),
                                )
                            }
                        }
                        false
                    }

                    method == "POST" && path == "/api/auth/login" -> {
                        val candidatePin = req.string("pin") ?: req.string("token").orEmpty()
                        if (!isPinValid(session.pin, candidatePin)) {
                            writeJson(
                                output = output,
                                statusCode = 401,
                                statusText = "Unauthorized",
                                payload = buildJsonObject {
                                    put("ok", false)
                                    put("error", "Invalid or expired pairing PIN.")
                                },
                            )
                        } else {
                            writeJson(
                                output = output,
                                statusCode = 200,
                                statusText = "OK",
                                payload = buildJsonObject {
                                    put("ok", true)
                                    put("sessionToken", sessionToken)
                                },
                                extraHeaders = listOf(buildSessionCookieHeader(sessionToken)),
                            )
                        }
                        false
                    }

                    method == "POST" && path == "/save" -> {
                        if (!authorized) {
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
                            iptvMode = parseRequestedMode(req.string("iptvMode")),
                            serverUrl = req.string("serverUrl").orEmpty(),
                            username = req.string("username").orEmpty(),
                            password = req.string("password").orEmpty(),
                            m3uUrl = req.string("m3uUrl").orEmpty(),
                            xmltvUrl = req.string("xmltvUrl").orEmpty(),
                            realDebridToken = req.string("realDebridToken").orEmpty(),
                            tmdbApiKey = req.string("tmdbApiKey").orEmpty(),
                            addonManifestUrlsRaw = req.string("addonManifestUrls").orEmpty(),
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
                        authorized = authorized,
                        sessionAuthorized = sessionAuthorized,
                        req = req,
                        rawBodyText = bodyText,
                        session = session,
                        output = output,
                    )

                    else -> {
                        writeResponse(output, 404, "Not Found", "text/plain", "Not Found")
                        false
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            false
        }
    }

    private suspend fun handleApiRoute(
        method: String,
        path: String,
        authorized: Boolean,
        sessionAuthorized: Boolean,
        req: RequestPayload,
        rawBodyText: String,
        session: PairingSession,
        output: OutputStream,
    ): Boolean {
        if (!authorized) {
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
            // ---- TAB 1: ACCOUNTS & KEYS ----
            method == "GET" && path == "/api/accounts" -> {
                val secrets = vaultRepository.currentSecrets()
                writeJson(
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", true)
                        put("rdConfigured", secrets.hasRealDebridToken)
                        put("rdMasked", SecretMasker.maskSecret(secrets.realDebridToken))
                        put("tmdbConfigured", secrets.hasTmdbApiKey)
                        put("tmdbMasked", SecretMasker.maskSecret(secrets.tmdbApiKey))
                    },
                )
                false
            }

            method == "POST" && path == "/api/accounts/real-debrid" -> {
                if (req.boolean("clear") == true) {
                    vaultRepository.clearRealDebridToken()
                    realDebridAccountManager?.markNotConfigured()
                    recordWaitingMutation(session, "Cleared Real-Debrid token")
                    writeJson(output, 200, "OK", buildJsonObject { put("ok", true); put("message", "Real-Debrid token cleared.") })
                    return false
                }
                val token = req.string("token").orEmpty().trim()
                val runTest = req.boolean("test") == true
                if (token.isNotEmpty()) {
                    vaultRepository.updateRealDebridToken(token)
                    recordWaitingMutation(session, "Saved Real-Debrid token")
                }
                if (runTest && realDebridAccountManager != null) {
                    realDebridAccountManager.refreshStatus()
                    val st = realDebridAccountManager.accountState.value
                    val payload = when (st) {
                        is RealDebridAccountState.Premium -> buildJsonObject {
                            put("ok", true)
                            put("message", "Connected: Premium (${st.username}).")
                        }
                        is RealDebridAccountState.Free -> buildJsonObject {
                            put("ok", true)
                            put("message", "Connected: Free tier (${st.username}).")
                        }
                        is RealDebridAccountState.Error -> buildJsonObject {
                            put("ok", false)
                            put("error", st.message)
                        }
                        else -> buildJsonObject {
                            put("ok", true)
                            put("message", "Token saved.")
                        }
                    }
                    writeJson(output, 200, "OK", payload)
                } else {
                    writeJson(output, 200, "OK", buildJsonObject { put("ok", true); put("message", "Real-Debrid token saved.") })
                }
                false
            }

            method == "POST" && path == "/api/accounts/tmdb" -> {
                if (req.boolean("clear") == true) {
                    vaultRepository.clearTmdbApiKey()
                    recordWaitingMutation(session, "Cleared TMDB key")
                    writeJson(output, 200, "OK", buildJsonObject { put("ok", true); put("message", "TMDB API key cleared.") })
                    return false
                }
                val apiKey = req.string("apiKey").orEmpty().trim()
                val verify = req.boolean("verify") == true
                if (apiKey.isNotEmpty()) {
                    vaultRepository.updateTmdbApiKey(apiKey)
                    recordWaitingMutation(session, "Saved TMDB key")
                }
                val tmdbClient = tmdbApiClient
                if (verify && tmdbClient != null) {
                    val activeKey = vaultRepository.currentSecrets().tmdbApiKey.trim()
                    if (activeKey.isEmpty()) {
                        writeJson(output, 200, "OK", buildJsonObject { put("ok", false); put("error", "No TMDB key configured.") })
                        return false
                    }
                    val verifyResult = runCatching { tmdbClient.verifyKey(activeKey) }
                    if (verifyResult.isSuccess) {
                        writeJson(output, 200, "OK", buildJsonObject { put("ok", true); put("message", "TMDB API key verified.") })
                    } else {
                        writeJson(output, 200, "OK", buildJsonObject { put("ok", false); put("error", "TMDB verification failed.") })
                    }
                } else {
                    writeJson(output, 200, "OK", buildJsonObject { put("ok", true); put("message", "TMDB API key saved.") })
                }
                false
            }

            // ---- TAB 2: STREMIO & ADD-ONS ----
            method == "GET" && path == "/api/addons" -> {
                writeJson(
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", true)
                        put("addons", buildAddonsJsonArray())
                    },
                )
                false
            }

            method == "POST" && path == "/api/addons/test" -> {
                val rawUrl = req.string("url").orEmpty()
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
                val rawBlock = req.string("urls") ?: req.string("url").orEmpty()
                val parsedUrls = SecretMasker.parseAddonUrls(rawBlock)
                if (parsedUrls.isEmpty()) {
                    writeJson(
                        output,
                        200,
                        "OK",
                        buildJsonObject {
                            put("ok", false)
                            put("error", "No valid http://, https://, or stremio:// add-on URLs found.")
                        },
                    )
                    return false
                }
                parsedUrls.forEach { url -> vaultRepository.addAddonManifestUrl(url) }
                val summary = runCatching { addonRepository?.refreshManifestsForUrls(parsedUrls) }.getOrNull()
                recordWaitingMutation(
                    session,
                    if (parsedUrls.size == 1) "Synced 1 add-on" else "Synced ${parsedUrls.size} add-ons",
                )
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
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", true)
                        put("addedCount", parsedUrls.size)
                        put("updatedCount", summary?.updatedCount ?: 0)
                        put("failedCount", summary?.failedCount ?: 0)
                        put("results", resultsJson)
                        put("addons", buildAddonsJsonArray())
                    },
                )
                false
            }

            method == "POST" && path == "/api/addons/import-stremio" -> {
                val importer = stremioAccountImporter
                if (importer == null) {
                    writeJson(
                        output,
                        200,
                        "OK",
                        buildJsonObject {
                            put("ok", false)
                            put("error", "Stremio account import is unavailable.")
                        },
                    )
                    return false
                }
                val email = req.string("email").orEmpty()
                val password = req.string("password").orEmpty()
                val authKey = req.string("authKey").orEmpty()
                val importOutcome = runCatching {
                    importer.fetchAddonUrls(email = email, password = password, authKey = authKey)
                }
                val urls = importOutcome.getOrElse { err ->
                    writeJson(
                        output,
                        200,
                        "OK",
                        buildJsonObject {
                            put("ok", false)
                            put("error", err.message ?: "Stremio import failed.")
                        },
                    )
                    return false
                }
                urls.forEach { url -> vaultRepository.addAddonManifestUrl(url) }
                val summary = runCatching { addonRepository?.refreshManifestsForUrls(urls) }.getOrNull()
                recordWaitingMutation(session, "Imported ${urls.size} Stremio add-on(s)")
                writeJson(
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", true)
                        put("importedCount", urls.size)
                        put("updatedCount", summary?.updatedCount ?: 0)
                        put("addons", buildAddonsJsonArray())
                    },
                )
                false
            }

            method == "POST" && path == "/api/addons/toggle" -> {
                val id = req.string("id").orEmpty().trim()
                val enabled = req.boolean("enabled") ?: true
                if (id.isNotEmpty()) {
                    vaultRepository.setAddonEnabled(id, enabled)
                    recordWaitingMutation(session, if (enabled) "Enabled add-on" else "Disabled add-on")
                }
                writeJson(output, 200, "OK", buildJsonObject { put("ok", id.isNotEmpty()); put("addons", buildAddonsJsonArray()) })
                false
            }

            method == "POST" && path == "/api/addons/reorder" -> {
                val id = req.string("id").orEmpty().trim()
                val dir = req.string("direction").orEmpty().trim().lowercase()
                val delta = if (dir == "up") -1 else 1
                if (id.isNotEmpty()) {
                    vaultRepository.moveAddon(id, delta)
                    recordWaitingMutation(session, "Updated add-on priority")
                }
                writeJson(output, 200, "OK", buildJsonObject { put("ok", id.isNotEmpty()); put("addons", buildAddonsJsonArray()) })
                false
            }

            method == "POST" && path == "/api/addons/remove" -> {
                val id = req.string("id").orEmpty().trim()
                val manifestUrl = resolveManifestUrlById(id)
                if (id.isNotEmpty() && manifestUrl != null) {
                    vaultRepository.removeAddon(id, manifestUrl)
                    recordWaitingMutation(session, "Removed add-on")
                }
                writeJson(output, 200, "OK", buildJsonObject { put("ok", manifestUrl != null); put("addons", buildAddonsJsonArray()) })
                false
            }

            method == "POST" && path == "/api/addons/refresh" -> {
                val id = req.string("id").orEmpty().trim()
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
                writeJson(
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", ok)
                        put("updatedCount", updated)
                        put("failedCount", failed)
                        put("error", errMsg.orEmpty())
                        put("addons", buildAddonsJsonArray())
                    },
                )
                false
            }

            // ---- TAB 3: LIVE TV PROFILES ----
            method == "GET" && path == "/api/iptv/profiles" -> {
                val secrets = vaultRepository.currentSecrets()
                writeJson(
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", true)
                        put("activeProfileId", secrets.activeIptvProfileId.orEmpty())
                        put("profiles", buildProfilesJsonArray())
                        put("epgSettings", buildEpgSettingsJsonObject())
                        put("hiddenChannels", buildHiddenChannelsJsonArray())
                    },
                )
                false
            }

            method == "POST" && path == "/api/iptv/epg-settings" -> {
                val autoEnabled = req.boolean("autoEpgFallbackEnabled")
                val rawUrls = req.string("customBackupEpgUrls")
                val parsedUrls = when {
                    rawUrls != null -> rawUrls.lineSequence()
                        .map { it.trim() }
                        .filter {
                            it.startsWith("http://", ignoreCase = true) ||
                                it.startsWith("https://", ignoreCase = true)
                        }
                        .distinct()
                        .toList()
                    req.hasKey("customBackupEpgUrls") -> req.stringList("customBackupEpgUrls")
                        .filter {
                            it.startsWith("http://", ignoreCase = true) ||
                                it.startsWith("https://", ignoreCase = true)
                        }
                        .distinct()
                    else -> null
                }
                vaultRepository.updatePlaybackPrefs { current ->
                    current.copy(
                        autoEpgFallbackEnabled = autoEnabled ?: current.autoEpgFallbackEnabled,
                        customBackupEpgUrls = parsedUrls ?: current.customBackupEpgUrls,
                    )
                }
                recordWaitingMutation(session, "Updated Auto-EPG settings")
                writeJson(
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", true)
                        put("epgSettings", buildEpgSettingsJsonObject())
                    },
                )
                false
            }

            method == "POST" && path == "/api/iptv/hidden-channels/restore" -> {
                val restoreAll = req.boolean("restoreAll") == true
                val channelId = req.long("channelId")
                if (channelDao != null) {
                    when {
                        restoreAll -> {
                            channelDao.restoreAllHidden()
                            recordWaitingMutation(session, "Restored all hidden channels")
                        }
                        channelId != null -> {
                            channelDao.setHidden(channelId, false)
                            recordWaitingMutation(session, "Restored channel")
                        }
                    }
                }
                writeJson(
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", true)
                        put("hiddenChannels", buildHiddenChannelsJsonArray())
                        put("profiles", buildProfilesJsonArray())
                    },
                )
                false
            }

            method == "GET" && path == "/api/iptv/epg-channels" -> {
                val query = req.string("q").orEmpty()
                val dbIds = runCatching { epgProgramDao?.getDistinctChannelIds().orEmpty() }.getOrDefault(emptyList())
                val matches = (epgChannelIndex ?: EpgXmltvChannelIndex()).search(
                    query = query,
                    fallbackChannelIds = dbIds,
                    limit = 100,
                )
                val channelsJson = buildJsonArray {
                    matches.forEach { entry ->
                        add(
                            buildJsonObject {
                                put("id", entry.id)
                                put("name", entry.displayNames.firstOrNull().orEmpty().ifBlank { entry.id })
                            },
                        )
                    }
                }
                writeJson(
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", true)
                        put("channels", channelsJson)
                    },
                )
                false
            }

            method == "POST" && path == "/api/iptv/profiles/save" -> {
                val existingId = req.string("id").orEmpty().trim()
                val existingProfile = vaultRepository.currentSecrets().effectiveIptvProfiles()
                    .firstOrNull { it.id == existingId }
                val mode = parseRequestedMode(req.string("mode")) ?: existingProfile?.mode ?: IptvMode.XTREAM
                val rawExtra = req.string("extraXmltvUrls")
                val parsedExtra = when {
                    rawExtra != null -> rawExtra.lineSequence()
                        .map { com.nextv.core.network.IptvUrlSanitizer.sanitize(it) }
                        .filter { it.isNotEmpty() }
                        .distinct()
                        .toList()
                    else -> req.stringList("extraXmltvUrls")
                        .map { com.nextv.core.network.IptvUrlSanitizer.sanitize(it) }
                        .filter { it.isNotEmpty() }
                        .distinct()
                        .ifEmpty { existingProfile?.extraXmltvUrls.orEmpty() }
                }
                val offsetMinutes = req.int("epgTimeOffsetMinutes") ?: existingProfile?.epgTimeOffsetMinutes ?: 0
                val rawServer = req.string("serverUrl").orEmpty().trim()
                val resolvedServer = if (rawServer.isNotEmpty() && existingProfile != null &&
                    rawServer == SecretMasker.maskUrlForDisplay(existingProfile.serverUrl)
                ) {
                    existingProfile.serverUrl
                } else {
                    com.nextv.core.network.IptvUrlSanitizer.sanitize(rawServer)
                }
                val xmltvInput = com.nextv.core.network.IptvUrlSanitizer.sanitize(req.string("xmltvUrl").orEmpty())
                val resolvedXmltv = if (xmltvInput.isEmpty() && existingProfile != null) {
                    existingProfile.xmltvUrl
                } else {
                    xmltvInput
                }
                val submittedM3uUrl = com.nextv.core.network.IptvUrlSanitizer.sanitize(req.string("m3uUrl").orEmpty())
                val keepExistingLocalM3u = mode == IptvMode.M3U &&
                    submittedM3uUrl.isEmpty() &&
                    existingProfile?.mode == IptvMode.M3U &&
                    existingProfile.hasLocalM3u
                val candidate = IptvProfileSecret(
                    id = existingId.ifEmpty { IptvProfileSecret.newId() },
                    name = req.string("name").orEmpty().trim(),
                    mode = mode,
                    serverUrl = resolvedServer,
                    username = req.string("username").orEmpty().trim(),
                    password = req.string("password").orEmpty(),
                    m3uUrl = if (keepExistingLocalM3u) "" else submittedM3uUrl,
                    localM3uFilename = if (keepExistingLocalM3u) existingProfile.localM3uFilename else "",
                    hasLocalM3u = keepExistingLocalM3u,
                    xmltvUrl = resolvedXmltv,
                    extraXmltvUrls = parsedExtra,
                    epgTimeOffsetMinutes = offsetMinutes,
                    enabled = req.boolean("enabled") ?: existingProfile?.enabled ?: true,
                )
                val saved = vaultRepository.upsertIptvProfile(candidate, preserveBlankSecrets = true)
                if (!saved.isConfigured) {
                    writeJson(
                        output,
                        200,
                        "OK",
                        buildJsonObject {
                            put("ok", false)
                            put(
                                "error",
                                if (mode == IptvMode.XTREAM) {
                                    "Server URL and Username are required."
                                } else {
                                    "M3U URL or uploaded M3U file is required."
                                },
                            )
                        },
                    )
                    return false
                }
                recordWaitingMutation(session, "Saved IPTV profile '${saved.name}'")
                val secrets = vaultRepository.currentSecrets()
                writeJson(
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", true)
                        put("profileId", saved.id)
                        put("activeProfileId", secrets.activeIptvProfileId.orEmpty())
                        put("profiles", buildProfilesJsonArray())
                    },
                )
                false
            }

            method == "POST" && path == "/api/iptv/profiles/toggle" -> {
                val id = req.string("id").orEmpty().trim()
                val enabled = req.boolean("enabled") ?: true
                if (id.isNotEmpty()) {
                    vaultRepository.setIptvProfileEnabled(id, enabled)
                    recordWaitingMutation(session, if (enabled) "Enabled IPTV profile" else "Disabled IPTV profile")
                }
                writeJson(output, 200, "OK", buildJsonObject { put("ok", id.isNotEmpty()); put("profiles", buildProfilesJsonArray()) })
                false
            }

            method == "POST" && path == "/api/iptv/profiles/active" -> {
                val rawId = req.string("id")?.trim().orEmpty()
                val targetId = rawId.takeIf { it.isNotEmpty() }
                vaultRepository.setActiveIptvProfile(targetId)
                recordWaitingMutation(session, if (targetId == null) "Switched to All Profiles" else "Switched active profile")
                val secrets = vaultRepository.currentSecrets()
                writeJson(
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", true)
                        put("activeProfileId", secrets.activeIptvProfileId.orEmpty())
                        put("profiles", buildProfilesJsonArray())
                    },
                )
                false
            }

            method == "POST" && path == "/api/iptv/profiles/delete" -> {
                val id = req.string("id").orEmpty().trim()
                if (id.isNotEmpty()) {
                    localM3uPlaylistStore?.delete(id)
                    vaultRepository.deleteIptvProfile(id)
                    recordWaitingMutation(session, "Deleted IPTV profile")
                }
                val secrets = vaultRepository.currentSecrets()
                writeJson(
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", id.isNotEmpty())
                        put("activeProfileId", secrets.activeIptvProfileId.orEmpty())
                        put("profiles", buildProfilesJsonArray())
                    },
                )
                false
            }

            method == "POST" && path == "/api/iptv/profiles/sync" -> {
                val syncMgr = iptvSyncManager
                if (syncMgr == null) {
                    writeJson(output, 200, "OK", buildJsonObject { put("ok", false); put("error", "Sync manager unavailable.") })
                    return false
                }
                val id = req.string("id")?.trim().orEmpty()
                if (id.isNotEmpty()) {
                    syncMgr.syncProfile(id)
                } else {
                    syncMgr.syncAllEnabledProfiles()
                }
                recordWaitingMutation(session, if (id.isNotEmpty()) "Synced IPTV profile" else "Synced all enabled profiles")
                val st = syncMgr.syncState.value
                val payload = when (st) {
                    is IptvSyncState.Success -> buildJsonObject {
                        put("ok", true)
                        val matchSuffix = st.epgMatchSummary?.let { " • $it" }.orEmpty()
                        val warnSuffix = st.warning?.let { " ($it)" }.orEmpty()
                        put("message", "Synced ${st.channelCount} channels, ${st.programCount} EPG programs.$matchSuffix$warnSuffix")
                        put("profiles", buildProfilesJsonArray())
                    }
                    is IptvSyncState.Error -> buildJsonObject {
                        put("ok", false)
                        put("error", st.message)
                        put("profiles", buildProfilesJsonArray())
                    }
                    else -> buildJsonObject {
                        put("ok", true)
                        put("message", "Sync finished.")
                        put("profiles", buildProfilesJsonArray())
                    }
                }
                writeJson(output, 200, "OK", payload)
                false
            }

            // ---- TAB 4: EPG & CHANNEL EDITOR ----
            method == "GET" && path == "/api/iptv/editor/categories" -> {
                val profileId = req.string("profileId").orEmpty().trim()
                val source = resolveSourceByProfileId(profileId)
                if (source == null || categoryDao == null || channelDao == null) {
                    writeJson(
                        output,
                        200,
                        "OK",
                        buildJsonObject {
                            put("ok", true)
                            put("categories", JsonArray(emptyList()))
                            put("prefixes", JsonArray(emptyList()))
                            put("groupOrder", JsonArray(emptyList()))
                        },
                    )
                    return false
                }
                val rawCategories = categoryDao.getBySourceOnce(source.id)
                val groupOrder = liveLineupOrganizerStore?.currentState()?.groupOrder.orEmpty()
                val orderIndexByKey = groupOrder.mapIndexed { idx, key -> key to idx }.toMap()
                val categories = rawCategories.sortedWith(
                    compareBy<com.nextv.data.db.entity.CategoryEntity> {
                        orderIndexByKey[LiveLineupOrganizerStore.categoryGroupKey(it.id)] ?: Int.MAX_VALUE
                    }.thenBy { it.sortOrder }.thenBy { it.name.lowercase() },
                )
                val counts = channelDao.getCategoryCountsBySourceOnce(source.id)
                    .associate { it.categoryId to it.channelCount }
                val prefixChips = CategoryPrefixExtractor.extractPrefixes(categories.map { it.name })
                val catsJson = buildJsonArray {
                    categories.forEach { cat ->
                        add(
                            buildJsonObject {
                                put("id", cat.id)
                                put("groupKey", LiveLineupOrganizerStore.categoryGroupKey(cat.id))
                                put("name", cat.name)
                                put("isHidden", cat.isHidden)
                                put("sortOrder", cat.sortOrder)
                                put("channelCount", counts[cat.id] ?: 0)
                            },
                        )
                    }
                }
                val prefixesJson = buildJsonArray {
                    prefixChips.forEach { chip ->
                        add(
                            buildJsonObject {
                                put("prefix", chip.prefix)
                                put("groupCount", chip.groupCount)
                            },
                        )
                    }
                }
                writeJson(
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", true)
                        put("categories", catsJson)
                        put("prefixes", prefixesJson)
                        put("groupOrder", JsonArray(groupOrder.map(::JsonPrimitive)))
                    },
                )
                false
            }

            method == "POST" && path == "/api/iptv/editor/categories/reorder" -> {
                val store = liveLineupOrganizerStore
                if (store == null) {
                    writeJson(output, 503, "Service Unavailable", buildJsonObject { put("ok", false); put("error", "Organizer store unavailable.") })
                    return false
                }
                val updatedOrder = if (req.hasKey("groupOrder")) {
                    val explicit = req.stringList("groupOrder")
                    store.setGroupOrder(explicit)
                    recordWaitingMutation(session, "Reordered Live TV groups")
                    store.currentState().groupOrder
                } else {
                    val groupKey = req.string("groupKey").orEmpty().trim()
                    val dirRaw = req.string("direction").orEmpty().trim().lowercase()
                    val delta = when (dirRaw) {
                        "up", "-1" -> -1
                        "down", "1" -> 1
                        else -> 0
                    }
                    val allKeys = req.stringList("visibleGroupKeys")
                    if (groupKey.isNotEmpty() && delta != 0) {
                        val next = store.moveGroupInOrder(groupKey, delta, allKeys)
                        recordWaitingMutation(session, "Reordered Live TV groups")
                        next
                    } else {
                        store.currentState().groupOrder
                    }
                }
                writeJson(
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", true)
                        put("groupOrder", JsonArray(updatedOrder.map(::JsonPrimitive)))
                    },
                )
                false
            }

            method == "GET" && path == "/api/iptv/custom-groups" -> {
                writeJson(
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", true)
                        put("groups", buildCustomGroupsJsonArray())
                    },
                )
                false
            }

            method == "POST" && path == "/api/iptv/custom-groups/create" -> {
                val store = liveLineupOrganizerStore
                if (store == null) {
                    writeJson(output, 503, "Service Unavailable", buildJsonObject { put("ok", false); put("error", "Organizer store unavailable.") })
                    return false
                }
                val name = req.string("name").orEmpty().trim()
                val channelIds = req.longList("channelIds")
                val created = store.createCustomGroup(name = name, channelIds = channelIds)
                if (created == null) {
                    writeJson(output, 200, "OK", buildJsonObject { put("ok", false); put("error", "Group name is required.") })
                } else {
                    recordWaitingMutation(session, "Created custom group '${created.name}'")
                    writeJson(
                        output,
                        200,
                        "OK",
                        buildJsonObject {
                            put("ok", true)
                            put("groupId", created.id)
                            put("groups", buildCustomGroupsJsonArray())
                        },
                    )
                }
                false
            }

            method == "POST" && path == "/api/iptv/custom-groups/rename" -> {
                val store = liveLineupOrganizerStore
                if (store == null) {
                    writeJson(output, 503, "Service Unavailable", buildJsonObject { put("ok", false); put("error", "Organizer store unavailable.") })
                    return false
                }
                val id = req.string("id").orEmpty().trim()
                val name = req.string("name").orEmpty().trim()
                val updated = store.renameCustomGroup(id, name)
                if (updated == null) {
                    writeJson(output, 200, "OK", buildJsonObject { put("ok", false); put("error", "Group not found or name is blank.") })
                } else {
                    recordWaitingMutation(session, "Renamed custom group to '${updated.name}'")
                    writeJson(output, 200, "OK", buildJsonObject { put("ok", true); put("groups", buildCustomGroupsJsonArray()) })
                }
                false
            }

            method == "POST" && path == "/api/iptv/custom-groups/delete" -> {
                val store = liveLineupOrganizerStore
                if (store == null) {
                    writeJson(output, 503, "Service Unavailable", buildJsonObject { put("ok", false); put("error", "Organizer store unavailable.") })
                    return false
                }
                val id = req.string("id").orEmpty().trim()
                val deleted = store.deleteCustomGroup(id)
                if (deleted) {
                    recordWaitingMutation(session, "Deleted custom group")
                }
                writeJson(output, 200, "OK", buildJsonObject { put("ok", deleted); put("groups", buildCustomGroupsJsonArray()) })
                false
            }

            method == "POST" && path == "/api/iptv/custom-groups/channels" -> {
                val store = liveLineupOrganizerStore
                if (store == null) {
                    writeJson(output, 503, "Service Unavailable", buildJsonObject { put("ok", false); put("error", "Organizer store unavailable.") })
                    return false
                }
                val id = req.string("id").orEmpty().trim()
                val action = req.string("action").orEmpty().trim().lowercase()
                val singleId = req.long("channelId")
                val updated = when (action) {
                    "add" -> if (singleId != null) store.addChannelToCustomGroup(id, singleId) else null
                    "remove" -> if (singleId != null) store.removeChannelFromCustomGroup(id, singleId) else null
                    "set" -> store.setCustomGroupChannels(id, req.longList("channelIds"))
                    else -> null
                }
                if (updated == null) {
                    writeJson(output, 200, "OK", buildJsonObject { put("ok", false); put("error", "Invalid group or channel action.") })
                } else {
                    recordWaitingMutation(session, "Updated custom group '${updated.name}'")
                    writeJson(output, 200, "OK", buildJsonObject { put("ok", true); put("groups", buildCustomGroupsJsonArray()) })
                }
                false
            }

            method == "GET" && path == "/api/iptv/lineup/export" -> {
                val store = liveLineupOrganizerStore
                if (store == null) {
                    writeJson(output, 503, "Service Unavailable", buildJsonObject { put("ok", false); put("error", "Organizer store unavailable.") })
                    return false
                }
                val allCats = categoryDao?.getAll()?.first().orEmpty()
                val hiddenCats = allCats.filter { it.isHidden }
                val prefs = vaultRepository.playbackPrefs.first()
                val organizer = store.currentState()
                val favIds = channelDao?.getFavorites()?.first().orEmpty().map { it.id }
                val payload = LiveLineupExportPayload(
                    exportedAtEpochMs = System.currentTimeMillis(),
                    hiddenCategoryIds = hiddenCats.map { it.id },
                    hiddenCategoryNames = hiddenCats.map { it.name },
                    pinnedCategories = prefs.pinnedLiveCategories,
                    groupOrder = organizer.groupOrder,
                    customGroups = organizer.customGroups,
                    favoriteChannelIds = favIds,
                )
                val encoded = store.encodeLineupExport(payload)
                val dateStamp = LocalDate.now(ZoneId.systemDefault()).format(DateTimeFormatter.BASIC_ISO_DATE)
                val filename = "vigil-lineup-$dateStamp.json"
                writeResponse(
                    output = output,
                    statusCode = 200,
                    statusText = "OK",
                    contentType = "application/json",
                    body = encoded,
                    extraHeaders = listOf("Content-Disposition: attachment; filename=\"$filename\""),
                )
                false
            }

            method == "POST" && path == "/api/iptv/lineup/import" -> {
                val store = liveLineupOrganizerStore
                if (store == null) {
                    writeJson(output, 503, "Service Unavailable", buildJsonObject { put("ok", false); put("error", "Organizer store unavailable.") })
                    return false
                }
                val decoded = try {
                    store.decodeLineupExport(rawBodyText)
                } catch (bad: IllegalArgumentException) {
                    writeJson(
                        output = output,
                        statusCode = 400,
                        statusText = "Bad Request",
                        payload = buildJsonObject {
                            put("ok", false)
                            put("error", bad.message ?: "Invalid lineup JSON.")
                        },
                    )
                    return false
                }

                store.replaceAll(
                    customGroups = decoded.customGroups,
                    groupOrder = decoded.groupOrder,
                )

                val normalizedPins = decoded.pinnedCategories
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinctBy { it.lowercase() }
                vaultRepository.updatePlaybackPrefs { current ->
                    current.copy(pinnedLiveCategories = normalizedPins)
                }

                var hiddenApplied = 0
                if (categoryDao != null) {
                    val allCats = categoryDao.getAll().first()
                    val hiddenIdSet = decoded.hiddenCategoryIds.toHashSet()
                    val hiddenNameSet = decoded.hiddenCategoryNames.mapTo(HashSet()) { it.trim().lowercase() }
                    val toHide = allCats.filter {
                        it.id in hiddenIdSet || it.name.trim().lowercase() in hiddenNameSet
                    }.map { it.id }
                    val toShow = allCats.filterNot {
                        it.id in hiddenIdSet || it.name.trim().lowercase() in hiddenNameSet
                    }.map { it.id }
                    toShow.chunked(500).forEach { chunk -> categoryDao.setHiddenByIds(chunk, false) }
                    toHide.chunked(500).forEach { chunk -> categoryDao.setHiddenByIds(chunk, true) }
                    hiddenApplied = toHide.size
                }

                var favoritesRestored = 0
                if (channelDao != null && decoded.favoriteChannelIds.isNotEmpty()) {
                    val existing = ArrayList<Long>()
                    decoded.favoriteChannelIds.distinct().chunked(500).forEach { chunk ->
                        val found = channelDao.getByIds(chunk)
                        found.forEach { ch ->
                            if (!ch.isFavorite) {
                                channelDao.setFavorite(ch.id, true)
                            }
                            existing.add(ch.id)
                        }
                    }
                    favoritesRestored = existing.size
                }

                recordWaitingMutation(session, "Imported Live TV lineup backup")
                writeJson(
                    output = output,
                    statusCode = 200,
                    statusText = "OK",
                    payload = buildJsonObject {
                        put("ok", true)
                        put("customGroupsRestored", decoded.customGroups.size)
                        put("hiddenCategoriesApplied", hiddenApplied)
                        put("pinnedCategoriesRestored", normalizedPins.size)
                        put("favoritesRestored", favoritesRestored)
                        put("groups", buildCustomGroupsJsonArray())
                    },
                )
                false
            }

            method == "POST" && path == "/api/iptv/editor/categories/visibility" -> {
                val isHidden = req.boolean("isHidden") ?: false
                val applyAll = req.boolean("applyAll") == true
                if (categoryDao != null) {
                    if (applyAll) {
                        val source = resolveSourceByProfileId(req.string("profileId").orEmpty().trim())
                        if (source != null) {
                            categoryDao.setAllHiddenForSource(source.id, isHidden)
                            recordWaitingMutation(session, if (isHidden) "Hid all categories" else "Shown all categories")
                        }
                    } else {
                        val ids = req.longList("categoryIds")
                        if (ids.isNotEmpty()) {
                            categoryDao.setHiddenByIds(ids, isHidden)
                            recordWaitingMutation(session, "Updated category visibility")
                        }
                    }
                }
                writeJson(output, 200, "OK", buildJsonObject { put("ok", true) })
                false
            }

            method == "GET" && path == "/api/iptv/editor/channels" -> {
                val profileId = req.string("profileId").orEmpty().trim()
                val categoryId = req.string("categoryId")?.trim()?.toLongOrNull()
                val query = req.string("q").orEmpty().trim().lowercase()
                val page = (req.int("page") ?: 0).coerceAtLeast(0)
                val pageSize = (req.int("pageSize") ?: 50).coerceIn(1, 200)
                val source = resolveSourceByProfileId(profileId)
                if (source == null || channelDao == null) {
                    writeJson(
                        output,
                        200,
                        "OK",
                        buildJsonObject {
                            put("ok", true)
                            put("total", 0)
                            put("channels", JsonArray(emptyList()))
                        },
                    )
                    return false
                }
                val totalFiltered = channelDao.countBySourceFiltered(
                    sourceId = source.id,
                    categoryId = categoryId,
                    query = query,
                )
                val paged = channelDao.getBySourceFilteredPage(
                    sourceId = source.id,
                    categoryId = categoryId,
                    query = query,
                    limit = pageSize,
                    offset = page * pageSize,
                )
                val channelsJson = buildJsonArray {
                    paged.forEach { ch ->
                        add(
                            buildJsonObject {
                                put("id", ch.id)
                                put("name", ch.name)
                                put("customName", ch.customName.orEmpty())
                                put("channelNumber", ch.channelNumber?.let(::JsonPrimitive) ?: JsonNull)
                                put("customNumber", ch.customNumber?.let(::JsonPrimitive) ?: JsonNull)
                                put("epgChannelId", ch.epgChannelId.orEmpty())
                                put("customEpgChannelId", ch.customEpgChannelId.orEmpty())
                                put("isHidden", ch.isHidden)
                                put("isFavorite", ch.isFavorite)
                                put("categoryId", ch.categoryId?.let(::JsonPrimitive) ?: JsonNull)
                            },
                        )
                    }
                }
                writeJson(
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", true)
                        put("total", totalFiltered)
                        put("channels", channelsJson)
                    },
                )
                false
            }

            method == "POST" && path == "/api/iptv/editor/channel" -> {
                val channelId = req.long("channelId")
                val existing = if (channelId != null) channelDao?.getById(channelId) else null
                if (channelId == null || channelDao == null || existing == null) {
                    writeJson(output, 200, "OK", buildJsonObject { put("ok", false); put("error", "Channel not found.") })
                    return false
                }
                val customName = req.string("customName")?.trim()?.takeIf { it.isNotEmpty() }
                val customNumber = req.int("customNumber")
                val customEpgId = req.string("customEpgChannelId")?.trim()?.takeIf { it.isNotEmpty() }
                val isHidden = req.boolean("isHidden") ?: existing.isHidden
                channelDao.updateEdits(
                    channelId = channelId,
                    customName = customName,
                    customNumber = customNumber,
                    customEpgChannelId = customEpgId,
                    isHidden = isHidden,
                )
                recordWaitingMutation(session, "Updated channel metadata")
                writeJson(output, 200, "OK", buildJsonObject { put("ok", true) })
                false
            }

            method == "POST" && path == "/api/iptv/editor/channels/bulk" -> {
                val ids = req.longList("channelIds")
                val isHidden = req.boolean("isHidden") ?: false
                if (channelDao != null && ids.isNotEmpty()) {
                    channelDao.setHiddenByIds(ids, isHidden)
                    recordWaitingMutation(session, "Updated ${ids.size} channel(s)")
                }
                writeJson(output, 200, "OK", buildJsonObject { put("ok", true) })
                false
            }

            method == "POST" && path == "/api/iptv/editor/epg-offset" -> {
                val profileId = req.string("profileId").orEmpty().trim()
                val offsetMinutes = (req.int("offsetMinutes") ?: 0).coerceIn(
                    IptvProfileSecret.MIN_EPG_OFFSET_MINUTES,
                    IptvProfileSecret.MAX_EPG_OFFSET_MINUTES,
                )
                if (profileId.isEmpty()) {
                    writeJson(output, 200, "OK", buildJsonObject { put("ok", false); put("error", "Profile ID is required.") })
                    return false
                }
                vaultRepository.updateIptvProfileEpgOffset(profileId, offsetMinutes)
                recordWaitingMutation(session, "Updated EPG time-shift offset")
                writeJson(output, 200, "OK", buildJsonObject { put("ok", true); put("offsetMinutes", offsetMinutes) })
                false
            }

            // ---- TAB 5: PLAYBACK SETTINGS ----
            method == "GET" && path == "/api/playback" -> {
                val prefs = vaultRepository.playbackPrefs.first()
                writeJson(
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", true)
                        put("liveStreamFormat", prefs.liveStreamFormat.name)
                        put("autoReconnectLive", prefs.autoReconnectLive)
                        put("subtitleScale", prefs.subtitleScale.name)
                        put("skipIntroMode", prefs.skipIntroMode.name)
                        put("autoPlayNextMode", prefs.autoPlayNextMode.name)
                        put("smartPlayEnabled", prefs.smartPlayEnabled)
                        put("preferredQuality", prefs.preferredQuality.name)
                        put("maxFileSizeGb", prefs.maxFileSizeGb)
                        put("excludeCamRips", prefs.excludeCamRips)
                    },
                )
                false
            }

            method == "POST" && path == "/api/playback" -> {
                var latest = vaultRepository.playbackPrefs.first()
                vaultRepository.updatePlaybackPrefs { current ->
                    val nextFormat = when (req.string("liveStreamFormat")?.uppercase()) {
                        "TS" -> LiveStreamFormat.TS
                        "HLS" -> LiveStreamFormat.HLS
                        else -> current.liveStreamFormat
                    }
                    val nextReconnect = req.boolean("autoReconnectLive") ?: current.autoReconnectLive
                    val nextScale = when (req.string("subtitleScale")?.uppercase()) {
                        "SMALL" -> SubtitleScale.SMALL
                        "MEDIUM" -> SubtitleScale.MEDIUM
                        "LARGE" -> SubtitleScale.LARGE
                        "EXTRA_LARGE" -> SubtitleScale.EXTRA_LARGE
                        else -> current.subtitleScale
                    }
                    val nextSkipIntro = when (req.string("skipIntroMode")?.uppercase()) {
                        "BUTTON" -> SkipIntroMode.BUTTON
                        "AUTO_SKIP" -> SkipIntroMode.AUTO_SKIP
                        "OFF" -> SkipIntroMode.OFF
                        else -> current.skipIntroMode
                    }
                    val nextAutoPlay = when (req.string("autoPlayNextMode")?.uppercase()) {
                        "AUTO_COUNTDOWN" -> AutoPlayNextMode.AUTO_COUNTDOWN
                        "POPUP_ONLY" -> AutoPlayNextMode.POPUP_ONLY
                        "OFF" -> AutoPlayNextMode.OFF
                        else -> current.autoPlayNextMode
                    }
                    val nextSmartPlay = req.boolean("smartPlayEnabled") ?: current.smartPlayEnabled
                    val nextQuality = when (req.string("preferredQuality")?.uppercase()) {
                        "UHD_4K_HDR" -> SmartQualityPref.UHD_4K_HDR
                        "FHD_1080P" -> SmartQualityPref.FHD_1080P
                        else -> current.preferredQuality
                    }
                    val nextMaxSizeGb = req.int("maxFileSizeGb")?.takeIf { it >= 0 } ?: current.maxFileSizeGb
                    val nextExcludeCam = req.boolean("excludeCamRips") ?: current.excludeCamRips
                    latest = current.copy(
                        liveStreamFormat = nextFormat,
                        autoReconnectLive = nextReconnect,
                        subtitleScale = nextScale,
                        skipIntroMode = nextSkipIntro,
                        autoPlayNextMode = nextAutoPlay,
                        smartPlayEnabled = nextSmartPlay,
                        preferredQuality = nextQuality,
                        maxFileSizeGb = nextMaxSizeGb,
                        excludeCamRips = nextExcludeCam,
                    )
                    latest
                }
                recordWaitingMutation(session, "Updated playback settings")
                writeJson(
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", true)
                        put("liveStreamFormat", latest.liveStreamFormat.name)
                        put("autoReconnectLive", latest.autoReconnectLive)
                        put("subtitleScale", latest.subtitleScale.name)
                        put("skipIntroMode", latest.skipIntroMode.name)
                        put("autoPlayNextMode", latest.autoPlayNextMode.name)
                        put("smartPlayEnabled", latest.smartPlayEnabled)
                        put("preferredQuality", latest.preferredQuality.name)
                        put("maxFileSizeGb", latest.maxFileSizeGb)
                        put("excludeCamRips", latest.excludeCamRips)
                    },
                )
                false
            }

            // ---- TAB 6: BACKUP & RESTORE ----
            method == "GET" && path == "/api/backup/export" -> {
                if (!sessionAuthorized) {
                    writeJson(
                        output = output,
                        statusCode = 401,
                        statusText = "Unauthorized",
                        payload = buildJsonObject {
                            put("ok", false)
                            put("error", "Valid X-Session-Token or active session required.")
                        },
                    )
                    return false
                }
                val manager = backupManager
                if (manager == null) {
                    writeJson(
                        output = output,
                        statusCode = 503,
                        statusText = "Service Unavailable",
                        payload = buildJsonObject {
                            put("ok", false)
                            put("error", "Backup manager unavailable.")
                        },
                    )
                    return false
                }
                val includeSecrets = req.boolean("includeSecrets") ?: false
                val jsonText = manager.exportBackupJson(includeSecrets = includeSecrets)
                val dateStamp = LocalDate.now(ZoneId.systemDefault()).format(DateTimeFormatter.BASIC_ISO_DATE)
                val filename = "vigil-backup-$dateStamp.json"
                writeResponse(
                    output = output,
                    statusCode = 200,
                    statusText = "OK",
                    contentType = "application/json",
                    body = jsonText,
                    extraHeaders = listOf("Content-Disposition: attachment; filename=\"$filename\""),
                )
                false
            }

            method == "POST" && path == "/api/backup/import" -> {
                if (!sessionAuthorized) {
                    writeJson(
                        output = output,
                        statusCode = 401,
                        statusText = "Unauthorized",
                        payload = buildJsonObject {
                            put("ok", false)
                            put("error", "Valid X-Session-Token or active session required.")
                        },
                    )
                    return false
                }
                val manager = backupManager
                if (manager == null) {
                    writeJson(
                        output = output,
                        statusCode = 503,
                        statusText = "Service Unavailable",
                        payload = buildJsonObject {
                            put("ok", false)
                            put("error", "Backup manager unavailable.")
                        },
                    )
                    return false
                }
                try {
                    val summary = manager.importBackupJson(rawBodyText)
                    recordWaitingMutation(session, "Restored Vigil backup")
                    writeJson(
                        output = output,
                        statusCode = 200,
                        statusText = "OK",
                        payload = buildJsonObject {
                            put("ok", true)
                            put("profilesRestored", summary.profilesRestored)
                            put("addonsRestored", summary.addonsRestored)
                            put("favoritesRestored", summary.favoritesRestored)
                            put("watchedRestored", summary.watchedRestored)
                            put("channelOverridesRestored", summary.channelOverridesRestored)
                            put("playbackPrefsRestored", summary.playbackPrefsRestored)
                            put("secretsRestored", summary.secretsRestored)
                        },
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (ex: InvalidBackupException) {
                    writeJson(
                        output = output,
                        statusCode = 400,
                        statusText = "Bad Request",
                        payload = buildJsonObject {
                            put("ok", false)
                            put("error", ex.message ?: "Invalid backup JSON.")
                        },
                    )
                } catch (_: Throwable) {
                    writeJson(
                        output = output,
                        statusCode = 500,
                        statusText = "Internal Server Error",
                        payload = buildJsonObject {
                            put("ok", false)
                            put("error", "Failed to restore backup.")
                        },
                    )
                }
                false
            }

            // ---- FINISH ----
            method == "POST" && path == "/api/finish" -> {
                val current = synchronized(stateLock) { _state.value }
                val changes = (current as? PairingServerState.WaitingForPhone)?.changeCount ?: 0
                val summary = if (changes > 0) "$changes update(s) synced" else "Pairing complete"
                synchronized(stateLock) {
                    _state.value = PairingServerState.Received(session = session, summary = summary)
                }
                writeJson(
                    output,
                    200,
                    "OK",
                    buildJsonObject {
                        put("ok", true)
                        put("summary", summary)
                    },
                )
                true
            }

            else -> {
                writeJson(
                    output,
                    404,
                    "Not Found",
                    buildJsonObject {
                        put("ok", false)
                        put("error", "Unknown API route.")
                    },
                )
                false
            }
        }
    }

    private suspend fun resolveSourceByProfileId(profileId: String) =
        if (profileId.isEmpty()) {
            null
        } else {
            iptvSourceDao?.getByProfileId(profileId)
                ?: iptvSourceDao?.getAllOnce()?.firstOrNull { it.profileId == profileId }
        }

    private suspend fun handleM3uUpload(
        input: BufferedInputStream,
        output: OutputStream,
        queryParams: Map<String, String>,
        contentLength: Long,
        session: PairingSession,
    ) {
        val store = localM3uPlaylistStore
        if (store == null) {
            writeJson(
                output = output,
                statusCode = 500,
                statusText = "Internal Server Error",
                payload = buildJsonObject {
                    put("ok", false)
                    put("error", "Local M3U storage is unavailable.")
                },
            )
            return
        }

        val existingId = queryParams["id"].orEmpty().trim()
        val existingProfile = vaultRepository.currentSecrets().effectiveIptvProfiles()
            .firstOrNull { it.id == existingId }
        val targetProfileId = existingId.ifEmpty { IptvProfileSecret.newId() }

        val savedFile = try {
            store.saveFromStream(
                profileId = targetProfileId,
                input = input,
                contentLength = contentLength,
            )
        } catch (tooLarge: LocalM3uUploadException.TooLarge) {
            writeJson(
                output = output,
                statusCode = 413,
                statusText = "Payload Too Large",
                payload = buildJsonObject {
                    put("ok", false)
                    put("error", tooLarge.message ?: "Uploaded M3U file is too large.")
                },
            )
            return
        } catch (bad: LocalM3uUploadException) {
            writeJson(
                output = output,
                statusCode = 400,
                statusText = "Bad Request",
                payload = buildJsonObject {
                    put("ok", false)
                    put("error", bad.message ?: "Invalid M3U playlist file.")
                },
            )
            return
        }

        val filename = LocalM3uPlaylistStore.sanitizeFilename(queryParams["filename"])
        val defaultNameFromFile = filename
            .removeSuffix(".gz")
            .substringBeforeLast('.')
            .trim()
            .ifBlank { "Uploaded M3U" }
        val resolvedName = queryParams["name"].orEmpty().trim()
            .ifBlank { existingProfile?.name?.takeIf { it.isNotBlank() } ?: defaultNameFromFile }

        val xmltvInput = queryParams["xmltvUrl"].orEmpty().trim()
        val resolvedXmltv = if (xmltvInput.isEmpty() && existingProfile != null) {
            existingProfile.xmltvUrl
        } else {
            xmltvInput
        }
        val rawExtra = queryParams["extraXmltvUrls"]
        val resolvedExtra = when {
            !rawExtra.isNullOrBlank() -> rawExtra.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .toList()
            else -> existingProfile?.extraXmltvUrls.orEmpty()
        }
        val offsetMinutes = queryParams["epgTimeOffsetMinutes"]?.trim()?.toIntOrNull()
            ?: existingProfile?.epgTimeOffsetMinutes
            ?: 0
        val enabled = queryParams["enabled"]?.trim()?.let {
            it.equals("true", ignoreCase = true) || it == "1"
        } ?: existingProfile?.enabled ?: true
        val syncNow = queryParams["syncNow"]?.trim()?.let {
            !it.equals("false", ignoreCase = true) && it != "0"
        } ?: true

        val candidate = IptvProfileSecret(
            id = targetProfileId,
            name = resolvedName,
            mode = IptvMode.M3U,
            m3uUrl = "",
            localM3uFilename = filename,
            hasLocalM3u = true,
            xmltvUrl = resolvedXmltv,
            extraXmltvUrls = resolvedExtra,
            epgTimeOffsetMinutes = offsetMinutes,
            enabled = enabled,
        )
        val saved = vaultRepository.upsertIptvProfile(candidate, preserveBlankSecrets = true)
        recordWaitingMutation(session, "Uploaded M3U playlist '${saved.name}'")

        var message = "Uploaded $filename."
        var syncError: String? = null
        val syncMgr = iptvSyncManager
        if (syncNow && syncMgr != null) {
            syncMgr.syncProfile(saved.id)
            when (val st = syncMgr.syncState.value) {
                is IptvSyncState.Success -> {
                    val epgSuffix = if (st.programCount > 0) ", ${st.programCount} EPG programs" else ""
                    val warnSuffix = st.warning?.let { " ($it)" } ?: ""
                    message = "Uploaded $filename — synced ${st.channelCount} channels$epgSuffix.$warnSuffix"
                }
                is IptvSyncState.Error -> {
                    syncError = st.message
                    message = "Uploaded $filename, but sync failed: ${st.message}"
                }
                else -> Unit
            }
        } else if (savedFile.detectedEpgUrls.isNotEmpty() && resolvedXmltv.isBlank()) {
            message = "Uploaded $filename (${savedFile.detectedEpgUrls.size} EPG URL(s) detected in header)."
        }

        val secrets = vaultRepository.currentSecrets()
        writeJson(
            output = output,
            statusCode = 200,
            statusText = "OK",
            payload = buildJsonObject {
                put("ok", true)
                put("profileId", saved.id)
                put("filename", filename)
                put("byteCount", savedFile.byteCount)
                put("isGzipped", savedFile.isGzipped)
                put("detectedEpgCount", savedFile.detectedEpgUrls.size)
                put("message", message)
                if (syncError != null) {
                    put("syncError", syncError)
                }
                put("activeProfileId", secrets.activeIptvProfileId.orEmpty())
                put("profiles", buildProfilesJsonArray())
            },
        )
    }

    private suspend fun buildCustomGroupsJsonArray(): JsonArray {
        val store = liveLineupOrganizerStore ?: return JsonArray(emptyList())
        val groups = store.currentState().customGroups
        if (groups.isEmpty()) return JsonArray(emptyList())
        val allIds = groups.asSequence().flatMap { it.channelIds.asSequence() }.filter { it > 0L }.distinct().toList()
        val channelsById = if (allIds.isEmpty() || channelDao == null) {
            emptyMap()
        } else {
            val fetched = ArrayList<com.nextv.data.db.entity.ChannelEntity>()
            allIds.chunked(500).forEach { chunk ->
                fetched.addAll(channelDao.getByIds(chunk))
            }
            fetched.associateBy { it.id }
        }
        return buildJsonArray {
            groups.forEach { group ->
                val hydrated = group.channelIds.mapNotNull { channelsById[it] }
                add(
                    buildJsonObject {
                        put("id", group.id)
                        put("groupKey", LiveLineupOrganizerStore.customGroupKey(group.id))
                        put("name", group.name)
                        put("channelIds", JsonArray(group.channelIds.map(::JsonPrimitive)))
                        put("channelCount", hydrated.size)
                        put(
                            "channels",
                            buildJsonArray {
                                hydrated.forEach { ch ->
                                    add(
                                        buildJsonObject {
                                            put("id", ch.id)
                                            put("name", ch.effectiveName)
                                            put("channelNumber", ch.effectiveChannelNumber?.let(::JsonPrimitive) ?: JsonNull)
                                        },
                                    )
                                }
                            },
                        )
                    },
                )
            }
        }
    }

    private suspend fun buildEpgSettingsJsonObject(): JsonObject {
        val prefs = vaultRepository.playbackPrefs.first()
        return buildJsonObject {
            put("autoEpgFallbackEnabled", prefs.autoEpgFallbackEnabled)
            put("customBackupEpgUrls", JsonArray(prefs.customBackupEpgUrls.map(::JsonPrimitive)))
        }
    }

    private suspend fun buildHiddenChannelsJsonArray(): JsonArray {
        val dao = channelDao ?: return JsonArray(emptyList())
        val sourcesById = iptvSourceDao?.getAllOnce()?.associateBy { it.id }.orEmpty()
        val hidden = dao.getHiddenChannelsOnce()
        return buildJsonArray {
            hidden.forEach { ch ->
                add(
                    buildJsonObject {
                        put("id", ch.id)
                        put("name", ch.effectiveName)
                        put("profileName", sourcesById[ch.sourceId]?.name.orEmpty())
                        put("channelNumber", ch.effectiveChannelNumber?.let(::JsonPrimitive) ?: JsonNull)
                        put("customEpgChannelId", ch.customEpgChannelId.orEmpty())
                    },
                )
            }
        }
    }

    private suspend fun buildProfilesJsonArray(): JsonArray {
        val secrets = vaultRepository.currentSecrets()
        val profiles = secrets.effectiveIptvProfiles()
        val sourcesByPid = iptvSourceDao?.getAllOnce()?.associateBy { it.profileId }.orEmpty()
        val knownEpgIdsLower = runCatching {
            epgProgramDao?.getDistinctChannelIds().orEmpty().mapTo(HashSet()) { it.trim().lowercase() }
        }.getOrDefault(emptySet())
        return buildJsonArray {
            profiles.forEach { profile ->
                val source = sourcesByPid[profile.id]
                val sourceChannels = if (source != null) {
                    channelDao?.getBySourceOnce(source.id).orEmpty()
                } else {
                    emptyList()
                }
                val visibleChannels = sourceChannels.filterNot { it.isHidden }
                val channelCount = visibleChannels.size
                val hiddenChannelCount = sourceChannels.size - visibleChannels.size
                val manualEpgOverrideCount = visibleChannels.count { !it.customEpgChannelId.isNullOrBlank() }
                val epgMatchedCount = visibleChannels.count { ch ->
                    val eff = ch.effectiveEpgChannelId?.trim()?.lowercase()
                    eff != null && eff in knownEpgIdsLower
                }
                val isLocalFile = profile.mode == IptvMode.M3U && profile.hasLocalM3u
                val localExists = if (isLocalFile) localM3uPlaylistStore?.exists(profile.id) ?: false else false
                val localSizeBytes = if (isLocalFile) localM3uPlaylistStore?.fileSizeBytes(profile.id) ?: 0L else 0L
                val displayHost = when (profile.mode) {
                    IptvMode.XTREAM -> SecretMasker.maskUrlForDisplay(profile.serverUrl)
                    IptvMode.M3U -> if (isLocalFile) {
                        "Uploaded: ${profile.localM3uFilename.ifBlank { "playlist.m3u" }}"
                    } else {
                        SecretMasker.maskUrlForDisplay(profile.m3uUrl)
                    }
                    IptvMode.NONE -> "Not configured"
                }
                add(
                    buildJsonObject {
                        put("id", profile.id)
                        put("name", profile.name)
                        put("mode", profile.mode.name)
                        put("displayHost", displayHost)
                        put("m3uSourceType", if (isLocalFile) "FILE" else "URL")
                        put("localM3uFilename", if (isLocalFile) profile.localM3uFilename else "")
                        put("localM3uExists", localExists)
                        put("localM3uSizeBytes", localSizeBytes)
                        put("username", if (profile.mode == IptvMode.XTREAM) profile.username else "")
                        put("hasPassword", profile.password.isNotBlank())
                        put("hasXmltv", profile.xmltvUrl.isNotBlank())
                        put("extraXmltvCount", profile.extraXmltvUrls.size)
                        put("epgTimeOffsetMinutes", profile.epgTimeOffsetMinutes)
                        put("enabled", profile.enabled)
                        put("channelCount", channelCount)
                        put("visibleChannelCount", channelCount)
                        put("hiddenChannelCount", hiddenChannelCount)
                        put("epgMatchedCount", epgMatchedCount)
                        put("manualEpgOverrideCount", manualEpgOverrideCount)
                        val rawStatus = source?.status ?: IptvSyncManager.STATUS_READY_TO_SYNC
                        val activelySyncingThis = iptvSyncManager?.syncingProfileId?.value == profile.id
                        val effectiveStatus = if (rawStatus == IptvSyncManager.STATUS_SYNCING && !activelySyncingThis) {
                            if (channelCount > 0) IptvSyncManager.STATUS_CONNECTED else IptvSyncManager.STATUS_READY_TO_SYNC
                        } else {
                            rawStatus
                        }
                        val progressText = if (activelySyncingThis) {
                            iptvSyncManager?.syncProgress?.value?.let { p ->
                                listOf(p.stage, p.detail).filter { it.isNotBlank() }.joinToString(": ")
                            }.orEmpty()
                        } else {
                            ""
                        }
                        put("status", effectiveStatus)
                        if (progressText.isNotEmpty()) {
                            put("syncProgressText", progressText)
                        }
                    },
                )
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
                    val catalogCount = addonRepository?.parseCatalogs(entity.catalogsJson)?.size ?: 0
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
                            put("catalogCount", catalogCount)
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
                        put("catalogCount", 0)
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
        return runCatching { lenientJson.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    private fun generateSessionToken(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun buildSessionCookieHeader(sessionToken: String): String =
        "Set-Cookie: $SESSION_COOKIE_NAME=$sessionToken; Path=/; HttpOnly; SameSite=Strict"

    private fun isAuthorized(
        expectedPin: String,
        expectedSessionToken: String,
        cookieToken: String,
        bearerToken: String,
        headerToken: String,
        sessionHeaderToken: String,
        providedToken: String,
    ): Boolean =
        (cookieToken.isNotEmpty() && isConstantTimeEqual(expectedSessionToken, cookieToken)) ||
            (sessionHeaderToken.isNotEmpty() && isConstantTimeEqual(expectedSessionToken, sessionHeaderToken)) ||
            (bearerToken.isNotEmpty() && (isConstantTimeEqual(expectedSessionToken, bearerToken) || isPinValid(expectedPin, bearerToken))) ||
            (headerToken.isNotEmpty() && (isConstantTimeEqual(expectedSessionToken, headerToken) || isPinValid(expectedPin, headerToken))) ||
            (providedToken.isNotEmpty() && (isConstantTimeEqual(expectedSessionToken, providedToken) || isPinValid(expectedPin, providedToken)))

    private fun isPinValid(expectedPin: String, providedPin: String): Boolean =
        isConstantTimeEqual(expectedPin, providedPin.trim().uppercase())

    private fun isConstantTimeEqual(expected: String, actual: String): Boolean {
        if (expected.isEmpty() || actual.isEmpty()) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            actual.toByteArray(Charsets.UTF_8),
        )
    }

    private fun parseCookies(cookieHeader: String): Map<String, String> {
        if (cookieHeader.isBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        cookieHeader.split(';').forEach { part ->
            val eqIdx = part.indexOf('=')
            if (eqIdx > 0) {
                result[part.substring(0, eqIdx).trim()] = part.substring(eqIdx + 1).trim()
            }
        }
        return result
    }

    private fun writeJson(
        output: OutputStream,
        statusCode: Int,
        statusText: String,
        payload: JsonObject,
        extraHeaders: List<String> = emptyList(),
    ) {
        writeResponse(
            output = output,
            statusCode = statusCode,
            statusText = statusText,
            contentType = "application/json",
            body = payload.toString(),
            extraHeaders = extraHeaders,
        )
    }

    private fun parseRequestedMode(raw: String?): IptvMode? =
        when (raw?.trim()?.uppercase()) {
            "XTREAM" -> IptvMode.XTREAM
            "M3U" -> IptvMode.M3U
            else -> null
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
        output: OutputStream,
        statusCode: Int,
        statusText: String,
        contentType: String,
        body: String,
        extraHeaders: List<String> = emptyList(),
    ) {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 ").append(statusCode).append(' ').append(statusText).append("\r\n")
            append("Content-Type: ").append(contentType).append("; charset=utf-8\r\n")
            append("Content-Length: ").append(bodyBytes.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            extraHeaders.forEach { h -> append(h).append("\r\n") }
            append("Connection: close\r\n")
            append("\r\n")
        }
        output.write(headers.toByteArray(Charsets.US_ASCII))
        output.write(bodyBytes)
        output.flush()
    }

    private fun writeBinaryResponse(
        output: OutputStream,
        statusCode: Int,
        statusText: String,
        contentType: String,
        body: ByteArray,
        extraHeaders: List<String> = emptyList(),
    ) {
        val headers = buildString {
            append("HTTP/1.1 ").append(statusCode).append(' ').append(statusText).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            if (extraHeaders.none { it.startsWith("Cache-Control:", ignoreCase = true) }) {
                append("Cache-Control: no-store\r\n")
            }
            extraHeaders.forEach { h -> append(h).append("\r\n") }
            append("Connection: close\r\n")
            append("\r\n")
        }
        output.write(headers.toByteArray(Charsets.US_ASCII))
        output.write(body)
        output.flush()
    }

    private class RequestPayload(
        private val queryParams: Map<String, String>,
        private val formParams: Map<String, String>,
        private val jsonBody: JsonObject?,
    ) {
        fun hasKey(key: String): Boolean =
            jsonBody?.containsKey(key) == true || formParams.containsKey(key) || queryParams.containsKey(key)

        fun string(key: String): String? {
            jsonBody?.get(key)?.let { el ->
                if (el is JsonNull) return null
                if (el is JsonPrimitive) return el.content
            }
            return formParams[key] ?: queryParams[key]
        }

        fun boolean(key: String): Boolean? {
            jsonBody?.get(key)?.let { el ->
                if (el is JsonPrimitive) {
                    return el.booleanOrNull ?: el.content.equals("true", ignoreCase = true)
                }
            }
            return (formParams[key] ?: queryParams[key])?.equals("true", ignoreCase = true)
        }

        fun int(key: String): Int? {
            jsonBody?.get(key)?.let { el ->
                if (el is JsonNull) return null
                if (el is JsonPrimitive) return el.intOrNull ?: el.content.trim().toIntOrNull()
            }
            return (formParams[key] ?: queryParams[key])?.trim()?.toIntOrNull()
        }

        fun long(key: String): Long? {
            jsonBody?.get(key)?.let { el ->
                if (el is JsonNull) return null
                if (el is JsonPrimitive) return el.longOrNull ?: el.content.trim().toLongOrNull()
            }
            return (formParams[key] ?: queryParams[key])?.trim()?.toLongOrNull()
        }

        fun longList(key: String): List<Long> {
            val jsonArr = jsonBody?.get(key) as? JsonArray
            if (jsonArr != null) {
                return jsonArr.mapNotNull { (it as? JsonPrimitive)?.let { p -> p.longOrNull ?: p.content.toLongOrNull() } }
            }
            return (formParams[key] ?: queryParams[key]).orEmpty()
                .split(',')
                .mapNotNull { it.trim().toLongOrNull() }
        }

        fun stringList(key: String): List<String> {
            val jsonArr = jsonBody?.get(key) as? JsonArray
            if (jsonArr != null) {
                return jsonArr.mapNotNull { (it as? JsonPrimitive)?.content?.trim()?.takeIf(String::isNotEmpty) }
            }
            return emptyList()
        }
    }

    private companion object {
        const val SESSION_COOKIE_NAME = "nextv_session"
        const val SOCKET_TIMEOUT_MS = 10_000
        const val UPLOAD_SOCKET_TIMEOUT_MS = 60_000
        const val MAX_BODY_BYTES = 512 * 1024
        const val MAX_BACKUP_BODY_BYTES = 2 * 1024 * 1024
        const val MAX_HEADER_LINE_BYTES = 8 * 1024
    }
}

package com.nextv.core.pairing

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nextv.core.crypto.AutoPlayNextMode
import com.nextv.core.crypto.IptvMode
import com.nextv.core.crypto.IptvProfileSecret
import com.nextv.core.crypto.LiveStreamFormat
import com.nextv.core.crypto.PairingSubmission
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.SecretMasker
import com.nextv.core.crypto.SkipIntroMode
import com.nextv.core.crypto.SubtitleScale
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VaultSecrets
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import com.nextv.data.backup.VigilBackupManager
import com.nextv.data.cache.LiveLineupOrganizerStore
import com.nextv.data.db.NexTVDatabase
import kotlinx.serialization.json.Json
import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.db.entity.VodFavoriteEntity
import com.nextv.data.db.entity.WatchedItemEntity
import com.nextv.data.iptv.LocalM3uPlaylistStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LocalPairingServerTest {
    private lateinit var database: NexTVDatabase
    private lateinit var fakeRepo: FakeVaultRepository
    private lateinit var server: LocalPairingServer
    private lateinit var m3uStoreDir: File
    private lateinit var localM3uStore: LocalM3uPlaylistStore
    private lateinit var organizerFile: File
    private lateinit var organizerStore: LiveLineupOrganizerStore

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room
            .inMemoryDatabaseBuilder(context, NexTVDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        fakeRepo = FakeVaultRepository(
            initialSecrets = VaultSecrets(
                serverUrl = "https://existing.example.invalid:8080",
                username = "existing_user",
                password = "existing_saved_password",
                activeIptvMode = IptvMode.XTREAM,
                realDebridToken = "EXISTING_RD_SECRET",
                iptvProfiles = listOf(
                    IptvProfileSecret(
                        id = "prof-existing",
                        name = "Main Xtream",
                        mode = IptvMode.XTREAM,
                        serverUrl = "https://existing.example.invalid:8080",
                        username = "existing_user",
                        password = "existing_saved_password",
                        enabled = true,
                    ),
                ),
            ),
        )

        StreamingAeadConfig.register()
        val streamingAead = KeysetHandle
            .generateNew(KeyTemplates.get("AES256_GCM_HKDF_4KB"))
            .getPrimitive(RegistryConfiguration.get(), StreamingAead::class.java)
        m3uStoreDir = File(context.cacheDir, "pairing_m3u_test_${System.nanoTime()}")
        localM3uStore = LocalM3uPlaylistStore(
            storageDir = m3uStoreDir,
            streamingAeadFactory = { streamingAead },
        )

        val backupManager = VigilBackupManager(fakeRepo, database)
        organizerFile = File(context.cacheDir, "pairing_organizer_test_${System.nanoTime()}.json")
        organizerStore = LiveLineupOrganizerStore(
            storeFile = organizerFile,
            json = Json { ignoreUnknownKeys = true },
        )
        server = LocalPairingServer(
            vaultRepository = fakeRepo,
            lanAddressResolver = LanAddressResolver,
            ioDispatcher = Dispatchers.IO,
            iptvSourceDao = database.iptvSourceDao(),
            categoryDao = database.categoryDao(),
            channelDao = database.channelDao(),
            backupManager = backupManager,
            localM3uPlaylistStore = localM3uStore,
            liveLineupOrganizerStore = organizerStore,
        )
    }

    @After
    fun tearDown() {
        server.stop()
        database.close()
        organizerFile.delete()
    }

    @Test
    fun computerPinLogin_enforces401WithoutSessionUnlocksDashboardAndNeverLeaksSecrets() = runBlocking {
        val sourceId = database.iptvSourceDao().insert(
            IptvSourceEntity(
                profileId = "prof-existing",
                name = "Main Xtream",
                type = "XTREAM",
                serverUrl = "https://existing.example.invalid:8080",
                status = "CONNECTED",
                createdAtEpoch = 100L,
            ),
        )
        val catId = database.categoryDao().insert(
            CategoryEntity(sourceId = sourceId, externalId = "news", name = "News", type = "LIVE"),
        )
        val chId = database.channelDao().insert(
            ChannelEntity(
                sourceId = sourceId,
                categoryId = catId,
                externalId = "ch-1",
                epgChannelId = "orig.epg",
                name = "World News",
                streamUrl = "https://secret.stream.invalid/live/user/pw/1.ts",
                channelNumber = 1,
            ),
        )

        val session = server.start(scope = this, bindHost = "127.0.0.1")
        try {
            val base = session.baseUrl

            // GET / without token renders computer PIN login page (200) without leaking secrets
            val (loginStatus, loginHtml) = httpGet("$base/")
            assertEquals(200, loginStatus)
            assertTrue(loginHtml.contains("Enter the 6-character PIN shown on your TV"))
            assertFalse(loginHtml.contains("existing_saved_password"))
            assertFalse(loginHtml.contains("EXISTING_RD_SECRET"))
            assertFalse(loginHtml.contains("secret.stream.invalid"))

            // Bad query token -> 401
            assertEquals(401, httpGet("$base/?token=WRONG1").first)

            // All unauthenticated API calls -> 401
            assertEquals(401, httpGet("$base/api/accounts").first)
            assertEquals(401, httpGet("$base/api/addons").first)
            assertEquals(401, httpGet("$base/api/iptv/profiles").first)
            assertEquals(401, httpGet("$base/api/iptv/editor/channels?profileId=prof-existing").first)
            assertEquals(401, httpGet("$base/api/playback").first)
            assertEquals(401, httpPost("$base/save", mapOf("token" to "WRONG1", "realDebridToken" to "HIJACK")).first)

            // Wrong PIN on /api/auth/login -> 401
            assertEquals(401, httpPostJson("$base/api/auth/login", """{"pin":"WRONG1"}""").first)

            // Valid PIN unlocks session cookie & returns sessionToken
            val authRes = httpPostJsonFull("$base/api/auth/login", """{"pin":"${session.pin}"}""")
            assertEquals(200, authRes.code)
            assertTrue(authRes.body.contains("\"ok\":true"))
            val cookieHeader = authRes.setCookie.substringBefore(';')
            assertTrue(cookieHeader.startsWith("nextv_session="))

            // Brand emblem and favicon served with HTTP 200 image/png
            val (emblemStatus, emblemBytes) = httpGetBytes("$base/brand/vigil-emblem.png")
            assertEquals(200, emblemStatus)
            assertTrue(emblemBytes.size > 8)
            assertEquals(0x89.toByte(), emblemBytes[0])
            assertEquals('P'.code.toByte(), emblemBytes[1])
            assertEquals('N'.code.toByte(), emblemBytes[2])
            assertEquals('G'.code.toByte(), emblemBytes[3])

            val (faviconStatus, faviconBytes) = httpGetBytes("$base/favicon.ico")
            assertEquals(200, faviconStatus)
            assertTrue(faviconBytes.size > 8)

            // Unlocked GET / serves full 5-tab companion dashboard without leaking secrets
            val (dashCode, dashHtml) = httpGet("$base/", cookie = cookieHeader)
            assertEquals(200, dashCode)
            assertTrue(dashHtml.contains("Vigil Companion Dashboard"))
            assertFalse(dashHtml.contains("existing_saved_password"))
            assertFalse(dashHtml.contains("EXISTING_RD_SECRET"))

            // Create a second named M3U profile via JSON API
            val createRes = httpPostJson(
                "$base/api/iptv/profiles/save",
                """{"name":"Backup M3U","mode":"M3U","m3uUrl":"https://m3u.example.invalid/secret.m3u","xmltvUrl":"https://m3u.example.invalid/epg.xml","epgTimeOffsetMinutes":90}""",
                cookie = cookieHeader,
            )
            assertEquals(200, createRes.first)
            assertTrue(createRes.second.contains("Backup M3U"))
            assertFalse("Raw M3U path leaked: ${createRes.second}", createRes.second.contains("secret.m3u"))
            assertFalse("Password leaked: ${createRes.second}", createRes.second.contains("existing_saved_password"))

            val createdProfile = fakeRepo.currentSecrets().iptvProfiles.first { it.name == "Backup M3U" }
            assertEquals(90, createdProfile.epgTimeOffsetMinutes)

            // Switch active profile to the newly created profile
            val activeRes = httpPostJson(
                "$base/api/iptv/profiles/active",
                """{"id":"${createdProfile.id}"}""",
                cookie = cookieHeader,
            )
            assertEquals(200, activeRes.first)
            assertEquals(createdProfile.id, fakeRepo.currentSecrets().activeIptvProfileId)

            // Editor channels endpoint never leaks streamUrl
            val chList = httpGet("$base/api/iptv/editor/channels?profileId=prof-existing&q=World", cookie = cookieHeader)
            assertEquals(200, chList.first)
            assertTrue(chList.second.contains("World News"))
            assertFalse(chList.second.contains("secret.stream.invalid"))

            // Hide category & edit channel metadata live to Room
            assertEquals(
                200,
                httpPostJson(
                    "$base/api/iptv/editor/categories/visibility",
                    """{"categoryIds":[$catId],"isHidden":true}""",
                    cookie = cookieHeader,
                ).first,
            )
            assertTrue(database.categoryDao().getBySourceOnce(sourceId).first().isHidden)

            assertEquals(
                200,
                httpPostJson(
                    "$base/api/iptv/editor/channel",
                    """{"channelId":$chId,"customName":"Renamed World News","customNumber":12,"customEpgChannelId":"custom.world","isHidden":false}""",
                    cookie = cookieHeader,
                ).first,
            )
            val editedChannel = database.channelDao().getById(chId)!!
            assertEquals("Renamed World News", editedChannel.effectiveName)
            assertEquals(12, editedChannel.effectiveChannelNumber)
            assertEquals("custom.world", editedChannel.effectiveEpgChannelId)

            // Update EPG offset & playback settings
            assertEquals(
                200,
                httpPostJson(
                    "$base/api/iptv/editor/epg-offset",
                    """{"profileId":"prof-existing","offsetMinutes":-120}""",
                    cookie = cookieHeader,
                ).first,
            )
            assertEquals(-120, fakeRepo.currentSecrets().iptvProfiles.first { it.id == "prof-existing" }.epgTimeOffsetMinutes)

            assertEquals(
                200,
                httpPostJson(
                    "$base/api/playback",
                    """{"liveStreamFormat":"HLS","autoReconnectLive":false,"subtitleScale":"LARGE","skipIntroMode":"AUTO_SKIP","autoPlayNextMode":"POPUP_ONLY","smartPlayEnabled":false,"preferredQuality":"FHD_1080P","maxFileSizeGb":15,"excludeCamRips":false}""",
                    cookie = cookieHeader,
                ).first,
            )
            val updatedPrefs = fakeRepo.playbackPrefs.first()
            assertEquals(LiveStreamFormat.HLS, updatedPrefs.liveStreamFormat)
            assertFalse(updatedPrefs.autoReconnectLive)
            assertEquals(SubtitleScale.LARGE, updatedPrefs.subtitleScale)
            assertEquals(SkipIntroMode.AUTO_SKIP, updatedPrefs.skipIntroMode)
            assertEquals(AutoPlayNextMode.POPUP_ONLY, updatedPrefs.autoPlayNextMode)
            assertFalse(updatedPrefs.smartPlayEnabled)
            assertEquals(com.nextv.core.crypto.SmartQualityPref.FHD_1080P, updatedPrefs.preferredQuality)
            assertEquals(15, updatedPrefs.maxFileSizeGb)
            assertFalse(updatedPrefs.excludeCamRips)

            val getPlayback = httpGet("$base/api/playback", cookie = cookieHeader)
            assertEquals(200, getPlayback.first)
            assertTrue(getPlayback.second.contains("\"smartPlayEnabled\":false"))
            assertTrue(getPlayback.second.contains("\"preferredQuality\":\"FHD_1080P\""))
            assertTrue(getPlayback.second.contains("\"maxFileSizeGb\":15"))
            assertTrue(getPlayback.second.contains("\"excludeCamRips\":false"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun pairingServer_legacyQrAndSaveAndAddonApiContinueWorking() = runBlocking {
        val session = server.start(
            scope = this,
            focusSection = PairingFocusSection.ADDONS,
            bindHost = "127.0.0.1",
        )
        try {
            val base = session.baseUrl

            // QR GET with ?token=<PIN> returns 200 dashboard with Set-Cookie
            val (getStatus, getBody) = httpGet("$base/?token=${session.pin}&tab=addons")
            assertEquals(200, getStatus)
            assertTrue(getBody.contains("INITIAL_TAB = 'addons'"))
            assertFalse(getBody.contains("existing_saved_password"))

            // Add-on API works with token
            val url1 = "stremio://one.example.invalid/secret-cfg/manifest.json"
            val url2 = "https://two.example.invalid/cfg"
            val addResp = httpPost("$base/api/addons/add", mapOf("token" to session.pin, "urls" to "$url1\n$url2"))
            assertEquals(200, addResp.first)
            assertTrue(addResp.second.contains("\"addedCount\":2"))
            assertFalse(addResp.second.contains("secret-cfg"))

            val norm1 = SecretMasker.normalizeAddonUrl(url1)
            val norm2 = SecretMasker.normalizeAddonUrl(url2)
            val id1 = SecretMasker.addonIdFromUrl(norm1)
            val id2 = SecretMasker.addonIdFromUrl(norm2)

            assertEquals(200, httpPost("$base/api/addons/reorder", mapOf("token" to session.pin, "id" to id2, "direction" to "up")).first)
            assertEquals(listOf(norm2, norm1), fakeRepo.currentSecrets().addonManifestUrls)
            assertEquals(200, httpPost("$base/api/addons/toggle", mapOf("token" to session.pin, "id" to id2, "enabled" to "false")).first)
            assertEquals(false, fakeRepo.enabledMap[id2])
            assertEquals(200, httpPost("$base/api/addons/remove", mapOf("token" to session.pin, "id" to id1)).first)
            assertEquals(listOf(norm2), fakeRepo.currentSecrets().addonManifestUrls)

            // Legacy POST /save preserves blank password and closes server
            val saveRes = httpPost(
                "$base/save",
                mapOf(
                    "token" to session.pin,
                    "iptvMode" to "XTREAM",
                    "serverUrl" to "https://portal.example.invalid:8443",
                    "username" to "updated_user",
                    "password" to "",
                    "tmdbApiKey" to "MOCK_TMDB_KEY_9999",
                ),
            )
            assertEquals(200, saveRes.first)
            val updated = fakeRepo.currentSecrets()
            assertEquals("https://portal.example.invalid:8443", updated.serverUrl)
            assertEquals("updated_user", updated.username)
            assertEquals("existing_saved_password", updated.password)
            assertEquals("MOCK_TMDB_KEY_9999", updated.tmdbApiKey)
            assertTrue(server.state.value is PairingServerState.Received)
        } finally {
            server.stop()
        }
    }

    @Test
    fun backupExportAndImportEndpoints_enforceAuthAndRoundTripViaSessionToken() = runBlocking {
        database.vodFavoriteDao().upsert(
            VodFavoriteEntity(
                mediaKey = "movie:42",
                tmdbId = 42L,
                mediaType = "movie",
                title = "Interstellar Fixture",
                addedAtEpoch = 500L,
            ),
        )
        database.watchedItemDao().upsert(
            WatchedItemEntity(
                mediaKey = "movie:42",
                tmdbId = 42,
                mediaType = "movie",
                watchedAtEpoch = 600L,
            ),
        )
        fakeRepo.addAddonManifestUrl("https://fixture-addon.example.invalid/manifest.json")

        val session = server.start(scope = this, focusSection = PairingFocusSection.BACKUP, bindHost = "127.0.0.1")
        try {
            val base = session.baseUrl

            // Unauthenticated export/import and bare query PIN must return 401
            assertEquals(401, httpGet("$base/api/backup/export?includeSecrets=false").first)
            assertEquals(401, httpGet("$base/api/backup/export?includeSecrets=false&token=${session.pin}").first)
            assertEquals(401, httpPostJson("$base/api/backup/import", """{"version":1}""").first)

            // Authenticate via /api/auth/login and extract sessionToken
            val authRes = httpPostJsonFull("$base/api/auth/login", """{"pin":"${session.pin}"}""")
            assertEquals(200, authRes.code)
            val tokenMatch = Regex("\"sessionToken\":\"([^\"]+)\"").find(authRes.body)
            val sessionToken = tokenMatch?.groupValues?.get(1).orEmpty()
            assertTrue(sessionToken.isNotEmpty())

            // Export redacted backup with X-Session-Token
            val redacted = httpGetFull(
                "$base/api/backup/export?includeSecrets=false",
                headers = mapOf("X-Session-Token" to sessionToken),
            )
            assertEquals(200, redacted.code)
            assertTrue(redacted.contentDisposition.startsWith("attachment; filename=\"vigil-backup-"))
            assertFalse(redacted.body.contains("EXISTING_RD_SECRET"))
            assertFalse(redacted.body.contains("existing_saved_password"))
            assertTrue(redacted.body.contains("Interstellar Fixture"))

            // Export full backup including secrets
            val full = httpGetFull(
                "$base/api/backup/export?includeSecrets=true",
                headers = mapOf("X-Session-Token" to sessionToken),
            )
            assertEquals(200, full.code)
            assertTrue(full.body.contains("EXISTING_RD_SECRET"))
            assertTrue(full.body.contains("existing_saved_password"))

            // Malformed and future-version imports -> 400
            assertEquals(
                400,
                httpPostJson(
                    "$base/api/backup/import",
                    """{"version":99}""",
                    headers = mapOf("X-Session-Token" to sessionToken),
                ).first,
            )
            assertEquals(
                400,
                httpPostJson(
                    "$base/api/backup/import",
                    """{broken""",
                    headers = mapOf("X-Session-Token" to sessionToken),
                ).first,
            )

            // Clear secrets/favorites then restore from full backup JSON
            database.vodFavoriteDao().deleteByMediaKey("movie:42")
            database.watchedItemDao().deleteByMediaKey("movie:42")
            fakeRepo.clearRealDebridToken()
            val importRes = httpPostJson(
                "$base/api/backup/import",
                full.body,
                headers = mapOf("X-Session-Token" to sessionToken),
            )
            assertEquals(200, importRes.first)
            assertTrue(importRes.second.contains("\"ok\":true"))
            assertTrue(importRes.second.contains("\"profilesRestored\":1"))
            assertTrue(importRes.second.contains("\"addonsRestored\":1"))
            assertTrue(importRes.second.contains("\"favoritesRestored\":1"))
            assertTrue(importRes.second.contains("\"watchedRestored\":1"))
            assertEquals("EXISTING_RD_SECRET", fakeRepo.currentSecrets().realDebridToken)
            assertEquals(1, database.vodFavoriteDao().getAllOnce().size)
            assertEquals(1, database.watchedItemDao().getAllOnce().size)
        } finally {
            server.stop()
        }
    }

    private data class HttpResponse(
        val code: Int,
        val body: String,
        val setCookie: String,
        val contentDisposition: String = "",
    )

    private fun httpGet(url: String, cookie: String? = null): Pair<Int, String> {
        val headers = if (!cookie.isNullOrBlank()) mapOf("Cookie" to cookie) else emptyMap()
        val res = httpGetFull(url, headers)
        return res.code to res.body
    }

    private fun httpGetFull(url: String, headers: Map<String, String> = emptyMap()): HttpResponse {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            connectTimeout = 3_000
            readTimeout = 3_000
        }
        val code = conn.responseCode
        val setCookie = conn.getHeaderField("Set-Cookie").orEmpty()
        val disposition = conn.getHeaderField("Content-Disposition").orEmpty()
        val stream = if (code >= 400) conn.errorStream else conn.inputStream
        val body = stream?.bufferedReader()?.readText().orEmpty()
        conn.disconnect()
        return HttpResponse(code, body, setCookie, disposition)
    }

    private fun httpGetBytes(url: String, cookie: String? = null): Pair<Int, ByteArray> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie)
            connectTimeout = 3_000
            readTimeout = 3_000
        }
        val code = conn.responseCode
        val stream = if (code >= 400) conn.errorStream else conn.inputStream
        val body = stream?.readBytes() ?: ByteArray(0)
        conn.disconnect()
        return code to body
    }

    private fun httpPost(url: String, form: Map<String, String>): Pair<Int, String> {
        val encoded = form.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            connectTimeout = 3_000
            readTimeout = 3_000
        }
        conn.outputStream.use { it.write(encoded.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code >= 400) conn.errorStream else conn.inputStream
        val body = stream?.bufferedReader()?.readText().orEmpty()
        conn.disconnect()
        return code to body
    }

    private fun httpPostJson(
        url: String,
        jsonBody: String,
        cookie: String? = null,
        headers: Map<String, String> = emptyMap(),
    ): Pair<Int, String> {
        val res = httpPostJsonFull(url, jsonBody, cookie, headers)
        return res.code to res.body
    }

    @Test
    fun uploadM3u_requiresAuth_savesEncryptedFile_preservesOnMetadataEdit_andDeletesWithProfile() = runBlocking {
        val scope = kotlinx.coroutines.CoroutineScope(Dispatchers.IO + kotlinx.coroutines.SupervisorJob())
        val session = server.start(scope = scope, bindHost = "127.0.0.1")
        try {
            val playlist = """
                #EXTM3U url-tvg="https://epg.example.invalid/guide.xml"
                #EXTINF:-1 tvg-id="ch1",Test Channel
                https://secret-stream.example.invalid/live/token_xyz/1.ts
            """.trimIndent().toByteArray(Charsets.UTF_8)

            // Unauthenticated must be 401
            val unauth = httpPostBinary(
                url = "${session.baseUrl}/api/iptv/profiles/upload-m3u?filename=my_list.m3u",
                body = playlist,
            )
            assertEquals(401, unauth.code)

            // Login to obtain session cookie
            val loginRes = httpPostJsonFull(
                url = "${session.baseUrl}/api/auth/login",
                jsonBody = """{"pin":"${session.pin}"}""",
            )
            assertEquals(200, loginRes.code)
            val cookie = loginRes.setCookie.substringBefore(';')

            // Reject invalid non-M3U payload with 400
            val invalidRes = httpPostBinary(
                url = "${session.baseUrl}/api/iptv/profiles/upload-m3u?filename=bad.m3u",
                body = "not a playlist".toByteArray(Charsets.UTF_8),
                cookie = cookie,
            )
            assertEquals(400, invalidRes.code)

            // Reject oversized Content-Length with 413 without buffering
            val oversizeConn = (URL("${session.baseUrl}/api/iptv/profiles/upload-m3u?filename=huge.m3u").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Cookie", cookie)
                setFixedLengthStreamingMode(LocalM3uPlaylistStore.MAX_UPLOAD_BYTES + 10L)
                connectTimeout = 3_000
                readTimeout = 3_000
            }
            val oversizeCode = runCatching { oversizeConn.responseCode }.getOrDefault(413)
            oversizeConn.disconnect()
            assertEquals(413, oversizeCode)

            // Valid upload saves encrypted file and returns masked metadata only
            val uploadRes = httpPostBinary(
                url = "${session.baseUrl}/api/iptv/profiles/upload-m3u?filename=living_room.m3u&name=Living%20Room",
                body = playlist,
                cookie = cookie,
            )
            assertEquals(200, uploadRes.code)
            assertTrue(uploadRes.body.contains("\"ok\":true"))
            assertTrue(uploadRes.body.contains("\"m3uSourceType\":\"FILE\""))
            assertTrue(uploadRes.body.contains("\"localM3uFilename\":\"living_room.m3u\""))
            assertTrue(uploadRes.body.contains("\"localM3uExists\":true"))
            assertFalse(uploadRes.body.contains("token_xyz"))
            assertFalse(uploadRes.body.contains("secret-stream.example.invalid"))

            val savedProfile = fakeRepo.currentSecrets().iptvProfiles.first { it.name == "Living Room" }
            assertTrue(savedProfile.hasLocalM3u)
            assertTrue(localM3uStore.exists(savedProfile.id))

            // Editing name/offset via /profiles/save without m3uUrl preserves uploaded file
            val editRes = httpPostJson(
                url = "${session.baseUrl}/api/iptv/profiles/save",
                jsonBody = """{"id":"${savedProfile.id}","name":"Living Room HD","mode":"M3U","m3uUrl":"","epgTimeOffsetMinutes":60}""",
                cookie = cookie,
            )
            assertEquals(200, editRes.first)
            assertTrue(editRes.second.contains("\"ok\":true"))
            val editedProfile = fakeRepo.currentSecrets().iptvProfiles.first { it.id == savedProfile.id }
            assertTrue(editedProfile.hasLocalM3u)
            assertEquals("living_room.m3u", editedProfile.localM3uFilename)
            assertTrue(localM3uStore.exists(savedProfile.id))

            // Deleting profile also deletes encrypted file on disk
            val delRes = httpPostJson(
                url = "${session.baseUrl}/api/iptv/profiles/delete",
                jsonBody = """{"id":"${savedProfile.id}"}""",
                cookie = cookie,
            )
            assertEquals(200, delRes.first)
            assertFalse(localM3uStore.exists(savedProfile.id))
        } finally {
            server.stop()
            m3uStoreDir.deleteRecursively()
        }
    }

    @Test
    fun lineupOrganizer_customGroupsCrudReorderAndExportImportWorkEndToEnd() = runBlocking {
        val sourceId = database.iptvSourceDao().insert(
            IptvSourceEntity(
                profileId = "prof-existing",
                name = "Main Xtream",
                type = "XTREAM",
                serverUrl = "https://existing.example.invalid:8080",
                status = "CONNECTED",
                createdAtEpoch = 100L,
            ),
        )
        val catUsNews = database.categoryDao().insert(
            CategoryEntity(sourceId = sourceId, externalId = "c1", name = "US | News", type = "LIVE", sortOrder = 0),
        )
        val catUsSports = database.categoryDao().insert(
            CategoryEntity(sourceId = sourceId, externalId = "c2", name = "US | Sports", type = "LIVE", sortOrder = 1),
        )
        val catUkMovies = database.categoryDao().insert(
            CategoryEntity(sourceId = sourceId, externalId = "c3", name = "UK | Movies", type = "LIVE", sortOrder = 2),
        )
        val ch1 = database.channelDao().insert(
            ChannelEntity(sourceId = sourceId, categoryId = catUsNews, externalId = "ch1", name = "US News 1", streamUrl = "https://secret.invalid/1.ts", isFavorite = true),
        )
        val ch2 = database.channelDao().insert(
            ChannelEntity(sourceId = sourceId, categoryId = catUsSports, externalId = "ch2", name = "US Sports 1", streamUrl = "https://secret.invalid/2.ts"),
        )

        val session = server.start(scope = this, bindHost = "127.0.0.1")
        try {
            val base = session.baseUrl

            // Unauthenticated -> 401
            assertEquals(401, httpGet("$base/api/iptv/custom-groups").first)
            assertEquals(401, httpGet("$base/api/iptv/lineup/export").first)
            assertEquals(401, httpPostJson("$base/api/iptv/lineup/import", "{}").first)
            assertEquals(401, httpPostJson("$base/api/iptv/editor/categories/reorder", "{}").first)

            val auth = httpPostJsonFull("$base/api/auth/login", """{"pin":"${session.pin}"}""")
            val cookie = auth.setCookie.substringBefore(';')

            // Categories expose auto-detected prefix chips & groupKey
            val catsRes = httpGet("$base/api/iptv/editor/categories?profileId=prof-existing", cookie = cookie)
            assertEquals(200, catsRes.first)
            assertTrue(catsRes.second.contains("\"prefix\":\"US\""))
            assertTrue(catsRes.second.contains("\"groupKey\":\"cat:$catUsSports\""))

            // Reorder category up
            val reorderRes = httpPostJson(
                "$base/api/iptv/editor/categories/reorder",
                """{"groupKey":"cat:$catUsSports","direction":"up","visibleGroupKeys":["cat:$catUsNews","cat:$catUsSports","cat:$catUkMovies"]}""",
                cookie = cookie,
            )
            assertEquals(200, reorderRes.first)
            assertEquals(listOf("cat:$catUsSports", "cat:$catUsNews", "cat:$catUkMovies"), organizerStore.currentState().groupOrder)

            // Custom group CRUD + channel assignment (never leaks streamUrl)
            val createRes = httpPostJson(
                "$base/api/iptv/custom-groups/create",
                """{"name":"My Sports","channelIds":[$ch2]}""",
                cookie = cookie,
            )
            assertEquals(200, createRes.first)
            assertFalse(createRes.second.contains("secret.invalid"))
            val createdId = organizerStore.currentState().customGroups.first().id

            assertEquals(
                200,
                httpPostJson(
                    "$base/api/iptv/custom-groups/channels",
                    """{"id":"$createdId","action":"add","channelId":$ch1}""",
                    cookie = cookie,
                ).first,
            )
            assertEquals(listOf(ch2, ch1), organizerStore.getCustomGroup(createdId)?.channelIds)

            assertEquals(
                200,
                httpPostJson(
                    "$base/api/iptv/custom-groups/rename",
                    """{"id":"$createdId","name":"Weekend Picks"}""",
                    cookie = cookie,
                ).first,
            )
            assertEquals("Weekend Picks", organizerStore.getCustomGroup(createdId)?.name)

            // Hide UK | Movies and pin US | News before export
            database.categoryDao().setHidden(catUkMovies, true)
            fakeRepo.updatePlaybackPrefs { it.copy(pinnedLiveCategories = listOf("US | News")) }

            // Export lineup JSON
            val exportRes = httpGet("$base/api/iptv/lineup/export", cookie = cookie)
            assertEquals(200, exportRes.first)
            assertTrue(exportRes.second.contains("Weekend Picks"))
            assertTrue(exportRes.second.contains("UK | Movies"))
            assertFalse(exportRes.second.contains("secret.invalid"))

            // Wipe state and re-import lineup JSON
            organizerStore.deleteCustomGroup(createdId)
            database.categoryDao().setHidden(catUkMovies, false)
            fakeRepo.updatePlaybackPrefs { it.copy(pinnedLiveCategories = emptyList()) }
            database.channelDao().setFavorite(ch1, false)

            // Bad JSON -> 400
            assertEquals(400, httpPostJson("$base/api/iptv/lineup/import", "{invalid", cookie = cookie).first)

            val importRes = httpPostJson("$base/api/iptv/lineup/import", exportRes.second, cookie = cookie)
            assertEquals(200, importRes.first)
            assertTrue(importRes.second.contains("\"customGroupsRestored\":1"))
            assertEquals("Weekend Picks", organizerStore.getCustomGroup(createdId)?.name)
            assertTrue(database.categoryDao().getBySourceOnce(sourceId).first { it.id == catUkMovies }.isHidden)
            assertEquals(listOf("US | News"), fakeRepo.playbackPrefs.first().pinnedLiveCategories)
            assertTrue(database.channelDao().getById(ch1)!!.isFavorite)
        } finally {
            server.stop()
        }
    }

    private fun httpPostBinary(
        url: String,
        body: ByteArray,
        cookie: String? = null,
    ): HttpResponse {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/octet-stream")
            if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie)
            connectTimeout = 3_000
            readTimeout = 3_000
        }
        conn.outputStream.use { it.write(body) }
        val code = conn.responseCode
        val setCookie = conn.getHeaderField("Set-Cookie").orEmpty()
        val disposition = conn.getHeaderField("Content-Disposition").orEmpty()
        val stream = if (code >= 400) conn.errorStream else conn.inputStream
        val respBody = stream?.bufferedReader()?.readText().orEmpty()
        conn.disconnect()
        return HttpResponse(code, respBody, setCookie, disposition)
    }

    private fun httpPostJsonFull(
        url: String,
        jsonBody: String,
        cookie: String? = null,
        headers: Map<String, String> = emptyMap(),
    ): HttpResponse {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie)
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            connectTimeout = 3_000
            readTimeout = 3_000
        }
        conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val setCookie = conn.getHeaderField("Set-Cookie").orEmpty()
        val disposition = conn.getHeaderField("Content-Disposition").orEmpty()
        val stream = if (code >= 400) conn.errorStream else conn.inputStream
        val body = stream?.bufferedReader()?.readText().orEmpty()
        conn.disconnect()
        return HttpResponse(code, body, setCookie, disposition)
    }
}

private class FakeVaultRepository(
    initialSecrets: VaultSecrets,
) : VaultRepository {
    private val _secrets = MutableStateFlow(initialSecrets)
    private val _prefs = MutableStateFlow(PlaybackPrefs())
    val enabledMap = linkedMapOf<String, Boolean>()

    override val secrets: Flow<VaultSecrets> = _secrets.asStateFlow()
    override val playbackPrefs: Flow<PlaybackPrefs> = _prefs.asStateFlow()

    override suspend fun currentSecrets(): VaultSecrets = _secrets.value

    override suspend fun applyPairingUpdate(submission: PairingSubmission) {
        val current = _secrets.value
        val addons = SecretMasker.parseAddonUrls(submission.addonManifestUrlsRaw)
        _secrets.value = current.copy(
            serverUrl = submission.serverUrl.trim().ifEmpty { current.serverUrl },
            username = submission.username.trim().ifEmpty { current.username },
            password = submission.password.trim().ifEmpty { current.password },
            m3uUrl = submission.m3uUrl.trim().ifEmpty { current.m3uUrl },
            xmltvUrl = submission.xmltvUrl.trim().ifEmpty { current.xmltvUrl },
            activeIptvMode = submission.iptvMode ?: current.activeIptvMode,
            realDebridToken = submission.realDebridToken.trim().ifEmpty { current.realDebridToken },
            tmdbApiKey = submission.tmdbApiKey.trim().ifEmpty { current.tmdbApiKey },
            addonManifestUrls = if (addons.isEmpty()) current.addonManifestUrls else (current.addonManifestUrls + addons).distinct(),
        )
    }

    override suspend fun upsertIptvProfile(
        profile: IptvProfileSecret,
        preserveBlankSecrets: Boolean,
    ): IptvProfileSecret {
        val current = _secrets.value
        val nextList = current.iptvProfiles.toMutableList()
        val idx = nextList.indexOfFirst { it.id == profile.id }
        if (idx >= 0) nextList[idx] = profile else nextList.add(profile)
        _secrets.value = current.copy(iptvProfiles = nextList)
        return profile
    }

    override suspend fun deleteIptvProfile(profileId: String) {
        val current = _secrets.value
        _secrets.value = current.copy(
            iptvProfiles = current.iptvProfiles.filterNot { it.id == profileId },
            activeIptvProfileId = if (current.activeIptvProfileId == profileId) null else current.activeIptvProfileId,
        )
    }

    override suspend fun setIptvProfileEnabled(profileId: String, enabled: Boolean) {
        val current = _secrets.value
        _secrets.value = current.copy(
            iptvProfiles = current.iptvProfiles.map { if (it.id == profileId) it.copy(enabled = enabled) else it },
        )
    }

    override suspend fun setActiveIptvProfile(profileId: String?) {
        _secrets.value = _secrets.value.copy(activeIptvProfileId = profileId)
    }

    override suspend fun updateIptvProfileEpgOffset(profileId: String, offsetMinutes: Int) {
        val current = _secrets.value
        _secrets.value = current.copy(
            iptvProfiles = current.iptvProfiles.map {
                if (it.id == profileId) it.copy(epgTimeOffsetMinutes = offsetMinutes) else it
            },
        )
    }

    override suspend fun updateXtreamSource(serverUrl: String, username: String, password: String) = Unit
    override suspend fun updateM3uSource(m3uUrl: String, xmltvUrl: String) = Unit
    override suspend fun clearIptvConfig() = Unit
    override suspend fun updateRealDebridToken(token: String) {
        _secrets.value = _secrets.value.copy(realDebridToken = token.trim())
    }

    override suspend fun clearRealDebridToken() {
        _secrets.value = _secrets.value.copy(realDebridToken = "")
    }

    override suspend fun updateTmdbApiKey(apiKey: String) {
        _secrets.value = _secrets.value.copy(tmdbApiKey = apiKey.trim())
    }

    override suspend fun clearTmdbApiKey() {
        _secrets.value = _secrets.value.copy(tmdbApiKey = "")
    }

    override suspend fun addAddonManifestUrl(rawUrl: String) {
        val norm = SecretMasker.normalizeAddonUrl(rawUrl)
        if (norm.isEmpty()) return
        val current = _secrets.value
        _secrets.value = current.copy(addonManifestUrls = (current.addonManifestUrls + norm).distinct())
        enabledMap.putIfAbsent(SecretMasker.addonIdFromUrl(norm), true)
    }

    override suspend fun setAddonEnabled(addonId: String, enabled: Boolean) {
        enabledMap[addonId] = enabled
    }

    override suspend fun removeAddon(addonId: String, manifestUrl: String) {
        val current = _secrets.value
        _secrets.value = current.copy(
            addonManifestUrls = current.addonManifestUrls.filterNot { it == manifestUrl },
        )
        enabledMap.remove(addonId)
    }

    override suspend fun reorderAddons(orderedIds: List<String>) {
        val current = _secrets.value
        val byId = current.addonManifestUrls.associateBy { SecretMasker.addonIdFromUrl(it) }
        val reordered = orderedIds.mapNotNull { byId[it] } +
            current.addonManifestUrls.filterNot { SecretMasker.addonIdFromUrl(it) in orderedIds }
        _secrets.value = current.copy(addonManifestUrls = reordered.distinct())
    }

    override suspend fun moveAddon(addonId: String, delta: Int) {
        val current = _secrets.value
        val ids = current.addonManifestUrls.map { SecretMasker.addonIdFromUrl(it) }.toMutableList()
        val idx = ids.indexOf(addonId)
        if (idx < 0) return
        val target = (idx + delta).coerceIn(0, ids.lastIndex)
        if (target == idx) return
        val item = ids.removeAt(idx)
        ids.add(target, item)
        reorderAddons(ids)
    }

    override suspend fun updatePlaybackPrefs(transform: (PlaybackPrefs) -> PlaybackPrefs) {
        _prefs.value = transform(_prefs.value)
    }
}

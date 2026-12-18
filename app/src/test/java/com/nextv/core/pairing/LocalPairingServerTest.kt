package com.nextv.core.pairing

import com.nextv.core.crypto.IptvMode
import com.nextv.core.crypto.PairingSubmission
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.SecretMasker
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VaultSecrets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class LocalPairingServerTest {
    private val fakeRepo = FakeVaultRepository(
        initialSecrets = VaultSecrets(
            serverUrl = "https://existing.example.invalid:8080",
            username = "existing_user",
            password = "existing_saved_password",
            activeIptvMode = IptvMode.XTREAM,
            realDebridToken = "EXISTING_RD_SECRET",
        ),
    )

    private val server = LocalPairingServer(
        vaultRepository = fakeRepo,
        lanAddressResolver = LanAddressResolver,
        ioDispatcher = Dispatchers.IO,
    )

    @After
    fun tearDown() {
        server.stop()
    }

    @Test
    fun pairingServer_enforcesPinNormalizesAddonsAndPreservesBlankSecrets() = runBlocking {
        val session = server.start(scope = this, bindHost = "127.0.0.1")
        assertTrue(server.state.value is PairingServerState.WaitingForPhone)

        val base = "http://${session.host}:${session.port}"

        // Missing or bad token -> 401
        assertEquals(401, httpGet("$base/").first)
        assertEquals(401, httpGet("$base/?token=WRONG1").first)

        // Valid GET returns HTML form without echoing stored passwords/tokens
        val (getStatus, getBody) = httpGet("$base/?token=${session.pin}")
        assertEquals(200, getStatus)
        assertTrue(getBody.contains("NexTV Quick Setup"))
        assertTrue(getBody.contains("existing_user"))
        assertFalse(getBody.contains("existing_saved_password"))
        assertFalse(getBody.contains("EXISTING_RD_SECRET"))

        // POST /save with bad PIN -> 401 and repository unchanged
        val badPostStatus = httpPost(
            url = "$base/save",
            form = mapOf(
                "token" to "WRONG1",
                "realDebridToken" to "HIJACK_TOKEN",
            ),
        )
        assertEquals(401, badPostStatus)
        assertEquals("EXISTING_RD_SECRET", fakeRepo.currentSecrets().realDebridToken)

        // Valid POST /save normalizes stremio:// -> https://, keeps blank password, updates new fields
        val okPostStatus = httpPost(
            url = "$base/save",
            form = mapOf(
                "token" to session.pin,
                "iptvMode" to "XTREAM",
                "serverUrl" to "https://portal.example.invalid:8443",
                "username" to "updated_user",
                "password" to "",
                "tmdbApiKey" to "MOCK_TMDB_KEY_9999",
                "addonManifestUrls" to "stremio://mock.addon.invalid/manifest.json",
            ),
        )
        assertEquals(200, okPostStatus)

        val updated = fakeRepo.currentSecrets()
        assertEquals("https://portal.example.invalid:8443", updated.serverUrl)
        assertEquals("updated_user", updated.username)
        assertEquals("existing_saved_password", updated.password)
        assertEquals("EXISTING_RD_SECRET", updated.realDebridToken)
        assertEquals("MOCK_TMDB_KEY_9999", updated.tmdbApiKey)
        assertEquals(listOf("https://mock.addon.invalid/manifest.json"), updated.addonManifestUrls)
        assertTrue(server.state.value is PairingServerState.Received)

        server.stop()
        assertTrue(server.state.value is PairingServerState.Idle)
    }

    private fun httpGet(url: String): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 3_000
            readTimeout = 3_000
        }
        val code = conn.responseCode
        val stream = if (code >= 400) conn.errorStream else conn.inputStream
        val body = stream?.bufferedReader()?.readText().orEmpty()
        conn.disconnect()
        return code to body
    }

    private fun httpPost(url: String, form: Map<String, String>): Int {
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
        conn.disconnect()
        return code
    }
}

private class FakeVaultRepository(
    initialSecrets: VaultSecrets,
) : VaultRepository {
    private val _secrets = MutableStateFlow(initialSecrets)
    private val _prefs = MutableStateFlow(PlaybackPrefs())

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

    override suspend fun updateXtreamSource(serverUrl: String, username: String, password: String) = Unit
    override suspend fun updateM3uSource(m3uUrl: String, xmltvUrl: String) = Unit
    override suspend fun clearIptvConfig() = Unit
    override suspend fun updateRealDebridToken(token: String) = Unit
    override suspend fun clearRealDebridToken() = Unit
    override suspend fun updateTmdbApiKey(apiKey: String) = Unit
    override suspend fun clearTmdbApiKey() = Unit
    override suspend fun addAddonManifestUrl(rawUrl: String) = Unit
    override suspend fun setAddonEnabled(addonId: String, enabled: Boolean) = Unit
    override suspend fun removeAddon(addonId: String, manifestUrl: String) = Unit
    override suspend fun updatePlaybackPrefs(transform: (PlaybackPrefs) -> PlaybackPrefs) {
        _prefs.value = transform(_prefs.value)
    }
}

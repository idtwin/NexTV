package com.nextv.core.update

import com.nextv.core.network.NexTVHttpClientFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.ServerSocket
import java.security.MessageDigest

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdateManagerTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    private class FakePrefsStore : UpdatePrefsStore {
        override var lastCheckedEpochMillis: Long = 0L
        override var skippedTag: String? = null
    }

    @Test
    fun checkForUpdates_throttlesAutoCheckAndRespectsSkippedTag() = runTest {
        var nowMillis = 1_000_000L
        var requests = 0
        val prefs = FakePrefsStore()
        val json = NexTVHttpClientFactory.createNexTVJson()
        val releaseClient = GitHubReleaseClient(
            apiBaseUrl = "https://api.github.invalid",
            httpClient = NexTVHttpClientFactory.createHttpClient(
                engine = MockEngine {
                    requests++
                    respond(
                        content = """
                            {
                              "tag_name": "v0.3.0",
                              "name": "Vigil v0.3.0",
                              "body": "Release notes",
                              "assets": [
                                {
                                  "name": "vigil-0.3.0.apk",
                                  "size": 1024,
                                  "browser_download_url": "https://github.invalid/owner/vigil/releases/download/v0.3.0/vigil-0.3.0.apk"
                                }
                              ]
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                },
                json = json,
            ),
            json = json,
        )

        val manager = AppUpdateManager(
            updatesDir = File(tempDir.root, "updates"),
            configuredRepoSlug = "owner/vigil",
            currentVersionName = "0.1.0",
            releaseClient = releaseClient,
            okHttpClient = OkHttpClient(),
            nowProvider = { nowMillis },
            prefsStore = prefs,
            canInstallProvider = { true },
        )

        // First auto check runs and opens prompt
        manager.checkForUpdates(force = false)
        assertEquals(1, requests)
        assertTrue(manager.state.value is AppUpdateState.Available)
        assertTrue(manager.showPromptDialog.value)

        // Dismiss with snooze
        manager.dismissPromptDialog(snoozeCurrentVersion = true)
        assertEquals("v0.3.0", prefs.skippedTag)
        assertFalse(manager.showPromptDialog.value)

        // Within throttle window: auto check is skipped
        nowMillis += 60_000L
        manager.checkForUpdates(force = false)
        assertEquals(1, requests)

        // After throttle window: auto check runs but does NOT re-pop snoozed dialog
        nowMillis += AppUpdateManager.CHECK_THROTTLE_MILLIS
        manager.checkForUpdates(force = false)
        assertEquals(2, requests)
        assertFalse(manager.showPromptDialog.value)

        // Forced manual check DOES re-open dialog
        manager.checkForUpdates(force = true)
        assertEquals(3, requests)
        assertTrue(manager.showPromptDialog.value)
    }

    @Test
    fun startDownload_verifiesSha256AndTransitionsToReadyToInstall_orErrorOnMismatch() = runBlocking {
        val fakeApkBytes = "FAKE_APK_PAYLOAD_BYTES_1234567890".toByteArray(Charsets.UTF_8)
        val goodSha = MessageDigest.getInstance("SHA-256").digest(fakeApkBytes).joinToString("") { "%02x".format(it) }
        val badSha = "0".repeat(64)

        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val serverThread = Thread {
            while (!serverSocket.isClosed) {
                val client = runCatching { serverSocket.accept() }.getOrNull() ?: break
                runCatching {
                    client.use { socket ->
                        val reader = socket.getInputStream().bufferedReader()
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }
                        val headers = "HTTP/1.1 200 OK\r\nContent-Length: ${fakeApkBytes.size}\r\nConnection: close\r\n\r\n"
                        socket.getOutputStream().write(headers.toByteArray(Charsets.US_ASCII))
                        socket.getOutputStream().write(fakeApkBytes)
                        socket.getOutputStream().flush()
                    }
                }
            }
        }
        serverThread.isDaemon = true
        serverThread.start()

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val json = NexTVHttpClientFactory.createNexTVJson()
            val manager = AppUpdateManager(
                updatesDir = File(tempDir.root, "updates_dl"),
                configuredRepoSlug = "owner/vigil",
                currentVersionName = "0.1.0",
                releaseClient = GitHubReleaseClient(
                    apiBaseUrl = "https://api.github.invalid",
                    httpClient = NexTVHttpClientFactory.createHttpClient(MockEngine { respond("") }, json),
                    json = json,
                ),
                okHttpClient = OkHttpClient(),
                nowProvider = System::currentTimeMillis,
                prefsStore = FakePrefsStore(),
                canInstallProvider = { false },
                scope = scope,
            )

            // Good SHA-256 succeeds and detects missing install permission
            val goodRelease = AppUpdateRelease(
                tagName = "v0.4.0",
                versionName = "0.4.0",
                title = "Vigil v0.4.0",
                releaseNotes = "Notes",
                apkDownloadUrl = "http://127.0.0.1:$port/vigil-0.4.0.apk",
                apkFilename = "vigil-0.4.0.apk",
                apkSizeBytes = fakeApkBytes.size.toLong(),
                expectedSha256 = goodSha,
                htmlUrl = "",
                publishedAt = null,
            )
            manager.startDownload(goodRelease)
            val ready = withTimeout(5_000L) {
                manager.state.first { it is AppUpdateState.ReadyToInstall }
            } as AppUpdateState.ReadyToInstall
            assertTrue(ready.apkFile.exists())
            assertEquals(fakeApkBytes.size.toLong(), ready.apkFile.length())
            assertTrue(ready.needsInstallPermission)

            // Bad SHA-256 fails verification and cleans up temp file
            val badRelease = goodRelease.copy(tagName = "v0.5.0", versionName = "0.5.0", expectedSha256 = badSha)
            manager.startDownload(badRelease)
            val error = withTimeout(5_000L) {
                manager.state.first { it is AppUpdateState.Error }
            } as AppUpdateState.Error
            assertTrue(error.message.contains("SHA-256", ignoreCase = true))
            val tempLeftovers = File(tempDir.root, "updates_dl").listFiles().orEmpty().filter { it.name.endsWith(".tmp") }
            assertTrue(tempLeftovers.isEmpty())
        } finally {
            scope.cancel()
            runCatching { serverSocket.close() }
        }
    }
}

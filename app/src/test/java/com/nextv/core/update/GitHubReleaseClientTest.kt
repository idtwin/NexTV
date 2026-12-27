package com.nextv.core.update

import com.nextv.core.network.NexTVHttpClientFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubReleaseClientTest {

    private val expectedHash = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

    @Test
    fun fetchLatestRelease_prefersReleaseApkAndReadsSha256Asset() = runTest {
        val json = NexTVHttpClientFactory.createNexTVJson()
        val client = GitHubReleaseClient(
            apiBaseUrl = "https://api.github.invalid",
            httpClient = NexTVHttpClientFactory.createHttpClient(
                engine = MockEngine { request ->
                    when (request.url.toString()) {
                        "https://api.github.invalid/repos/owner/vigil/releases/latest" -> respond(
                            content = """
                                {
                                  "tag_name": "v0.2.0",
                                  "name": "Vigil v0.2.0",
                                  "body": "Added M3U upload and OTA updates.",
                                  "html_url": "https://github.invalid/owner/vigil/releases/tag/v0.2.0",
                                  "published_at": "2026-12-27T00:00:00Z",
                                  "assets": [
                                    {
                                      "name": "vigil-0.2.0-debug.apk",
                                      "size": 1000,
                                      "browser_download_url": "https://github.invalid/owner/vigil/releases/download/v0.2.0/vigil-0.2.0-debug.apk"
                                    },
                                    {
                                      "name": "vigil-0.2.0.apk",
                                      "size": 15000000,
                                      "browser_download_url": "https://github.invalid/owner/vigil/releases/download/v0.2.0/vigil-0.2.0.apk"
                                    },
                                    {
                                      "name": "vigil-0.2.0.apk.sha256",
                                      "size": 82,
                                      "browser_download_url": "https://github.invalid/owner/vigil/releases/download/v0.2.0/vigil-0.2.0.apk.sha256"
                                    }
                                  ]
                                }
                            """.trimIndent(),
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                        "https://github.invalid/owner/vigil/releases/download/v0.2.0/vigil-0.2.0.apk.sha256" -> respond(
                            content = "$expectedHash  vigil-0.2.0.apk\n",
                            status = HttpStatusCode.OK,
                        )
                        else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
                    }
                },
                json = json,
            ),
            json = json,
        )

        val release = client.fetchLatestRelease("owner/vigil")
        assertEquals("v0.2.0", release.tagName)
        assertEquals("0.2.0", release.versionName)
        assertEquals("vigil-0.2.0.apk", release.apkFilename)
        assertEquals(15_000_000L, release.apkSizeBytes)
        assertEquals(expectedHash, release.expectedSha256)
    }

    @Test
    fun fetchLatestRelease_failsWhenNoApkAssetOrNotFound() = runTest {
        val json = NexTVHttpClientFactory.createNexTVJson()
        val missingApkClient = GitHubReleaseClient(
            apiBaseUrl = "https://api.github.invalid",
            httpClient = NexTVHttpClientFactory.createHttpClient(
                engine = MockEngine {
                    respond(
                        content = """{"tag_name":"v0.2.0","name":"Empty","assets":[]}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                },
                json = json,
            ),
            json = json,
        )
        val err1 = runCatching { missingApkClient.fetchLatestRelease("owner/vigil") }.exceptionOrNull()
        assertTrue(err1?.message?.contains("APK", ignoreCase = true) == true)

        val notFoundClient = GitHubReleaseClient(
            apiBaseUrl = "https://api.github.invalid",
            httpClient = NexTVHttpClientFactory.createHttpClient(
                engine = MockEngine {
                    respond(content = "{}", status = HttpStatusCode.NotFound)
                },
                json = json,
            ),
            json = json,
        )
        val err2 = runCatching { notFoundClient.fetchLatestRelease("owner/vigil") }.exceptionOrNull()
        assertTrue(err2?.message?.contains("No published releases", ignoreCase = true) == true)
    }
}

package com.nextv.data.debrid

import com.nextv.core.network.ETagCache
import com.nextv.core.network.NexTVHttpClientFactory
import com.nextv.core.network.RateLimiter
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.forms.FormDataContent
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RealDebridResolverTest {

    @Test
    fun resolveFirstPlayable_selectsSeasonEpisodeFileAndUnrestrictsLink() = runTest {
        var selectedFilesParam = ""
        var selected = false
        val resolver = createResolver { request ->
            val path = request.url.encodedPath
            when {
                path.endsWith("/torrents/addMagnet") -> respondJson("""{"id":"T_EP","uri":"magnet:..."}""")
                path.endsWith("/torrents/info/T_EP") -> {
                    if (!selected) {
                        respondJson(
                            """
                            {
                              "id": "T_EP",
                              "filename": "Series.Pack",
                              "status": "waiting_files_selection",
                              "files": [
                                {"id": 1, "path": "/Sample/sample.mp4", "bytes": 5000000},
                                {"id": 2, "path": "/Season1/Show.S01E01.mkv", "bytes": 900000000},
                                {"id": 3, "path": "/Season1/Show.S01E02.mkv", "bytes": 1100000000},
                                {"id": 4, "path": "/Season1/Show.S01E03.mkv", "bytes": 1300000000}
                              ],
                              "links": []
                            }
                            """.trimIndent(),
                        )
                    } else {
                        respondJson(
                            """
                            {
                              "id": "T_EP",
                              "filename": "Show.S01E02.mkv",
                              "status": "downloaded",
                              "links": ["https://real-debrid.example.invalid/d/LINK_S01E02"]
                            }
                            """.trimIndent(),
                        )
                    }
                }
                path.endsWith("/torrents/selectFiles/T_EP") -> {
                    selected = true
                    selectedFilesParam = (request.body as FormDataContent).formData["files"].orEmpty()
                    respond(content = "", status = HttpStatusCode.NoContent)
                }
                path.endsWith("/unrestrict/link") -> respondJson(
                    """
                    {
                      "id": "UNR_1",
                      "filename": "Show.S01E02.mkv",
                      "mimeType": "video/x-matroska",
                      "filesize": 1100000000,
                      "download": "https://cdn.debrid.example.invalid/stream/Show.S01E02.mkv"
                    }
                    """.trimIndent(),
                )
                else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
            }
        }

        val resolved = resolver.resolveFirstPlayable(
            token = "tok",
            candidates = listOf(
                DebridCandidate(
                    label = "Season Pack",
                    infoHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                    season = 1,
                    episode = 2,
                ),
            ),
            instantOnly = true,
        )

        assertEquals("3", selectedFilesParam)
        assertEquals("https://cdn.debrid.example.invalid/stream/Show.S01E02.mkv", resolved.playbackUrl)
        assertEquals("Show.S01E02.mkv", resolved.filename)
        assertEquals(1100000000L, resolved.fileSizeBytes)
        assertTrue(resolved.skippedReasons.isEmpty())
    }

    @Test
    fun resolveFirstPlayable_infringingCandidate_deletesTorrentAndFailsOverToNext() = runTest {
        val deletedIds = mutableListOf<String>()
        var addCounter = 0

        val resolver = createResolver { request ->
            val path = request.url.encodedPath
            when {
                request.method == HttpMethod.Delete && path.contains("/torrents/delete/") -> {
                    deletedIds.add(path.substringAfterLast('/'))
                    respond(content = "", status = HttpStatusCode.NoContent)
                }
                path.endsWith("/torrents/addMagnet") -> {
                    addCounter++
                    respondJson("""{"id":"TOR_$addCounter"}""")
                }
                path.endsWith("/torrents/info/TOR_1") -> respondJson(
                    """
                    {
                      "id": "TOR_1",
                      "status": "waiting_files_selection",
                      "files": [{"id": 1, "path": "/Movie.One.mkv", "bytes": 4000000000}],
                      "links": []
                    }
                    """.trimIndent(),
                )
                path.endsWith("/torrents/selectFiles/TOR_1") -> respond(
                    content = """{"error":"infringing_file","error_code":35}""",
                    status = HttpStatusCode(451, "Unavailable For Legal Reasons"),
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                path.endsWith("/torrents/info/TOR_2") -> respondJson(
                    """
                    {
                      "id": "TOR_2",
                      "filename": "Movie.Fallback.mkv",
                      "status": "downloaded",
                      "files": [{"id": 1, "path": "/Movie.Fallback.mkv", "bytes": 3200000000}],
                      "links": ["https://real-debrid.example.invalid/d/FALLBACK"]
                    }
                    """.trimIndent(),
                )
                path.endsWith("/torrents/selectFiles/TOR_2") -> respond(content = "", status = HttpStatusCode.NoContent)
                path.endsWith("/unrestrict/link") -> respondJson(
                    """
                    {
                      "id": "UNR_2",
                      "filename": "Movie.Fallback.mkv",
                      "filesize": 3200000000,
                      "download": "https://cdn.debrid.example.invalid/stream/Movie.Fallback.mkv"
                    }
                    """.trimIndent(),
                )
                else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
            }
        }

        val resolved = resolver.resolveFirstPlayable(
            token = "tok",
            candidates = listOf(
                DebridCandidate(label = "Blocked Candidate", infoHash = "1111111111111111111111111111111111111111"),
                DebridCandidate(label = "Healthy Candidate", infoHash = "2222222222222222222222222222222222222222"),
            ),
            instantOnly = true,
        )

        assertEquals(listOf("TOR_1"), deletedIds)
        assertEquals(1, resolved.skippedReasons.size)
        assertTrue(resolved.skippedReasons.single().contains("infringing_file"))
        assertEquals("https://cdn.debrid.example.invalid/stream/Movie.Fallback.mkv", resolved.playbackUrl)
    }

    @Test
    fun resolveFirstPlayable_uncachedCandidate_deletesAndFallsBackToDirectHttps() = runTest {
        val deletedIds = mutableListOf<String>()
        val resolver = createResolver { request ->
            val path = request.url.encodedPath
            when {
                request.method == HttpMethod.Delete && path.contains("/torrents/delete/") -> {
                    deletedIds.add(path.substringAfterLast('/'))
                    respond(content = "", status = HttpStatusCode.NoContent)
                }
                path.endsWith("/torrents/addMagnet") -> respondJson("""{"id":"TOR_UNCACHED"}""")
                path.endsWith("/torrents/info/TOR_UNCACHED") -> respondJson(
                    """
                    {
                      "id": "TOR_UNCACHED",
                      "status": "downloading",
                      "files": [{"id": 1, "path": "/Uncached.mkv", "bytes": 2000000000}],
                      "links": []
                    }
                    """.trimIndent(),
                )
                path.endsWith("/torrents/selectFiles/TOR_UNCACHED") -> respond(content = "", status = HttpStatusCode.NoContent)
                else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
            }
        }

        val resolved = resolver.resolveFirstPlayable(
            token = "tok",
            candidates = listOf(
                DebridCandidate(label = "Uncached Magnet", infoHash = "3333333333333333333333333333333333333333"),
                DebridCandidate(label = "Direct Cached Stream", directUrl = "https://addon.example.invalid/stream/ready.mp4"),
            ),
            instantOnly = true,
        )

        assertEquals(listOf("TOR_UNCACHED"), deletedIds)
        assertEquals("https://addon.example.invalid/stream/ready.mp4", resolved.playbackUrl)
        assertEquals(1, resolved.skippedReasons.size)
    }

    private fun createResolver(
        handler: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(
            io.ktor.client.request.HttpRequestData,
        ) -> io.ktor.client.request.HttpResponseData,
    ): RealDebridResolver {
        val json = NexTVHttpClientFactory.createNexTVJson()
        val httpClient = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request -> handler(request) },
            json = json,
        )
        val apiClient = RealDebridApiClient(
            baseUrl = "https://mock-rd.example.invalid/rest/1.0/",
            httpClient = httpClient,
            json = json,
            rateLimiter = RateLimiter(maxRequests = 220),
            etagCache = ETagCache(),
        )
        return RealDebridResolver(
            apiClient = apiClient,
            pollDelayMillis = 0L,
            maxPollAttempts = 1,
            delayFn = {},
        )
    }

    private fun io.ktor.client.engine.mock.MockRequestHandleScope.respondJson(body: String) =
        respond(
            content = body,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
        )
}

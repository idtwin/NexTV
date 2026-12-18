package com.nextv.data.metadata

import com.nextv.core.network.ETagCache
import com.nextv.core.network.NexTVHttpClientFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TmdbApiClientTest {

    @Test
    fun authMode_autoDetectsV3QueryKeyVsBearerJwtHeader() = runTest {
        var sawApiKeyParam: String? = null
        var sawAuthHeader: String? = null

        val client = createClient { request ->
            sawApiKeyParam = request.url.parameters["api_key"]
            sawAuthHeader = request.headers[HttpHeaders.Authorization]
            respondJson("""{"page":1,"results":[],"total_pages":1,"total_results":0}""")
        }

        // Short v3 key -> ?api_key=...
        client.getTrendingMovies(apiKeyOrToken = "abc123v3key")
        assertEquals("abc123v3key", sawApiKeyParam)
        assertNull(sawAuthHeader)

        // v4 JWT Read Access Token -> Authorization: Bearer ...
        val jwtToken = "eyJhbGciOiJIUzI1NiJ9.eyJhdWQiOiJtb2NrIn0.sig"
        client.getTrendingTv(apiKeyOrToken = jwtToken)
        assertNull(sawApiKeyParam)
        assertEquals("Bearer $jwtToken", sawAuthHeader)
    }

    @Test
    fun movieAndTvDetails_extractImdbIdsAndBoundedImageUrls() = runTest {
        val client = createClient { request ->
            when (request.url.encodedPath) {
                "/3/movie/101" -> {
                    assertEquals("external_ids", request.url.parameters["append_to_response"])
                    respondJson(
                        """
                        {
                          "id": 101,
                          "title": "Mock Sci-Fi Film",
                          "poster_path": "/poster101.jpg",
                          "backdrop_path": "backdrop101.jpg",
                          "external_ids": {"imdb_id": "tt1234567"}
                        }
                        """.trimIndent(),
                    )
                }
                "/3/tv/202" -> {
                    assertEquals("external_ids", request.url.parameters["append_to_response"])
                    respondJson(
                        """
                        {
                          "id": 202,
                          "name": "Mock Drama Series",
                          "poster_path": "/tvposter.jpg",
                          "backdrop_path": "/tvbackdrop.jpg",
                          "number_of_seasons": 2,
                          "external_ids": {"imdb_id": "tt7654321"}
                        }
                        """.trimIndent(),
                    )
                }
                "/3/tv/202/season/1" -> respondJson(
                    """
                    {
                      "id": 999,
                      "name": "Season 1",
                      "season_number": 1,
                      "episodes": [
                        {"id": 1, "name": "Pilot", "episode_number": 1, "season_number": 1, "still_path": "/ep1.jpg"}
                      ]
                    }
                    """.trimIndent(),
                )
                else -> respond(content = "{}", status = HttpStatusCode.NotFound)
            }
        }

        val movie = client.getMovieDetail("v3_key", 101L)
        assertEquals("tt1234567", movie.imdbId)
        assertEquals("https://image.tmdb.org/t/p/w500/poster101.jpg", movie.posterUrl)
        assertEquals("https://image.tmdb.org/t/p/w780/backdrop101.jpg", movie.backdropUrl)

        val tv = client.getTvDetail("v3_key", 202L)
        assertEquals("tt7654321", tv.imdbId)
        assertEquals("https://image.tmdb.org/t/p/w500/tvposter.jpg", tv.posterUrl)
        assertEquals("https://image.tmdb.org/t/p/w780/tvbackdrop.jpg", tv.backdropUrl)

        val season = client.getSeasonDetail("v3_key", 202L, 1)
        assertEquals("Pilot", season.episodes.single().name)
        assertEquals("https://image.tmdb.org/t/p/w500/ep1.jpg", season.episodes.single().stillUrl)
        assertTrue(TmdbImageUrls.posterUrl(null) == null)
    }

    private fun createClient(
        handler: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(
            io.ktor.client.request.HttpRequestData,
        ) -> io.ktor.client.request.HttpResponseData,
    ): TmdbApiClient {
        val json = NexTVHttpClientFactory.createNexTVJson()
        val httpClient = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request -> handler(request) },
            json = json,
        )
        return TmdbApiClient(
            baseUrl = "https://mock-tmdb.example.invalid/3",
            httpClient = httpClient,
            json = json,
            etagCache = ETagCache(),
        )
    }

    private fun io.ktor.client.engine.mock.MockRequestHandleScope.respondJson(body: String) =
        respond(
            content = body,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
        )
}

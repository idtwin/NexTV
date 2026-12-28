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
                    assertEquals(TmdbApiClient.MOVIE_DETAIL_APPEND_TO_RESPONSE, request.url.parameters["append_to_response"])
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
                    assertEquals(TmdbApiClient.TV_DETAIL_APPEND_TO_RESPONSE, request.url.parameters["append_to_response"])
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
        assertEquals("https://image.tmdb.org/t/p/w1280/backdrop101.jpg", movie.backdropUrl)

        val tv = client.getTvDetail("v3_key", 202L)
        assertEquals("tt7654321", tv.imdbId)
        assertEquals("https://image.tmdb.org/t/p/w500/tvposter.jpg", tv.posterUrl)
        assertEquals("https://image.tmdb.org/t/p/w1280/tvbackdrop.jpg", tv.backdropUrl)

        val season = client.getSeasonDetail("v3_key", 202L, 1)
        assertEquals("Pilot", season.episodes.single().name)
        assertEquals("https://image.tmdb.org/t/p/w780/ep1.jpg", season.episodes.single().stillUrl)
        assertEquals("https://image.tmdb.org/t/p/original/bg.jpg", TmdbImageUrls.hdBackdropUrl("/bg.jpg"))
        assertEquals(
            "https://image.tmdb.org/t/p/original/bg.jpg",
            TmdbImageUrls.upgradeBackdropUrl("https://image.tmdb.org/t/p/w780/bg.jpg"),
        )
        assertEquals(
            "https://image.tmdb.org/t/p/original/bg.jpg",
            TmdbImageUrls.upgradeBackdropUrl("https://image.tmdb.org/t/p/w1280/bg.jpg"),
        )
        assertTrue(TmdbImageUrls.posterUrl(null) == null)
    }

    @Test
    fun genreIds_andDiscoverTopRatedEndpoints_parseAndSendExpectedQueryParams() = runTest {
        var lastPath: String? = null
        var lastSortBy: String? = null
        var lastGenres: String? = null
        var lastMinRating: String? = null
        var lastMinVotes: String? = null

        val client = createClient { request ->
            lastPath = request.url.encodedPath
            lastSortBy = request.url.parameters["sort_by"]
            lastGenres = request.url.parameters["with_genres"]
            lastMinRating = request.url.parameters["vote_average.gte"]
            lastMinVotes = request.url.parameters["vote_count.gte"]

            respondJson(
                """
                {
                  "page": 1,
                  "results": [
                    {
                      "id": 777,
                      "title": "Crimson Orbit",
                      "overview": "A deep-space odyssey.",
                      "release_date": "2026-09-10",
                      "vote_average": 8.6,
                      "genre_ids": [878, 12, 28, 99999],
                      "poster_path": "/crimson.jpg",
                      "backdrop_path": "/crimson_bg.jpg"
                    }
                  ],
                  "total_pages": 1,
                  "total_results": 1
                }
                """.trimIndent(),
            )
        }

        val discover = client.discoverMovies(
            apiKeyOrToken = "v3_key",
            sortBy = "vote_average.desc",
            genreId = 878,
            minRating = 7.0,
            page = 1,
        )
        assertEquals("/3/discover/movie", lastPath)
        assertEquals("vote_average.desc", lastSortBy)
        assertEquals("878", lastGenres)
        assertEquals("7.0", lastMinRating)
        assertEquals("100", lastMinVotes)
        assertEquals(listOf("Sci-Fi", "Adventure", "Action"), TmdbGenreCatalog.resolveGenreNames(discover.results.single().genreIds))

        client.getTopRatedMovies(apiKeyOrToken = "v3_key", page = 1)
        assertEquals("/3/movie/top_rated", lastPath)

        client.getTopRatedTv(apiKeyOrToken = "v3_key", page = 1)
        assertEquals("/3/tv/top_rated", lastPath)

        client.discoverTv(
            apiKeyOrToken = "v3_key",
            sortBy = "first_air_date.desc",
            genreId = 10765,
            minRating = 8.0,
            page = 1,
        )
        assertEquals("/3/discover/tv", lastPath)
        assertEquals("first_air_date.desc", lastSortBy)
        assertEquals("10765", lastGenres)
        assertEquals("8.0", lastMinRating)
        assertEquals("50", lastMinVotes)
    }

    @Test
    fun getClearLogoUrl_selectsHighestVotedEnglishOrNullPngLogo() = runTest {
        val client = createClient { request ->
            when (request.url.encodedPath) {
                "/3/movie/303/images" -> {
                    assertEquals("en,null", request.url.parameters["include_image_language"])
                    respondJson(
                        """
                        {
                          "id": 303,
                          "logos": [
                            {"file_path": "/vector.svg", "iso_639_1": "en", "vote_average": 9.9, "vote_count": 500, "width": 800},
                            {"file_path": "/fr_logo.png", "iso_639_1": "fr", "vote_average": 9.5, "vote_count": 200, "width": 800},
                            {"file_path": "/low_en.png", "iso_639_1": "en", "vote_average": 6.0, "vote_count": 5, "width": 500},
                            {"file_path": "/best_en.png", "iso_639_1": "en", "vote_average": 8.4, "vote_count": 42, "width": 900},
                            {"file_path": "/neutral.png", "iso_639_1": null, "vote_average": 8.0, "vote_count": 12, "width": 600}
                          ]
                        }
                        """.trimIndent(),
                    )
                }
                else -> respond("Not Found", HttpStatusCode.NotFound)
            }
        }

        val logoUrl = client.getClearLogoUrl("v3_key", "movie", 303L)
        assertEquals("https://image.tmdb.org/t/p/w500/best_en.png", logoUrl)

        val missingUrl = client.getClearLogoUrl("v3_key", "tv", 999L)
        assertNull(missingUrl)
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

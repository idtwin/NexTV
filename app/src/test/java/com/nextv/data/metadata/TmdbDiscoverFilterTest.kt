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
import org.junit.Test
import java.time.LocalDate

class TmdbDiscoverFilterTest {

    @Test
    fun seasonalPresets_sendExpectedDiscoverParamsForMoviesAndTv() = runTest {
        var lastPath: String? = null
        var lastParams: Map<String, String?> = emptyMap()

        val client = createClient { request ->
            lastPath = request.url.encodedPath
            lastParams = mapOf(
                "with_keywords" to request.url.parameters["with_keywords"],
                "with_genres" to request.url.parameters["with_genres"],
                "sort_by" to request.url.parameters["sort_by"],
                "vote_average.gte" to request.url.parameters["vote_average.gte"],
                "vote_count.gte" to request.url.parameters["vote_count.gte"],
                "primary_release_date.gte" to request.url.parameters["primary_release_date.gte"],
                "first_air_date.gte" to request.url.parameters["first_air_date.gte"],
            )
            respondJson("""{"page":1,"results":[{"id":1,"title":"Mock Movie","vote_average":8.1}],"total_pages":5,"total_results":98}""")
        }

        // 1. Winter Classics • Holiday (TMDB keyword 207317)
        val winterQuery = SeasonalCollection.WINTER_HOLIDAY.toDiscoverQuery(
            isSeries = false,
            sortBy = "popularity.desc",
        )
        val winterRes = client.discoverMovies("v3_key", winterQuery)
        assertEquals("/3/discover/movie", lastPath)
        assertEquals("207317", lastParams["with_keywords"])
        assertEquals(98, winterRes.totalResults)

        // 2. Halloween & Spooky (keyword 3335 + Horror/Thriller fallback OR genres)
        val halloweenQuery = SeasonalCollection.HALLOWEEN_SPOOKY.toDiscoverQuery(
            isSeries = false,
            sortBy = "popularity.desc",
        )
        client.discoverMovies("v3_key", halloweenQuery)
        assertEquals("3335", lastParams["with_keywords"])
        assertEquals("27|53", lastParams["with_genres"])

        // 3. Award Winners & Acclaimed (vote_average.gte=7.8, vote_count.gte=500)
        val awardsQuery = SeasonalCollection.AWARD_WINNERS.toDiscoverQuery(
            isSeries = false,
            sortBy = "vote_average.desc",
        )
        client.discoverMovies("v3_key", awardsQuery)
        assertEquals("7.8", lastParams["vote_average.gte"])
        assertEquals("500", lastParams["vote_count.gte"])

        // 4. Multi-genre comma-separated + Top Rated default vote_count.gte=150 safeguard
        val multiGenreQuery = SeasonalCollection.NONE.toDiscoverQuery(
            isSeries = false,
            sortBy = "vote_average.desc",
            userGenreIds = listOf(878, 12, 18),
        )
        client.discoverMovies("v3_key", multiGenreQuery)
        assertEquals("878,12,18", lastParams["with_genres"])
        assertEquals("150", lastParams["vote_count.gte"])
        assertNull(lastParams["with_keywords"])

        // 5. Recent Releases (Last 12 Months) via injectable LocalDate clock
        val fixedToday = LocalDate.of(2026, 12, 21)
        val recentMovieQuery = SeasonalCollection.RECENT_RELEASES.toDiscoverQuery(
            isSeries = false,
            sortBy = "primary_release_date.desc",
            nowDateProvider = { fixedToday },
        )
        client.discoverMovies("v3_key", recentMovieQuery)
        assertEquals("/3/discover/movie", lastPath)
        assertEquals("2025-12-21", lastParams["primary_release_date.gte"])

        val recentTvQuery = SeasonalCollection.RECENT_RELEASES.toDiscoverQuery(
            isSeries = true,
            sortBy = "first_air_date.desc",
            nowDateProvider = { fixedToday },
        )
        client.discoverTv("v3_key", recentTvQuery)
        assertEquals("/3/discover/tv", lastPath)
        assertEquals("2025-12-21", lastParams["first_air_date.gte"])
    }

    @Test
    fun scopedSearchAndFindByImdbId_parseResultsCleanly() = runTest {
        var lastPath: String? = null
        var lastQuery: String? = null
        var lastExternalSource: String? = null

        val client = createClient { request ->
            lastPath = request.url.encodedPath
            lastQuery = request.url.parameters["query"]
            lastExternalSource = request.url.parameters["external_source"]
            when (request.url.encodedPath) {
                "/3/search/movie" -> respondJson(
                    """{"page":1,"results":[{"id":42,"title":"Holiday Express","vote_average":7.6}],"total_pages":1,"total_results":1}""",
                )
                "/3/search/tv" -> respondJson(
                    """{"page":1,"results":[{"id":84,"name":"Winter Lodge","vote_average":8.0}],"total_pages":1,"total_results":1}""",
                )
                "/3/find/tt1234567" -> respondJson(
                    """{"movie_results":[{"id":555,"title":"Resolved Film"}],"tv_results":[]}""",
                )
                else -> respond("Not found", HttpStatusCode.NotFound)
            }
        }

        val movieSearch = client.searchMovies("v3_key", "Holiday Express")
        assertEquals("/3/search/movie", lastPath)
        assertEquals("Holiday Express", lastQuery)
        assertEquals(42L, movieSearch.results.single().id)

        val tvSearch = client.searchTv("v3_key", "Winter Lodge")
        assertEquals("/3/search/tv", lastPath)
        assertEquals("Winter Lodge", lastQuery)
        assertEquals(84L, tvSearch.results.single().id)

        val found = client.findByImdbId("v3_key", "tt1234567")
        assertEquals("/3/find/tt1234567", lastPath)
        assertEquals("imdb_id", lastExternalSource)
        assertEquals(555L, found.movieResults.single().id)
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

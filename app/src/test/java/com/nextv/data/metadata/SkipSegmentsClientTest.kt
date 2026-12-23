package com.nextv.data.metadata

import com.nextv.core.network.NexTVHttpClientFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkipSegmentsClientTest {

    @Test
    fun primaryIntroDb_parsesIntroRecapOutroSecondsToMs() = runTest {
        var sawIntroDbPath: String? = null
        var sawSeason: String? = null
        var sawEpisode: String? = null
        var hitFallback = false

        val client = createClient(timeoutMs = 2_000L) { request ->
            when (request.url.host) {
                "mock-introdb.example.invalid" -> {
                    sawIntroDbPath = request.url.encodedPath
                    sawSeason = request.url.parameters["season"]
                    sawEpisode = request.url.parameters["episode"]
                    respondJson(
                        """
                        {
                          "recap": {"start_sec": 0.0, "end_sec": 32.5},
                          "intro": {"start_sec": 35.0, "end_sec": 92.25},
                          "outro": {"start_sec": 2500.0, "end_sec": 2610.0}
                        }
                        """.trimIndent(),
                    )
                }
                else -> {
                    hitFallback = true
                    respond("{}", HttpStatusCode.NotFound)
                }
            }
        }

        val segments = client.fetchSegments(
            imdbId = "tt1234567",
            tmdbId = 101L,
            season = 2,
            episode = 4,
        )

        assertEquals("/segments", sawIntroDbPath)
        assertEquals("2", sawSeason)
        assertEquals("4", sawEpisode)
        assertEquals(false, hitFallback)
        assertEquals(
            listOf(
                SkipSegment(SkipSegmentType.RECAP, 0L, 32_500L),
                SkipSegment(SkipSegmentType.INTRO, 35_000L, 92_250L),
                SkipSegment(SkipSegmentType.OUTRO, 2_500_000L, 2_610_000L),
            ),
            segments,
        )
    }

    @Test
    fun fallbackTheIntroDbV4_runsWhenPrimaryMissesAndHandlesNullStartMs() = runTest {
        var sawFallbackTmdbId: String? = null

        val client = createClient(timeoutMs = 2_000L) { request ->
            when (request.url.host) {
                "mock-introdb.example.invalid" -> respond("{}", HttpStatusCode.NotFound)
                "mock-theintrodb.example.invalid" -> {
                    sawFallbackTmdbId = request.url.parameters["tmdb_id"]
                    respondJson(
                        """
                        {
                          "intro": [{"start_ms": null, "end_ms": 88000}],
                          "recap": [{"start_ms": 1000, "end_ms": 15000}],
                          "credits": [{"start_ms": 2400000, "end_ms": 2580000}],
                          "preview": [{"start_ms": 2580000, "end_ms": 2615000}]
                        }
                        """.trimIndent(),
                    )
                }
                else -> respond("{}", HttpStatusCode.NotFound)
            }
        }

        val segments = client.fetchSegments(
            imdbId = "tt9999999",
            tmdbId = 456L,
            season = 1,
            episode = 1,
        )

        assertEquals("456", sawFallbackTmdbId)
        assertEquals(
            listOf(
                SkipSegment(SkipSegmentType.INTRO, 0L, 88_000L),
                SkipSegment(SkipSegmentType.RECAP, 1_000L, 15_000L),
                SkipSegment(SkipSegmentType.CREDITS, 2_400_000L, 2_580_000L),
                SkipSegment(SkipSegmentType.PREVIEW, 2_580_000L, 2_615_000L),
            ),
            segments,
        )
    }

    @Test
    fun notFoundAndTimeout_returnEmptyGracefully() = runTest {
        val notFoundClient = createClient(timeoutMs = 500L) { _ ->
            respond("Not Found", HttpStatusCode.NotFound)
        }
        assertTrue(
            notFoundClient.fetchSegments(imdbId = "tt0000001", tmdbId = 1L, season = null, episode = null).isEmpty(),
        )

        val timeoutClient = createClient(timeoutMs = 150L) { _ ->
            delay(2_000L)
            respondJson("""{"intro":{"start_sec":10,"end_sec":60}}""")
        }
        assertTrue(
            timeoutClient.fetchSegments(imdbId = "tt0000002", tmdbId = 2L, season = 1, episode = 2).isEmpty(),
        )
    }

    private fun createClient(
        timeoutMs: Long,
        handler: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(
            io.ktor.client.request.HttpRequestData,
        ) -> io.ktor.client.request.HttpResponseData,
    ): SkipSegmentsClient {
        val json = NexTVHttpClientFactory.createNexTVJson()
        val httpClient = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request -> handler(request) },
            json = json,
        )
        return SkipSegmentsClient(
            introDbBaseUrl = "https://mock-introdb.example.invalid",
            theIntroDbBaseUrl = "https://mock-theintrodb.example.invalid/v4",
            httpClient = httpClient,
            json = json,
            timeoutMs = timeoutMs,
        )
    }

    private fun io.ktor.client.engine.mock.MockRequestHandleScope.respondJson(body: String) =
        respond(
            content = body,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
        )
}

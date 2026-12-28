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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class TmdbDetailEnrichmentTest {

    @Test
    fun movieDetail_parsesAppendToResponseCastDirectorTrailerRecsAndCachesDerivedAssets() = runTest {
        val requests = AtomicInteger(0)
        val castJson = (1..18).joinToString(",") { idx ->
            val order = 18 - idx
            """{"id": $idx, "name": "Actor $idx", "character": "Role $idx", "profile_path": "/p$idx.jpg", "order": $order}"""
        }
        val duplicateLead = """{"id": 18, "name": "Actor 18", "character": "Cameo", "profile_path": "/p18.jpg", "order": 99}"""

        val client = createClient { request ->
            requests.incrementAndGet()
            when (request.url.encodedPath) {
                "/3/movie/500" -> {
                    assertEquals(
                        TmdbApiClient.MOVIE_DETAIL_APPEND_TO_RESPONSE,
                        request.url.parameters["append_to_response"],
                    )
                    assertEquals("en,null", request.url.parameters["include_image_language"])
                    respondJson(
                        """
                        {
                          "id": 500,
                          "title": "Ashen Horizon",
                          "backdrop_path": "/ashen_bg.jpg",
                          "belongs_to_collection": {"id": 900, "name": "Ashen Horizon Collection"},
                          "credits": {
                            "cast": [$castJson, $duplicateLead],
                            "crew": [
                              {"id": 70, "name": "Someone Else", "job": "Editor"},
                              {"id": 71, "name": "Elena Vance", "job": "Director"}
                            ]
                          },
                          "recommendations": {
                            "results": [
                              {"id": 500, "title": "Self Excluded", "poster_path": "/self.jpg"},
                              {"id": 501, "title": "No Poster", "poster_path": null},
                              {"id": 502, "title": "Orbital Zero", "poster_path": "/orb.jpg"},
                              {"id": 502, "title": "Orbital Zero Dup", "poster_path": "/orb.jpg"}
                            ]
                          },
                          "similar": {
                            "results": [
                              {"id": 599, "title": "Fallback Similar", "poster_path": "/sim.jpg"}
                            ]
                          },
                          "videos": {
                            "results": [
                              {"id": "v1", "key": "vimeo123", "name": "Official Trailer", "site": "Vimeo", "type": "Trailer", "official": true},
                              {"id": "v2", "key": "yt_teaser", "name": "Teaser", "site": "YouTube", "type": "Teaser", "official": true},
                              {"id": "v3", "key": "yt_trailer", "name": "Theatrical Trailer", "site": "YouTube", "type": "Trailer", "official": false},
                              {"id": "v4", "key": "yt_official", "name": "Official Trailer", "site": "YouTube", "type": "Trailer", "official": true},
                              {"id": "v5", "key": "yt_clip", "name": "Action Clip", "site": "YouTube", "type": "Clip", "official": true}
                            ]
                          },
                          "images": {
                            "logos": [
                              {"file_path": "/ashen_logo.png", "iso_639_1": "en", "vote_count": 10, "vote_average": 9.0, "width": 700}
                            ]
                          }
                        }
                        """.trimIndent(),
                    )
                }
                else -> respond("Not Found", HttpStatusCode.NotFound)
            }
        }

        val dto = client.getMovieDetail("v3_key", 500L)
        assertEquals(1, requests.get())
        assertEquals(900L, dto.belongsToCollection?.id)

        val topCast = TmdbDetailEnrichment.extractTopCast(dto.credits, maxCast = 15)
        assertEquals(15, topCast.size)
        assertEquals(18L, topCast.first().id)
        assertEquals("https://image.tmdb.org/t/p/w300/p18.jpg", topCast.first().profileUrl)

        assertEquals(
            "Directed by Elena Vance",
            TmdbDetailEnrichment.extractDirectorOrCreatorLabel(isSeries = false, credits = dto.credits),
        )

        val recs = TmdbDetailEnrichment.extractMoreLikeThis(
            recommendations = dto.recommendations,
            similar = dto.similar,
            currentTmdbId = 500L,
            fallbackMediaType = "movie",
        )
        assertEquals(listOf(502L), recs.map { it.id })
        assertEquals("movie", recs.single().mediaType)

        assertEquals("yt_official", TmdbDetailEnrichment.selectBestYouTubeTrailerKey(dto.videos))

        // Cached derived assets do NOT trigger extra network calls
        assertEquals("https://image.tmdb.org/t/p/w500/ashen_logo.png", client.getClearLogoUrl("v3_key", "movie", 500L))
        assertEquals("yt_official", client.getTrailerKey("v3_key", "movie", 500L))
        assertEquals("https://image.tmdb.org/t/p/w1280/ashen_bg.jpg", client.getBackdropUrl("v3_key", "movie", 500L))
        assertEquals(1, requests.get())
    }

    @Test
    fun trailerSelection_respectsOfficialTrailerThenTrailerThenTeaserAndIgnoresNonYouTube() {
        val official = TmdbVideosResponseDto(
            results = listOf(
                TmdbVideoDto(key = "teaser1", site = "YouTube", type = "Teaser", official = true),
                TmdbVideoDto(key = "plain_tr", site = "YouTube", type = "Trailer", official = false),
                TmdbVideoDto(key = "off_tr", site = "YouTube", type = "Trailer", name = "Official Trailer", official = false),
            ),
        )
        assertEquals("off_tr", TmdbDetailEnrichment.selectBestYouTubeTrailerKey(official))

        val trailerOnly = TmdbVideosResponseDto(
            results = listOf(
                TmdbVideoDto(key = "teaser1", site = "YouTube", type = "Teaser", official = true),
                TmdbVideoDto(key = "plain_tr", site = "YouTube", type = "Trailer", official = false),
            ),
        )
        assertEquals("plain_tr", TmdbDetailEnrichment.selectBestYouTubeTrailerKey(trailerOnly))

        val teaserOnly = TmdbVideosResponseDto(
            results = listOf(
                TmdbVideoDto(key = "vimeo_tr", site = "Vimeo", type = "Trailer", official = true),
                TmdbVideoDto(key = "clip_yt", site = "YouTube", type = "Clip", official = true),
                TmdbVideoDto(key = "teaser_yt", site = "YouTube", type = "Teaser", official = false),
            ),
        )
        assertEquals("teaser_yt", TmdbDetailEnrichment.selectBestYouTubeTrailerKey(teaserOnly))

        val nonYouTubeOnly = TmdbVideosResponseDto(
            results = listOf(
                TmdbVideoDto(key = "v1", site = "Dailymotion", type = "Trailer", official = true),
                TmdbVideoDto(key = "v2", site = "YouTube", type = "Featurette", official = true),
            ),
        )
        assertNull(TmdbDetailEnrichment.selectBestYouTubeTrailerKey(nonYouTubeOnly))
    }

    @Test
    fun collectionChronologicalSort_andSimilarFallback_andInitials() {
        val sorted = TmdbDetailEnrichment.sortCollectionParts(
            listOf(
                TmdbMediaSummaryDto(id = 3, title = "Part 3", releaseDate = "2030-05-01"),
                TmdbMediaSummaryDto(id = 4, title = "Untitled Future", releaseDate = null),
                TmdbMediaSummaryDto(id = 1, title = "Part 1", releaseDate = "2026-01-10"),
                TmdbMediaSummaryDto(id = 2, title = "Part 2", releaseDate = "2028-07-22"),
            ),
        )
        assertEquals(listOf(1L, 2L, 3L, 4L), sorted.map { it.id })

        val fallback = TmdbDetailEnrichment.extractMoreLikeThis(
            recommendations = TmdbPagedResponse(
                results = listOf(TmdbMediaSummaryDto(id = 10, title = "No Poster", posterPath = null)),
            ),
            similar = TmdbPagedResponse(
                results = listOf(
                    TmdbMediaSummaryDto(id = 20, title = "Similar A", posterPath = "/a.jpg"),
                    TmdbMediaSummaryDto(id = 99, title = "Current", posterPath = "/c.jpg"),
                ),
            ),
            currentTmdbId = 99L,
            fallbackMediaType = "tv",
        )
        assertEquals(listOf(20L), fallback.map { it.id })
        assertEquals("tv", fallback.single().mediaType)

        assertEquals("ER", TmdbDetailEnrichment.computeInitials("Elena Rostova"))
        assertEquals("M", TmdbDetailEnrichment.computeInitials("Madonna"))
        assertEquals("?", TmdbDetailEnrichment.computeInitials("   "))
    }

    @Test
    fun personFilmography_fetchesCombinedCreditsDedupesSortsAndCaches() = runTest {
        val requests = AtomicInteger(0)
        val client = createClient { request ->
            requests.incrementAndGet()
            assertEquals("/3/person/42", request.url.encodedPath)
            assertEquals("combined_credits", request.url.parameters["append_to_response"])
            respondJson(
                """
                {
                  "id": 42,
                  "name": "Elena Rostova",
                  "biography": "Acclaimed actor.",
                  "known_for_department": "Acting",
                  "profile_path": "/elena.jpg",
                  "combined_credits": {
                    "cast": [
                      {"id": 100, "media_type": "movie", "title": "Ashen Horizon", "poster_path": "/a.jpg", "popularity": 95.0, "vote_count": 1200, "character": "Dr. Vance"},
                      {"id": 200, "media_type": "tv", "name": "Signal Zero", "poster_path": "/s.jpg", "popularity": 120.0, "vote_count": 800},
                      {"id": 300, "media_type": "movie", "title": "No Poster", "poster_path": null, "popularity": 200.0},
                      {"id": 400, "media_type": "person", "name": "Ignored", "poster_path": "/x.jpg", "popularity": 300.0}
                    ],
                    "crew": [
                      {"id": 100, "media_type": "movie", "title": "Ashen Horizon", "poster_path": "/a.jpg", "popularity": 95.0, "vote_count": 1200, "job": "Producer"},
                      {"id": 101, "media_type": "movie", "title": "Quiet Earth", "poster_path": "/q.jpg", "popularity": 50.0, "vote_count": 500, "job": "Director"}
                    ]
                  }
                }
                """.trimIndent(),
            )
        }

        val person = client.getPersonFilmography("v3_key", 42L)
        assertNotNull(person)
        assertEquals(1, requests.get())

        val deduped = TmdbDetailEnrichment.dedupeAndSortPersonFilmography(person?.combinedCredits)
        assertEquals(listOf(200L, 100L, 101L), deduped.map { it.id })
        // Cast entry preferred over crew entry when popularity/votes tie
        assertEquals("Dr. Vance", deduped[1].character)

        // Second call hits in-memory cache
        val cached = client.getPersonFilmography("v3_key", 42L)
        assertEquals("Elena Rostova", cached?.name)
        assertEquals(1, requests.get())
    }

    @Test
    fun tvDetail_extractsNetworkContentRatingExtrasEpisodeFallbackAndCachesSeason() = runTest {
        val requests = AtomicInteger(0)
        val client = createClient { request ->
            requests.incrementAndGet()
            when (request.url.encodedPath) {
                "/3/tv/777" -> {
                    assertEquals(
                        TmdbApiClient.TV_DETAIL_APPEND_TO_RESPONSE,
                        request.url.parameters["append_to_response"],
                    )
                    respondJson(
                        """
                        {
                          "id": 777,
                          "name": "Meridian",
                          "networks": [{"id": 49, "name": "HBO"}],
                          "episode_run_time": [58],
                          "content_ratings": {
                            "results": [
                              {"iso_3166_1": "DE", "rating": "16"},
                              {"iso_3166_1": "US", "rating": "TV-MA"}
                            ]
                          },
                          "videos": {
                            "results": [
                              {"id": "v_bts", "key": "yt_bts", "name": "Inside Episode 1", "site": "YouTube", "type": "Behind the Scenes", "official": true},
                              {"id": "v_tr", "key": "yt_tr", "name": "Official Trailer", "site": "YouTube", "type": "Trailer", "official": true},
                              {"id": "v_tr_dup", "key": "yt_tr", "name": "Official Trailer Dup", "site": "YouTube", "type": "Trailer", "official": true},
                              {"id": "v_vimeo", "key": "vm_1", "name": "Vimeo Clip", "site": "Vimeo", "type": "Clip", "official": true}
                            ]
                          }
                        }
                        """.trimIndent(),
                    )
                }
                "/3/tv/777/season/1" -> respondJson(
                    """
                    {
                      "id": 100,
                      "name": "Season 1",
                      "season_number": 1,
                      "episodes": [
                        {"id": 1, "episode_number": 1, "season_number": 1, "name": "Ep 1", "overview": "First episode synopsis."},
                        {"id": 2, "episode_number": 2, "season_number": 1, "name": "Ep 2", "overview": "   "}
                      ]
                    }
                    """.trimIndent(),
                )
                else -> respond("Not Found", HttpStatusCode.NotFound)
            }
        }

        val tv = client.getTvDetail("v3_key", 777L)
        assertEquals("HBO", tv.networks.first().name)
        assertEquals("TV-MA", TmdbDetailEnrichment.extractTvContentRating(tv.contentRatings))
        assertEquals(listOf("yt_tr", "yt_bts"), TmdbDetailEnrichment.extractExtraVideos(tv.videos).map { it.key })

        val season1 = client.getSeasonDetail("v3_key", 777L, 1)
        assertEquals("First episode synopsis.", TmdbDetailEnrichment.normalizeEpisodeOverview(season1.episodes[0].overview))
        assertEquals(
            TmdbDetailEnrichment.NO_EPISODE_DESCRIPTION,
            TmdbDetailEnrichment.normalizeEpisodeOverview(season1.episodes[1].overview),
        )
        assertEquals(2, requests.get())

        // Second call hits bounded in-memory seasonDetailCache
        client.getSeasonDetail("v3_key", 777L, 1)
        assertEquals(2, requests.get())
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

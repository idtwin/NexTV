package com.nextv.feature.home

import com.nextv.core.network.ETagCache
import com.nextv.core.network.NexTVHttpClientFactory
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.WatchProgressEntity
import com.nextv.data.metadata.TmdbApiClient
import com.nextv.feature.vod.nextHeroCarouselIndex
import com.nextv.feature.vod.shouldAutoAdvanceHeroCarousel
import com.nextv.player.PlaybackRequest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class HomeCuratedTheaterTest {

    private fun vodItem(
        id: Long,
        mediaType: String,
        title: String,
        key: String = "tmdb:$mediaType:$id",
        newEpisodeCount: Int = 0,
    ): HomeOnDemandItem = HomeOnDemandItem(
        key = key,
        tmdbId = id,
        mediaType = mediaType,
        title = title,
        mediaTypeLabel = if (mediaType == "tv") "SERIES" else "MOVIE",
        yearLabel = "2026",
        ratingLabel = "★ 8.0",
        posterUrl = null,
        backdropUrl = null,
        playbackRequest = PlaybackRequest.VodStream(
            mediaKey = key,
            title = title,
            streamUrl = "",
            mediaType = mediaType,
        ),
        newEpisodeCount = newEpisodeCount,
    )

    @Test
    fun blendedSpotlightAndTopTen_interleaveDedupeAndCapCorrectly() {
        val movies = (1L..8L).map { vodItem(it, "movie", "Movie $it") } +
            listOf(vodItem(1L, "movie", "Movie 1 Dup"))
        val shows = (101L..108L).map { vodItem(it, "tv", "Show $it") }

        val blended = buildBlendedTrendingItems(movies, shows, maxItems = 16)
        val spotlight = deriveSpotlightItems(blended)
        val topTen = deriveTopTenItems(blended)

        assertEquals(6, spotlight.size)
        assertEquals(10, topTen.size)
        assertEquals(
            listOf("Movie 1", "Show 101", "Movie 2", "Show 102", "Movie 3", "Show 103"),
            spotlight.map { it.title },
        )
        assertEquals(10, topTen.map { "${it.mediaType}:${it.tmdbId}" }.toSet().size)
    }

    @Test
    fun heroAutoAdvance_pausesOnFocusInactiveTabRailScrollOrOverlay_andWrapsCleanly() {
        assertTrue(
            shouldAutoAdvanceHeroCarousel(
                itemCount = 6,
                isTabActive = true,
                isRailFocused = false,
                isHeroFocused = false,
                isScrolledBelowHero = false,
                isOverlayOpen = false,
            ),
        )
        assertFalse(shouldAutoAdvanceHeroCarousel(1, true, false, false, false, false))
        assertFalse(shouldAutoAdvanceHeroCarousel(6, false, false, false, false, false))
        assertFalse(shouldAutoAdvanceHeroCarousel(6, true, true, false, false, false))
        assertFalse(shouldAutoAdvanceHeroCarousel(6, true, false, true, false, false))
        assertFalse(shouldAutoAdvanceHeroCarousel(6, true, false, false, true, false))
        assertFalse(shouldAutoAdvanceHeroCarousel(6, true, false, false, false, true))

        assertEquals(1, nextHeroCarouselIndex(0, 6, 1))
        assertEquals(0, nextHeroCarouselIndex(5, 6, 1))
        assertEquals(5, nextHeroCarouselIndex(0, 6, -1))
    }

    @Test
    fun quickJumpLiveChannels_prioritizesFavoritesThenRecentExcludesHiddenAndCapsAt12() {
        val channels = (1L..16L).map { id ->
            ChannelEntity(
                id = id,
                sourceId = 1L,
                externalId = "ext-$id",
                name = "Channel $id",
                streamUrl = "https://example.invalid/$id.m3u8",
                isFavorite = id in setOf(14L, 3L),
                isHidden = id == 14L || id == 5L,
                sortOrder = id.toInt(),
            )
        }

        val selected = selectQuickJumpLiveChannels(
            channels = channels,
            recentChannelIds = listOf(10L, 7L),
        )
        assertEquals(12, selected.size)
        // Channel 14 is hidden even though favorite -> excluded
        assertFalse(selected.any { it.id == 14L || it.id == 5L })
        // Favorite first, then recent order
        assertEquals(listOf(3L, 10L, 7L), selected.take(3).map { it.id })
        assertTrue(selectQuickJumpLiveChannels(emptyList()).isEmpty())
    }

    @Test
    fun newEpisodesFilter_excludesMoviesZeroCountsAndEpisodeBookmarks() {
        val watchlist = listOf(
            vodItem(1L, "movie", "Movie", key = "movie:1", newEpisodeCount = 5),
            vodItem(2L, "tv", "Zero Show", key = "tv:2", newEpisodeCount = 0),
            vodItem(3L, "tv", "Episode Bookmark", key = "tv:3:s1:e2", newEpisodeCount = 4),
            vodItem(4L, "tv", "Show Two New", key = "tv:4", newEpisodeCount = 2),
            vodItem(5L, "tv", "Show Six New", key = "tv:5", newEpisodeCount = 6),
        )
        val filtered = filterWatchlistNewEpisodes(watchlist)
        assertEquals(listOf("Show Six New", "Show Two New"), filtered.map { it.title })
    }

    @Test
    fun becauseYouWatched_seedsUpToTwoDistinctTitlesAndDeduplicatesResults() {
        val history = listOf(
            WatchProgressEntity("tv:42:s1:e5", "tv", "Signal", positionMs = 100L, durationMs = 1000L, updatedAtEpoch = 500L),
            WatchProgressEntity("tv:42:s1:e4", "tv", "Signal", positionMs = 100L, durationMs = 1000L, updatedAtEpoch = 400L),
            WatchProgressEntity("movie:99", "movie", "Horizon", positionMs = 100L, durationMs = 1000L, updatedAtEpoch = 300L),
            WatchProgressEntity("movie:77", "movie", "Oldest", positionMs = 100L, durationMs = 1000L, updatedAtEpoch = 100L),
        )
        val seeds = selectBecauseYouWatchedSeeds(history)
        assertEquals(listOf(42L to "tv", 99L to "movie"), seeds.map { it.tmdbId to it.mediaType })

        val candidates = listOf(
            vodItem(42L, "tv", "Signal Self"),
            vodItem(10L, "movie", "In Top 10"),
            vodItem(20L, "movie", "Unique Rec"),
            vodItem(20L, "movie", "Unique Rec Dup"),
        )
        val deduped = deduplicateBecauseYouWatchedItems(
            candidates = candidates,
            seedTmdbId = 42L,
            seedMediaType = "tv",
            excludedCanonicalKeys = setOf("movie:10"),
        )
        assertEquals(listOf("Unique Rec"), deduped.map { it.title })
    }

    @Test
    fun tmdbRecommendationsCached_hitsMovieAndTvEndpointsAndCachesResults() = runBlocking {
        val json = NexTVHttpClientFactory.createNexTVJson()
        val hits = AtomicInteger(0)
        val client = TmdbApiClient(
            baseUrl = "https://mock-tmdb.example.invalid/3",
            httpClient = NexTVHttpClientFactory.createHttpClient(
                engine = MockEngine { request ->
                    hits.incrementAndGet()
                    when (request.url.encodedPath) {
                        "/3/movie/10/recommendations" -> respond(
                            content = """{"page":1,"results":[{"id":11,"title":"Movie Rec"}]}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                        "/3/tv/20/recommendations" -> respond(
                            content = """{"page":1,"results":[{"id":21,"name":"TV Rec"}]}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                        else -> respond(content = "{}", status = HttpStatusCode.NotFound)
                    }
                },
                json = json,
            ),
            json = json,
            etagCache = ETagCache(),
        )

        val movieRecs1 = client.getRecommendationsCached("key", "movie", 10L)
        val movieRecs2 = client.getRecommendationsCached("key", "movie", 10L)
        val tvRecs1 = client.getRecommendationsCached("key", "tv", 20L)
        val tvRecs2 = client.getRecommendationsCached("key", "tv", 20L)

        assertEquals(listOf("Movie Rec"), movieRecs1.map { it.displayTitle })
        assertEquals("movie", movieRecs1.first().mediaType)
        assertEquals(movieRecs1, movieRecs2)
        assertEquals(listOf("TV Rec"), tvRecs1.map { it.displayTitle })
        assertEquals("tv", tvRecs1.first().mediaType)
        assertEquals(tvRecs1, tvRecs2)
        assertEquals(2, hits.get())
    }

    @Test
    fun curatedRowStackOrder_andEmptySetupStateGuard() {
        val cw = listOf(
            HomeContinueWatchingItem(
                mediaKey = "movie:1",
                title = "CW",
                subtitle = "Resume",
                mediaTypeLabel = "MOVIE",
                imageUrl = null,
                progressFraction = 0.5f,
                playbackRequest = PlaybackRequest.VodStream("movie:1", "CW", ""),
            ),
        )
        val live = listOf(
            HomeLiveChannelCard(
                channel = ChannelEntity(id = 1L, sourceId = 1L, externalId = "1", name = "Ch1", streamUrl = "https://x.invalid/1"),
                programTitle = "Show",
                programSubtitle = "Now",
                progressFraction = 0.2f,
                hasGuideData = true,
                playbackRequest = PlaybackRequest.LiveChannel(1L, "https://x.invalid/1", "Ch1"),
            ),
        )
        val top = listOf(vodItem(2L, "movie", "Top"))
        val newEp = listOf(vodItem(3L, "tv", "NewEp", key = "tv:3", newEpisodeCount = 2))
        val byw = listOf(HomeBecauseYouWatchedRow(9L, "movie", "Seed", listOf(vodItem(4L, "movie", "Rec"))))

        val rows = buildHomeCuratedShelfRows(cw, live, top, newEp, byw)
        assertEquals(
            listOf("home_cw", "home_live_channels", "home_top_10", "home_new_episodes", "home_byw:movie:9"),
            rows.map { it.rowKey },
        )
        assertTrue(shouldShowHomeEmptySetupState(false, false, false, false, false))
        assertFalse(shouldShowHomeEmptySetupState(true, false, false, false, false))
        assertFalse(shouldShowHomeEmptySetupState(false, true, false, false, false))
        assertFalse(shouldShowHomeEmptySetupState(false, false, true, false, false))
    }
}

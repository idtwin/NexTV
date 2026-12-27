package com.nextv.feature.home

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nextv.core.crypto.IptvMode
import com.nextv.core.crypto.PairingSubmission
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VaultSecrets
import com.nextv.core.network.ETagCache
import com.nextv.core.network.NexTVHttpClientFactory
import com.nextv.data.db.NexTVDatabase
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.EpgProgramEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.db.entity.SeriesEpisodeCacheEntity
import com.nextv.data.db.entity.WatchProgressEntity
import com.nextv.data.db.entity.WatchedItemEntity
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.data.metadata.TmdbApiClient
import com.nextv.data.metadata.WatchTrackingRepository
import com.nextv.feature.vod.HomeMediaFilter
import com.nextv.feature.vod.VodFilterState
import com.nextv.feature.vod.VodSortOption
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class HomeViewModelTest {

    private lateinit var database: NexTVDatabase

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room
            .inMemoryDatabaseBuilder(context, NexTVDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
    }

    @Test
    fun emptySources_exposesCleanEmptyStatesWithoutTmdbOrIptvData() = runBlocking {
        val vault = FakeHomeVaultRepository(VaultSecrets())
        val tmdbClient = createMockTmdbClient { respondJson("{}") }

        val viewModel = HomeViewModel(
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            watchProgressDao = database.watchProgressDao(),
            vaultRepository = vault,
            tmdbApiClient = tmdbClient,
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { Instant.parse("2026-12-18T10:15:00Z").toEpochMilli() },
        )

        val state = withTimeout(5_000L) {
            viewModel.uiState.first { it.epgPreview.slotLabels.size == 3 }
        }

        assertFalse(state.isIptvConfigured)
        assertFalse(state.hasTmdbKey)
        assertNull(state.liveHero)
        assertNull(state.streamingHero)
        assertTrue(state.nowOnAirChannels.isEmpty())
        assertTrue(state.onDemandItems.isEmpty())
        // Empty watch_progress keeps TRENDING_RECOMMENDED as Row #1
        assertEquals(
            listOf(
                HomeRowType.TRENDING_RECOMMENDED,
                HomeRowType.LIVE_IPTV,
                HomeRowType.EPG_PREVIEW,
            ),
            state.rowOrder,
        )
        assertTrue(state.watchlistItems.isEmpty())
        assertFalse(HomeRowType.MY_WATCHLIST in state.rowOrder)
        assertTrue(state.epgPreview.rows.isEmpty())
    }

    @Test
    fun myWatchlist_isHiddenWhenEmpty_andPositionedBetweenContinueWatchingAndTrending() = runBlocking {
        val nowMs = Instant.parse("2026-12-18T10:15:00Z").toEpochMilli()
        val vault = FakeHomeVaultRepository(VaultSecrets())
        val tmdbClient = createMockTmdbClient { respondJson("{}") }

        database.watchProgressDao().upsert(
            WatchProgressEntity(
                mediaKey = "movie:10",
                mediaType = "movie",
                title = "In Progress Film",
                positionMs = 600_000L,
                durationMs = 3_600_000L,
                updatedAtEpoch = nowMs,
            ),
        )

        val viewModel = HomeViewModel(
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            watchProgressDao = database.watchProgressDao(),
            vaultRepository = vault,
            tmdbApiClient = tmdbClient,
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { nowMs },
            vodFavoriteDao = database.vodFavoriteDao(),
        )

        val emptyWatchlistState = withTimeout(5_000L) {
            viewModel.uiState.first { it.continueWatchingItems.size == 1 }
        }
        assertTrue(emptyWatchlistState.watchlistItems.isEmpty())
        assertFalse(HomeRowType.MY_WATCHLIST in emptyWatchlistState.rowOrder)

        val savedItem = HomeOnDemandItem(
            key = "movie:777",
            tmdbId = 777L,
            mediaType = "movie",
            title = "Saved Feature",
            mediaTypeLabel = "MOVIE",
            yearLabel = "2026",
            ratingLabel = "★ 8.2",
            posterUrl = "https://image.tmdb.org/t/p/w500/saved.jpg",
            backdropUrl = "https://image.tmdb.org/t/p/w1280/saved_bg.jpg",
            playbackRequest = com.nextv.player.PlaybackRequest.VodStream(
                mediaKey = "movie:777",
                title = "Saved Feature",
                streamUrl = "",
                mediaType = "movie",
            ),
            rawRating = 8.2,
        )

        viewModel.toggleWatchlist(savedItem)
        val populatedState = withTimeout(5_000L) {
            viewModel.uiState.first { it.watchlistItems.size == 1 }
        }
        assertEquals(
            listOf(
                HomeRowType.CONTINUE_WATCHING,
                HomeRowType.MY_WATCHLIST,
                HomeRowType.TRENDING_RECOMMENDED,
                HomeRowType.LIVE_IPTV,
                HomeRowType.EPG_PREVIEW,
            ),
            populatedState.rowOrder,
        )
        assertEquals("Saved Feature", populatedState.watchlistItems.first().title)

        viewModel.toggleWatchlist(savedItem)
        val clearedState = withTimeout(5_000L) {
            viewModel.uiState.first { it.watchlistItems.isEmpty() }
        }
        assertFalse(HomeRowType.MY_WATCHLIST in clearedState.rowOrder)
    }

    @Test
    fun continueWatching_isRowOneWhenInProgressAndSurfacesNewEpisodeCounts() = runBlocking {
        val nowMs = Instant.parse("2026-12-18T10:15:00Z").toEpochMilli()
        val vault = FakeHomeVaultRepository(VaultSecrets())
        val tmdbClient = createMockTmdbClient { respondJson("{}") }
        val watchRepo = WatchTrackingRepository(
            watchedItemDao = database.watchedItemDao(),
            seriesEpisodeCacheDao = database.seriesEpisodeCacheDao(),
            vodFavoriteDao = database.vodFavoriteDao(),
            watchProgressDao = database.watchProgressDao(),
            tmdbApiClient = tmdbClient,
            vaultRepository = vault,
            nowProvider = { nowMs },
            todayIsoDateProvider = { "2026-12-18" },
            ioDispatcher = Dispatchers.Unconfined,
        )

        database.watchProgressDao().upsert(
            WatchProgressEntity(
                mediaKey = "tv:456:s1:e2",
                mediaType = "tv",
                title = "Deep Signal",
                positionMs = 1_200_000L,
                durationMs = 2_400_000L,
                updatedAtEpoch = nowMs,
            ),
        )
        database.watchedItemDao().upsert(
            WatchedItemEntity(
                mediaKey = "tv:456:s1:e1",
                tmdbId = 456,
                mediaType = "tv",
                seasonNumber = 1,
                episodeNumber = 1,
                watchedAtEpoch = nowMs,
            ),
        )
        database.seriesEpisodeCacheDao().upsert(
            SeriesEpisodeCacheEntity(
                tmdbId = 456,
                totalAiredEpisodes = 5,
                latestSeasonNumber = 1,
                latestEpisodeNumber = 5,
                lastSyncedEpoch = nowMs,
            ),
        )

        val viewModel = HomeViewModel(
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            watchProgressDao = database.watchProgressDao(),
            vaultRepository = vault,
            tmdbApiClient = tmdbClient,
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { nowMs },
            vodFavoriteDao = database.vodFavoriteDao(),
            watchTrackingRepository = watchRepo,
        )

        val state = withTimeout(5_000L) {
            viewModel.uiState.first {
                it.continueWatchingItems.isNotEmpty() &&
                    it.continueWatchingItems.first().newEpisodeCount == 4
            }
        }

        assertEquals(HomeRowType.CONTINUE_WATCHING, state.rowOrder.first())
        assertEquals("S1 E2 • 20m left", state.continueWatchingItems.first().subtitle)
        assertEquals(4, state.continueWatchingItems.first().newEpisodeCount)
    }

    @Test
    fun continueWatchingCaptionAndRemove_preservesWatchedItemsAndUpdatesRowOne() = runBlocking {
        assertEquals(
            "Resume • 42m left",
            HomeViewModel.formatContinueWatchingCaption(
                mediaKey = "movie:550",
                mediaType = "movie",
                positionMs = 18 * 60_000L,
                durationMs = 60 * 60_000L,
            ),
        )
        assertEquals(
            "Resume",
            HomeViewModel.formatContinueWatchingCaption(
                mediaKey = "movie:550",
                mediaType = "movie",
                positionMs = 18 * 60_000L,
                durationMs = 0L,
            ),
        )
        assertEquals(
            "S1 E4 • 18m left",
            HomeViewModel.formatContinueWatchingCaption(
                mediaKey = "tv:456:s1:e4",
                mediaType = "tv",
                positionMs = 22 * 60_000L,
                durationMs = 40 * 60_000L,
            ),
        )
        assertEquals(
            "S1 E4",
            HomeViewModel.formatContinueWatchingCaption(
                mediaKey = "tv:456:s1:e4",
                mediaType = "tv",
                positionMs = 22 * 60_000L,
                durationMs = 0L,
            ),
        )

        val nowMs = Instant.parse("2026-12-18T10:15:00Z").toEpochMilli()
        val vault = FakeHomeVaultRepository(VaultSecrets())
        val tmdbClient = createMockTmdbClient { respondJson("{}") }

        database.watchProgressDao().upsert(
            WatchProgressEntity(
                mediaKey = "movie:550",
                mediaType = "movie",
                title = "Horizon Film",
                positionMs = 18 * 60_000L,
                durationMs = 60 * 60_000L,
                updatedAtEpoch = nowMs,
            ),
        )
        database.watchedItemDao().upsert(
            WatchedItemEntity(
                mediaKey = "movie:999",
                tmdbId = 999,
                mediaType = "movie",
                watchedAtEpoch = nowMs,
            ),
        )

        val viewModel = HomeViewModel(
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            watchProgressDao = database.watchProgressDao(),
            vaultRepository = vault,
            tmdbApiClient = tmdbClient,
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { nowMs },
        )

        val loaded = withTimeout(5_000L) {
            viewModel.uiState.first { it.continueWatchingItems.size == 1 }
        }
        assertEquals("Resume • 42m left", loaded.continueWatchingItems.first().subtitle)
        assertEquals(550, loaded.continueWatchingItems.first().tmdbId)

        viewModel.removeFromContinueWatching("movie:550")
        val afterRemove = withTimeout(5_000L) {
            viewModel.uiState.first { it.continueWatchingItems.isEmpty() }
        }
        assertTrue(afterRemove.continueWatchingItems.isEmpty())
        // watched_items must remain untouched
        assertNotNull(database.watchedItemDao().getByMediaKey("movie:999"))
    }

    @Test
    fun populatedSources_loadsLiveHeroTmdbOnDemandAndEpgPreview() = runBlocking {
        val nowMs = Instant.parse("2026-12-18T10:15:00Z").toEpochMilli()
        val vault = FakeHomeVaultRepository(
            VaultSecrets(
                activeIptvMode = IptvMode.XTREAM,
                serverUrl = "https://portal.example.invalid",
                username = "demo",
                tmdbApiKey = "mock_tmdb_v3_key",
                realDebridToken = "mock_rd_token",
            ),
        )

        val sourceId = database.iptvSourceDao().insert(
            IptvSourceEntity(
                name = "Mock Xtream",
                type = "XTREAM",
                serverUrl = "https://portal.example.invalid",
                createdAtEpoch = 1_700_000_000L,
            ),
        )
        database.channelDao().insertAll(
            listOf(
                ChannelEntity(
                    sourceId = sourceId,
                    externalId = "ch-1",
                    epgChannelId = "epg.one",
                    name = "Regular Channel",
                    streamUrl = "https://portal.example.invalid/live/1.m3u8",
                    isFavorite = false,
                    sortOrder = 1,
                ),
                ChannelEntity(
                    sourceId = sourceId,
                    externalId = "ch-2",
                    epgChannelId = "epg.fav",
                    name = "Favorite Cinema",
                    streamUrl = "https://portal.example.invalid/live/2.m3u8",
                    isFavorite = true,
                    sortOrder = 2,
                ),
            ),
        )
        database.epgProgramDao().insertAll(
            listOf(
                EpgProgramEntity(
                    epgChannelId = "epg.fav",
                    title = "Live Documentary",
                    description = "Deep space exploration",
                    startEpoch = Instant.parse("2026-12-18T10:00:00Z").toEpochMilli(),
                    endEpoch = Instant.parse("2026-12-18T11:00:00Z").toEpochMilli(),
                ),
            ),
        )
        database.watchProgressDao().upsert(
            WatchProgressEntity(
                mediaKey = "tmdb:movie:550",
                mediaType = "movie",
                title = "Resumed Feature Film",
                posterUrl = "https://image.tmdb.org/t/p/w500/poster.jpg",
                positionMs = 1_500_000L,
                durationMs = 6_000_000L,
                updatedAtEpoch = nowMs,
            ),
        )

        val tmdbRequestCount = AtomicInteger(0)
        val tmdbClient = createMockTmdbClient { request ->
            tmdbRequestCount.incrementAndGet()
            when (request.url.encodedPath) {
                "/3/trending/movie/week" -> respondJson(
                    """
                    {
                      "page": 1,
                      "results": [
                        {
                          "id": 101,
                          "title": "Orbital Horizon",
                          "release_date": "2026-08-14",
                          "vote_average": 8.4,
                          "poster_path": "/orbital.jpg",
                          "backdrop_path": "/orbital_bg.jpg"
                        }
                      ]
                    }
                    """.trimIndent(),
                )
                "/3/trending/tv/week" -> respondJson(
                    """
                    {
                      "page": 1,
                      "results": [
                        {
                          "id": 202,
                          "name": "Night Shift",
                          "first_air_date": "2026-05-01",
                          "vote_average": 7.9,
                          "poster_path": "/shift.jpg"
                        }
                      ]
                    }
                    """.trimIndent(),
                )
                else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
            }
        }

        val viewModel = HomeViewModel(
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            watchProgressDao = database.watchProgressDao(),
            vaultRepository = vault,
            tmdbApiClient = tmdbClient,
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { nowMs },
        )

        val state = withTimeout(5_000L) {
            viewModel.uiState.first {
                it.liveHero != null &&
                    it.streamingHero is HomeStreamingHero.ContinueWatching &&
                    it.onDemandItems.size == 2 &&
                    it.epgPreview.rows.size == 2
            }
        }

        // Favorite channel is promoted to LIVE NOW hero card
        val liveHero = state.liveHero
        assertNotNull(liveHero)
        assertEquals("Favorite Cinema", liveHero?.channel?.name)
        assertEquals("Live Documentary", liveHero?.programTitle)

        // Most recent watch_progress populates STREAMING NOW hero
        val streamingHero = state.streamingHero as HomeStreamingHero.ContinueWatching
        assertEquals("Resumed Feature Film", streamingHero.title)
        assertEquals(0.25f, streamingHero.progressFraction, 0.01f)

        // TMDB On-Demand cards use honest media type / year / rating labels
        assertEquals(listOf("MOVIE", "SERIES"), state.onDemandItems.map { it.mediaTypeLabel })
        assertEquals("★ 8.4", state.onDemandItems[0].ratingLabel)
        assertEquals("2026", state.onDemandItems[0].yearLabel)
        assertEquals(2, tmdbRequestCount.get())

        // EPG preview strip contains 3 half-hour slots + live documentary entry
        assertEquals(3, state.epgPreview.slotLabels.size)
        assertEquals("Live Documentary", state.epgPreview.rows.first().cells.first().programTitle)
    }

    @Test
    fun spotlightSelection_watchlistToggle_andFilterBrowse_workCorrectly() = runBlocking {
        val nowMs = Instant.parse("2026-12-18T10:15:00Z").toEpochMilli()
        val vault = FakeHomeVaultRepository(VaultSecrets(tmdbApiKey = "mock_tmdb_v3_key"))

        val requestedPaths = mutableListOf<String>()
        val tmdbClient = createMockTmdbClient { request ->
            requestedPaths.add(request.url.encodedPath)
            when (request.url.encodedPath) {
                "/3/trending/movie/week" -> respondJson(
                    """
                    {
                      "page": 1,
                      "results": [
                        {
                          "id": 101,
                          "title": "Orbital Horizon",
                          "overview": "Sci-fi voyage.",
                          "release_date": "2026-08-14",
                          "vote_average": 8.4,
                          "genre_ids": [878, 12],
                          "poster_path": "/orbital.jpg",
                          "backdrop_path": "/orbital_bg.jpg"
                        }
                      ]
                    }
                    """.trimIndent(),
                )
                "/3/trending/tv/week" -> respondJson(
                    """
                    {
                      "page": 1,
                      "results": [
                        {
                          "id": 202,
                          "name": "Night Shift",
                          "overview": "Late-night drama.",
                          "first_air_date": "2026-05-01",
                          "vote_average": 7.9,
                          "genre_ids": [18],
                          "poster_path": "/shift.jpg"
                        }
                      ]
                    }
                    """.trimIndent(),
                )
                "/3/discover/movie" -> {
                    assertEquals("878", request.url.parameters["with_genres"])
                    assertEquals("7.0", request.url.parameters["vote_average.gte"])
                    respondJson(
                        """
                        {
                          "page": 1,
                          "results": [
                            {
                              "id": 303,
                              "title": "Starbound",
                              "overview": "Filtered sci-fi movie.",
                              "release_date": "2026-11-02",
                              "vote_average": 8.9,
                              "genre_ids": [878],
                              "poster_path": "/starbound.jpg",
                              "backdrop_path": "/starbound_bg.jpg"
                            }
                          ]
                        }
                        """.trimIndent(),
                    )
                }
                else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
            }
        }

        val viewModel = HomeViewModel(
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            watchProgressDao = database.watchProgressDao(),
            vaultRepository = vault,
            tmdbApiClient = tmdbClient,
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { nowMs },
            vodFavoriteDao = database.vodFavoriteDao(),
        )

        val initialState = withTimeout(5_000L) {
            viewModel.uiState.first { it.onDemandItems.size == 2 }
        }
        assertEquals("Orbital Horizon", initialState.spotlightItem?.title)
        assertEquals(listOf("Sci-Fi", "Adventure"), initialState.spotlightItem?.genreNames)

        // Switching spotlight updates hero item reactively
        val seriesItem = initialState.onDemandItems[1]
        viewModel.selectSpotlight(seriesItem.key)
        val spotlightState = withTimeout(5_000L) {
            viewModel.uiState.first { it.spotlightItem?.key == seriesItem.key }
        }
        assertEquals("Night Shift", spotlightState.spotlightItem?.title)

        // Toggle watchlist persists and removes in Room VodFavoriteDao
        viewModel.toggleWatchlist(seriesItem)
        val savedState = withTimeout(5_000L) {
            viewModel.uiState.first { seriesItem.favoriteKey in it.favoriteVodKeys }
        }
        assertTrue(seriesItem.favoriteKey in savedState.favoriteVodKeys)

        viewModel.toggleWatchlist(seriesItem)
        val removedState = withTimeout(5_000L) {
            viewModel.uiState.first { seriesItem.favoriteKey !in it.favoriteVodKeys }
        }
        assertFalse(seriesItem.favoriteKey in removedState.favoriteVodKeys)

        // Applying Movie + Sci-Fi + 7.0+ filter queries only /discover/movie
        requestedPaths.clear()
        viewModel.applyFilter(
            VodFilterState(
                sort = VodSortOption.TOP_RATED,
                mediaFilter = HomeMediaFilter.MOVIES,
                genreLabel = "Sci-Fi",
                minRating = 7.0,
            ),
        )
        val filteredState = withTimeout(5_000L) {
            viewModel.uiState.first { it.onDemandItems.singleOrNull()?.tmdbId == 303L }
        }
        assertEquals(listOf("/3/discover/movie"), requestedPaths)
        assertEquals("Starbound", filteredState.spotlightItem?.title)
        assertEquals("Movies • Top Rated • Sci-Fi • ★ 7.0+", filteredState.filterState.summaryLabel(true))
    }

    private fun createMockTmdbClient(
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

    private class FakeHomeVaultRepository(
        initialSecrets: VaultSecrets,
    ) : VaultRepository {
        private val secretsFlow = MutableStateFlow(initialSecrets)
        private val prefsFlow = MutableStateFlow(PlaybackPrefs())

        override val secrets: Flow<VaultSecrets> = secretsFlow
        override val playbackPrefs: Flow<PlaybackPrefs> = prefsFlow

        override suspend fun currentSecrets(): VaultSecrets = secretsFlow.value

        override suspend fun applyPairingUpdate(submission: PairingSubmission) = Unit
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
        override suspend fun updatePlaybackPrefs(transform: (PlaybackPrefs) -> PlaybackPrefs) = Unit
    }
}

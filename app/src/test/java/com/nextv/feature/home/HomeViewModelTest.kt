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
import com.nextv.data.db.entity.VodFavoriteEntity
import com.nextv.data.db.entity.WatchProgressEntity
import com.nextv.data.db.entity.WatchedItemEntity
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.data.metadata.TmdbApiClient
import com.nextv.data.metadata.WatchTrackingRepository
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
    fun emptySources_exposesCleanEmptyStateAndZeroRows() = runBlocking {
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
            viewModel.uiState.first()
        }

        assertFalse(state.isIptvConfigured)
        assertFalse(state.hasTmdbKey)
        assertTrue(state.spotlightItems.isEmpty())
        assertTrue(state.quickJumpLiveChannels.isEmpty())
        assertTrue(state.topTenItems.isEmpty())
        assertTrue(state.newEpisodeItems.isEmpty())
        assertTrue(state.becauseYouWatchedRows.isEmpty())
        assertTrue(state.rowOrder.isEmpty())
        assertTrue(
            shouldShowHomeEmptySetupState(
                hasTmdbKey = state.hasTmdbKey,
                isIptvConfigured = state.isIptvConfigured,
                hasQuickJumpLiveChannels = state.quickJumpLiveChannels.isNotEmpty(),
                hasSpotlightItems = state.spotlightItems.isNotEmpty(),
                hasContinueWatching = state.continueWatchingItems.isNotEmpty(),
            ),
        )
    }

    @Test
    fun newEpisodesRow_replacesFullWatchlistDump_andHidesWhenNoNewEpisodes() = runBlocking {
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

        // Saved movie (must NOT appear in New Episodes)
        database.vodFavoriteDao().upsert(
            VodFavoriteEntity(
                mediaKey = "movie:777",
                tmdbId = 777L,
                mediaType = "movie",
                title = "Saved Feature",
                addedAtEpoch = nowMs,
            ),
        )
        // Saved series with 0 new episodes (must NOT appear in New Episodes)
        database.vodFavoriteDao().upsert(
            VodFavoriteEntity(
                mediaKey = "tv:111",
                tmdbId = 111L,
                mediaType = "tv",
                title = "Caught Up Show",
                addedAtEpoch = nowMs,
            ),
        )
        // Saved series with 3 new episodes (MUST appear in New Episodes)
        database.vodFavoriteDao().upsert(
            VodFavoriteEntity(
                mediaKey = "tv:222",
                tmdbId = 222L,
                mediaType = "tv",
                title = "Fresh Episodes Show",
                addedAtEpoch = nowMs,
            ),
        )
        database.seriesEpisodeCacheDao().upsert(
            SeriesEpisodeCacheEntity(
                tmdbId = 222,
                totalAiredEpisodes = 3,
                latestSeasonNumber = 1,
                latestEpisodeNumber = 3,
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
            viewModel.uiState.first { it.newEpisodeItems.size == 1 }
        }
        assertEquals(listOf("Fresh Episodes Show"), state.newEpisodeItems.map { it.title })
        assertEquals(3, state.newEpisodeItems.first().newEpisodeCount)
        assertEquals(listOf(HomeRowType.NEW_EPISODES), state.rowOrder)

        // Removing the show hides New Episodes row cleanly
        viewModel.toggleWatchlist(state.newEpisodeItems.first())
        val cleared = withTimeout(5_000L) {
            viewModel.uiState.first { it.newEpisodeItems.isEmpty() }
        }
        assertFalse(HomeRowType.NEW_EPISODES in cleared.rowOrder)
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
        assertNotNull(database.watchedItemDao().getByMediaKey("movie:999"))
    }

    @Test
    fun populatedSources_buildsCuratedTheaterRowOrderAndEnrichesLiveEpgAndByw() = runBlocking {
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
                "/3/movie/550/recommendations" -> respondJson(
                    """
                    {
                      "page": 1,
                      "results": [
                        {
                          "id": 101,
                          "title": "Orbital Horizon",
                          "poster_path": "/orbital.jpg"
                        },
                        {
                          "id": 909,
                          "title": "Quiet Orbit",
                          "release_date": "2026-02-01",
                          "vote_average": 7.8,
                          "poster_path": "/quiet.jpg"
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
                it.continueWatchingItems.isNotEmpty() &&
                    it.quickJumpLiveChannels.size == 2 &&
                    it.topTenItems.size == 2 &&
                    it.becauseYouWatchedRows.size == 1
            }
        }

        assertEquals(
            listOf(
                HomeRowType.CONTINUE_WATCHING,
                HomeRowType.QUICK_JUMP_LIVE,
                HomeRowType.TOP_TEN,
                HomeRowType.BECAUSE_YOU_WATCHED,
            ),
            state.rowOrder,
        )
        // Favorite channel promoted first with Now Playing EPG title
        assertEquals("Favorite Cinema", state.quickJumpLiveChannels.first().channel.name)
        assertEquals("Live Documentary", state.quickJumpLiveChannels.first().programTitle)
        // Blended Trending Spotlight & Top 10
        assertEquals(listOf("MOVIE", "SERIES"), state.topTenItems.map { it.mediaTypeLabel })
        assertEquals("Orbital Horizon", state.spotlightItems.first().title)
        // BYW deduplicates Orbital Horizon (already in Top 10) and keeps Quiet Orbit
        assertEquals("Because You Watched Resumed Feature Film", state.becauseYouWatchedRows.first().headerTitle)
        assertEquals(listOf("Quiet Orbit"), state.becauseYouWatchedRows.first().items.map { it.title })
        assertTrue(tmdbRequestCount.get() >= 3)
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

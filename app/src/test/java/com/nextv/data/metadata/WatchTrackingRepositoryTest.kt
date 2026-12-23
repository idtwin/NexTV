package com.nextv.data.metadata

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nextv.core.crypto.PairingSubmission
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VaultSecrets
import com.nextv.core.network.ETagCache
import com.nextv.core.network.NexTVHttpClientFactory
import com.nextv.data.db.NexTVDatabase
import com.nextv.data.db.entity.VodFavoriteEntity
import com.nextv.data.db.entity.WatchProgressEntity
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WatchTrackingRepositoryTest {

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
    fun recordCompletedPlayback_marksMovieAndEpisodeWatchedAndClearsProgress() = runBlocking {
        val repo = createRepo(
            vault = FakeVault(VaultSecrets()),
            nowMs = { 1_700_000_000_000L },
            tmdbHandler = { respond("Not Found", HttpStatusCode.NotFound) },
        )

        database.watchProgressDao().upsert(
            WatchProgressEntity(
                mediaKey = "movie:123",
                mediaType = "movie",
                title = "Sample Film",
                positionMs = 5_500_000L,
                durationMs = 6_000_000L,
                updatedAtEpoch = 1_700_000_000_000L,
            ),
        )
        database.watchProgressDao().upsert(
            WatchProgressEntity(
                mediaKey = "tv:456:s1:e2",
                mediaType = "tv",
                title = "Sample Show",
                positionMs = 2_800_000L,
                durationMs = 3_000_000L,
                updatedAtEpoch = 1_700_000_000_000L,
            ),
        )

        repo.recordCompletedPlayback(mediaKey = "movie:123", mediaType = "movie")
        repo.recordCompletedPlayback(mediaKey = "tv:456:s1:e2", mediaType = "tv")

        val watchedKeys = repo.observeWatchedKeys().first()
        assertTrue("movie:123" in watchedKeys)
        assertTrue("tv:456:s1:e2" in watchedKeys)
        assertNull(database.watchProgressDao().getByMediaKey("movie:123"))
        assertNull(database.watchProgressDao().getByMediaKey("tv:456:s1:e2"))

        // Manual toggle off & season batch mark
        assertFalse(repo.toggleMovieWatched(123))
        assertFalse("movie:123" in repo.observeWatchedKeys().first())

        repo.markSeasonWatched(tmdbId = 456, season = 1, episodeNumbers = listOf(1, 2, 3))
        val epKeys = repo.observeWatchedEpisodeKeysForSeries(456).first()
        assertEquals(setOf("tv:456:s1:e1", "tv:456:s1:e2", "tv:456:s1:e3"), epKeys)
    }

    @Test
    fun refreshSeriesEpisodeCounts_ignoresSpecialsAndUnairedEpisodesAndRespects6hTtl() = runBlocking {
        var nowMs = 1_700_000_000_000L
        val requestCount = AtomicInteger(0)

        val repo = createRepo(
            vault = FakeVault(VaultSecrets(tmdbApiKey = "mock_tmdb_key")),
            nowMs = { nowMs },
            todayIso = { "2026-12-23" },
            tmdbHandler = { request ->
                requestCount.incrementAndGet()
                assertEquals("/3/tv/777", request.url.encodedPath)
                respondJson(
                    """
                    {
                      "id": 777,
                      "name": "Orbital Station",
                      "number_of_seasons": 3,
                      "number_of_episodes": 24,
                      "last_episode_to_air": {
                        "id": 9001,
                        "name": "Midseason Finale",
                        "season_number": 2,
                        "episode_number": 4,
                        "air_date": "2026-12-20"
                      },
                      "seasons": [
                        {"id": 1, "season_number": 0, "episode_count": 5, "air_date": "2024-01-01"},
                        {"id": 2, "season_number": 1, "episode_count": 8, "air_date": "2025-01-10"},
                        {"id": 3, "season_number": 2, "episode_count": 10, "air_date": "2026-11-01"},
                        {"id": 4, "season_number": 3, "episode_count": 6, "air_date": "2027-05-01"}
                      ]
                    }
                    """.trimIndent(),
                )
            },
        )

        database.vodFavoriteDao().upsert(
            VodFavoriteEntity(
                mediaKey = "tv:777",
                tmdbId = 777L,
                mediaType = "tv",
                title = "Orbital Station",
                addedAtEpoch = nowMs,
            ),
        )
        // Mark 3 aired episodes watched (and 1 Season 0 special which should be ignored by counter)
        repo.markSeasonWatched(tmdbId = 777, season = 1, episodeNumbers = listOf(1, 2, 3))

        repo.refreshSeriesEpisodeCounts(listOf(777))
        assertEquals(1, requestCount.get())

        // Aired total = Season 1 (8) + Season 2 aired (4) = 12 (ignores Season 0 specials & future eps/seasons)
        val counts = repo.observeUnwatchedEpisodeCounts().first()
        assertEquals(9, counts[777])

        // Within 6h TTL -> no additional network call
        nowMs += WatchTrackingRepository.CACHE_TTL_MS - 1_000L
        repo.refreshSeriesEpisodeCounts(listOf(777))
        assertEquals(1, requestCount.get())

        // Past 6h TTL -> refreshes
        nowMs += 2_000L
        repo.refreshSeriesEpisodeCounts(listOf(777))
        assertEquals(2, requestCount.get())
    }

    @Test
    fun refreshSeriesEpisodeCounts_skipsNetworkWhenTmdbKeyBlank() = runBlocking {
        val requestCount = AtomicInteger(0)
        val repo = createRepo(
            vault = FakeVault(VaultSecrets(tmdbApiKey = "")),
            nowMs = { 1_700_000_000_000L },
            tmdbHandler = {
                requestCount.incrementAndGet()
                respondJson("{}")
            },
        )
        repo.refreshSeriesEpisodeCounts(listOf(777))
        assertEquals(0, requestCount.get())
    }

    private fun createRepo(
        vault: VaultRepository,
        nowMs: () -> Long,
        todayIso: () -> String = { "2026-12-23" },
        tmdbHandler: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(
            io.ktor.client.request.HttpRequestData,
        ) -> io.ktor.client.request.HttpResponseData,
    ): WatchTrackingRepository {
        val json = NexTVHttpClientFactory.createNexTVJson()
        val http = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { req -> tmdbHandler(req) },
            json = json,
        )
        val tmdb = TmdbApiClient(
            baseUrl = "https://mock-tmdb.example.invalid/3",
            httpClient = http,
            json = json,
            etagCache = ETagCache(),
        )
        return WatchTrackingRepository(
            watchedItemDao = database.watchedItemDao(),
            seriesEpisodeCacheDao = database.seriesEpisodeCacheDao(),
            vodFavoriteDao = database.vodFavoriteDao(),
            watchProgressDao = database.watchProgressDao(),
            tmdbApiClient = tmdb,
            vaultRepository = vault,
            nowProvider = nowMs,
            todayIsoDateProvider = todayIso,
            ioDispatcher = Dispatchers.Unconfined,
        )
    }

    private fun io.ktor.client.engine.mock.MockRequestHandleScope.respondJson(body: String) =
        respond(
            content = body,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
        )

    private class FakeVault(initial: VaultSecrets) : VaultRepository {
        private val flow = MutableStateFlow(initial)
        override val secrets: Flow<VaultSecrets> = flow
        override val playbackPrefs: Flow<PlaybackPrefs> = MutableStateFlow(PlaybackPrefs())
        override suspend fun currentSecrets(): VaultSecrets = flow.value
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

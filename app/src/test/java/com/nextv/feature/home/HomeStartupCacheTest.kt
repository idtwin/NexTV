package com.nextv.feature.home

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
import com.nextv.data.cache.CachedVodCard
import com.nextv.data.cache.HomeCatalogSnapshot
import com.nextv.data.cache.StartupConfigFingerprint
import com.nextv.data.cache.StartupSnapshotCache
import com.nextv.data.cache.WarmTabStateStore
import com.nextv.data.db.NexTVDatabase
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.data.metadata.TmdbApiClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class HomeStartupCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: NexTVDatabase
    private val json = NexTVHttpClientFactory.createNexTVJson()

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

    private fun seedDiskSnapshot(
        cache: StartupSnapshotCache,
        secrets: VaultSecrets,
        cachedAtMs: Long,
        title: String = "Cached Horizon",
        id: Long = 101L,
    ) {
        val fp = StartupConfigFingerprint.fromSecrets(secrets)
        cache.writeHomeCatalog(
            snapshot = HomeCatalogSnapshot(
                items = listOf(
                    CachedVodCard(
                        tmdbId = id,
                        mediaType = "movie",
                        title = title,
                        yearLabel = "2026",
                        ratingLabel = "★ 8.0",
                        rawRating = 8.0,
                        overview = "Cached overview.",
                    ),
                ),
                topMovieOverview = "Cached overview.",
            ),
            configFingerprint = fp,
            cachedAtEpochMs = cachedAtMs,
        )
    }

    @Test
    fun freshDiskSnapshot_emitsImmediatelyAndSkipsNetwork() = runBlocking {
        val now = AtomicLong(1_700_000_000_000L)
        val secrets = VaultSecrets(tmdbApiKey = "mock_key_fresh")
        val cache = StartupSnapshotCache(File(tempFolder.root, "snaps"), json, now::get)
        val warmStore = WarmTabStateStore()
        seedDiskSnapshot(cache, secrets, cachedAtMs = now.get() - (5L * 60L * 1_000L))

        val requests = AtomicInteger(0)
        val tmdbClient = createMockTmdbClient {
            requests.incrementAndGet()
            respondJson("""{"page":1,"results":[]}""")
        }

        val vm = HomeViewModel(
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            watchProgressDao = database.watchProgressDao(),
            vaultRepository = FakeVault(secrets),
            tmdbApiClient = tmdbClient,
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = now::get,
            startupSnapshotCache = cache,
            warmTabStateStore = warmStore,
        )

        val state = withTimeout(5_000L) {
            vm.uiState.first { it.onDemandItems.isNotEmpty() }
        }
        assertEquals("Cached Horizon", state.onDemandItems.first().title)
        assertFalse(state.isTmdbLoading)
        assertNull(state.tmdbError)
        assertEquals(0, requests.get())
    }

    @Test
    fun staleSnapshot_emitsCachedBeforeNetworkCompletes_andMergesQuietlyPreservingFocus() = runBlocking {
        val now = AtomicLong(1_700_000_000_000L)
        val secrets = VaultSecrets(tmdbApiKey = "mock_key_stale")
        val cache = StartupSnapshotCache(File(tempFolder.root, "snaps"), json, now::get)
        val warmStore = WarmTabStateStore()
        seedDiskSnapshot(
            cache = cache,
            secrets = secrets,
            cachedAtMs = now.get() - HomeViewModel.HOME_REFRESH_TTL_MS - 1_000L,
            title = "Cached Horizon",
            id = 101L,
        )

        val networkGate = CompletableDeferred<Unit>()
        val requests = AtomicInteger(0)
        val tmdbClient = createMockTmdbClient { request ->
            requests.incrementAndGet()
            networkGate.await()
            when (request.url.encodedPath) {
                "/3/trending/movie/week" -> respondJson(
                    """{"page":1,"results":[{"id":101,"title":"Cached Horizon","release_date":"2026-01-01","vote_average":8.5},{"id":202,"title":"Fresh Film","release_date":"2026-05-01","vote_average":7.9}]}""",
                )
                "/3/trending/tv/week" -> respondJson("""{"page":1,"results":[]}""")
                else -> respond(content = "{}", status = HttpStatusCode.OK)
            }
        }

        val vm = HomeViewModel(
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            watchProgressDao = database.watchProgressDao(),
            vaultRepository = FakeVault(secrets),
            tmdbApiClient = tmdbClient,
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = now::get,
            startupSnapshotCache = cache,
            warmTabStateStore = warmStore,
        )

        // Cached content arrives immediately while networkGate is still locked
        val initial = withTimeout(5_000L) {
            vm.uiState.first { it.onDemandItems.isNotEmpty() }
        }
        assertEquals(listOf("Cached Horizon"), initial.onDemandItems.map { it.title })
        assertFalse(initial.isTmdbLoading)
        vm.selectSpotlight("tmdb:movie:101")

        // Release quiet background refresh
        networkGate.complete(Unit)
        val refreshed = withTimeout(5_000L) {
            vm.uiState.first { it.onDemandItems.size == 2 }
        }
        assertEquals("Cached Horizon", refreshed.spotlightItem?.title)
        assertFalse(refreshed.isTmdbLoading)
        assertTrue(requests.get() >= 2)
    }

    @Test
    fun staleBackgroundRefreshFailure_keepsCachedRowsSilently() = runBlocking {
        val now = AtomicLong(1_700_000_000_000L)
        val secrets = VaultSecrets(tmdbApiKey = "mock_key_offline")
        val cache = StartupSnapshotCache(File(tempFolder.root, "snaps"), json, now::get)
        val warmStore = WarmTabStateStore()
        seedDiskSnapshot(
            cache = cache,
            secrets = secrets,
            cachedAtMs = now.get() - HomeViewModel.HOME_REFRESH_TTL_MS - 5_000L,
            title = "Offline Survivor",
        )

        val tmdbClient = createMockTmdbClient {
            respond(content = "Server error", status = HttpStatusCode.InternalServerError)
        }

        val vm = HomeViewModel(
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            watchProgressDao = database.watchProgressDao(),
            vaultRepository = FakeVault(secrets),
            tmdbApiClient = tmdbClient,
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = now::get,
            startupSnapshotCache = cache,
            warmTabStateStore = warmStore,
        )

        val state = withTimeout(5_000L) {
            vm.uiState.first { it.onDemandItems.isNotEmpty() }
        }
        assertEquals("Offline Survivor", state.onDemandItems.first().title)
        assertNull(state.tmdbError)
        assertFalse(state.isTmdbLoading)
    }

    @Test
    fun warmStore_hydratesSecondViewModelImmediatelyAndInvalidatesOnKeyChange() = runBlocking {
        val now = AtomicLong(1_700_000_000_000L)
        val secrets = VaultSecrets(tmdbApiKey = "key_one")
        val warmStore = WarmTabStateStore()
        val vault = FakeVault(secrets)
        val requests = AtomicInteger(0)

        val tmdbClient = createMockTmdbClient { request ->
            requests.incrementAndGet()
            when (request.url.encodedPath) {
                "/3/trending/movie/week" -> respondJson(
                    """{"page":1,"results":[{"id":55,"title":"Warm Title","release_date":"2026-01-01","vote_average":8.1}]}""",
                )
                "/3/trending/tv/week" -> respondJson("""{"page":1,"results":[]}""")
                else -> respondJson("""{"page":1,"results":[]}""")
            }
        }

        val vm1 = HomeViewModel(
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            watchProgressDao = database.watchProgressDao(),
            vaultRepository = vault,
            tmdbApiClient = tmdbClient,
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = now::get,
            warmTabStateStore = warmStore,
        )
        withTimeout(5_000L) { vm1.uiState.first { it.onDemandItems.isNotEmpty() } }
        val countAfterFirst = requests.get()

        // Second ViewModel sharing warmStore emits cached title with zero extra network calls
        val vm2 = HomeViewModel(
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            watchProgressDao = database.watchProgressDao(),
            vaultRepository = vault,
            tmdbApiClient = tmdbClient,
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = now::get,
            warmTabStateStore = warmStore,
        )
        assertEquals("Warm Title", vm2.uiState.value.onDemandItems.first().title)
        assertEquals(countAfterFirst, requests.get())

        // Changing TMDB key invalidates fingerprint and triggers fresh fetch
        vault.setSecrets(VaultSecrets(tmdbApiKey = "key_two"))
        withTimeout(5_000L) {
            vm2.uiState.first { it.onDemandItems.isNotEmpty() && requests.get() > countAfterFirst }
        }
        assertTrue(requests.get() > countAfterFirst)
    }

    @Test
    fun legacySnapshotWithoutCuratedFields_deserializesAndDerivesSpotlightAndTopTen() = runBlocking {
        val now = AtomicLong(1_700_000_000_000L)
        val secrets = VaultSecrets(tmdbApiKey = "mock_key_legacy")
        val fp = StartupConfigFingerprint.fromSecrets(secrets)
        val snapsDir = File(tempFolder.root, "legacy_snaps").apply { mkdirs() }
        File(snapsDir, "${StartupSnapshotCache.KEY_HOME_CATALOG}.json").writeText(
            """
            {
              "schemaVersion": 1,
              "cachedAtEpochMs": ${now.get() - 60_000L},
              "configFingerprint": "$fp",
              "payload": {
                "items": [
                  {"tmdbId": 10, "mediaType": "movie", "title": "Legacy One", "yearLabel": "2026"},
                  {"tmdbId": 20, "mediaType": "tv", "title": "Legacy Show", "yearLabel": "2025"}
                ],
                "topMovieOverview": "Legacy overview."
              }
            }
            """.trimIndent(),
            Charsets.UTF_8,
        )

        val cache = StartupSnapshotCache(snapsDir, json, now::get)
        val requests = AtomicInteger(0)
        val tmdbClient = createMockTmdbClient {
            requests.incrementAndGet()
            respondJson("""{"page":1,"results":[]}""")
        }

        val vm = HomeViewModel(
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            watchProgressDao = database.watchProgressDao(),
            vaultRepository = FakeVault(secrets),
            tmdbApiClient = tmdbClient,
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = now::get,
            startupSnapshotCache = cache,
            warmTabStateStore = WarmTabStateStore(),
        )

        val state = withTimeout(5_000L) {
            vm.uiState.first { it.topTenItems.size == 2 }
        }
        assertEquals(listOf("Legacy One", "Legacy Show"), state.spotlightItems.map { it.title })
        assertEquals(listOf("Legacy One", "Legacy Show"), state.topTenItems.map { it.title })
        assertEquals(0, requests.get())
    }

    @Test
    fun curatedSnapshot_roundTripsBywAndClearLogos_withZeroNetworkWhenFresh() = runBlocking {
        val now = AtomicLong(1_700_000_000_000L)
        val secrets = VaultSecrets(tmdbApiKey = "mock_key_curated")
        val fp = StartupConfigFingerprint.fromSecrets(secrets)
        val cache = StartupSnapshotCache(File(tempFolder.root, "curated_snaps"), json, now::get)
        cache.writeHomeCatalog(
            snapshot = HomeCatalogSnapshot(
                items = listOf(CachedVodCard(tmdbId = 1L, mediaType = "movie", title = "Top Film")),
                spotlightItems = listOf(CachedVodCard(tmdbId = 1L, mediaType = "movie", title = "Top Film")),
                topTenItems = listOf(CachedVodCard(tmdbId = 1L, mediaType = "movie", title = "Top Film")),
                becauseYouWatchedRows = listOf(
                    com.nextv.data.cache.CachedBecauseYouWatchedRow(
                        seedTmdbId = 55L,
                        seedMediaType = "movie",
                        seedTitle = "Seed Film",
                        items = listOf(CachedVodCard(tmdbId = 77L, mediaType = "movie", title = "Rec Film")),
                    ),
                ),
                clearLogosByKey = mapOf("tmdb:movie:1" to "https://image.tmdb.org/t/p/w500/logo.png"),
            ),
            configFingerprint = fp,
            cachedAtEpochMs = now.get() - 60_000L,
        )

        database.watchProgressDao().upsert(
            com.nextv.data.db.entity.WatchProgressEntity(
                mediaKey = "movie:55",
                mediaType = "movie",
                title = "Seed Film",
                positionMs = 100_000L,
                durationMs = 3_600_000L,
                updatedAtEpoch = now.get(),
                isCompleted = true,
            ),
        )

        val requests = AtomicInteger(0)
        val tmdbClient = createMockTmdbClient {
            requests.incrementAndGet()
            respondJson("""{"page":1,"results":[]}""")
        }

        val vm = HomeViewModel(
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            watchProgressDao = database.watchProgressDao(),
            vaultRepository = FakeVault(secrets),
            tmdbApiClient = tmdbClient,
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = now::get,
            startupSnapshotCache = cache,
            warmTabStateStore = WarmTabStateStore(),
        )

        val state = withTimeout(5_000L) {
            vm.uiState.first { it.becauseYouWatchedRows.isNotEmpty() && it.topTenItems.isNotEmpty() }
        }
        assertEquals("https://image.tmdb.org/t/p/w500/logo.png", state.heroClearLogos["tmdb:movie:1"])
        assertEquals("Because You Watched Seed Film", state.becauseYouWatchedRows.first().headerTitle)
        assertEquals("Rec Film", state.becauseYouWatchedRows.first().items.first().title)
        assertEquals(0, requests.get())
    }

    private fun createMockTmdbClient(
        handler: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(
            io.ktor.client.request.HttpRequestData,
        ) -> io.ktor.client.request.HttpResponseData,
    ): TmdbApiClient {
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

    private class FakeVault(initial: VaultSecrets) : VaultRepository {
        private val secretsFlow = MutableStateFlow(initial)
        private val prefsFlow = MutableStateFlow(PlaybackPrefs())
        fun setSecrets(next: VaultSecrets) { secretsFlow.value = next }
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

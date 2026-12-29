package com.nextv.feature.vod

import android.app.Application
import com.nextv.core.crypto.PairingSubmission
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VaultSecrets
import com.nextv.core.network.ETagCache
import com.nextv.core.network.NexTVHttpClientFactory
import com.nextv.data.cache.CachedVodCard
import com.nextv.data.cache.CachedVodShelf
import com.nextv.data.cache.StartupConfigFingerprint
import com.nextv.data.cache.StartupSnapshotCache
import com.nextv.data.cache.VodHubSnapshot
import com.nextv.data.cache.WarmTabStateStore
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
class VodBrowseStartupCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json = NexTVHttpClientFactory.createNexTVJson()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun shelfRefreshTtl_distinguishesFastAndSlowShelves() {
        assertEquals(VOD_FAST_SHELF_TTL_MS, vodShelfRefreshTtlMs(VodSubcategory.MOVIE_TRENDING))
        assertEquals(VOD_FAST_SHELF_TTL_MS, vodShelfRefreshTtlMs(VodSubcategory.MOVIE_NEW_RELEASES))
        assertEquals(VOD_FAST_SHELF_TTL_MS, vodShelfRefreshTtlMs(VodSubcategory.SERIES_TRENDING))
        assertEquals(VOD_FAST_SHELF_TTL_MS, vodShelfRefreshTtlMs(VodSubcategory.SERIES_AIRING_TODAY))

        assertEquals(VOD_SLOW_SHELF_TTL_MS, vodShelfRefreshTtlMs(VodSubcategory.MOVIE_COMEDY))
        assertEquals(VOD_SLOW_SHELF_TTL_MS, vodShelfRefreshTtlMs(VodSubcategory.MOVIE_TOP_RATED))
        assertEquals(VOD_SLOW_SHELF_TTL_MS, vodShelfRefreshTtlMs(VodSubcategory.SERIES_DRAMA))
        assertEquals(VOD_SLOW_SHELF_TTL_MS, vodShelfRefreshTtlMs(VodSubcategory.SERIES_LIMITED))
    }

    @Test
    fun moviesAndSeries_hydrateFromDiskBeforeNetwork_andSkipWhenFresh() = runBlocking {
        val now = AtomicLong(1_700_000_000_000L)
        val secrets = VaultSecrets(tmdbApiKey = "mock_vod_key")
        val fp = StartupConfigFingerprint.fromSecrets(secrets)
        val cache = StartupSnapshotCache(File(tempFolder.root, "snaps"), json, now::get)
        val warmStore = WarmTabStateStore()

        cache.writeVodHub(
            kind = VodCatalogKind.MOVIES,
            snapshot = VodHubSnapshot(
                kindName = "MOVIES",
                sourceKey = "tmdb",
                shelves = listOf(
                    CachedVodShelf(
                        subcategoryName = VodSubcategory.MOVIE_TRENDING.name,
                        cachedAtEpochMs = now.get() - 60_000L,
                        items = listOf(CachedVodCard(10L, "movie", "Cached Movie")),
                        totalResults = 40,
                        totalPages = 2,
                    ),
                ),
            ),
            configFingerprint = fp,
            cachedAtEpochMs = now.get() - 60_000L,
        )
        cache.writeVodHub(
            kind = VodCatalogKind.SERIES,
            snapshot = VodHubSnapshot(
                kindName = "SERIES",
                sourceKey = "tmdb",
                shelves = listOf(
                    CachedVodShelf(
                        subcategoryName = VodSubcategory.SERIES_TRENDING.name,
                        cachedAtEpochMs = now.get() - 60_000L,
                        items = listOf(CachedVodCard(20L, "tv", "Cached Series")),
                        totalResults = 40,
                        totalPages = 2,
                    ),
                ),
            ),
            configFingerprint = fp,
            cachedAtEpochMs = now.get() - 60_000L,
        )

        val requests = AtomicInteger(0)
        val tmdbClient = createMockTmdbClient {
            requests.incrementAndGet()
            respondJson("""{"page":1,"total_pages":2,"results":[]}""")
        }

        val moviesVm = VodBrowseViewModel(
            tmdbApiClient = tmdbClient,
            vaultRepository = FakeVault(secrets),
            nowProvider = now::get,
            startupSnapshotCache = cache,
            warmTabStateStore = warmStore,
        )
        moviesVm.initialize(VodCatalogKind.MOVIES)
        val moviesState = withTimeout(5_000L) {
            moviesVm.uiState.first { it.shelves.firstOrNull()?.items?.isNotEmpty() == true }
        }
        assertEquals("Cached Movie", moviesState.shelves.first().items.first().title)
        assertFalse(moviesState.isLoading)
        assertTrue(moviesState.canBrowse)

        val seriesVm = VodBrowseViewModel(
            tmdbApiClient = tmdbClient,
            vaultRepository = FakeVault(secrets),
            nowProvider = now::get,
            startupSnapshotCache = cache,
            warmTabStateStore = warmStore,
        )
        seriesVm.initialize(VodCatalogKind.SERIES)
        val seriesState = withTimeout(5_000L) {
            seriesVm.uiState.first { it.shelves.firstOrNull()?.items?.isNotEmpty() == true }
        }
        assertEquals("Cached Series", seriesState.shelves.first().items.first().title)
        assertFalse(seriesState.isLoading)
        assertEquals(0, requests.get())
    }

    @Test
    fun backgroundRefresh_preservesPaginatedPageTwoItems_andOfflineErrorsAreSilent() = runBlocking {
        val now = AtomicLong(1_700_000_000_000L)
        val secrets = VaultSecrets(tmdbApiKey = "mock_paging_key")
        val cache = StartupSnapshotCache(File(tempFolder.root, "snaps"), json, now::get)
        val warmStore = WarmTabStateStore()
        val failRefresh = CompletableDeferred<Boolean>()
        val page1Version = AtomicInteger(1)

        val tmdbClient = createMockTmdbClient { request ->
            val page = request.url.parameters["page"]?.toIntOrNull() ?: 1
            if (page == 1 && page1Version.get() == 2) {
                if (failRefresh.await()) {
                    return@createMockTmdbClient respond(
                        content = "offline",
                        status = HttpStatusCode.ServiceUnavailable,
                    )
                }
                respondJson(
                    """{"page":1,"total_pages":3,"results":[{"id":1,"title":"Movie 1 Refreshed"},{"id":99,"title":"New Release 99"}]}""",
                )
            } else if (page == 1) {
                respondJson(
                    """{"page":1,"total_pages":3,"results":[{"id":1,"title":"Movie 1"},{"id":2,"title":"Movie 2"}]}""",
                )
            } else {
                respondJson(
                    """{"page":2,"total_pages":3,"results":[{"id":21,"title":"Page 2 Movie 21"},{"id":22,"title":"Page 2 Movie 22"}]}""",
                )
            }
        }

        val vm = VodBrowseViewModel(
            tmdbApiClient = tmdbClient,
            vaultRepository = FakeVault(secrets),
            nowProvider = now::get,
            startupSnapshotCache = cache,
            warmTabStateStore = warmStore,
        )
        vm.initialize(VodCatalogKind.MOVIES)
        withTimeout(5_000L) {
            vm.uiState.first { it.shelves.first().items.size == 2 }
        }

        // Paginate shelf 0 to page 2 and remember focus on page 2 card
        vm.loadNextPageForShelf(VodSubcategory.MOVIE_TRENDING)
        val pagedState = withTimeout(5_000L) {
            vm.uiState.first { it.shelves.first().items.size == 4 }
        }
        val pageTwoItem = pagedState.shelves.first().items.last()
        vm.rememberFocusedShelfItem(VodSubcategory.MOVIE_TRENDING, pageTwoItem)

        // Advance clock past fast TTL (30m) and run quiet background refresh
        now.addAndGet(VOD_FAST_SHELF_TTL_MS + 1_000L)
        page1Version.set(2)
        failRefresh.complete(false)
        vm.ensureShelvesLoadedAround(0)

        val mergedState = withTimeout(5_000L) {
            vm.uiState.first { state ->
                state.shelves.first().items.any { it.tmdbId == 99L }
            }
        }
        val trendingShelf = mergedState.shelves.first()
        // Page 2+ items MUST survive quiet background refresh
        assertTrue(trendingShelf.items.any { it.tmdbId == 21L })
        assertTrue(trendingShelf.items.any { it.tmdbId == 22L })
        assertEquals(2, trendingShelf.pagination.currentPage)
        assertEquals(pageTwoItem.mediaKey, trendingShelf.lastFocusedMediaKey)
        assertNull(trendingShelf.errorMessage)

        // Zero-reload tab switch: new VM sharing warmStore restores synchronously on initialize()
        val vmRevisit = VodBrowseViewModel(
            tmdbApiClient = tmdbClient,
            vaultRepository = FakeVault(secrets),
            nowProvider = now::get,
            startupSnapshotCache = cache,
            warmTabStateStore = warmStore,
        )
        vmRevisit.initialize(VodCatalogKind.MOVIES)
        val instantState = vmRevisit.uiState.value
        assertFalse(instantState.isLoading)
        assertTrue(instantState.canBrowse)
        assertEquals(pageTwoItem.mediaKey, instantState.lastFocusedMediaKey)
        assertTrue(instantState.shelves.first().items.any { it.tmdbId == 22L })

        // Verify offline safety: failing quiet refresh keeps items & errorMessage == null
        now.addAndGet(VOD_FAST_SHELF_TTL_MS + 1_000L)
        val failingClient = createMockTmdbClient {
            respond(content = "offline", status = HttpStatusCode.ServiceUnavailable)
        }
        val offlineVm = VodBrowseViewModel(
            tmdbApiClient = failingClient,
            vaultRepository = FakeVault(secrets),
            nowProvider = now::get,
            startupSnapshotCache = cache,
            warmTabStateStore = warmStore,
        )
        offlineVm.initialize(VodCatalogKind.MOVIES)
        val offlineState = withTimeout(5_000L) {
            offlineVm.uiState.first { it.shelves.first().items.isNotEmpty() }
        }
        assertNull(offlineState.errorMessage)
        assertNull(offlineState.shelves.first().errorMessage)
        assertTrue(offlineState.shelves.first().items.any { it.tmdbId == 22L })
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

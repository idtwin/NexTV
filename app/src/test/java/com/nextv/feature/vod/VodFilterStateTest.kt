package com.nextv.feature.vod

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
import com.nextv.data.addons.AddonRepository
import com.nextv.data.addons.StremioAddonClient
import com.nextv.data.db.NexTVDatabase
import com.nextv.data.db.entity.AddonEntity
import com.nextv.data.metadata.SeasonalCollection
import com.nextv.data.metadata.TmdbApiClient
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class VodFilterStateTest {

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
    fun filterState_multiGenreToggle_seasonalCollection_andResetWorkCleanly() {
        val initial = VodFilterState()
        assertTrue(initial.isDefault)
        assertEquals(0, initial.activeFilterCount(includeMediaFilter = false))

        val withGenres = initial
            .withToggledGenre("Sci-Fi")
            .withToggledGenre("Adventure")
            .copy(seasonalCollection = SeasonalCollection.WINTER_HOLIDAY)

        assertFalse(withGenres.isDefault)
        assertEquals(setOf("Sci-Fi", "Adventure"), withGenres.effectiveGenres)
        assertEquals(listOf(878, 12), withGenres.selectedGenreIds(isSeries = false))
        assertEquals(2, withGenres.activeFilterCount(includeMediaFilter = false))
        assertTrue(withGenres.summaryLabel(false).contains("Winter Classics • Holiday"))
        assertTrue(withGenres.summaryLabel(false).contains("Sci-Fi + Adventure"))

        val toggledOff = withGenres.withToggledGenre("Sci-Fi")
        assertEquals(setOf("Adventure"), toggledOff.effectiveGenres)
        assertEquals("Adventure", toggledOff.genreLabel)

        val cleared = VodFilterState()
        assertTrue(cleared.isDefault)
        assertTrue(cleared.effectiveGenres.isEmpty())
    }

    @Test
    fun previewDraftCount_stremioCatalogSwitching_andImdbFallbackResolution() = runBlocking {
        val json = NexTVHttpClientFactory.createNexTVJson()
        val addonHttpClient = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request ->
                when {
                    request.url.encodedPath.endsWith("/catalog/movie/holiday.json") -> respondJson(
                        """
                        {
                          "metas": [
                            {"id": "tt9000001", "type": "movie", "name": "Stremio Matched Film", "releaseInfo": "2024", "imdbRating": "8.1"},
                            {"id": "custom:unmatched", "type": "movie", "name": "Stremio Only Film", "releaseInfo": "2023", "imdbRating": "7.4"}
                          ]
                        }
                        """.trimIndent(),
                    )
                    else -> respond("Not Found", HttpStatusCode.NotFound)
                }
            },
            json = json,
        )
        val addonClient = StremioAddonClient(addonHttpClient, json)
        val addonRepository = AddonRepository(
            addonDao = database.addonDao(),
            addonClient = addonClient,
            json = json,
        )
        database.addonDao().upsert(
            AddonEntity(
                id = "addon-1",
                name = "Holiday Addon",
                manifestUrl = "https://mock-addon.example.invalid/manifest.json",
                version = "1.0.0",
                isEnabled = true,
                priority = 0,
                resourcesJson = """["catalog","meta","stream"]""",
                catalogsJson = """[{"type":"movie","id":"holiday","name":"Holiday Picks","extra":[{"name":"genre","options":["Family","Comedy"]},{"name":"search"}]}]""",
                installedAtEpoch = 1_000L,
            ),
        )

        val tmdbHttpClient = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/3/trending/movie/week" -> respondJson(
                        """{"page":1,"results":[{"id":1,"title":"Trending Film"}],"total_pages":10,"total_results":1420}""",
                    )
                    "/3/discover/movie" -> {
                        assertEquals("207317", request.url.parameters["with_keywords"])
                        respondJson(
                            """{"page":1,"results":[{"id":2,"title":"Winter Classic"}],"total_pages":4,"total_results":64}""",
                        )
                    }
                    "/3/find/tt9000001" -> respondJson(
                        """{"movie_results":[{"id":777,"title":"Stremio Matched Film"}],"tv_results":[]}""",
                    )
                    else -> respond("Not Found", HttpStatusCode.NotFound)
                }
            },
            json = json,
        )
        val tmdbClient = TmdbApiClient(
            baseUrl = "https://mock-tmdb.example.invalid/3",
            httpClient = tmdbHttpClient,
            json = json,
            etagCache = ETagCache(),
        )

        val viewModel = VodBrowseViewModel(
            tmdbApiClient = tmdbClient,
            vaultRepository = FakeVault(VaultSecrets(tmdbApiKey = "mock_v3")),
            vodFavoriteDao = database.vodFavoriteDao(),
            watchProgressDao = database.watchProgressDao(),
            addonRepository = addonRepository,
            previewDebounceMs = 0L,
        )

        viewModel.initialize(VodCatalogKind.MOVIES)
        val initial = withTimeout(5_000L) {
            viewModel.uiState.first { it.totalResults == 1420 && it.stremioCatalogs.isNotEmpty() }
        }
        assertEquals(1, initial.stremioCatalogs.size)
        assertEquals("Holiday Addon • Holiday Picks", initial.stremioCatalogs.single().displayLabel)

        // Draft preview returns live total_results without replacing active grid yet
        val winterDraft = VodFilterState(seasonalCollection = SeasonalCollection.WINTER_HOLIDAY)
        viewModel.previewDraftFilter(winterDraft)
        val previewed = withTimeout(5_000L) {
            viewModel.uiState.first { it.draftPreviewCount == 64 }
        }
        assertEquals("Trending Film", previewed.items.single().title)

        // Switch to Stremio catalog
        val stremioSource = VodCatalogSource.StremioCatalog(initial.stremioCatalogs.single())
        viewModel.applyFilter(VodFilterState(catalogSource = stremioSource))
        val stremioState = withTimeout(5_000L) {
            viewModel.uiState.first { it.items.size == 2 && it.items.first().stremioId == "tt9000001" }
        }
        assertEquals(2, stremioState.totalResults)

        // Matched IMDb item resolves to TMDB ID 777 via /find/
        viewModel.onPosterClicked(stremioState.items[0])
        val matchedNav = withTimeout(5_000L) {
            viewModel.uiState.first { it.pendingDetailNav != null }.pendingDetailNav!!
        }
        assertEquals(777L, matchedNav.tmdbId)
        assertNull(matchedNav.stremioId)
        viewModel.consumePendingDetailNav()

        // Non-IMDb item falls back cleanly to Stremio meta navigation
        viewModel.onPosterClicked(stremioState.items[1])
        val fallbackNav = withTimeout(5_000L) {
            viewModel.uiState.first { it.pendingDetailNav != null }.pendingDetailNav!!
        }
        assertEquals(0L, fallbackNav.tmdbId)
        assertEquals("custom:unmatched", fallbackNav.stremioId)
        assertEquals("addon-1", fallbackNav.stremioAddonId)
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

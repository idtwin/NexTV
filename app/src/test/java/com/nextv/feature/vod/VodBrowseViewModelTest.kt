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
import com.nextv.data.db.NexTVDatabase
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
class VodBrowseViewModelTest {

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
    fun filterState_summaryAndActiveCount_reflectConfiguredOptions() {
        val defaultFilter = VodFilterState()
        assertTrue(defaultFilter.isDefault)
        assertEquals(0, defaultFilter.activeFilterCount(includeMediaFilter = true))
        assertEquals("Trending", defaultFilter.summaryLabel(includeMediaFilter = false))

        val customFilter = VodFilterState(
            sort = VodSortOption.TOP_RATED,
            mediaFilter = HomeMediaFilter.SERIES,
            genreLabel = "Sci-Fi",
            minRating = 7.5,
        )
        assertFalse(customFilter.isDefault)
        assertEquals(4, customFilter.activeFilterCount(includeMediaFilter = true))
        assertEquals(3, customFilter.activeFilterCount(includeMediaFilter = false))
        assertEquals(
            "Top Rated • Sci-Fi • ★ 7.5+",
            customFilter.summaryLabel(includeMediaFilter = false),
        )
    }

    @Test
    fun moviesCatalog_appliesFilters_cachesResults_andTogglesWatchlist() = runBlocking {
        val requestCount = AtomicInteger(0)
        val tmdbClient = createMockTmdbClient { request ->
            requestCount.incrementAndGet()
            when (request.url.encodedPath) {
                "/3/trending/movie/week" -> respondJson(
                    """
                    {
                      "page": 1,
                      "results": [
                        {
                          "id": 11,
                          "title": "Dune Horizon",
                          "overview": "Desert epic.",
                          "release_date": "2025-03-01",
                          "vote_average": 8.5,
                          "genre_ids": [878, 12],
                          "poster_path": "/dune.jpg",
                          "backdrop_path": "/dune_bg.jpg"
                        }
                      ]
                    }
                    """.trimIndent(),
                )
                "/3/discover/movie" -> {
                    assertEquals("28", request.url.parameters["with_genres"])
                    assertEquals("8.0", request.url.parameters["vote_average.gte"])
                    respondJson(
                        """
                        {
                          "page": 1,
                          "results": [
                            {
                              "id": 22,
                              "title": "Kinetic Force",
                              "overview": "High-octane thriller.",
                              "release_date": "2026-06-15",
                              "vote_average": 8.2,
                              "genre_ids": [28, 53],
                              "poster_path": "/kinetic.jpg",
                              "backdrop_path": "/kinetic_bg.jpg"
                            }
                          ]
                        }
                        """.trimIndent(),
                    )
                }
                else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
            }
        }

        val viewModel = VodBrowseViewModel(
            tmdbApiClient = tmdbClient,
            vaultRepository = FakeVodVaultRepository(
                VaultSecrets(tmdbApiKey = "mock_v3", realDebridToken = "mock_rd"),
            ),
            vodFavoriteDao = database.vodFavoriteDao(),
            watchProgressDao = database.watchProgressDao(),
        )

        viewModel.initialize(VodCatalogKind.MOVIES)
        val initialState = withTimeout(5_000L) {
            viewModel.uiState.first { it.items.singleOrNull()?.tmdbId == 11L }
        }
        assertTrue(initialState.hasTmdbKey)
        assertTrue(initialState.hasRealDebridToken)
        assertEquals("Dune Horizon", initialState.focusedItem?.title)
        assertEquals(listOf("Sci-Fi", "Adventure"), initialState.focusedItem?.genreNames)
        assertEquals(1, requestCount.get())

        // Apply Action + 8.0+ filter
        viewModel.applyFilter(
            VodFilterState(
                sort = VodSortOption.TOP_RATED,
                genreLabel = "Action",
                minRating = 8.0,
            ),
        )
        val filteredState = withTimeout(5_000L) {
            viewModel.uiState.first { it.items.singleOrNull()?.tmdbId == 22L }
        }
        assertEquals("Kinetic Force", filteredState.focusedItem?.title)
        assertEquals(2, requestCount.get())

        // Toggle watchlist on filtered movie
        val targetItem = filteredState.items.single()
        viewModel.toggleWatchlist(targetItem)
        val favoritedState = withTimeout(5_000L) {
            viewModel.uiState.first { targetItem.mediaKey in it.favoriteKeys }
        }
        assertTrue(targetItem.mediaKey in favoritedState.favoriteKeys)

        // Reset filter hits page cache without an extra HTTP call
        viewModel.resetFilter()
        val resetState = withTimeout(5_000L) {
            viewModel.uiState.first { it.items.singleOrNull()?.tmdbId == 11L }
        }
        assertEquals("Dune Horizon", resetState.focusedItem?.title)
        assertEquals(2, requestCount.get())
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

    private class FakeVodVaultRepository(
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

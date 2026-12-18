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
import com.nextv.core.network.RateLimiter
import com.nextv.data.addons.AddonRepository
import com.nextv.data.addons.StremioAddonClient
import com.nextv.data.db.NexTVDatabase
import com.nextv.data.db.entity.AddonEntity
import com.nextv.data.debrid.RealDebridApiClient
import com.nextv.data.debrid.RealDebridResolver
import com.nextv.data.metadata.TmdbApiClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class VodDetailViewModelTest {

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
    fun movieDetail_extractsImdbTogglesWatchlistAndResolvesMagnetViaRealDebrid() = runBlocking {
        database.addonDao().upsert(
            AddonEntity(
                id = "addon-1",
                name = "Mock Addon One",
                manifestUrl = "https://addon1.example.invalid/manifest.json",
                version = "1.0.0",
                isEnabled = true,
                priority = 0,
                installedAtEpoch = 1_700_000_000L,
            ),
        )
        database.addonDao().upsert(
            AddonEntity(
                id = "addon-2",
                name = "Mock Addon Two",
                manifestUrl = "https://addon2.example.invalid/manifest.json",
                version = "1.0.0",
                isEnabled = true,
                priority = 1,
                installedAtEpoch = 1_700_000_001L,
            ),
        )

        val json = NexTVHttpClientFactory.createNexTVJson()
        val mockHttp = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request ->
                when (request.url.host) {
                    "mock-tmdb.example.invalid" -> when (request.url.encodedPath) {
                        "/3/movie/101" -> respondJson(
                            """
                            {
                              "id": 101,
                              "title": "Orbital Horizon",
                              "overview": "Crew ventures beyond the Kuiper Belt.",
                              "release_date": "2026-08-14",
                              "runtime": 124,
                              "vote_average": 8.4,
                              "poster_path": "/orbital.jpg",
                              "backdrop_path": "/orbital_bg.jpg",
                              "genres": [{"id": 1, "name": "Sci-Fi"}],
                              "external_ids": {"imdb_id": "tt7654321"}
                            }
                            """.trimIndent(),
                        )
                        else -> respond("Not Found", HttpStatusCode.NotFound)
                    }

                    "addon1.example.invalid" -> when (request.url.encodedPath) {
                        "/stream/movie/tt7654321.json" -> respondJson(
                            """
                            {
                              "streams": [
                                {
                                  "name": "MockDebrid\n4K",
                                  "description": "Orbital.Horizon.2026.2160p.HDR.HEVC.Atmos.mkv",
                                  "infoHash": "0123456789abcdef0123456789abcdef01234567",
                                  "fileIdx": 0
                                }
                              ]
                            }
                            """.trimIndent(),
                        )
                        else -> respond("Not Found", HttpStatusCode.NotFound)
                    }

                    "addon2.example.invalid" -> when (request.url.encodedPath) {
                        "/stream/movie/tt7654321.json" -> respondJson(
                            """
                            {
                              "streams": [
                                {
                                  "name": "DirectCDN 1080p",
                                  "url": "https://cdn.direct.example.invalid/orbital_1080p.mp4"
                                }
                              ]
                            }
                            """.trimIndent(),
                        )
                        else -> respond("Not Found", HttpStatusCode.NotFound)
                    }

                    "mock-rd.example.invalid" -> when {
                        request.url.encodedPath == "/rest/1.0/torrents/addMagnet" &&
                            request.method == HttpMethod.Post -> respondJson(
                            """{"id": "tor-101", "uri": "https://mock-rd.example.invalid/t/101"}""",
                        )

                        request.url.encodedPath == "/rest/1.0/torrents/info/tor-101" -> respondJson(
                            """
                            {
                              "id": "tor-101",
                              "filename": "Orbital.Horizon.2026.2160p.mkv",
                              "status": "downloaded",
                              "files": [{"id": 1, "path": "/Orbital.Horizon.2026.2160p.mkv", "bytes": 4200000000, "selected": 1}],
                              "links": ["https://mock-rd.example.invalid/d/hostlink1"]
                            }
                            """.trimIndent(),
                        )

                        request.url.encodedPath == "/rest/1.0/unrestrict/link" -> respondJson(
                            """
                            {
                              "id": "unr-1",
                              "filename": "Orbital.Horizon.2026.2160p.mkv",
                              "filesize": 4200000000,
                              "download": "https://cdn.debrid.example.invalid/orbital_4k.mkv"
                            }
                            """.trimIndent(),
                        )

                        else -> respond("Not Found", HttpStatusCode.NotFound)
                    }

                    else -> respond("Not Found", HttpStatusCode.NotFound)
                }
            },
            json = json,
        )

        val tmdbClient = TmdbApiClient(
            baseUrl = "https://mock-tmdb.example.invalid/3",
            httpClient = mockHttp,
            json = json,
            etagCache = ETagCache(),
        )
        val addonClient = StremioAddonClient(httpClient = mockHttp, json = json)
        val addonRepository = AddonRepository(
            addonDao = database.addonDao(),
            addonClient = addonClient,
            json = json,
        )
        val rdClient = RealDebridApiClient(
            baseUrl = "https://mock-rd.example.invalid/rest/1.0/",
            httpClient = mockHttp,
            json = json,
            rateLimiter = RateLimiter(maxRequests = 100),
            etagCache = ETagCache(),
        )
        val rdResolver = RealDebridResolver(
            apiClient = rdClient,
            pollDelayMillis = 0L,
            maxPollAttempts = 0,
            delayFn = {},
        )
        val vault = FakeVodVaultRepository(
            VaultSecrets(
                tmdbApiKey = "mock_tmdb_key",
                realDebridToken = "mock_rd_token",
            ),
        )

        val viewModel = VodDetailViewModel(
            tmdbId = 101L,
            rawMediaType = "movie",
            tmdbApiClient = tmdbClient,
            addonRepository = addonRepository,
            realDebridResolver = rdResolver,
            vaultRepository = vault,
            vodFavoriteDao = database.vodFavoriteDao(),
            addonDao = database.addonDao(),
        )

        val loaded = withTimeout(5_000L) {
            viewModel.uiState.first { it.detail != null && !it.isLoadingDetail }
        }
        assertEquals("Orbital Horizon", loaded.detail?.title)
        assertEquals("tt7654321", loaded.detail?.imdbId)
        assertEquals("2h 4m", loaded.detail?.durationOrSeasonsLabel)

        viewModel.toggleWatchlist()
        val savedState = withTimeout(5_000L) {
            viewModel.uiState.first { it.isInWatchlist }
        }
        assertTrue(savedState.isInWatchlist)
        assertEquals(1, database.vodFavoriteDao().getAll().first().size)

        viewModel.findStreamsPrimary()
        val pickerLoaded = withTimeout(5_000L) {
            viewModel.uiState.first { it.streamPicker.isOpen && !it.streamPicker.isLoadingStreams }
        }
        assertEquals(2, pickerLoaded.streamPicker.options.size)
        val magnetOption = pickerLoaded.streamPicker.options[0]
        assertEquals(StreamSourceKind.MAGNET_DEBRID, magnetOption.sourceKind)
        assertTrue(magnetOption.badges.containsAll(listOf("4K", "HDR", "HEVC", "Atmos")))
        assertEquals(StreamSourceKind.DIRECT_HTTPS, pickerLoaded.streamPicker.options[1].sourceKind)

        viewModel.selectStreamOption(0)
        val resolvedState = withTimeout(5_000L) {
            viewModel.uiState.first { it.pendingPlaybackRequest != null }
        }
        val playback = resolvedState.pendingPlaybackRequest
        assertNotNull(playback)
        assertEquals("movie:101", playback?.mediaKey)
        assertEquals("https://cdn.debrid.example.invalid/orbital_4k.mkv", playback?.streamUrl)
        assertFalse(resolvedState.streamPicker.isOpen)
    }

    @Test
    fun seriesDetail_loadsEpisodesAndQueriesEpisodeStreams() = runBlocking {
        database.addonDao().upsert(
            AddonEntity(
                id = "addon-series",
                name = "Series Addon",
                manifestUrl = "https://addon-series.example.invalid/manifest.json",
                version = "1.0.0",
                isEnabled = true,
                priority = 0,
                installedAtEpoch = 1_700_000_000L,
            ),
        )

        var requestedEpisodePath: String? = null
        val json = NexTVHttpClientFactory.createNexTVJson()
        val mockHttp = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request ->
                when (request.url.host) {
                    "mock-tmdb.example.invalid" -> when (request.url.encodedPath) {
                        "/3/tv/202" -> respondJson(
                            """
                            {
                              "id": 202,
                              "name": "Night Shift",
                              "overview": "Station stories.",
                              "first_air_date": "2026-05-01",
                              "number_of_seasons": 1,
                              "vote_average": 7.9,
                              "external_ids": {"imdb_id": "tt9988776"},
                              "seasons": [{"id": 10, "name": "Season 1", "season_number": 1, "episode_count": 2}]
                            }
                            """.trimIndent(),
                        )
                        "/3/tv/202/season/1" -> respondJson(
                            """
                            {
                              "id": 10,
                              "name": "Season 1",
                              "season_number": 1,
                              "episodes": [
                                {"id": 1001, "name": "Pilot", "episode_number": 1, "season_number": 1, "runtime": 45},
                                {"id": 1002, "name": "Second Watch", "episode_number": 2, "season_number": 1, "runtime": 48}
                              ]
                            }
                            """.trimIndent(),
                        )
                        else -> respond("Not Found", HttpStatusCode.NotFound)
                    }

                    "addon-series.example.invalid" -> {
                        requestedEpisodePath = request.url.encodedPath
                        respondJson(
                            """
                            {
                              "streams": [
                                {
                                  "name": "Series Direct 1080p",
                                  "url": "https://cdn.series.example.invalid/s01e02.mp4"
                                }
                              ]
                            }
                            """.trimIndent(),
                        )
                    }

                    else -> respond("Not Found", HttpStatusCode.NotFound)
                }
            },
            json = json,
        )

        val tmdbClient = TmdbApiClient("https://mock-tmdb.example.invalid/3", mockHttp, json, ETagCache())
        val addonClient = StremioAddonClient(mockHttp, json)
        val addonRepo = AddonRepository(database.addonDao(), addonClient, json)
        val rdClient = RealDebridApiClient("https://mock-rd.example.invalid/rest/1.0/", mockHttp, json, RateLimiter(100), ETagCache())
        val rdResolver = RealDebridResolver(rdClient, 0L, 0, {})
        val vault = FakeVodVaultRepository(VaultSecrets(tmdbApiKey = "mock_tmdb_key"))

        val viewModel = VodDetailViewModel(
            tmdbId = 202L,
            rawMediaType = "tv",
            tmdbApiClient = tmdbClient,
            addonRepository = addonRepo,
            realDebridResolver = rdResolver,
            vaultRepository = vault,
            vodFavoriteDao = database.vodFavoriteDao(),
            addonDao = database.addonDao(),
        )

        val loaded = withTimeout(5_000L) {
            viewModel.uiState.first { it.detail != null && it.episodes.size == 2 }
        }
        assertEquals("1 Season", loaded.detail?.durationOrSeasonsLabel)
        val episode2 = loaded.episodes[1]

        viewModel.findStreamsForEpisode(episode2)
        val picker = withTimeout(5_000L) {
            viewModel.uiState.first { it.streamPicker.isOpen && !it.streamPicker.isLoadingStreams }
        }
        assertEquals("/stream/series/tt9988776:1:2.json", requestedEpisodePath)
        assertEquals(1, picker.streamPicker.options.size)

        viewModel.selectStreamOption(0)
        val resolved = withTimeout(5_000L) {
            viewModel.uiState.first { it.pendingPlaybackRequest != null }
        }
        assertEquals("tv:202:s1:e2", resolved.pendingPlaybackRequest?.mediaKey)
        assertEquals("https://cdn.series.example.invalid/s01e02.mp4", resolved.pendingPlaybackRequest?.streamUrl)
        assertEquals(null, resolved.pendingPlaybackRequest?.nextEpisodeHint)

        viewModel.consumePlaybackRequest()
        val episode1 = loaded.episodes[0]
        viewModel.findStreamsForEpisode(episode1)
        val ep1Picker = withTimeout(5_000L) {
            viewModel.uiState.first { it.streamPicker.isOpen && !it.streamPicker.isLoadingStreams }
        }
        assertEquals(1, ep1Picker.streamPicker.options.size)
        viewModel.selectStreamOption(0)
        val ep1Resolved = withTimeout(5_000L) {
            viewModel.uiState.first { it.pendingPlaybackRequest != null }
        }
        val nextHint = ep1Resolved.pendingPlaybackRequest?.nextEpisodeHint
        assertNotNull(nextHint)
        assertEquals(202L, nextHint?.tmdbId)
        assertEquals("tt9988776", nextHint?.imdbId)
        assertEquals(1, nextHint?.seasonNumber)
        assertEquals(2, nextHint?.episodeNumber)
        assertEquals("Second Watch", nextHint?.episodeTitle)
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

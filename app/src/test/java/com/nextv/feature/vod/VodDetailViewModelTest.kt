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
import com.nextv.data.metadata.WatchTrackingRepository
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

    @Test
    fun seriesDetail_autoSelectsNextUnwatchedEpisodeAndSmartPlayLaunchesWithFallbacks() = runBlocking {
        database.addonDao().upsert(
            AddonEntity(
                id = "addon-smart",
                name = "Smart Mock Addon",
                manifestUrl = "https://addon-smart.example.invalid/manifest.json",
                version = "1.0.0",
                isEnabled = true,
                priority = 0,
                installedAtEpoch = 1_700_000_000L,
            ),
        )

        var requestedPath: String? = null
        val json = NexTVHttpClientFactory.createNexTVJson()
        val mockHttp = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request ->
                when (request.url.host) {
                    "mock-tmdb.example.invalid" -> when (request.url.encodedPath) {
                        "/3/tv/303" -> respondJson(
                            """
                            {
                              "id": 303,
                              "name": "Ranch Chronicle",
                              "overview": "Family saga.",
                              "first_air_date": "2018-06-20",
                              "number_of_seasons": 1,
                              "vote_average": 8.3,
                              "external_ids": {"imdb_id": "tt4236770"},
                              "seasons": [{"id": 30, "name": "Season 1", "season_number": 1, "episode_count": 3}]
                            }
                            """.trimIndent(),
                        )
                        "/3/tv/303/season/1" -> respondJson(
                            """
                            {
                              "id": 30,
                              "name": "Season 1",
                              "season_number": 1,
                              "episodes": [
                                {"id": 3001, "name": "Daybreak", "episode_number": 1, "season_number": 1, "runtime": 93},
                                {"id": 3002, "name": "Kill the Messenger", "episode_number": 2, "season_number": 1, "runtime": 55},
                                {"id": 3003, "name": "No Good Horses", "episode_number": 3, "season_number": 1, "runtime": 47}
                              ]
                            }
                            """.trimIndent(),
                        )
                        else -> respond("Not Found", HttpStatusCode.NotFound)
                    }

                    "addon-smart.example.invalid" -> {
                        requestedPath = request.url.encodedPath
                        respondJson(
                            """
                            {
                              "streams": [
                                {
                                  "name": "CAM 720p",
                                  "description": "Ranch.S01E03.HDCAM.720p.mkv",
                                  "url": "https://cdn.example.invalid/cam.mp4"
                                },
                                {
                                  "name": "Direct 1080p",
                                  "description": "Ranch.S01E03.1080p.WEB-DL.DDP.HEVC • 3.2 GB",
                                  "url": "https://cdn.example.invalid/best_1080p.mp4"
                                },
                                {
                                  "name": "Direct 4K HDR",
                                  "description": "Ranch.S01E03.2160p.DV.HDR.Atmos.HEVC • 12.4 GB",
                                  "url": "https://cdn.example.invalid/best_4k.mp4"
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
        val watchRepo = WatchTrackingRepository(
            watchedItemDao = database.watchedItemDao(),
            seriesEpisodeCacheDao = database.seriesEpisodeCacheDao(),
            vodFavoriteDao = database.vodFavoriteDao(),
            watchProgressDao = database.watchProgressDao(),
            tmdbApiClient = tmdbClient,
            vaultRepository = vault,
        )

        // Pre-mark E01 and E02 watched
        watchRepo.markEpisodeWatched(tmdbId = 303, season = 1, episode = 1)
        watchRepo.markEpisodeWatched(tmdbId = 303, season = 1, episode = 2)

        val viewModel = VodDetailViewModel(
            tmdbId = 303L,
            rawMediaType = "tv",
            tmdbApiClient = tmdbClient,
            addonRepository = addonRepo,
            realDebridResolver = rdResolver,
            vaultRepository = vault,
            vodFavoriteDao = database.vodFavoriteDao(),
            addonDao = database.addonDao(),
            watchTrackingRepository = watchRepo,
            watchProgressDao = database.watchProgressDao(),
        )

        val loaded = withTimeout(5_000L) {
            viewModel.uiState.first {
                it.detail != null &&
                    it.episodes.size == 3 &&
                    it.watchedEpisodeKeys.size == 2
            }
        }
        assertEquals(3, loaded.primaryEpisodeTarget?.episodeNumber)
        assertEquals("Play S1 E3", loaded.primaryCtaLabel)

        viewModel.smartPlayPrimary()
        val resolved = withTimeout(5_000L) {
            viewModel.uiState.first { it.pendingPlaybackRequest != null }
        }
        val playback = resolved.pendingPlaybackRequest
        assertNotNull(playback)
        assertEquals("/stream/series/tt4236770:1:3.json", requestedPath)
        assertEquals("tv:303:s1:e3", playback?.mediaKey)
        assertEquals("https://cdn.example.invalid/best_4k.mp4", playback?.streamUrl)
        assertEquals(1, playback?.fallbackCandidates?.size)
        assertEquals("https://cdn.example.invalid/best_1080p.mp4", playback?.fallbackCandidates?.first()?.directUrl)
        assertFalse(resolved.streamPicker.isOpen)
    }

    @Test
    fun smartPlay_fallsBackToManualPickerWhenZeroStreamsOrMissingRealDebridToken() = runBlocking {
        database.addonDao().upsert(
            AddonEntity(
                id = "addon-fallback",
                name = "Fallback Mock Addon",
                manifestUrl = "https://addon-fallback.example.invalid/manifest.json",
                version = "1.0.0",
                isEnabled = true,
                priority = 0,
                installedAtEpoch = 1_700_000_000L,
            ),
        )

        var streamResponse = """{"streams": []}"""
        val json = NexTVHttpClientFactory.createNexTVJson()
        val mockHttp = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request ->
                when (request.url.host) {
                    "mock-tmdb.example.invalid" -> respondJson(
                        """
                        {
                          "id": 404,
                          "title": "Silent Orbit",
                          "overview": "No streams yet.",
                          "release_date": "2026-01-10",
                          "runtime": 100,
                          "vote_average": 7.1,
                          "external_ids": {"imdb_id": "tt1122334"}
                        }
                        """.trimIndent(),
                    )
                    "addon-fallback.example.invalid" -> respondJson(streamResponse)
                    else -> respond("Not Found", HttpStatusCode.NotFound)
                }
            },
            json = json,
        )

        val tmdbClient = TmdbApiClient("https://mock-tmdb.example.invalid/3", mockHttp, json, ETagCache())
        val addonRepo = AddonRepository(database.addonDao(), StremioAddonClient(mockHttp, json), json)
        val rdClient = RealDebridApiClient("https://mock-rd.example.invalid/rest/1.0/", mockHttp, json, RateLimiter(100), ETagCache())
        val rdResolver = RealDebridResolver(rdClient, 0L, 0, {})
        val vault = FakeVodVaultRepository(VaultSecrets(tmdbApiKey = "mock_tmdb_key", realDebridToken = ""))

        val viewModel = VodDetailViewModel(
            tmdbId = 404L,
            rawMediaType = "movie",
            tmdbApiClient = tmdbClient,
            addonRepository = addonRepo,
            realDebridResolver = rdResolver,
            vaultRepository = vault,
            vodFavoriteDao = database.vodFavoriteDao(),
            addonDao = database.addonDao(),
        )

        withTimeout(5_000L) {
            viewModel.uiState.first { it.detail != null && !it.isLoadingDetail }
        }

        // Case 1: Zero streams -> manual picker opens with concise error
        viewModel.smartPlayPrimary()
        val emptyPicker = withTimeout(5_000L) {
            viewModel.uiState.first { it.streamPicker.isOpen && !it.streamPicker.isLoadingStreams && it.smartPlayCurtain == null }
        }
        assertTrue(emptyPicker.streamPicker.options.isEmpty())
        assertNotNull(emptyPicker.streamPicker.errorMessage)

        // Case 2: Magnet only without RD token -> manual picker opens with needsRealDebridSetup = true
        streamResponse = """
            {
              "streams": [
                {
                  "name": "Magnet 4K",
                  "description": "Silent.Orbit.2026.2160p.HDR.mkv",
                  "infoHash": "0123456789abcdef0123456789abcdef01234567"
                }
              ]
            }
        """.trimIndent()
        viewModel.closeStreamPicker()
        viewModel.smartPlayPrimary()
        val rdPicker = withTimeout(5_000L) {
            viewModel.uiState.first { it.streamPicker.isOpen && it.streamPicker.needsRealDebridSetup }
        }
        assertEquals(1, rdPicker.streamPicker.options.size)
        assertTrue(rdPicker.streamPicker.needsRealDebridSetup)
        assertNotNull(rdPicker.streamPicker.errorMessage)
    }

    @Test
    fun movieDetail_exposesCastCollectionMoreLikeThisTrailerActorFilmographyAndAutoPicker() = runBlocking {
        val json = NexTVHttpClientFactory.createNexTVJson()
        var collectionPartsJson = """
            [
              {"id": 902, "title": "Ashen Horizon II", "release_date": "2028-05-01", "poster_path": "/p2.jpg"},
              {"id": 901, "title": "Ashen Horizon", "release_date": "2026-04-01", "poster_path": "/p1.jpg"}
            ]
        """.trimIndent()

        val mockHttp = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/3/movie/901" -> respondJson(
                        """
                        {
                          "id": 901,
                          "title": "Ashen Horizon",
                          "overview": "Deep-space survival.",
                          "release_date": "2026-04-01",
                          "runtime": 130,
                          "vote_average": 8.5,
                          "poster_path": "/p1.jpg",
                          "backdrop_path": "/bg1.jpg",
                          "belongs_to_collection": {"id": 77, "name": "Ashen Horizon Collection"},
                          "credits": {
                            "cast": [
                              {"id": 11, "name": "Elena Rostova", "character": "Dr. Vance", "profile_path": "/elena.jpg", "order": 0},
                              {"id": 12, "name": "Marcus Vance", "character": "Capt. Cole", "profile_path": null, "order": 1}
                            ],
                            "crew": [
                              {"id": 21, "name": "Nadia Kova", "job": "Director"}
                            ]
                          },
                          "recommendations": {"results": []},
                          "similar": {
                            "results": [
                              {"id": 901, "title": "Ashen Horizon", "poster_path": "/p1.jpg"},
                              {"id": 950, "title": "Orbital Echo", "release_date": "2025-11-11", "poster_path": "/echo.jpg"}
                            ]
                          },
                          "videos": {
                            "results": [
                              {"key": "yt_official_901", "name": "Official Trailer", "site": "YouTube", "type": "Trailer", "official": true}
                            ]
                          },
                          "images": {
                            "logos": [
                              {"file_path": "/ashen.png", "iso_639_1": "en", "vote_count": 20, "vote_average": 8.0, "width": 800}
                            ]
                          }
                        }
                        """.trimIndent(),
                    )
                    "/3/collection/77" -> respondJson(
                        """{"id": 77, "name": "Ashen Horizon Collection", "parts": $collectionPartsJson}""",
                    )
                    "/3/person/11" -> respondJson(
                        """
                        {
                          "id": 11,
                          "name": "Elena Rostova",
                          "biography": "Veteran sci-fi performer.",
                          "known_for_department": "Acting",
                          "profile_path": "/elena.jpg",
                          "combined_credits": {
                            "cast": [
                              {"id": 901, "media_type": "movie", "title": "Ashen Horizon", "poster_path": "/p1.jpg", "release_date": "2026-04-01", "popularity": 90.0},
                              {"id": 888, "media_type": "tv", "name": "Starlight", "poster_path": "/star.jpg", "first_air_date": "2024-02-10", "popularity": 70.0}
                            ]
                          }
                        }
                        """.trimIndent(),
                    )
                    else -> respond("Not Found", HttpStatusCode.NotFound)
                }
            },
            json = json,
        )

        val tmdbClient = TmdbApiClient("https://mock-tmdb.example.invalid/3", mockHttp, json, ETagCache())
        val addonRepo = AddonRepository(database.addonDao(), StremioAddonClient(mockHttp, json), json)
        val rdClient = RealDebridApiClient("https://mock-rd.example.invalid/rest/1.0/", mockHttp, json, RateLimiter(100), ETagCache())
        val rdResolver = RealDebridResolver(rdClient, 0L, 0, {})
        val vault = FakeVodVaultRepository(VaultSecrets(tmdbApiKey = "mock_tmdb_key"))

        val viewModel = VodDetailViewModel(
            tmdbId = 901L,
            rawMediaType = "movie",
            tmdbApiClient = tmdbClient,
            addonRepository = addonRepo,
            realDebridResolver = rdResolver,
            vaultRepository = vault,
            vodFavoriteDao = database.vodFavoriteDao(),
            addonDao = database.addonDao(),
            autoOpenStreamPicker = true,
        )

        val loaded = withTimeout(5_000L) {
            viewModel.uiState.first {
                it.detail != null &&
                    it.collection != null &&
                    it.streamPicker.isOpen
            }
        }
        val detail = loaded.detail!!
        assertEquals("https://image.tmdb.org/t/p/w500/ashen.png", detail.clearLogoUrl)
        assertEquals("yt_official_901", detail.trailerKey)
        assertEquals("Directed by Nadia Kova", detail.directorOrCreatorLabel)
        assertEquals(2, detail.cast.size)
        assertEquals("MV", detail.cast[1].initials)
        // Sorted chronologically by release date (901 in 2026 before 902 in 2028)
        assertEquals(listOf(901L, 902L), loaded.collection?.parts?.map { it.tmdbId })
        // Fallback to similar when recommendations is empty, excluding self
        assertEquals(listOf(950L), detail.moreLikeThis.map { it.tmdbId })
        assertTrue(loaded.streamPicker.isOpen)

        // Actor Filmography overlay open, filter, close
        viewModel.openActorFilmography(detail.cast.first())
        val filmLoaded = withTimeout(5_000L) {
            viewModel.uiState.first { it.actorFilmography.isOpen && !it.actorFilmography.isLoading }
        }
        assertEquals(2, filmLoaded.actorFilmography.filteredItems.size)
        viewModel.selectActorFilmographyFilter(ActorFilmographyFilter.MOVIES)
        assertEquals(listOf(901L), viewModel.uiState.value.actorFilmography.filteredItems.map { it.tmdbId })
        viewModel.selectActorFilmographyFilter(ActorFilmographyFilter.SERIES)
        assertEquals(listOf(888L), viewModel.uiState.value.actorFilmography.filteredItems.map { it.tmdbId })
        viewModel.closeActorFilmography()
        assertFalse(viewModel.uiState.value.actorFilmography.isOpen)
    }

    @Test
    fun movieDetail_gracefullyHandlesMissingEnrichmentAndSinglePartCollection() = runBlocking {
        val json = NexTVHttpClientFactory.createNexTVJson()
        val mockHttp = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/3/movie/999" -> respondJson(
                        """
                        {
                          "id": 999,
                          "title": "Solo Film",
                          "belongs_to_collection": {"id": 88, "name": "Single Film Collection"}
                        }
                        """.trimIndent(),
                    )
                    "/3/collection/88" -> respondJson(
                        """{"id": 88, "name": "Single Film Collection", "parts": [{"id": 999, "title": "Solo Film", "poster_path": "/s.jpg"}]}""",
                    )
                    else -> respond("Not Found", HttpStatusCode.NotFound)
                }
            },
            json = json,
        )

        val tmdbClient = TmdbApiClient("https://mock-tmdb.example.invalid/3", mockHttp, json, ETagCache())
        val addonRepo = AddonRepository(database.addonDao(), StremioAddonClient(mockHttp, json), json)
        val rdClient = RealDebridApiClient("https://mock-rd.example.invalid/rest/1.0/", mockHttp, json, RateLimiter(100), ETagCache())
        val rdResolver = RealDebridResolver(rdClient, 0L, 0, {})
        val vault = FakeVodVaultRepository(VaultSecrets(tmdbApiKey = "mock_tmdb_key"))

        val viewModel = VodDetailViewModel(
            tmdbId = 999L,
            rawMediaType = "movie",
            tmdbApiClient = tmdbClient,
            addonRepository = addonRepo,
            realDebridResolver = rdResolver,
            vaultRepository = vault,
            vodFavoriteDao = database.vodFavoriteDao(),
            addonDao = database.addonDao(),
        )

        val loaded = withTimeout(5_000L) {
            viewModel.uiState.first { it.detail != null && !it.isLoadingDetail }
        }
        assertNull(loaded.detail?.trailerKey)
        assertTrue(loaded.detail?.cast.isNullOrEmpty())
        assertTrue(loaded.detail?.moreLikeThis.isNullOrEmpty())
        // Single-part collection must NOT render
        assertNull(loaded.collection)
    }

    @Test
    fun seriesDetail_watchlistDefaultsToSeries_supportsOptionalEpisodeSave_andUpdatesPreviewOnFocus() = runBlocking {
        // Pre-seed legacy/existing episode-level watchlist row for backwards compatibility
        database.vodFavoriteDao().upsert(
            com.nextv.data.db.entity.VodFavoriteEntity(
                mediaKey = com.nextv.data.db.entity.vodEpisodeWatchlistKey(303L, 1, 1),
                tmdbId = 303L,
                mediaType = "tv",
                title = "Black Signal • S1 E1 • Pilot",
                addedAtEpoch = 1_700_000_000L,
            ),
        )

        val json = NexTVHttpClientFactory.createNexTVJson()
        val mockHttp = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/3/tv/303" -> respondJson(
                        """
                        {
                          "id": 303,
                          "name": "Black Signal",
                          "overview": "Deep-space thriller.",
                          "first_air_date": "2026-02-01",
                          "number_of_seasons": 2,
                          "networks": [{"id": 1, "name": "HBO"}],
                          "episode_run_time": [52],
                          "content_ratings": {"results": [{"iso_3166_1": "US", "rating": "TV-MA"}]},
                          "external_ids": {"imdb_id": "tt1112223"},
                          "seasons": [
                            {"id": 1, "name": "Season 1", "season_number": 1, "episode_count": 2},
                            {"id": 2, "name": "Season 2", "season_number": 2, "episode_count": 1}
                          ]
                        }
                        """.trimIndent(),
                    )
                    "/3/tv/303/season/1" -> respondJson(
                        """
                        {
                          "id": 1,
                          "name": "Season 1",
                          "season_number": 1,
                          "episodes": [
                            {"id": 3001, "name": "Pilot", "episode_number": 1, "season_number": 1, "overview": "Opening episode plot.", "runtime": 54},
                            {"id": 3002, "name": "Static", "episode_number": 2, "season_number": 1, "overview": "", "runtime": 49}
                          ]
                        }
                        """.trimIndent(),
                    )
                    else -> respond("Not Found", HttpStatusCode.NotFound)
                }
            },
            json = json,
        )

        val tmdbClient = TmdbApiClient("https://mock-tmdb.example.invalid/3", mockHttp, json, ETagCache())
        val addonRepo = AddonRepository(database.addonDao(), StremioAddonClient(mockHttp, json), json)
        val rdClient = RealDebridApiClient("https://mock-rd.example.invalid/rest/1.0/", mockHttp, json, RateLimiter(100), ETagCache())
        val rdResolver = RealDebridResolver(rdClient, 0L, 0, {})
        val vault = FakeVodVaultRepository(VaultSecrets(tmdbApiKey = "mock_tmdb_key"))

        val viewModel = VodDetailViewModel(
            tmdbId = 303L,
            rawMediaType = "tv",
            tmdbApiClient = tmdbClient,
            addonRepository = addonRepo,
            realDebridResolver = rdResolver,
            vaultRepository = vault,
            vodFavoriteDao = database.vodFavoriteDao(),
            addonDao = database.addonDao(),
        )

        val loaded = withTimeout(5_000L) {
            viewModel.uiState.first {
                it.detail != null && it.episodes.size == 2 && it.savedEpisodeWatchlistKeys.isNotEmpty()
            }
        }
        assertEquals("HBO", loaded.detail?.networkLabel)
        assertEquals("TV-MA", loaded.detail?.contentRating)
        assertEquals("2 Seasons Available", loaded.seasonAvailabilityLabel)
        assertEquals("Opening episode plot.", loaded.episodes[0].overview)
        assertEquals(com.nextv.data.metadata.TmdbDetailEnrichment.NO_EPISODE_DESCRIPTION, loaded.episodes[1].overview)
        // Existing episode-level row is visible without marking whole series as in-watchlist
        assertFalse(loaded.isInWatchlist)
        assertTrue("tv:303:s1:e1" in loaded.savedEpisodeWatchlistKeys)

        // Focusing episode 2 updates active preview episode dynamically
        viewModel.onEpisodeFocused(loaded.episodes[1])
        val focusedState = withTimeout(5_000L) {
            viewModel.uiState.first { it.focusedEpisodeId == 3002L }
        }
        assertEquals("Static", focusedState.activePreviewEpisode?.name)

        // Primary toggleWatchlist saves parent Series key ("tv:303")
        viewModel.toggleWatchlist()
        val seriesSaved = withTimeout(5_000L) {
            viewModel.uiState.first { it.isInWatchlist }
        }
        assertTrue(seriesSaved.isInWatchlist)
        assertNotNull(database.vodFavoriteDao().getByMediaKey("tv:303"))

        // Secondary toggleEpisodeWatchlist saves optional episode row without touching parent Series
        viewModel.toggleEpisodeWatchlist(loaded.episodes[1])
        val ep2Saved = withTimeout(5_000L) {
            viewModel.uiState.first { "tv:303:s1:e2" in it.savedEpisodeWatchlistKeys }
        }
        assertTrue(ep2Saved.isInWatchlist)
        assertTrue("tv:303:s1:e2" in ep2Saved.savedEpisodeWatchlistKeys)

        // Favorite heart persists in PlaybackPrefs
        assertFalse(viewModel.uiState.value.isFavorited)
        viewModel.toggleFavorite()
        val favState = withTimeout(5_000L) {
            viewModel.uiState.first { it.isFavorited }
        }
        assertTrue(favState.isFavorited)
    }

    @Test
    fun seriesDetail_remembersLastUsedSeasonAcrossReloads_andFallsBackToContinueWatching() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val memoryFile = java.io.File(context.cacheDir, "test_series_last_season_${System.nanoTime()}.json")
        val json = NexTVHttpClientFactory.createNexTVJson()
        val memoryStore = com.nextv.data.cache.SeriesSeasonMemoryStore(memoryFile, json)

        // Seed a Continue Watching progress row on Season 2 for fallback check
        database.watchProgressDao().upsert(
            com.nextv.data.db.entity.WatchProgressEntity(
                mediaKey = "tv:404:s2:e1",
                mediaType = "tv",
                title = "Echo Station",
                positionMs = 300_000L,
                durationMs = 2_400_000L,
                updatedAtEpoch = 1_700_000_000L,
            ),
        )

        val mockHttp = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/3/tv/404" -> respondJson(
                        """
                        {
                          "id": 404,
                          "name": "Echo Station",
                          "overview": "Deep orbit mystery.",
                          "first_air_date": "2025-01-01",
                          "number_of_seasons": 3,
                          "seasons": [
                            {"id": 1, "name": "Season 1", "season_number": 1, "episode_count": 1},
                            {"id": 2, "name": "Season 2", "season_number": 2, "episode_count": 1},
                            {"id": 3, "name": "Season 3", "season_number": 3, "episode_count": 1}
                          ]
                        }
                        """.trimIndent(),
                    )
                    "/3/tv/404/season/1" -> respondJson(
                        """{"id": 1, "name": "Season 1", "season_number": 1, "episodes": [{"id": 11, "name": "Ep 1", "episode_number": 1, "season_number": 1}]}""",
                    )
                    "/3/tv/404/season/2" -> respondJson(
                        """{"id": 2, "name": "Season 2", "season_number": 2, "episodes": [{"id": 21, "name": "Ep 1", "episode_number": 1, "season_number": 2}]}""",
                    )
                    "/3/tv/404/season/3" -> respondJson(
                        """{"id": 3, "name": "Season 3", "season_number": 3, "episodes": [{"id": 31, "name": "Ep 1", "episode_number": 1, "season_number": 3}]}""",
                    )
                    else -> respond("Not Found", HttpStatusCode.NotFound)
                }
            },
            json = json,
        )

        val tmdbClient = TmdbApiClient("https://mock-tmdb.example.invalid/3", mockHttp, json, ETagCache())
        val addonRepo = AddonRepository(database.addonDao(), StremioAddonClient(mockHttp, json), json)
        val rdClient = RealDebridApiClient("https://mock-rd.example.invalid/rest/1.0/", mockHttp, json, RateLimiter(100), ETagCache())
        val rdResolver = RealDebridResolver(rdClient, 0L, 0, {})
        val vault = FakeVodVaultRepository(VaultSecrets(tmdbApiKey = "mock_tmdb_key"))

        try {
            // First load: no remembered season -> falls back to Continue Watching (Season 2)
            val vm1 = VodDetailViewModel(
                tmdbId = 404L,
                rawMediaType = "tv",
                tmdbApiClient = tmdbClient,
                addonRepository = addonRepo,
                realDebridResolver = rdResolver,
                vaultRepository = vault,
                vodFavoriteDao = database.vodFavoriteDao(),
                addonDao = database.addonDao(),
                watchProgressDao = database.watchProgressDao(),
                seriesSeasonMemoryStore = memoryStore,
            )
            val firstLoaded = withTimeout(5_000L) {
                vm1.uiState.first { it.detail != null && !it.isLoadingDetail && it.episodes.isNotEmpty() }
            }
            assertEquals(2, firstLoaded.selectedSeasonNumber)

            // User picks Season 3 -> persisted atomically
            vm1.selectSeason(3)
            withTimeout(5_000L) {
                vm1.uiState.first { it.selectedSeasonNumber == 3 && !it.isLoadingEpisodes }
            }
            assertEquals(3, memoryStore.getLastSeason(404L))

            // Second ViewModel reading from fresh store instance restores Season 3
            val reloadedStore = com.nextv.data.cache.SeriesSeasonMemoryStore(memoryFile, json)
            val vm2 = VodDetailViewModel(
                tmdbId = 404L,
                rawMediaType = "tv",
                tmdbApiClient = tmdbClient,
                addonRepository = addonRepo,
                realDebridResolver = rdResolver,
                vaultRepository = vault,
                vodFavoriteDao = database.vodFavoriteDao(),
                addonDao = database.addonDao(),
                watchProgressDao = database.watchProgressDao(),
                seriesSeasonMemoryStore = reloadedStore,
            )
            val secondLoaded = withTimeout(5_000L) {
                vm2.uiState.first { it.detail != null && !it.isLoadingDetail && it.episodes.isNotEmpty() }
            }
            assertEquals(3, secondLoaded.selectedSeasonNumber)
        } finally {
            memoryFile.delete()
        }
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
        override suspend fun updatePlaybackPrefs(transform: (PlaybackPrefs) -> PlaybackPrefs) {
            prefsFlow.value = transform(prefsFlow.value)
        }
    }
}

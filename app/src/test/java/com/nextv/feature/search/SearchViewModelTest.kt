package com.nextv.feature.search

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
import com.nextv.data.db.NexTVDatabase
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.debrid.RealDebridApiClient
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SearchViewModelTest {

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
    fun searchViewModel_combinesLocalChannelsTmdbSearchAndRdTorrentActions() = runBlocking {
        val sourceId = database.iptvSourceDao().insert(
            IptvSourceEntity(
                name = "Mock IPTV",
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
                    name = "Arena Sports 1",
                    streamUrl = "https://portal.example.invalid/live/1.m3u8",
                ),
                ChannelEntity(
                    sourceId = sourceId,
                    externalId = "ch-2",
                    name = "World News 24",
                    streamUrl = "https://portal.example.invalid/live/2.m3u8",
                ),
            ),
        )

        val deletedIds = mutableListOf<String>()
        val json = NexTVHttpClientFactory.createNexTVJson()
        val mockHttp = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request ->
                when (request.url.host) {
                    "mock-tmdb.example.invalid" -> when (request.url.encodedPath) {
                        "/3/search/multi" -> respondJson(
                            """
                            {
                              "page": 1,
                              "results": [
                                {"id": 11, "media_type": "movie", "title": "Arena Runner", "release_date": "2026-01-01", "vote_average": 7.5},
                                {"id": 22, "media_type": "tv", "name": "Arena Chronicles", "first_air_date": "2025-05-01", "vote_average": 8.0},
                                {"id": 33, "media_type": "person", "name": "Skip Person"}
                              ]
                            }
                            """.trimIndent(),
                        )
                        else -> respond("Not Found", HttpStatusCode.NotFound)
                    }

                    "mock-rd.example.invalid" -> when {
                        request.url.encodedPath == "/rest/1.0/torrents" -> respondJson(
                            """
                            [
                              {
                                "id": "tor-1",
                                "filename": "Arena.Documentary.1080p.mkv",
                                "bytes": 2147483648,
                                "status": "downloaded",
                                "progress": 100.0,
                                "links": ["https://mock-rd.example.invalid/d/link1"]
                              },
                              {
                                "id": "tor-2",
                                "filename": "Other.Transfer.mkv",
                                "bytes": 1073741824,
                                "status": "downloading",
                                "progress": 42.0,
                                "links": []
                              }
                            ]
                            """.trimIndent(),
                        )

                        request.url.encodedPath == "/rest/1.0/torrents/activeCount" -> respondJson(
                            """{"nb": 1, "limit": 25}""",
                        )

                        request.url.encodedPath == "/rest/1.0/unrestrict/link" -> respondJson(
                            """
                            {
                              "id": "unr-1",
                              "filename": "Arena.Documentary.1080p.mkv",
                              "filesize": 2147483648,
                              "download": "https://cdn.debrid.example.invalid/arena_doc.mkv"
                            }
                            """.trimIndent(),
                        )

                        request.url.encodedPath == "/rest/1.0/torrents/delete/tor-2" &&
                            request.method == HttpMethod.Delete -> {
                            deletedIds.add("tor-2")
                            respond(content = "", status = HttpStatusCode.NoContent)
                        }

                        else -> respond("Not Found", HttpStatusCode.NotFound)
                    }

                    else -> respond("Not Found", HttpStatusCode.NotFound)
                }
            },
            json = json,
        )

        val tmdbClient = TmdbApiClient("https://mock-tmdb.example.invalid/3", mockHttp, json, ETagCache())
        val rdClient = RealDebridApiClient("https://mock-rd.example.invalid/rest/1.0/", mockHttp, json, RateLimiter(100), ETagCache())
        val vault = FakeSearchVaultRepository(
            VaultSecrets(
                tmdbApiKey = "mock_tmdb_key",
                realDebridToken = "mock_rd_token",
            ),
        )

        val viewModel = SearchViewModel(
            channelDao = database.channelDao(),
            tmdbApiClient = tmdbClient,
            realDebridApiClient = rdClient,
            vaultRepository = vault,
            debounceMillis = 0L,
        )

        val initial = withTimeout(5_000L) {
            viewModel.uiState.first { it.allTorrents.size == 2 && it.activeTorrentsLimit == 25 }
        }
        assertEquals(1, initial.activeTorrentsNb)
        assertEquals(25, initial.activeTorrentsLimit)
        assertTrue(initial.allTorrents[0].isPlayable)

        viewModel.updateQuery("Arena")
        val searched = withTimeout(5_000L) {
            viewModel.uiState.first {
                it.channelMatches.size == 1 &&
                    it.vodMatches.size == 2 &&
                    it.filteredTorrents.size == 1
            }
        }
        assertEquals(listOf("Arena Sports 1"), searched.channelMatches.map { it.name })
        assertEquals(listOf("Arena Runner", "Arena Chronicles"), searched.vodMatches.map { it.title })
        assertEquals(listOf("tor-1"), searched.filteredTorrents.map { it.id })

        viewModel.playTorrent(searched.filteredTorrents.first())
        val played = withTimeout(5_000L) {
            viewModel.uiState.first { it.pendingPlaybackRequest != null }
        }
        assertEquals("https://cdn.debrid.example.invalid/arena_doc.mkv", played.pendingPlaybackRequest?.streamUrl)

        viewModel.deleteTorrent("tor-2")
        val afterDelete = withTimeout(5_000L) {
            viewModel.uiState.first { it.allTorrents.size == 1 }
        }
        assertEquals(listOf("tor-2"), deletedIds)
        assertEquals(listOf("tor-1"), afterDelete.allTorrents.map { it.id })
    }

    private fun io.ktor.client.engine.mock.MockRequestHandleScope.respondJson(body: String) =
        respond(
            content = body,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
        )

    private class FakeSearchVaultRepository(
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

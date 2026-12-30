package com.nextv.feature.livetv

import android.app.Application
import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nextv.core.crypto.IptvMode
import com.nextv.core.crypto.IptvProfileSecret
import com.nextv.core.crypto.LiveGuideLayout
import com.nextv.core.crypto.PairingSubmission
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VaultSecrets
import com.nextv.core.network.KtorStreamingHttpFetcher
import com.nextv.core.network.NexTVHttpClientFactory
import com.nextv.data.cache.StartupSnapshotCache
import com.nextv.data.cache.WarmTabStateStore
import com.nextv.data.db.NexTVDatabase
import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.iptv.AutoSyncDecision
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.data.iptv.IptvSyncManager
import com.nextv.data.iptv.IptvSyncState
import com.nextv.data.iptv.M3uStreamingParser
import com.nextv.data.iptv.XmltvStreamingParser
import com.nextv.data.iptv.XtreamApiClient
import com.nextv.feature.favorites.FavoritesViewModel
import com.nextv.player.PlaybackRequest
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LiveTvAndEpgSyncTtlTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: NexTVDatabase
    private val json = NexTVHttpClientFactory.createNexTVJson()
    private val baseNowMs = Instant.parse("2026-12-18T12:00:00Z").toEpochMilli()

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
    fun syncIfStale_skipsFresh_refreshesEpgOnlyWhenEpgStale_andManualSyncBypassesTtl() = runTest {
        val now = AtomicLong(baseNowMs)
        val profile = IptvProfileSecret(
            id = "prof-1",
            name = "Test Xtream",
            mode = IptvMode.XTREAM,
            serverUrl = "https://portal.example.invalid",
            username = "mock_u",
            password = "mock_p",
            enabled = true,
        )
        val vault = FakeVault(VaultSecrets(iptvProfiles = listOf(profile)))
        val cache = StartupSnapshotCache(File(tempFolder.root, "snaps"), json, now::get)

        val playlistCalls = AtomicInteger(0)
        val epgCalls = AtomicInteger(0)

        val httpClient = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request ->
                val path = request.url.encodedPath
                when {
                    path.endsWith("/player_api.php") -> {
                        if (request.url.parameters["action"] == "get_live_streams") {
                            playlistCalls.incrementAndGet()
                        }
                        when (request.url.parameters["action"]) {
                            null -> respond(
                                content = """{"user_info":{"status":"Active","auth":1}}""",
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                            "get_live_categories" -> respond(
                                content = """[{"category_id":"1","category_name":"News"}]""",
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                            "get_live_streams" -> respond(
                                content = """[{"stream_id":"101","name":"News One","category_id":"1","epg_channel_id":"epg.news","num":1}]""",
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                            else -> respond(
                                content = "[]",
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }
                    }
                    path.endsWith("/xmltv.php") -> {
                        epgCalls.incrementAndGet()
                        respond(
                            content = """
                                <?xml version="1.0" encoding="UTF-8"?>
                                <tv>
                                  <channel id="epg.news"><display-name>News One</display-name></channel>
                                  <programme start="20261218113000 +0000" stop="20261218140000 +0000" channel="epg.news">
                                    <title>Live Bulletin</title>
                                  </programme>
                                </tv>
                            """.trimIndent(),
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Xml.toString()),
                        )
                    }
                    else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
                }
            },
            json = json,
        )

        val syncManager = IptvSyncManager(
            vaultRepository = vault,
            iptvSourceDao = database.iptvSourceDao(),
            categoryDao = database.categoryDao(),
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            xtreamApiClient = XtreamApiClient(httpClient, json),
            streamingHttpFetcher = KtorStreamingHttpFetcher(httpClient),
            m3uParser = M3uStreamingParser(),
            xmltvParser = XmltvStreamingParser(),
            nowProvider = now::get,
            cacheDirProvider = { tempFolder.root },
            startupSnapshotCache = cache,
        )

        // First sync runs full because Room is empty
        assertEquals(AutoSyncDecision.SYNCED_FULL, syncManager.syncIfStale())
        assertEquals(1, playlistCalls.get())
        assertEquals(1, epgCalls.get())

        // Immediately after (and even 23h59m later with upcoming EPG coverage):
        // completely skipped (0 extra HTTP calls).
        now.addAndGet(10L * 60L * 1_000L)
        assertEquals(AutoSyncDecision.SKIPPED_FRESH, syncManager.syncIfStale())
        assertEquals(1, playlistCalls.get())
        assertEquals(1, epgCalls.get())

        // Simulated restart with fresh IptvSyncManager + same persisted Room/cache/prefs:
        // still skipped within the 24h cooldown!
        val restartedSyncManager = IptvSyncManager(
            vaultRepository = vault,
            iptvSourceDao = database.iptvSourceDao(),
            categoryDao = database.categoryDao(),
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            xtreamApiClient = XtreamApiClient(httpClient, json),
            streamingHttpFetcher = KtorStreamingHttpFetcher(httpClient),
            m3uParser = M3uStreamingParser(),
            xmltvParser = XmltvStreamingParser(),
            nowProvider = now::get,
            cacheDirProvider = { tempFolder.root },
            startupSnapshotCache = cache,
        )
        now.addAndGet(13L * 60L * 60L * 1_000L) // +13h10m (upcoming EPG now expired -> < 5 upcoming)
        assertEquals(AutoSyncDecision.SYNCED_EPG_ONLY, restartedSyncManager.syncIfStale())
        assertEquals(1, playlistCalls.get())
        assertEquals(2, epgCalls.get())
        // Silent background EPG refresh must not emit SyncingChannels/SyncingEpg
        assertFalse(restartedSyncManager.syncState.value is IptvSyncState.SyncingChannels)
        assertFalse(restartedSyncManager.syncState.value is IptvSyncState.SyncingEpg)

        // Advance 6h (within 12h low-coverage EPG cooldown): skipped, no cold-start loop!
        now.addAndGet(6L * 60L * 60L * 1_000L)
        assertEquals(AutoSyncDecision.SKIPPED_FRESH, restartedSyncManager.syncIfStale())
        assertEquals(1, playlistCalls.get())
        assertEquals(2, epgCalls.get())

        // Manual syncNow() bypasses cooldown immediately even when fresh
        restartedSyncManager.syncNow()
        assertEquals(2, playlistCalls.get())
        assertEquals(3, epgCalls.get())

        // syncIfStale(force = true) also bypasses cooldown immediately
        assertEquals(AutoSyncDecision.SYNCED_FULL, restartedSyncManager.syncIfStale(force = true))
        assertEquals(3, playlistCalls.get())
        assertEquals(4, epgCalls.get())

        // Advance past 24h playlist cooldown: silent full sync runs again
        now.addAndGet(IptvSyncManager.PLAYLIST_AUTO_SYNC_INTERVAL_MS + 1_000L)
        assertEquals(AutoSyncDecision.SYNCED_FULL, restartedSyncManager.syncIfStale())
        assertEquals(4, playlistCalls.get())
        assertEquals(5, epgCalls.get())
    }

    @Test
    fun syncIfStale_emptyOrFailedEpgFeed_respects12HourCooldownWithoutColdStartLoop() = runTest {
        val now = AtomicLong(baseNowMs)
        val profile = IptvProfileSecret(
            id = "prof-empty-epg",
            name = "No EPG Xtream",
            mode = IptvMode.XTREAM,
            serverUrl = "https://portal.example.invalid",
            username = "mock_u",
            password = "mock_p",
            enabled = true,
        )
        val vault = FakeVault(VaultSecrets(iptvProfiles = listOf(profile)))
        val cache = StartupSnapshotCache(File(tempFolder.root, "snaps_empty"), json, now::get)

        val playlistCalls = AtomicInteger(0)
        val epgCalls = AtomicInteger(0)

        val httpClient = NexTVHttpClientFactory.createHttpClient(
            engine = MockEngine { request ->
                val path = request.url.encodedPath
                when {
                    path.endsWith("/player_api.php") -> when (request.url.parameters["action"]) {
                        null -> respond(
                            content = """{"user_info":{"status":"Active","auth":1}}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                        "get_live_categories" -> respond(
                            content = """[{"category_id":"1","category_name":"News"}]""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                        "get_live_streams" -> {
                            playlistCalls.incrementAndGet()
                            respond(
                                content = """[{"stream_id":"101","name":"News One","category_id":"1","num":1}]""",
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }
                        else -> respond(content = "[]", status = HttpStatusCode.OK)
                    }
                    path.endsWith("/xmltv.php") -> {
                        epgCalls.incrementAndGet()
                        respond(content = "Not Found", status = HttpStatusCode.NotFound)
                    }
                    else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
                }
            },
            json = json,
        )

        fun createManager() = IptvSyncManager(
            vaultRepository = vault,
            iptvSourceDao = database.iptvSourceDao(),
            categoryDao = database.categoryDao(),
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            xtreamApiClient = XtreamApiClient(httpClient, json),
            streamingHttpFetcher = KtorStreamingHttpFetcher(httpClient),
            m3uParser = M3uStreamingParser(),
            xmltvParser = XmltvStreamingParser(),
            nowProvider = now::get,
            cacheDirProvider = { tempFolder.root },
            startupSnapshotCache = cache,
        )

        // First launch runs full sync; EPG returns 404 (0 programs)
        assertEquals(AutoSyncDecision.SYNCED_FULL, createManager().syncIfStale())
        assertEquals(1, playlistCalls.get())
        assertEquals(1, epgCalls.get())
        assertTrue(vault.currentPrefs().lastIptvPlaylistSyncAtByProfile.containsKey("prof-empty-epg"))
        assertTrue(vault.currentPrefs().lastIptvEpgSyncAtByProfile.containsKey("prof-empty-epg"))

        // Second cold launch 1 hour later: must NOT loop EPG sync!
        now.addAndGet(60L * 60L * 1_000L)
        assertEquals(AutoSyncDecision.SKIPPED_FRESH, createManager().syncIfStale())
        assertEquals(1, playlistCalls.get())
        assertEquals(1, epgCalls.get())

        // After 12h + 1s: EPG-only retry runs (playlist still skipped within 24h)
        now.addAndGet(IptvSyncManager.EPG_LOW_COVERAGE_AUTO_SYNC_INTERVAL_MS)
        assertEquals(AutoSyncDecision.SYNCED_EPG_ONLY, createManager().syncIfStale())
        assertEquals(1, playlistCalls.get())
        assertEquals(2, epgCalls.get())
    }

    @Test
    fun liveTvViewModel_neverFlashesEmptyChannelsOnGroupLayoutFavoriteOrUnrelatedPrefsChanges() = runBlocking {
        val srcId = database.iptvSourceDao().insert(
            IptvSourceEntity(name = "Main", type = "XTREAM", serverUrl = "https://x.invalid", createdAtEpoch = 1L),
        )
        val catA = database.categoryDao().insert(
            CategoryEntity(sourceId = srcId, externalId = "a", name = "News", type = "LIVE", sortOrder = 0),
        )
        val catB = database.categoryDao().insert(
            CategoryEntity(sourceId = srcId, externalId = "b", name = "Sports", type = "LIVE", sortOrder = 1),
        )
        val ids = database.channelDao().insertAll(
            listOf(
                ChannelEntity(sourceId = srcId, categoryId = catA, externalId = "c1", name = "News 1", streamUrl = "https://x.invalid/1.ts"),
                ChannelEntity(sourceId = srcId, categoryId = catB, externalId = "c2", name = "Sports 1", streamUrl = "https://x.invalid/2.ts"),
            ),
        )
        val vault = FakeVault(VaultSecrets())
        val vm = LiveTvViewModel(
            channelDao = database.channelDao(),
            categoryDao = database.categoryDao(),
            epgProgramDao = database.epgProgramDao(),
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { baseNowMs },
            iptvSourceDao = database.iptvSourceDao(),
            vaultRepository = vault,
        )

        vm.selectCategory(catA)
        withTimeout(5_000L) {
            vm.uiState.first { it.selectedCategoryId == catA && it.channels.size == 1 }
        }

        val observedCounts = mutableListOf<Int>()
        val collector = launch(UnconfinedTestDispatcher()) {
            vm.uiState.collect { observedCounts.add(it.channels.size) }
        }

        try {
            // Switch group A -> B
            vm.selectCategory(catB)
            withTimeout(5_000L) {
                vm.uiState.first { it.selectedCategoryId == catB && it.channels.singleOrNull()?.channel?.id == ids[1] }
            }
            // Toggle Guide Layout
            vault.updatePlaybackPrefs { it.copy(liveGuideLayout = LiveGuideLayout.COMPACT) }
            withTimeout(5_000L) {
                vm.uiState.first { it.guideLayout == LiveGuideLayout.COMPACT }
            }
            // Toggle favorite on channel in category A while viewing B
            vm.toggleFavorite(ids[0], isCurrentlyFavorite = false)
            withTimeout(5_000L) {
                vm.uiState.first { it.categories.firstOrNull { c -> c.id == LiveTvUiState.FAVORITES_CATEGORY_ID }?.channelCount == 1 }
            }
            // Unrelated PlaybackPrefs emission
            vault.updatePlaybackPrefs { it.copy(maxFileSizeGb = 40) }

            assertTrue("Channels must never flash empty during updates: $observedCounts", observedCounts.all { it > 0 })
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun warmTabStateStore_seedsLiveTvAndFavoritesInitialUiStateImmediately() = runTest {
        val warmStore = WarmTabStateStore()
        val channel = ChannelEntity(
            id = 42L,
            sourceId = 1L,
            externalId = "ch-42",
            name = "Warm Channel",
            streamUrl = "https://stream.example.invalid/42.m3u8",
        )
        warmStore.saveLiveTvUiState(
            LiveTvUiState(
                totalChannelCount = 1,
                totalUnfilteredChannelCount = 1,
                channels = listOf(
                    LiveTvChannelRowUi(
                        channel = channel,
                        displayNumber = 1,
                        currentProgramTitle = "News",
                        currentProgramTimeRange = null,
                        progressFraction = 0.2f,
                        hasGuideData = true,
                        playbackRequest = PlaybackRequest.LiveChannel(
                            channelId = 42L,
                            streamUrl = channel.streamUrl,
                            channelName = channel.name,
                        ),
                    ),
                ),
            ),
        )
        warmStore.saveFavoritesUiState(
            com.nextv.feature.favorites.FavoritesUiState(
                favoriteChannels = listOf(
                    com.nextv.feature.favorites.FavoriteChannelCardUi(
                        channel = channel,
                        programTitle = "News",
                        programSubtitle = "Live",
                        progressFraction = 0.2f,
                        hasGuideData = true,
                        playbackRequest = PlaybackRequest.LiveChannel(
                            channelId = 42L,
                            streamUrl = channel.streamUrl,
                            channelName = channel.name,
                        ),
                    ),
                ),
            ),
        )

        database.iptvSourceDao().insert(
            IptvSourceEntity(id = 1L, name = "S", type = "XTREAM", serverUrl = "https://x.invalid", createdAtEpoch = 1L),
        )

        val liveVm = LiveTvViewModel(
            channelDao = database.channelDao(),
            categoryDao = database.categoryDao(),
            epgProgramDao = database.epgProgramDao(),
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { baseNowMs },
            warmTabStateStore = warmStore,
        )
        assertEquals(1, liveVm.uiState.value.totalUnfilteredChannelCount)
        assertEquals("Warm Channel", liveVm.uiState.value.channels.single().channel.name)

        val favVm = FavoritesViewModel(
            watchProgressDao = database.watchProgressDao(),
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            vodFavoriteDao = database.vodFavoriteDao(),
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { baseNowMs },
            warmTabStateStore = warmStore,
        )
        assertEquals(1, favVm.uiState.value.favoriteChannels.size)
        assertEquals("Warm Channel", favVm.uiState.value.favoriteChannels.single().channel.name)
    }

    private class FakeVault(initial: VaultSecrets) : VaultRepository {
        private val secretsFlow = MutableStateFlow(initial)
        private val prefsFlow = MutableStateFlow(PlaybackPrefs())
        override val secrets: Flow<VaultSecrets> = secretsFlow
        override val playbackPrefs: Flow<PlaybackPrefs> = prefsFlow
        fun currentPrefs(): PlaybackPrefs = prefsFlow.value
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

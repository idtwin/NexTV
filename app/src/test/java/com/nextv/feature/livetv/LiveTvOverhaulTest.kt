package com.nextv.feature.livetv

import android.app.Application
import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nextv.data.db.NexTVDatabase
import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.EpgProgramEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.iptv.EpgChannelMatcher
import com.nextv.data.iptv.EpgMatchCandidate
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.data.iptv.EpgXmltvChannelIndex
import com.nextv.data.iptv.XmltvChannelEntry
import com.nextv.player.LivePiPController
import com.nextv.player.LivePiPMode
import com.nextv.player.LivePiPState
import com.nextv.player.LivePlayerBackend
import com.nextv.player.PlaybackRequest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LiveTvOverhaulTest {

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
    fun okActionPolicy_previewsFirstAndExpandsSameHealthyChannelOnSecondOk() {
        val idle = LivePiPState(mode = LivePiPMode.NONE)
        assertEquals(LiveTvOkAction.PREVIEW_IN_PIP, LiveTvOkActionPolicy.resolve(idle, 10L))

        val previewing10 = LivePiPState(
            mode = LivePiPMode.EPG_PIP,
            channelId = 10L,
            streamUrl = "https://mock.example.invalid/10.m3u8",
        )
        assertEquals(LiveTvOkAction.EXPAND_FULLSCREEN, LiveTvOkActionPolicy.resolve(previewing10, 10L))
        assertEquals(LiveTvOkAction.PREVIEW_IN_PIP, LiveTvOkActionPolicy.resolve(previewing10, 11L))

        val errored10 = previewing10.copy(errorMessage = "Network error")
        assertEquals(LiveTvOkAction.PREVIEW_IN_PIP, LiveTvOkActionPolicy.resolve(errored10, 10L))
    }

    @Test
    fun livePiPController_startOrSwapTransitionsFromNoneAndAllowsZeroRebufferExpansion() {
        val backend = object : LivePlayerBackend {
            var active = false
            override fun hasActivePlayer(): Boolean = active
            override fun releasePlayer() {
                active = false
            }
        }
        val controller = LivePiPController(backend)
        val req1 = PlaybackRequest.LiveChannel(
            channelId = 1L,
            streamUrl = "https://mock.example.invalid/1.m3u8",
            channelName = "Channel One",
        )
        controller.startOrSwapPiP(req1)
        backend.active = true
        assertEquals(LivePiPMode.EPG_PIP, controller.state.value.mode)
        assertEquals(1L, controller.state.value.channelId)
        assertTrue(controller.canReuseActiveStream(req1))

        val prepared = controller.prepareFullscreenExpansion(req1)
        assertEquals(LivePiPMode.FULLSCREEN, controller.state.value.mode)
        assertTrue(controller.canReuseActiveStream(prepared))
    }

    @Test
    fun defaultCategoryPolicy_keepsAllForSmallPlaylistsAndPicksSmartGroupForLargePlaylists() {
        val cats = listOf(
            LiveTvCategoryItem(LiveTvUiState.ALL_CATEGORY_ID, "All Channels", 400),
            LiveTvCategoryItem(LiveTvUiState.FAVORITES_CATEGORY_ID, "Favorites", 0),
            LiveTvCategoryItem(10L, "Sports", 120),
            LiveTvCategoryItem(11L, "News", 280),
        )
        assertEquals(
            LiveTvUiState.ALL_CATEGORY_ID,
            LiveTvDefaultCategoryPolicy.resolveInitialCategoryId(null, 200, 0, cats),
        )
        assertEquals(
            10L,
            LiveTvDefaultCategoryPolicy.resolveInitialCategoryId(null, 400, 0, cats),
        )
        assertEquals(
            LiveTvUiState.FAVORITES_CATEGORY_ID,
            LiveTvDefaultCategoryPolicy.resolveInitialCategoryId(null, 400, 5, cats),
        )
        assertEquals(
            11L,
            LiveTvDefaultCategoryPolicy.resolveInitialCategoryId(11L, 400, 5, cats),
        )
    }

    @Test
    fun viewModel_hydratesInlineTimelineAndPersistsHiddenGroups() = runBlocking {
        val nowMs = 1_700_000_000_000L
        val srcId = database.iptvSourceDao().insert(
            IptvSourceEntity(name = "Mock", type = "XTREAM", serverUrl = "https://mock.invalid", createdAtEpoch = 1L),
        )
        val sportsId = database.categoryDao().insert(
            CategoryEntity(sourceId = srcId, externalId = "s", name = "Sports", type = "LIVE", sortOrder = 0),
        )
        val newsId = database.categoryDao().insert(
            CategoryEntity(sourceId = srcId, externalId = "n", name = "News", type = "LIVE", sortOrder = 1),
        )
        database.channelDao().insertAll(
            listOf(
                ChannelEntity(
                    sourceId = srcId,
                    categoryId = sportsId,
                    externalId = "c1",
                    epgChannelId = "epg.s1",
                    name = "Sports HD",
                    streamUrl = "https://mock.invalid/1.m3u8",
                    sortOrder = 0,
                ),
                ChannelEntity(
                    sourceId = srcId,
                    categoryId = newsId,
                    externalId = "c2",
                    epgChannelId = null,
                    name = "News 24",
                    streamUrl = "https://mock.invalid/2.m3u8",
                    sortOrder = 1,
                ),
            ),
        )
        database.epgProgramDao().insertAll(
            listOf(
                EpgProgramEntity(
                    epgChannelId = "epg.s1",
                    title = "Live Match",
                    description = "Championship game",
                    startEpoch = nowMs - 600_000L,
                    endEpoch = nowMs + 1_200_000L,
                ),
                EpgProgramEntity(
                    epgChannelId = "epg.s1",
                    title = "Post Game",
                    startEpoch = nowMs + 1_200_000L,
                    endEpoch = nowMs + 3_000_000L,
                ),
            ),
        )

        val vm = LiveTvViewModel(
            channelDao = database.channelDao(),
            categoryDao = database.categoryDao(),
            epgProgramDao = database.epgProgramDao(),
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { nowMs },
            iptvSourceDao = database.iptvSourceDao(),
        )

        val initial = withTimeout(5_000L) {
            vm.uiState.first { it.channels.size == 2 && it.channels[0].hasGuideData }
        }
        val sportsRow = initial.channels.first { it.channel.name == "Sports HD" }
        assertEquals("Live Match", sportsRow.currentProgramTitle)
        assertEquals("Championship game", sportsRow.currentProgramDescription)
        assertEquals("Post Game", sportsRow.nextProgramTitle)
        assertTrue(sportsRow.timelineCells.isNotEmpty())

        // Hide News group
        vm.setCategoryHidden(newsId, true)
        val afterHide = withTimeout(5_000L) {
            vm.uiState.first { it.hiddenCategoryCount == 1 && it.channels.size == 1 }
        }
        assertFalse(afterHide.categories.any { it.id == newsId })
        assertTrue(afterHide.manageableCategories.first { it.id == newsId }.isHidden)

        // Restore News group
        vm.setCategoryHidden(newsId, false)
        val afterRestore = withTimeout(5_000L) {
            vm.uiState.first { it.hiddenCategoryCount == 0 && it.channels.size == 2 }
        }
        assertTrue(afterRestore.categories.any { it.id == newsId })
    }

    @Test
    fun epgXmltvChannelIndex_findCanonicalIdIsCaseInsensitive() {
        val index = EpgXmltvChannelIndex()
        index.recordChannels(listOf(XmltvChannelEntry(id = "ESPN.us", displayNames = listOf("ESPN"))))
        assertEquals("ESPN.us", index.findCanonicalId("espn.us"))
        assertNotNull(index.findCanonicalId("ESPN.US"))
    }

    @Test
    fun epgChannelMatcher_boundsWorkForLargeUnmatchedPlaylists() {
        val candidates = (0 until 2_000).map { i ->
            EpgMatchCandidate(channelKey = "k$i", name = "Channel $i HD USA")
        }
        val xmltv = (0 until 2_000).map { i ->
            XmltvChannelEntry(id = "other.$i", displayNames = listOf("Network $i HD USA"))
        }
        val result = EpgChannelMatcher.match(candidates, xmltv)
        assertNotNull(result)
    }

    @Test
    fun windowChannelIdsAround_capsTwentyThousandIdsAndCentersOnTappedIndex() {
        val huge = (1L..20_000L).toList()
        val mid = windowChannelIdsAround(huge, centerIndex = 10_000, maxWindow = 120)
        assertEquals(120, mid.size)
        assertTrue(10_001L in mid)
        assertEquals(9_941L, mid.first())
        assertEquals(10_060L, mid.last())

        val start = windowChannelIdsAround(huge, centerIndex = 0, maxWindow = 120)
        assertEquals(120, start.size)
        assertEquals(1L, start.first())
        assertEquals(120L, start.last())

        val end = windowChannelIdsAround(huge, centerIndex = 19_999, maxWindow = 120)
        assertEquals(120, end.size)
        assertEquals(19_881L, end.first())
        assertEquals(20_000L, end.last())

        val small = listOf(1L, 2L, 3L)
        assertEquals(small, windowChannelIdsAround(small, centerIndex = 1, maxWindow = 120))
    }

    @Test
    fun iptvUrlSanitizer_stripsBackticksQuotesZeroWidthAndDecodesAmp() {
        val cases = listOf(
            "`http://host:8080/get.php?username=u&amp;password=p`" to "http://host:8080/get.php?username=u&password=p",
            "\"https://host.example.invalid/my list.m3u\"" to "https://host.example.invalid/my%20list.m3u",
            "<http://host.example.invalid/list.m3u>" to "http://host.example.invalid/list.m3u",
            "\u200Bhttp://host.example.invalid/list.m3u\n" to "http://host.example.invalid/list.m3u",
            "[M3U](http://host.example.invalid/list.m3u)" to "http://host.example.invalid/list.m3u",
            "host.example.invalid:8080/get.php?a=1" to "http://host.example.invalid:8080/get.php?a=1",
        )
        for ((raw, expected) in cases) {
            val cleaned = com.nextv.core.network.IptvUrlSanitizer.sanitize(raw)
            assertEquals("Failed for raw=$raw", expected, cleaned)
            // Must parse cleanly in Ktor's strict RFC-3986 Url parser
            val parsed = io.ktor.http.Url(cleaned)
            assertTrue(parsed.host.isNotBlank())
        }
        assertEquals("", com.nextv.core.network.IptvUrlSanitizer.sanitize("   ``  \u200B "))
    }

    @Test
    fun isXtreamVodM3uEntry_filtersMovieAndSeriesFilesButKeepsLiveStreams() {
        assertTrue(com.nextv.data.iptv.isXtreamVodM3uEntry("http://host/movie/user/pass/12345.mkv"))
        assertTrue(com.nextv.data.iptv.isXtreamVodM3uEntry("http://host/series/user/pass/67890.mp4?token=abc"))
        assertTrue(com.nextv.data.iptv.isXtreamVodM3uEntry("https://host/movie/u/p/film.m4v"))
        assertFalse(com.nextv.data.iptv.isXtreamVodM3uEntry("http://host/live/user/pass/123.ts"))
        assertFalse(com.nextv.data.iptv.isXtreamVodM3uEntry("http://host/live/user/pass/123.m3u8"))
        assertFalse(com.nextv.data.iptv.isXtreamVodM3uEntry("https://streams.example.invalid/news/master.m3u8"))
    }

    @Test
    fun iptvSyncManager_m3uSkipsVodEntriesAndClearsSyncProgressOnFinish() = runBlocking {
        val tempDir = kotlin.io.path.createTempDirectory(prefix = "m3u_vod_skip_test_").toFile()
        try {
            val nowMillis = 1_797_595_200_000L
            val vault = TestTxVaultRepository(
                com.nextv.core.crypto.VaultSecrets(
                    iptvProfiles = listOf(
                        com.nextv.core.crypto.IptvProfileSecret(
                            id = "prof-vod-skip",
                            name = "Mixed M3U",
                            mode = com.nextv.core.crypto.IptvMode.M3U,
                            m3uUrl = "https://mock.example.invalid/mixed.m3u",
                        ),
                    ),
                ),
            )
            val mixedM3u = """
                #EXTM3U
                #EXTINF:-1 group-title="Live News",News HD
                http://host.example.invalid/live/u/p/101.ts
                #EXTINF:-1 group-title="Movies",Big Movie (2025)
                http://host.example.invalid/movie/u/p/9001.mkv
                #EXTINF:-1 group-title="Series",Show S01E01
                http://host.example.invalid/series/u/p/8001.mp4?token=1
                #EXTINF:-1 group-title="Live Sports",Sports HD
                http://host.example.invalid/live/u/p/102.m3u8
            """.trimIndent()
            val json = com.nextv.core.network.NexTVHttpClientFactory.createNexTVJson()
            val engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/mixed.m3u" -> respond(
                        content = mixedM3u,
                        status = HttpStatusCode.OK,
                        headers = io.ktor.http.headersOf(io.ktor.http.HttpHeaders.ContentType, "audio/x-mpegurl"),
                    )
                    else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
                }
            }
            val httpClient = com.nextv.core.network.NexTVHttpClientFactory.createHttpClient(engine, json)
            val manager = com.nextv.data.iptv.IptvSyncManager(
                vaultRepository = vault,
                iptvSourceDao = database.iptvSourceDao(),
                categoryDao = database.categoryDao(),
                channelDao = database.channelDao(),
                epgProgramDao = database.epgProgramDao(),
                xtreamApiClient = com.nextv.data.iptv.XtreamApiClient(httpClient, json),
                streamingHttpFetcher = com.nextv.core.network.KtorStreamingHttpFetcher(httpClient),
                m3uParser = com.nextv.data.iptv.M3uStreamingParser(),
                xmltvParser = com.nextv.data.iptv.XmltvStreamingParser(),
                nowProvider = { nowMillis },
                cacheDirProvider = { tempDir },
                database = database,
            )

            withTimeout(5_000L) {
                manager.syncProfile("prof-vod-skip")
            }

            val state = manager.syncState.value as com.nextv.data.iptv.IptvSyncState.Success
            assertEquals(2, state.channelCount)
            assertEquals(null, manager.syncProgress.value)
            val source = database.iptvSourceDao().getByProfileId("prof-vod-skip")!!
            val saved = database.channelDao().getBySourceOnce(source.id)
            assertEquals(listOf("News HD", "Sports HD"), saved.map { it.name })
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun viewModel_globalSqlSearchAndAlphaJump_queryFullVisibleDataset() = runBlocking {
        val nowMs = 1_700_000_000_000L
        val srcId = database.iptvSourceDao().insert(
            IptvSourceEntity(name = "Mock", type = "XTREAM", serverUrl = "https://mock.invalid", createdAtEpoch = 1L),
        )
        val sportsId = database.categoryDao().insert(
            CategoryEntity(sourceId = srcId, externalId = "s", name = "Sports", type = "LIVE", sortOrder = 0),
        )
        val newsId = database.categoryDao().insert(
            CategoryEntity(sourceId = srcId, externalId = "n", name = "News", type = "LIVE", sortOrder = 1),
        )
        database.channelDao().insertAll(
            listOf(
                ChannelEntity(
                    sourceId = srcId,
                    categoryId = sportsId,
                    externalId = "c1",
                    name = "Alpha Sports",
                    streamUrl = "https://mock.invalid/1.m3u8",
                    sortOrder = 0,
                ),
                ChannelEntity(
                    sourceId = srcId,
                    categoryId = newsId,
                    externalId = "c2",
                    name = "Metro News CNN",
                    streamUrl = "https://mock.invalid/2.m3u8",
                    sortOrder = 1,
                ),
                ChannelEntity(
                    sourceId = srcId,
                    categoryId = newsId,
                    externalId = "c3",
                    name = "24/7 Headlines",
                    streamUrl = "https://mock.invalid/3.m3u8",
                    sortOrder = 2,
                ),
            ),
        )

        val vm = LiveTvViewModel(
            channelDao = database.channelDao(),
            categoryDao = database.categoryDao(),
            epgProgramDao = database.epgProgramDao(),
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { nowMs },
            iptvSourceDao = database.iptvSourceDao(),
        )

        // Browse strictly inside Sports
        vm.selectCategory(sportsId)
        val sportsOnly = withTimeout(5_000L) {
            vm.uiState.first { it.selectedCategoryId == sportsId && it.channels.size == 1 }
        }
        assertEquals("Alpha Sports", sportsOnly.channels.single().channel.name)

        // Global SQL search finds CNN inside News even while Sports is selected
        vm.updateSearchQuery("CNN")
        val searchHit = withTimeout(5_000L) {
            vm.uiState.first { it.searchQuery == "CNN" && it.channels.size == 1 && it.channels[0].channel.name == "Metro News CNN" }
        }
        assertEquals("Metro News CNN", searchHit.channels.single().channel.name)

        // Clear search, switch to All Channels, and test SQL Alpha Jump ('M' and '#')
        vm.clearSearchQuery()
        vm.selectCategory(LiveTvUiState.ALL_CATEGORY_ID)
        withTimeout(5_000L) {
            vm.uiState.first { it.searchQuery.isEmpty() && it.channels.size == 3 }
        }

        vm.selectAlphaJump("M")
        val alphaM = withTimeout(5_000L) {
            vm.uiState.first { it.alphaJumpLetter == "M" && it.channels.size == 1 && it.channels[0].channel.name == "Metro News CNN" }
        }
        assertEquals("Metro News CNN", alphaM.channels.single().channel.name)

        vm.selectAlphaJump("#")
        val alphaHash = withTimeout(5_000L) {
            vm.uiState.first { it.alphaJumpLetter == "#" && it.channels.size == 1 && it.channels[0].channel.name == "24/7 Headlines" }
        }
        assertEquals("24/7 Headlines", alphaHash.channels.single().channel.name)

        vm.clearAlphaJump()
        val restoredAll = withTimeout(5_000L) {
            vm.uiState.first { it.alphaJumpLetter == null && it.channels.size == 3 }
        }
        assertEquals(3, restoredAll.channels.size)
    }

    @Test
    fun xtreamDownloadTempFile_cleansUpOnFailure() = runBlocking {
        val tempDir = kotlin.io.path.createTempDirectory(prefix = "xtream_cleanup_test_").toFile()
        try {
            val engine = MockEngine {
                respond(
                    content = "Server error",
                    status = HttpStatusCode.InternalServerError,
                )
            }
            val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; isLenient = true }
            val client = com.nextv.data.iptv.XtreamApiClient(
                httpClient = com.nextv.core.network.NexTVHttpClientFactory.createHttpClient(engine, json),
                json = json,
            )
            var failed = false
            try {
                client.downloadLiveStreamsToTempFile(
                    serverUrl = "https://mock.example.invalid",
                    username = "u",
                    password = "p",
                    cacheDir = tempDir,
                )
            } catch (_: IllegalStateException) {
                failed = true
            }
            assertTrue(failed)
            assertEquals(0, tempDir.listFiles()?.size ?: 0)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun iptvSyncManager_m3uAndXmltvWithRealRoomTransaction_commitsWithoutDeadlock() = runBlocking {
        val tempDir = kotlin.io.path.createTempDirectory(prefix = "m3u_tx_test_").toFile()
        try {
            val nowMillis = 1_797_595_200_000L // 2026-12-18T12:00:00Z
            val vault = TestTxVaultRepository(
                com.nextv.core.crypto.VaultSecrets(
                    iptvProfiles = listOf(
                        com.nextv.core.crypto.IptvProfileSecret(
                            id = "prof-m3u-tx",
                            name = "Mock M3U TX",
                            mode = com.nextv.core.crypto.IptvMode.M3U,
                            m3uUrl = "https://mock.example.invalid/playlist.m3u",
                            xmltvUrl = "https://mock.example.invalid/epg.xml",
                        ),
                    ),
                ),
            )
            val m3uBody = """
                #EXTM3U
                #EXTINF:-1 tvg-id="epg.news" group-title="News",News One HD
                https://streams.example.invalid/news.m3u8
                #EXTINF:-1 tvg-id="epg.sports" group-title="Sports",Sports One HD
                https://streams.example.invalid/sports.m3u8
            """.trimIndent()
            val xmltvBody = """
                <?xml version="1.0" encoding="UTF-8"?>
                <tv>
                  <channel id="epg.news"><display-name>News One</display-name></channel>
                  <channel id="epg.sports"><display-name>Sports One</display-name></channel>
                  <programme start="20261218113000 +0000" stop="20261218130000 +0000" channel="epg.news">
                    <title>Midday Report</title>
                  </programme>
                  <programme start="20261218120000 +0000" stop="20261218140000 +0000" channel="epg.sports">
                    <title>Stadium Live</title>
                  </programme>
                </tv>
            """.trimIndent()

            val json = com.nextv.core.network.NexTVHttpClientFactory.createNexTVJson()
            val engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/playlist.m3u" -> respond(
                        content = m3uBody,
                        status = HttpStatusCode.OK,
                        headers = io.ktor.http.headersOf(io.ktor.http.HttpHeaders.ContentType, "audio/x-mpegurl"),
                    )
                    "/epg.xml" -> respond(
                        content = xmltvBody,
                        status = HttpStatusCode.OK,
                        headers = io.ktor.http.headersOf(io.ktor.http.HttpHeaders.ContentType, "application/xml"),
                    )
                    else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
                }
            }
            val httpClient = com.nextv.core.network.NexTVHttpClientFactory.createHttpClient(engine, json)
            val manager = com.nextv.data.iptv.IptvSyncManager(
                vaultRepository = vault,
                iptvSourceDao = database.iptvSourceDao(),
                categoryDao = database.categoryDao(),
                channelDao = database.channelDao(),
                epgProgramDao = database.epgProgramDao(),
                xtreamApiClient = com.nextv.data.iptv.XtreamApiClient(httpClient, json),
                streamingHttpFetcher = com.nextv.core.network.KtorStreamingHttpFetcher(httpClient),
                m3uParser = com.nextv.data.iptv.M3uStreamingParser(),
                xmltvParser = com.nextv.data.iptv.XmltvStreamingParser(),
                nowProvider = { nowMillis },
                cacheDirProvider = { tempDir },
                database = database,
            )

            withTimeout(5_000L) {
                manager.syncProfile("prof-m3u-tx")
            }

            val state = manager.syncState.value as com.nextv.data.iptv.IptvSyncState.Success
            assertEquals(null, state.warning)
            assertEquals(2, state.channelCount)
            assertEquals(2, state.programCount)
            val source = database.iptvSourceDao().getByProfileId("prof-m3u-tx")!!
            assertEquals(2, database.categoryDao().getBySourceOnce(source.id).size)
            assertEquals(2, database.channelDao().getBySourceOnce(source.id).size)
            assertEquals(2, database.epgProgramDao().observeCount().first())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun iptvSyncManager_xtreamObjectJsonAndXmltvWithRealRoomTransaction_commitsWithoutDeadlock() = runBlocking {
        val tempDir = kotlin.io.path.createTempDirectory(prefix = "xtream_tx_test_").toFile()
        try {
            val nowMillis = 1_797_595_200_000L // 2026-12-18T12:00:00Z
            val vault = TestTxVaultRepository(
                com.nextv.core.crypto.VaultSecrets(
                    iptvProfiles = listOf(
                        com.nextv.core.crypto.IptvProfileSecret(
                            id = "prof-xtream-tx",
                            name = "Mock Xtream TX",
                            mode = com.nextv.core.crypto.IptvMode.XTREAM,
                            serverUrl = "https://xtream.example.invalid",
                            username = "u",
                            password = "p",
                        ),
                    ),
                ),
            )
            val xmltvBody = """
                <?xml version="1.0" encoding="UTF-8"?>
                <tv>
                  <channel id="epg.one"><display-name>Channel One</display-name></channel>
                  <programme start="20261218113000 +0000" stop="20261218130000 +0000" channel="epg.one">
                    <title>Live Show</title>
                  </programme>
                </tv>
            """.trimIndent()
            val json = com.nextv.core.network.NexTVHttpClientFactory.createNexTVJson()
            val engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/player_api.php" -> when (request.url.parameters["action"]) {
                        null -> respond(
                            content = """{"user_info":{"auth":1,"status":"Active"}}""",
                            status = HttpStatusCode.OK,
                            headers = io.ktor.http.headersOf(io.ktor.http.HttpHeaders.ContentType, "application/json"),
                        )
                        "get_live_categories" -> respond(
                            content = """[{"category_id":"10","category_name":"General"}]""",
                            status = HttpStatusCode.OK,
                            headers = io.ktor.http.headersOf(io.ktor.http.HttpHeaders.ContentType, "application/json"),
                        )
                        "get_live_streams" -> respond(
                            content = """{"0":{"num":1,"name":"Channel One","stream_id":101,"category_id":"10","epg_channel_id":"epg.one"},"3":{"num":2,"name":"Channel Two","stream_id":102,"category_id":"10"}}""",
                            status = HttpStatusCode.OK,
                            headers = io.ktor.http.headersOf(io.ktor.http.HttpHeaders.ContentType, "application/json"),
                        )
                        else -> respond(content = "[]", status = HttpStatusCode.OK)
                    }
                    "/xmltv.php" -> respond(
                        content = xmltvBody,
                        status = HttpStatusCode.OK,
                        headers = io.ktor.http.headersOf(io.ktor.http.HttpHeaders.ContentType, "application/xml"),
                    )
                    else -> respond(content = "Not Found", status = HttpStatusCode.NotFound)
                }
            }
            val httpClient = com.nextv.core.network.NexTVHttpClientFactory.createHttpClient(engine, json)
            val manager = com.nextv.data.iptv.IptvSyncManager(
                vaultRepository = vault,
                iptvSourceDao = database.iptvSourceDao(),
                categoryDao = database.categoryDao(),
                channelDao = database.channelDao(),
                epgProgramDao = database.epgProgramDao(),
                xtreamApiClient = com.nextv.data.iptv.XtreamApiClient(httpClient, json),
                streamingHttpFetcher = com.nextv.core.network.KtorStreamingHttpFetcher(httpClient),
                m3uParser = com.nextv.data.iptv.M3uStreamingParser(),
                xmltvParser = com.nextv.data.iptv.XmltvStreamingParser(),
                nowProvider = { nowMillis },
                cacheDirProvider = { tempDir },
                database = database,
            )

            withTimeout(5_000L) {
                manager.syncProfile("prof-xtream-tx")
            }

            val state = manager.syncState.value as com.nextv.data.iptv.IptvSyncState.Success
            assertEquals(null, state.warning)
            assertEquals(2, state.channelCount)
            assertEquals(1, state.programCount)
            val source = database.iptvSourceDao().getByProfileId("prof-xtream-tx")!!
            assertEquals(2, database.channelDao().getBySourceOnce(source.id).size)
            assertEquals(1, database.epgProgramDao().observeCount().first())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun resolveLiveTvEntryChannelId_alwaysReturnsVisibleComposedTarget() {
        fun row(id: Long): LiveTvChannelRowUi = LiveTvChannelRowUi(
            channel = ChannelEntity(
                id = id,
                sourceId = 1L,
                externalId = "ext_$id",
                name = "Channel $id",
                streamUrl = "https://example.invalid/$id.ts",
                channelNumber = id.toInt(),
            ),
            displayNumber = id.toInt(),
            currentProgramTitle = "Live",
            currentProgramTimeRange = null,
            progressFraction = 0f,
            hasGuideData = false,
            playbackRequest = com.nextv.player.PlaybackRequest.LiveChannel(
                channelId = id,
                channelName = "Channel $id",
                streamUrl = "https://example.invalid/$id.ts",
            ),
        )

        val rows = (1L..250L).map { row(it) }

        // 1. Empty list returns null
        assertEquals(
            null,
            resolveLiveTvEntryChannelId(
                channels = emptyList(),
                lastFocusedChannelId = 1L,
                stageFocusedChannelId = 1L,
                visibleIndexRange = null,
            ),
        )

        // 2. Stale lastFocusedChannelId (deleted/replaced after re-sync) falls back to first visible row
        assertEquals(
            1L,
            resolveLiveTvEntryChannelId(
                channels = rows,
                lastFocusedChannelId = 99_999L,
                stageFocusedChannelId = null,
                visibleIndexRange = 0..7,
            ),
        )

        // 3. Off-screen lastFocusedChannelId falls back to visible stageFocusedChannelId
        assertEquals(
            15L,
            resolveLiveTvEntryChannelId(
                channels = rows,
                lastFocusedChannelId = 200L,
                stageFocusedChannelId = 15L,
                visibleIndexRange = 10..18,
            ),
        )

        // 4. Off-screen lastFocusedChannelId and off-screen stageFocusedChannelId fall back to visible start
        assertEquals(
            11L,
            resolveLiveTvEntryChannelId(
                channels = rows,
                lastFocusedChannelId = 200L,
                stageFocusedChannelId = 201L,
                visibleIndexRange = 10..18,
            ),
        )

        // 5. Visible lastFocusedChannelId is preserved
        assertEquals(
            14L,
            resolveLiveTvEntryChannelId(
                channels = rows,
                lastFocusedChannelId = 14L,
                stageFocusedChannelId = 15L,
                visibleIndexRange = 10..18,
            ),
        )

        // 6. Pre-layout (visibleIndexRange == null) bounds lookup to fallbackFirstIndex..(fallbackFirstIndex + 8)
        assertEquals(
            1L,
            resolveLiveTvEntryChannelId(
                channels = rows,
                lastFocusedChannelId = 201L, // index 200 (off-screen)
                stageFocusedChannelId = null,
                visibleIndexRange = null,
                fallbackFirstIndex = 0,
            ),
        )
        assertEquals(
            6L,
            resolveLiveTvEntryChannelId(
                channels = rows,
                lastFocusedChannelId = 6L, // index 5 (inside 0..8)
                stageFocusedChannelId = null,
                visibleIndexRange = null,
                fallbackFirstIndex = 0,
            ),
        )
    }

    private class TestTxVaultRepository(
        initialSecrets: com.nextv.core.crypto.VaultSecrets,
    ) : com.nextv.core.crypto.VaultRepository {
        private val secretsFlow = kotlinx.coroutines.flow.MutableStateFlow(initialSecrets)
        private val prefsFlow = kotlinx.coroutines.flow.MutableStateFlow(com.nextv.core.crypto.PlaybackPrefs())
        override val secrets = secretsFlow
        override val playbackPrefs = prefsFlow
        override suspend fun currentSecrets() = secretsFlow.value
        override suspend fun applyPairingUpdate(submission: com.nextv.core.crypto.PairingSubmission) = Unit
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
        override suspend fun updatePlaybackPrefs(transform: (com.nextv.core.crypto.PlaybackPrefs) -> com.nextv.core.crypto.PlaybackPrefs) {
            prefsFlow.value = transform(prefsFlow.value)
        }
    }
}

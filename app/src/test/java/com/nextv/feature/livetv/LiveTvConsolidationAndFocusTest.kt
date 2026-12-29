package com.nextv.feature.livetv

import android.app.Application
import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nextv.data.cache.WarmTabStateStore
import com.nextv.data.db.NexTVDatabase
import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.player.PlaybackRequest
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LiveTvConsolidationAndFocusTest {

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

    private fun sampleRow(id: Long, name: String): LiveTvChannelRowUi = LiveTvChannelRowUi(
        channel = ChannelEntity(
            id = id,
            sourceId = 1L,
            externalId = "ch-$id",
            name = name,
            streamUrl = "https://mock.example.invalid/$id.m3u8",
        ),
        displayNumber = id.toInt(),
        currentProgramTitle = "Live",
        currentProgramTimeRange = null,
        progressFraction = 0f,
        hasGuideData = false,
        playbackRequest = PlaybackRequest.LiveChannel(
            channelId = id,
            streamUrl = "https://mock.example.invalid/$id.m3u8",
            channelName = name,
        ),
    )

    @Test
    fun returnFocusPolicy_prioritizesPipThenCategoryLastThenGlobalThenFirst() {
        val rows = listOf(sampleRow(1L, "A"), sampleRow(2L, "B"), sampleRow(3L, "C"))

        assertEquals(
            3L,
            LiveTvReturnFocusPolicy.resolveChannelId(
                visibleChannels = rows,
                activePipChannelId = 3L,
                categoryLastChannelId = 2L,
                globalLastChannelId = 1L,
            ),
        )
        // PiP channel outside visible category falls back to category last focused channel
        assertEquals(
            2L,
            LiveTvReturnFocusPolicy.resolveChannelId(
                visibleChannels = rows,
                activePipChannelId = 99L,
                categoryLastChannelId = 2L,
                globalLastChannelId = 1L,
            ),
        )
        // Category last missing falls back to global last focused channel
        assertEquals(
            1L,
            LiveTvReturnFocusPolicy.resolveChannelId(
                visibleChannels = rows,
                activePipChannelId = null,
                categoryLastChannelId = 88L,
                globalLastChannelId = 1L,
            ),
        )
        // Everything missing falls back to first visible channel (never categories)
        assertEquals(
            1L,
            LiveTvReturnFocusPolicy.resolveChannelId(
                visibleChannels = rows,
                activePipChannelId = null,
                categoryLastChannelId = null,
                globalLastChannelId = null,
            ),
        )
        assertNull(
            LiveTvReturnFocusPolicy.resolveChannelId(
                visibleChannels = emptyList(),
                activePipChannelId = 1L,
                categoryLastChannelId = 1L,
                globalLastChannelId = 1L,
            ),
        )
    }

    @Test
    fun viewModel_preservesPerCategoryPositionAndLastChannelAcrossTabsAndHide() = runBlocking {
        val sourceId = database.iptvSourceDao().insert(
            IptvSourceEntity(name = "Mock", type = "XTREAM", serverUrl = "https://mock.invalid", createdAtEpoch = 1L),
        )
        val catA = database.categoryDao().insert(
            CategoryEntity(sourceId = sourceId, externalId = "news", name = "News", type = "LIVE", sortOrder = 0),
        )
        val catB = database.categoryDao().insert(
            CategoryEntity(sourceId = sourceId, externalId = "sports", name = "Sports", type = "LIVE", sortOrder = 1),
        )
        val ids = database.channelDao().insertAll(
            listOf(
                ChannelEntity(sourceId = sourceId, categoryId = catA, externalId = "a1", name = "News 1", streamUrl = "https://x.invalid/1.m3u8"),
                ChannelEntity(sourceId = sourceId, categoryId = catA, externalId = "a2", name = "News 2", streamUrl = "https://x.invalid/2.m3u8"),
                ChannelEntity(sourceId = sourceId, categoryId = catB, externalId = "b1", name = "Sports 1", streamUrl = "https://x.invalid/3.m3u8"),
                ChannelEntity(sourceId = sourceId, categoryId = catB, externalId = "b2", name = "Sports 2", streamUrl = "https://x.invalid/4.m3u8"),
            ),
        )
        val warmStore = WarmTabStateStore()

        val vm1 = LiveTvViewModel(
            channelDao = database.channelDao(),
            categoryDao = database.categoryDao(),
            epgProgramDao = database.epgProgramDao(),
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { 1_700_000_000_000L },
            warmTabStateStore = warmStore,
        )

        vm1.selectCategory(catA)
        vm1.rememberFocusedChannel(categoryId = catA, channelId = ids[1], firstVisibleItemIndex = 1, firstVisibleItemScrollOffset = 24)
        val initialA = withTimeout(5_000L) {
            vm1.uiState.first { it.selectedCategoryId == catA && it.lastFocusedChannelId == ids[1] }
        }
        assertEquals(catA, initialA.selectedCategoryId)

        // Switching to Category B saves/remembers B separately without wiping A
        vm1.selectCategory(catB)
        vm1.rememberFocusedChannel(categoryId = catB, channelId = ids[3], firstVisibleItemIndex = 1, firstVisibleItemScrollOffset = 12)
        val stateB = withTimeout(5_000L) {
            vm1.uiState.first { it.selectedCategoryId == catB && it.lastFocusedChannelId == ids[3] }
        }
        assertEquals(ids[1], stateB.categoryPositions[catA]?.lastFocusedChannelId)
        assertEquals(24, stateB.categoryPositions[catA]?.firstVisibleItemScrollOffset)
        assertEquals(ids[3], stateB.categoryPositions[catB]?.lastFocusedChannelId)

        // Explicit return to Category A restores exact remembered channel & scroll
        vm1.selectCategory(catA)
        val stateA = withTimeout(5_000L) {
            vm1.uiState.first { it.selectedCategoryId == catA && it.lastFocusedChannelId == ids[1] }
        }
        assertEquals(ids[1], stateA.lastFocusedChannelId)
        assertEquals(1, stateA.categoryPositions[catA]?.firstVisibleItemIndex)
        assertEquals(24, stateA.categoryPositions[catA]?.firstVisibleItemScrollOffset)

        // Fresh ViewModel sharing warmStore restores category + focus state immediately on frame 1
        val vm2 = LiveTvViewModel(
            channelDao = database.channelDao(),
            categoryDao = database.categoryDao(),
            epgProgramDao = database.epgProgramDao(),
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { 1_700_000_000_000L },
            warmTabStateStore = warmStore,
        )
        assertEquals(catA, vm2.uiState.value.selectedCategoryId)
        assertEquals(ids[1], vm2.uiState.value.lastFocusedChannelId)
        assertEquals(24, vm2.uiState.value.categoryPositions[catA]?.firstVisibleItemScrollOffset)

        // Hiding the remembered channel clears stale focus memory cleanly
        vm2.hideChannel(ids[1])
        val afterHide = withTimeout(5_000L) {
            vm2.uiState.first { it.lastFocusedChannelId == null }
        }
        assertNull(afterHide.lastFocusedChannelId)
        assertNull(afterHide.categoryPositions[catA]?.lastFocusedChannelId)
    }

    @Test
    fun categoriesPolicy_defaultsCollapsedAndFormatsConciseLabel() {
        assertFalse(LiveTvCategoriesPolicy.DEFAULT_CATEGORIES_OPEN)
        assertEquals(
            "Categories",
            LiveTvCategoriesPolicy.formatCategoriesPillLabel(LiveTvUiState.ALL_CATEGORY_ID, "All Channels"),
        )
        assertEquals(
            "Sports",
            LiveTvCategoriesPolicy.formatCategoriesPillLabel(10L, " Sports "),
        )
        assertEquals(
            "Categories",
            LiveTvCategoriesPolicy.formatCategoriesPillLabel(10L, "   "),
        )
    }

    @Test
    fun hidingFlaggedChannelViaWarmStore_updatesHiddenPersistenceAndAdvancesReturnFocus() = runBlocking {
        val sourceId = database.iptvSourceDao().insert(
            IptvSourceEntity(name = "Mock", type = "XTREAM", serverUrl = "https://mock.invalid", createdAtEpoch = 1L),
        )
        val catA = database.categoryDao().insert(
            CategoryEntity(sourceId = sourceId, externalId = "news", name = "News", type = "LIVE", sortOrder = 0),
        )
        val ids = database.channelDao().insertAll(
            listOf(
                ChannelEntity(sourceId = sourceId, categoryId = catA, externalId = "c1", name = "Dead 1", streamUrl = "https://x.invalid/1.m3u8"),
                ChannelEntity(sourceId = sourceId, categoryId = catA, externalId = "c2", name = "Alive 2", streamUrl = "https://x.invalid/2.m3u8"),
            ),
        )
        val warmStore = WarmTabStateStore()
        val vm = LiveTvViewModel(
            channelDao = database.channelDao(),
            categoryDao = database.categoryDao(),
            epgProgramDao = database.epgProgramDao(),
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { 1_700_000_000_000L },
            warmTabStateStore = warmStore,
        )
        vm.selectCategory(catA)
        vm.rememberFocusedChannel(categoryId = catA, channelId = ids[0], firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 0)
        withTimeout(5_000L) {
            vm.uiState.first { it.channels.size == 2 && it.lastFocusedChannelId == ids[0] }
        }

        // Simulate PlayerViewModel hiding Dead 1 and advancing focus to Alive 2
        warmStore.updateLiveTvFocusAfterChannelHidden(hiddenChannelId = ids[0], nextChannelId = ids[1])
        database.channelDao().setHidden(ids[0], true)

        val updated = withTimeout(5_000L) {
            vm.uiState.first { it.channels.size == 1 && it.lastFocusedChannelId == ids[1] }
        }
        assertEquals(listOf("Alive 2"), updated.channels.map { it.channel.name })
        assertEquals(ids[1], updated.categoryPositions[catA]?.lastFocusedChannelId)
        assertEquals(listOf("Dead 1"), database.channelDao().getHiddenChannelsOnce().map { it.name })
    }
}

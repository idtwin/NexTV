package com.nextv.feature.livetv

import android.app.Application
import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nextv.data.cache.LiveLineupOrganizerStore
import com.nextv.data.cache.RecentLiveChannelsStore
import com.nextv.data.cache.WarmTabStateStore
import com.nextv.data.db.NexTVDatabase
import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.player.ActiveLiveSessionStore
import com.nextv.player.LiveSessionUpdateSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.io.path.createTempDirectory

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LiveTvSessionAndPreviewTest {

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
    fun activeLiveSessionStore_mapsDrawerKeysAndGroupIdsLosslessly() {
        assertEquals(
            LiveTvUiState.ALL_CATEGORY_ID to null,
            ActiveLiveSessionStore.drawerKeyToGroup("all"),
        )
        assertEquals(
            LiveTvUiState.FAVORITES_CATEGORY_ID to null,
            ActiveLiveSessionStore.drawerKeyToGroup("favorites"),
        )
        assertEquals(
            LiveTvUiState.RECENT_CATEGORY_ID to null,
            ActiveLiveSessionStore.drawerKeyToGroup("recent"),
        )
        assertEquals(
            42L to null,
            ActiveLiveSessionStore.drawerKeyToGroup("cat:42"),
        )
        val customId = "cg_weekend"
        val syntheticId = LiveLineupOrganizerStore.syntheticCategoryIdForCustomGroup(customId)
        assertEquals(
            syntheticId to customId,
            ActiveLiveSessionStore.drawerKeyToGroup("custom:$customId"),
        )

        assertEquals("all", ActiveLiveSessionStore.groupToDrawerKey(LiveTvUiState.ALL_CATEGORY_ID, null))
        assertEquals("favorites", ActiveLiveSessionStore.groupToDrawerKey(LiveTvUiState.FAVORITES_CATEGORY_ID, null))
        assertEquals("recent", ActiveLiveSessionStore.groupToDrawerKey(LiveTvUiState.RECENT_CATEGORY_ID, null))
        assertEquals("cat:42", ActiveLiveSessionStore.groupToDrawerKey(42L, null))
        assertEquals("custom:$customId", ActiveLiveSessionStore.groupToDrawerKey(syntheticId, customId))
    }

    @Test
    fun fullscreenSessionSync_updatesGuideActiveGroupAndTargetChannelAcrossAllGroupKinds() = runBlocking {
        val tempDir = createTempDirectory("livetv_session_sync_").toFile()
        try {
            val json = Json { ignoreUnknownKeys = true }
            val organizerStore = LiveLineupOrganizerStore(
                storeFile = File(tempDir, LiveLineupOrganizerStore.FILE_NAME),
                json = json,
            )
            val recentStore = RecentLiveChannelsStore(
                storeFile = File(tempDir, RecentLiveChannelsStore.FILE_NAME),
                json = json,
            )
            val warmStore = WarmTabStateStore()
            val sessionStore = ActiveLiveSessionStore()

            val srcId = database.iptvSourceDao().insert(
                IptvSourceEntity(name = "Main", type = "XTREAM", serverUrl = "https://x.invalid", createdAtEpoch = 1L),
            )
            val catNews = database.categoryDao().insert(
                CategoryEntity(sourceId = srcId, externalId = "news", name = "News", type = "LIVE", sortOrder = 0),
            )
            val catSports = database.categoryDao().insert(
                CategoryEntity(sourceId = srcId, externalId = "sports", name = "Sports", type = "LIVE", sortOrder = 1),
            )
            val ids = database.channelDao().insertAll(
                listOf(
                    ChannelEntity(sourceId = srcId, categoryId = catNews, externalId = "n1", name = "News One", streamUrl = "https://x.invalid/n1.ts"),
                    ChannelEntity(sourceId = srcId, categoryId = catSports, externalId = "s1", name = "Sports One", streamUrl = "https://x.invalid/s1.ts"),
                    ChannelEntity(sourceId = srcId, categoryId = catSports, externalId = "s2", name = "Sports Two", streamUrl = "https://x.invalid/s2.ts", isFavorite = true),
                ),
            )
            recentStore.recordTuned(ids[0])
            val customGroup = organizerStore.createCustomGroup("Weekend", listOf(ids[2], ids[0]))!!
            val customSyntheticId = LiveLineupOrganizerStore.syntheticCategoryIdForCustomGroup(customGroup.id)

            val vm = LiveTvViewModel(
                channelDao = database.channelDao(),
                categoryDao = database.categoryDao(),
                epgProgramDao = database.epgProgramDao(),
                epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
                nowProvider = { 1_700_000_000_000L },
                iptvSourceDao = database.iptvSourceDao(),
                warmTabStateStore = warmStore,
                recentLiveChannelsStore = recentStore,
                liveLineupOrganizerStore = organizerStore,
                activeLiveSessionStore = sessionStore,
            )

            // User starts inside News in the Guide
            vm.selectCategory(catNews)
            withTimeout(5_000L) {
                vm.uiState.first { it.selectedCategoryId == catNews && it.channels.size == 1 }
            }

            // 1. Fullscreen drawer switches to Sports category and tunes Sports Two
            sessionStore.updateActiveChannel(
                groupId = catSports,
                customGroupId = null,
                channelId = ids[2],
                source = LiveSessionUpdateSource.FULLSCREEN_PLAYER,
            )
            val afterSports = withTimeout(5_000L) {
                vm.uiState.first { it.selectedCategoryId == catSports && it.channels.size == 2 }
            }
            assertEquals(ids[2], vm.resolveReturnChannelId(afterSports.channels, vm.activeSessionChannelId()))

            // 2. Fullscreen drawer switches to Favorites
            sessionStore.updateActiveChannel(
                groupId = LiveTvUiState.FAVORITES_CATEGORY_ID,
                customGroupId = null,
                channelId = ids[2],
                source = LiveSessionUpdateSource.FULLSCREEN_PLAYER,
            )
            val afterFav = withTimeout(5_000L) {
                vm.uiState.first { it.selectedCategoryId == LiveTvUiState.FAVORITES_CATEGORY_ID && it.channels.size == 1 }
            }
            assertEquals(ids[2], afterFav.channels.single().channel.id)

            // 3. Fullscreen drawer switches to Recent
            sessionStore.updateActiveChannel(
                groupId = LiveTvUiState.RECENT_CATEGORY_ID,
                customGroupId = null,
                channelId = ids[0],
                source = LiveSessionUpdateSource.FULLSCREEN_PLAYER,
            )
            val afterRecent = withTimeout(5_000L) {
                vm.uiState.first { it.selectedCategoryId == LiveTvUiState.RECENT_CATEGORY_ID && it.channels.size == 1 }
            }
            assertEquals(ids[0], afterRecent.channels.single().channel.id)

            // 4. Fullscreen drawer switches to Custom Group
            sessionStore.updateActiveChannel(
                groupId = customSyntheticId,
                customGroupId = customGroup.id,
                channelId = ids[2],
                source = LiveSessionUpdateSource.FULLSCREEN_PLAYER,
            )
            val afterCustom = withTimeout(5_000L) {
                vm.uiState.first { it.selectedCategoryId == customSyntheticId && it.channels.size == 2 }
            }
            assertEquals(listOf(ids[2], ids[0]), afterCustom.channels.map { it.channel.id })
            assertEquals(ids[2], vm.resolveReturnChannelId(afterCustom.channels, vm.activeSessionChannelId()))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun loadGroupPreviewChannels_boundsTo50CleansNamesWorksOnHiddenGroupAndDoesNotMutateVisibility() = runBlocking {
        val srcId = database.iptvSourceDao().insert(
            IptvSourceEntity(name = "Main", type = "XTREAM", serverUrl = "https://x.invalid", createdAtEpoch = 1L),
        )
        val hiddenCatId = database.categoryDao().insert(
            CategoryEntity(sourceId = srcId, externalId = "hid", name = "US | Hidden Sports", type = "LIVE", isHidden = true),
        )
        val entities = (1..65).map { idx ->
            ChannelEntity(
                sourceId = srcId,
                categoryId = hiddenCatId,
                externalId = "ch_$idx",
                name = if (idx == 1) "US | ESPN 4K HEVC" else "UK: Channel $idx FHD",
                streamUrl = "https://x.invalid/$idx.ts",
                channelNumber = idx,
                sortOrder = idx,
            )
        } + ChannelEntity(
            sourceId = srcId,
            categoryId = hiddenCatId,
            externalId = "ch_hidden_one",
            name = "Dead Channel",
            streamUrl = "https://x.invalid/dead.ts",
            channelNumber = 999,
            isHidden = true,
            sortOrder = 999,
        )
        database.channelDao().insertAll(entities)

        val vm = LiveTvViewModel(
            channelDao = database.channelDao(),
            categoryDao = database.categoryDao(),
            epgProgramDao = database.epgProgramDao(),
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { 1_700_000_000_000L },
            iptvSourceDao = database.iptvSourceDao(),
        )

        val preview = vm.loadGroupPreviewChannels(hiddenCatId)
        assertEquals(hiddenCatId, preview.categoryId)
        assertEquals(50, preview.channels.size)
        assertEquals(65, preview.totalCount)
        assertEquals(15, preview.overflowCount)

        // First preview item is formatted cleanly with quality badges extracted
        assertEquals(1, preview.channels.first().displayNumber)
        assertEquals("ESPN", preview.channels.first().displayName)
        assertEquals(listOf("4K", "HEVC"), preview.channels.first().qualityBadges)

        // Previewing a hidden category must NOT mutate its visibility flag in Room
        val categoryAfter = database.categoryDao().getAll().first().single { it.id == hiddenCatId }
        assertTrue(categoryAfter.isHidden)
    }
}

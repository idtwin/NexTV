package com.nextv.feature.livetv

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nextv.data.db.NexTVDatabase
import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.EpgProgramEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.feature.epg.EpgGridBuilder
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LiveTvViewModelTest {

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
    fun emptyDatabase_exposesZeroChannelsAndAllAndFavoritesCategories() = runBlocking {
        val viewModel = LiveTvViewModel(
            channelDao = database.channelDao(),
            categoryDao = database.categoryDao(),
            epgProgramDao = database.epgProgramDao(),
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { 1_700_000_000_000L },
        )

        val state = withTimeout(5_000L) {
            viewModel.uiState.first { it.categories.isNotEmpty() }
        }

        assertEquals(0, state.totalChannelCount)
        assertEquals(2, state.categories.size)
        assertTrue(state.channels.isEmpty())
    }

    @Test
    fun categoryFilteringAndFavoriteTogglePersistToRoom() = runBlocking {
        val nowMs = 1_700_000_000_000L
        val sourceId = database.iptvSourceDao().insert(
            IptvSourceEntity(
                name = "Mock Source",
                type = "XTREAM",
                serverUrl = "https://mock.example.invalid",
                createdAtEpoch = 1_700_000_000L,
            ),
        )
        val newsCatId = database.categoryDao().insert(
            CategoryEntity(
                sourceId = sourceId,
                externalId = "news",
                name = "News",
                type = "LIVE",
                sortOrder = 1,
            ),
        )
        val sportsCatId = database.categoryDao().insert(
            CategoryEntity(
                sourceId = sourceId,
                externalId = "sports",
                name = "Sports",
                type = "LIVE",
                sortOrder = 2,
            ),
        )

        val insertedIds = database.channelDao().insertAll(
            listOf(
                ChannelEntity(
                    sourceId = sourceId,
                    categoryId = newsCatId,
                    externalId = "ch-news",
                    epgChannelId = "epg.news",
                    name = "Mock News HD",
                    streamUrl = "https://mock.example.invalid/live/1.m3u8",
                    sortOrder = 1,
                ),
                ChannelEntity(
                    sourceId = sourceId,
                    categoryId = sportsCatId,
                    externalId = "ch-sports",
                    epgChannelId = null,
                    name = "Mock Sports 1",
                    streamUrl = "https://mock.example.invalid/live/2.ts",
                    sortOrder = 2,
                ),
            ),
        )

        database.epgProgramDao().insertAll(
            listOf(
                EpgProgramEntity(
                    epgChannelId = "epg.news",
                    title = "Evening Report",
                    startEpoch = nowMs - 600_000L,
                    endEpoch = nowMs + 1_200_000L,
                ),
            ),
        )

        val viewModel = LiveTvViewModel(
            channelDao = database.channelDao(),
            categoryDao = database.categoryDao(),
            epgProgramDao = database.epgProgramDao(),
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { nowMs },
        )

        val initial = withTimeout(5_000L) {
            viewModel.uiState.first { it.totalChannelCount == 2 && it.channels.size == 2 }
        }
        assertEquals("Evening Report", initial.channels[0].currentProgramTitle)
        assertTrue(initial.channels[0].hasGuideData)
        assertEquals(EpgGridBuilder.NO_GUIDE_TITLE, initial.channels[1].currentProgramTitle)
        assertFalse(initial.channels[1].hasGuideData)

        // Filter to Sports category
        viewModel.selectCategory(sportsCatId)
        val sportsState = withTimeout(5_000L) {
            viewModel.uiState.first { it.selectedCategoryId == sportsCatId && it.channels.size == 1 }
        }
        assertEquals("Mock Sports 1", sportsState.channels.single().channel.name)

        // Toggle favorite on News channel and inspect Favorites category
        viewModel.toggleFavorite(channelId = insertedIds[0], isCurrentlyFavorite = false)
        viewModel.selectCategory(LiveTvUiState.FAVORITES_CATEGORY_ID)
        val favState = withTimeout(5_000L) {
            viewModel.uiState.first {
                it.selectedCategoryId == LiveTvUiState.FAVORITES_CATEGORY_ID &&
                    it.channels.size == 1
            }
        }
        assertEquals("Mock News HD", favState.channels.single().channel.name)
        assertEquals(1, favState.categories.first { it.id == LiveTvUiState.FAVORITES_CATEGORY_ID }.channelCount)
    }
}

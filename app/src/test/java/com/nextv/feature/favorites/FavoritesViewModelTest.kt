package com.nextv.feature.favorites

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nextv.data.db.NexTVDatabase
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.EpgProgramEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.db.entity.VodFavoriteEntity
import com.nextv.data.db.entity.WatchProgressEntity
import com.nextv.data.iptv.EpgQueryHelper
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class FavoritesViewModelTest {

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
    fun favoritesViewModel_combinesProgressFavoriteChannelsAndVodWatchlist() = runBlocking {
        val nowMs = Instant.parse("2026-12-18T14:15:00Z").toEpochMilli()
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
                    epgChannelId = "epg.fav",
                    name = "Favorite Cinema",
                    streamUrl = "https://portal.example.invalid/live/1.ts",
                    isFavorite = true,
                ),
                ChannelEntity(
                    sourceId = sourceId,
                    externalId = "ch-2",
                    epgChannelId = "epg.regular",
                    name = "Non-Favorite Channel",
                    streamUrl = "https://portal.example.invalid/live/2.ts",
                    isFavorite = false,
                ),
            ),
        )
        database.epgProgramDao().insertAll(
            listOf(
                EpgProgramEntity(
                    epgChannelId = "epg.fav",
                    title = "Evening Showcase",
                    startEpoch = Instant.parse("2026-12-18T14:00:00Z").toEpochMilli(),
                    endEpoch = Instant.parse("2026-12-18T15:00:00Z").toEpochMilli(),
                ),
            ),
        )

        database.watchProgressDao().upsert(
            WatchProgressEntity(
                mediaKey = "movie:101",
                mediaType = "movie",
                title = "Resumed Feature",
                posterUrl = "https://image.tmdb.org/t/p/w500/resumed.jpg",
                positionMs = 1_800_000L,
                durationMs = 5_400_000L,
                updatedAtEpoch = nowMs,
                isCompleted = false,
            ),
        )
        database.watchProgressDao().upsert(
            WatchProgressEntity(
                mediaKey = "movie:102",
                mediaType = "movie",
                title = "Finished Film",
                positionMs = 5_400_000L,
                durationMs = 5_400_000L,
                updatedAtEpoch = nowMs - 1_000L,
                isCompleted = true,
            ),
        )

        database.vodFavoriteDao().upsert(
            VodFavoriteEntity(
                mediaKey = "tv:202",
                tmdbId = 202L,
                mediaType = "tv",
                title = "Saved Series",
                releaseYear = "2026",
                rating = 8.5,
                addedAtEpoch = nowMs,
            ),
        )

        val viewModel = FavoritesViewModel(
            watchProgressDao = database.watchProgressDao(),
            channelDao = database.channelDao(),
            epgProgramDao = database.epgProgramDao(),
            vodFavoriteDao = database.vodFavoriteDao(),
            epgQueryHelper = EpgQueryHelper(database.epgProgramDao()),
            nowProvider = { nowMs },
        )

        val state = withTimeout(5_000L) {
            viewModel.uiState.first {
                it.continueWatching.size == 1 &&
                    it.favoriteChannels.size == 1 &&
                    it.watchlistItems.size == 1
            }
        }

        val cw = state.continueWatching.first()
        assertEquals("movie:101", cw.mediaKey)
        assertEquals("Resumed Feature", cw.title)
        assertEquals(60L.toString() + "m left", cw.remainingLabel)
        assertEquals(1_800_000L, cw.playbackRequest.resumePositionMs)

        val favChannel = state.favoriteChannels.first()
        assertEquals("Favorite Cinema", favChannel.channel.name)
        assertEquals("Evening Showcase", favChannel.programTitle)

        val savedVod = state.watchlistItems.first()
        assertEquals(202L, savedVod.tmdbId)
        assertEquals("tv", savedVod.mediaType)
        assertEquals("Saved Series", savedVod.title)

        viewModel.removeWatchProgress("movie:101")
        val afterRemove = withTimeout(5_000L) {
            viewModel.uiState.first { it.continueWatching.isEmpty() }
        }
        assertTrue(afterRemove.continueWatching.isEmpty())
    }
}

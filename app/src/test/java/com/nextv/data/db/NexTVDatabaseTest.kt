package com.nextv.data.db

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nextv.data.db.dao.CategoryDao
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.EpgProgramEntity
import com.nextv.data.db.entity.IptvSourceEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class NexTVDatabaseTest {
    private lateinit var database: NexTVDatabase
    private lateinit var iptvSourceDao: IptvSourceDao
    private lateinit var categoryDao: CategoryDao
    private lateinit var channelDao: ChannelDao
    private lateinit var epgProgramDao: EpgProgramDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room
            .inMemoryDatabaseBuilder(context, NexTVDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        iptvSourceDao = database.iptvSourceDao()
        categoryDao = database.categoryDao()
        channelDao = database.channelDao()
        epgProgramDao = database.epgProgramDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun insertAndQueryChannels_verifiesCategoryNameAndEpgLookup() = runTest {
        val sourceId = iptvSourceDao.insert(
            IptvSourceEntity(
                name = "Mock Fixture Source",
                type = "M3U",
                serverUrl = "https://example.invalid/playlist.m3u",
                epgUrl = "https://example.invalid/epg.xml",
                createdAtEpoch = 1_700_000_000L,
            ),
        )
        val newsCategoryId = categoryDao.insert(
            CategoryEntity(
                sourceId = sourceId,
                externalId = "cat-news",
                name = "News",
                type = "LIVE",
                sortOrder = 1,
            ),
        )
        val sportsCategoryId = categoryDao.insert(
            CategoryEntity(
                sourceId = sourceId,
                externalId = "cat-sports",
                name = "Sports",
                type = "LIVE",
                sortOrder = 2,
            ),
        )

        val insertedIds = channelDao.insertAll(
            listOf(
                ChannelEntity(
                    sourceId = sourceId,
                    categoryId = newsCategoryId,
                    externalId = "ch-1",
                    epgChannelId = "epg.news.one",
                    name = "Global News HD",
                    streamUrl = "https://example.invalid/streams/news1.m3u8",
                    channelNumber = 101,
                    sortOrder = 1,
                ),
                ChannelEntity(
                    sourceId = sourceId,
                    categoryId = sportsCategoryId,
                    externalId = "ch-2",
                    epgChannelId = "epg.sports.one",
                    name = "Arena Sports",
                    streamUrl = "https://example.invalid/streams/sports1.m3u8",
                    channelNumber = 201,
                    sortOrder = 2,
                ),
                ChannelEntity(
                    sourceId = sourceId,
                    categoryId = newsCategoryId,
                    externalId = "ch-3",
                    epgChannelId = "epg.news.hidden",
                    name = "Hidden Test Feed",
                    streamUrl = "https://example.invalid/streams/hidden.m3u8",
                    isHidden = true,
                    sortOrder = 3,
                ),
            ),
        )

        assertEquals(3, insertedIds.size)
        assertEquals(2, channelDao.countAll().first())

        val newsChannels = channelDao.getByCategory(newsCategoryId).first()
        assertEquals(listOf("Global News HD"), newsChannels.map { it.name })

        val searchResults = channelDao.searchByName("Sports").first()
        assertEquals(listOf("Arena Sports"), searchResults.map { it.name })

        val epgMatched = channelDao.getByEpgChannelId("epg.news.one")
        assertEquals(1, epgMatched.size)
        assertEquals("Global News HD", epgMatched.first().name)
    }

    @Test
    fun getProgramsInWindow_returnsOnlyOverlappingProgramsSortedByStart() = runTest {
        val windowStart = 1_000L
        val windowEnd = 2_000L

        epgProgramDao.insertAll(
            listOf(
                EpgProgramEntity(
                    epgChannelId = "epg.news.one",
                    title = "Before Window",
                    startEpoch = 500L,
                    endEpoch = 900L,
                ),
                EpgProgramEntity(
                    epgChannelId = "epg.news.one",
                    title = "Ends At Window Start",
                    startEpoch = 800L,
                    endEpoch = 1_000L,
                ),
                EpgProgramEntity(
                    epgChannelId = "epg.news.one",
                    title = "Overlaps End",
                    startEpoch = 1_800L,
                    endEpoch = 2_400L,
                ),
                EpgProgramEntity(
                    epgChannelId = "epg.news.one",
                    title = "Overlaps Start",
                    startEpoch = 900L,
                    endEpoch = 1_200L,
                ),
                EpgProgramEntity(
                    epgChannelId = "epg.news.one",
                    title = "Inside Window",
                    startEpoch = 1_200L,
                    endEpoch = 1_800L,
                ),
                EpgProgramEntity(
                    epgChannelId = "epg.news.one",
                    title = "Starts At Window End",
                    startEpoch = 2_000L,
                    endEpoch = 2_500L,
                ),
                EpgProgramEntity(
                    epgChannelId = "epg.news.one",
                    title = "After Window",
                    startEpoch = 2_500L,
                    endEpoch = 3_000L,
                ),
                EpgProgramEntity(
                    epgChannelId = "epg.other.channel",
                    title = "Other Channel Inside Window",
                    startEpoch = 1_100L,
                    endEpoch = 1_900L,
                ),
            ),
        )

        val programs = epgProgramDao.getProgramsInWindow(
            epgChannelId = "epg.news.one",
            windowStartEpoch = windowStart,
            windowEndEpoch = windowEnd,
        )

        assertEquals(
            listOf("Overlaps Start", "Inside Window", "Overlaps End"),
            programs.map { it.title },
        )
    }
}

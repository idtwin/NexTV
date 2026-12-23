package com.nextv.data.db

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nextv.data.db.dao.CategoryDao
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.dao.VodFavoriteDao
import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.EpgProgramEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.db.entity.SeriesEpisodeCacheEntity
import com.nextv.data.db.entity.VodFavoriteEntity
import com.nextv.data.db.entity.WatchedItemEntity
import com.nextv.data.db.entity.vodMediaKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    private lateinit var vodFavoriteDao: VodFavoriteDao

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
        vodFavoriteDao = database.vodFavoriteDao()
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

    @Test
    fun vodFavoriteDao_upsertsObservesAndDeletesWatchlistEntries() = runTest {
        val movieKey = vodMediaKey("movie", 501L)
        val seriesKey = vodMediaKey("tv", 777L)

        assertFalse(vodFavoriteDao.observeIsFavorite(movieKey).first())

        vodFavoriteDao.upsert(
            VodFavoriteEntity(
                mediaKey = movieKey,
                tmdbId = 501L,
                mediaType = "movie",
                title = "Solaris Orbit",
                posterUrl = "https://image.tmdb.org/t/p/w500/solaris.jpg",
                releaseYear = "2025",
                rating = 8.1,
                addedAtEpoch = 1_700_000_100L,
            ),
        )
        vodFavoriteDao.upsert(
            VodFavoriteEntity(
                mediaKey = seriesKey,
                tmdbId = 777L,
                mediaType = "tv",
                title = "Northern Station",
                posterUrl = null,
                releaseYear = "2026",
                rating = 8.6,
                addedAtEpoch = 1_700_000_200L,
            ),
        )

        assertTrue(vodFavoriteDao.observeIsFavorite(movieKey).first())
        val ordered = vodFavoriteDao.getAll().first()
        assertEquals(listOf(seriesKey, movieKey), ordered.map { it.mediaKey })

        vodFavoriteDao.deleteByMediaKey(movieKey)
        assertFalse(vodFavoriteDao.observeIsFavorite(movieKey).first())
        assertEquals(listOf(seriesKey), vodFavoriteDao.getAll().first().map { it.mediaKey })
    }

    @Test
    fun migration3To4_validatesSchemaCreatesVodFavoritesAndPreservesData() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_3_4.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        val sqliteV3 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqliteV3.execSQL(
            """
            CREATE TABLE `iptv_sources` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `type` TEXT NOT NULL,
                `serverUrl` TEXT NOT NULL,
                `epgUrl` TEXT,
                `credentialKey` TEXT,
                `isEnabled` INTEGER NOT NULL,
                `lastSyncedEpoch` INTEGER,
                `status` TEXT NOT NULL,
                `createdAtEpoch` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        sqliteV3.execSQL(
            """
            CREATE TABLE `categories` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `externalId` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `type` TEXT NOT NULL,
                `sortOrder` INTEGER NOT NULL,
                FOREIGN KEY(`sourceId`) REFERENCES `iptv_sources`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        sqliteV3.execSQL("CREATE UNIQUE INDEX `index_categories_sourceId_externalId_type` ON `categories` (`sourceId`, `externalId`, `type`)")
        sqliteV3.execSQL(
            """
            CREATE TABLE `channels` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `categoryId` INTEGER,
                `externalId` TEXT NOT NULL,
                `epgChannelId` TEXT,
                `name` TEXT NOT NULL,
                `streamUrl` TEXT NOT NULL,
                `logoUrl` TEXT,
                `channelNumber` INTEGER,
                `isFavorite` INTEGER NOT NULL,
                `isHidden` INTEGER NOT NULL,
                `sortOrder` INTEGER NOT NULL,
                FOREIGN KEY(`sourceId`) REFERENCES `iptv_sources`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
            )
            """.trimIndent(),
        )
        sqliteV3.execSQL("CREATE INDEX `index_channels_sourceId` ON `channels` (`sourceId`)")
        sqliteV3.execSQL("CREATE INDEX `index_channels_categoryId` ON `channels` (`categoryId`)")
        sqliteV3.execSQL("CREATE INDEX `index_channels_epgChannelId` ON `channels` (`epgChannelId`)")
        sqliteV3.execSQL("CREATE INDEX `index_channels_name` ON `channels` (`name`)")
        sqliteV3.execSQL(
            """
            CREATE TABLE `epg_programs` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `epgChannelId` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `description` TEXT,
                `category` TEXT,
                `startEpoch` INTEGER NOT NULL,
                `endEpoch` INTEGER NOT NULL,
                `iconUrl` TEXT
            )
            """.trimIndent(),
        )
        sqliteV3.execSQL("CREATE INDEX `index_epg_programs_epgChannelId_startEpoch_endEpoch` ON `epg_programs` (`epgChannelId`, `startEpoch`, `endEpoch`)")
        sqliteV3.execSQL(
            """
            CREATE TABLE `watch_progress` (
                `mediaKey` TEXT NOT NULL,
                `mediaType` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `posterUrl` TEXT,
                `positionMs` INTEGER NOT NULL,
                `durationMs` INTEGER NOT NULL,
                `updatedAtEpoch` INTEGER NOT NULL,
                `isCompleted` INTEGER NOT NULL,
                PRIMARY KEY(`mediaKey`)
            )
            """.trimIndent(),
        )
        sqliteV3.execSQL("CREATE INDEX `index_watch_progress_updatedAtEpoch` ON `watch_progress` (`updatedAtEpoch`)")
        sqliteV3.execSQL(
            """
            CREATE TABLE `addons` (
                `id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `manifestUrl` TEXT NOT NULL,
                `version` TEXT NOT NULL,
                `description` TEXT,
                `resourcesJson` TEXT,
                `isEnabled` INTEGER NOT NULL,
                `priority` INTEGER NOT NULL,
                `installedAtEpoch` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        sqliteV3.execSQL("CREATE INDEX `index_addons_isEnabled_priority` ON `addons` (`isEnabled`, `priority`)")
        sqliteV3.execSQL(
            """
            INSERT INTO `watch_progress` (`mediaKey`, `mediaType`, `title`, `posterUrl`, `positionMs`, `durationMs`, `updatedAtEpoch`, `isCompleted`)
            VALUES ('movie:999', 'movie', 'Existing Resume Title', NULL, 120000, 3600000, 1700000000, 0)
            """.trimIndent(),
        )
        sqliteV3.version = 3
        sqliteV3.close()

        val migratedDb = Room
            .databaseBuilder(context, NexTVDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .addMigrations(
                NexTVDatabase.MIGRATION_1_2,
                NexTVDatabase.MIGRATION_2_3,
                NexTVDatabase.MIGRATION_3_4,
                NexTVDatabase.MIGRATION_4_5,
                NexTVDatabase.MIGRATION_5_6,
            )
            .build()

        try {
            val preserved = migratedDb.watchProgressDao().getRecent(5).first()
            assertEquals(1, preserved.size)
            assertEquals("Existing Resume Title", preserved.first().title)

            migratedDb.vodFavoriteDao().upsert(
                VodFavoriteEntity(
                    mediaKey = "movie:888",
                    tmdbId = 888L,
                    mediaType = "movie",
                    title = "Post Migration Movie",
                    addedAtEpoch = 1_700_000_500L,
                ),
            )
            val favorites = migratedDb.vodFavoriteDao().getAll().first()
            assertEquals(listOf("Post Migration Movie"), favorites.map { it.title })
        } finally {
            migratedDb.close()
            if (dbFile.exists()) dbFile.delete()
        }
    }

    @Test
    fun migration4To5_preservesExistingRowsAndSupportsMultiProfileAndChannelEdits() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_4_5.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        val sqliteV4 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqliteV4.execSQL(
            """
            CREATE TABLE `iptv_sources` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `type` TEXT NOT NULL,
                `serverUrl` TEXT NOT NULL,
                `epgUrl` TEXT,
                `credentialKey` TEXT,
                `isEnabled` INTEGER NOT NULL,
                `lastSyncedEpoch` INTEGER,
                `status` TEXT NOT NULL,
                `createdAtEpoch` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        sqliteV4.execSQL(
            """
            CREATE TABLE `categories` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `externalId` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `type` TEXT NOT NULL,
                `sortOrder` INTEGER NOT NULL,
                FOREIGN KEY(`sourceId`) REFERENCES `iptv_sources`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        sqliteV4.execSQL("CREATE UNIQUE INDEX `index_categories_sourceId_externalId_type` ON `categories` (`sourceId`, `externalId`, `type`)")
        sqliteV4.execSQL(
            """
            CREATE TABLE `channels` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `categoryId` INTEGER,
                `externalId` TEXT NOT NULL,
                `epgChannelId` TEXT,
                `name` TEXT NOT NULL,
                `streamUrl` TEXT NOT NULL,
                `logoUrl` TEXT,
                `channelNumber` INTEGER,
                `isFavorite` INTEGER NOT NULL,
                `isHidden` INTEGER NOT NULL,
                `sortOrder` INTEGER NOT NULL,
                FOREIGN KEY(`sourceId`) REFERENCES `iptv_sources`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
            )
            """.trimIndent(),
        )
        sqliteV4.execSQL("CREATE INDEX `index_channels_sourceId` ON `channels` (`sourceId`)")
        sqliteV4.execSQL("CREATE INDEX `index_channels_categoryId` ON `channels` (`categoryId`)")
        sqliteV4.execSQL("CREATE INDEX `index_channels_epgChannelId` ON `channels` (`epgChannelId`)")
        sqliteV4.execSQL("CREATE INDEX `index_channels_name` ON `channels` (`name`)")
        sqliteV4.execSQL(
            """
            CREATE TABLE `epg_programs` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `epgChannelId` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `description` TEXT,
                `category` TEXT,
                `startEpoch` INTEGER NOT NULL,
                `endEpoch` INTEGER NOT NULL,
                `iconUrl` TEXT
            )
            """.trimIndent(),
        )
        sqliteV4.execSQL("CREATE INDEX `index_epg_programs_epgChannelId_startEpoch_endEpoch` ON `epg_programs` (`epgChannelId`, `startEpoch`, `endEpoch`)")
        sqliteV4.execSQL(
            """
            CREATE TABLE `watch_progress` (
                `mediaKey` TEXT NOT NULL,
                `mediaType` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `posterUrl` TEXT,
                `positionMs` INTEGER NOT NULL,
                `durationMs` INTEGER NOT NULL,
                `updatedAtEpoch` INTEGER NOT NULL,
                `isCompleted` INTEGER NOT NULL,
                PRIMARY KEY(`mediaKey`)
            )
            """.trimIndent(),
        )
        sqliteV4.execSQL("CREATE INDEX `index_watch_progress_updatedAtEpoch` ON `watch_progress` (`updatedAtEpoch`)")
        sqliteV4.execSQL(
            """
            CREATE TABLE `addons` (
                `id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `manifestUrl` TEXT NOT NULL,
                `version` TEXT NOT NULL,
                `description` TEXT,
                `resourcesJson` TEXT,
                `isEnabled` INTEGER NOT NULL,
                `priority` INTEGER NOT NULL,
                `installedAtEpoch` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        sqliteV4.execSQL("CREATE INDEX `index_addons_isEnabled_priority` ON `addons` (`isEnabled`, `priority`)")
        sqliteV4.execSQL(
            """
            CREATE TABLE `vod_favorites` (
                `mediaKey` TEXT NOT NULL,
                `tmdbId` INTEGER NOT NULL,
                `mediaType` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `posterUrl` TEXT,
                `backdropUrl` TEXT,
                `releaseYear` TEXT,
                `rating` REAL,
                `addedAtEpoch` INTEGER NOT NULL,
                PRIMARY KEY(`mediaKey`)
            )
            """.trimIndent(),
        )
        sqliteV4.execSQL("CREATE INDEX `index_vod_favorites_addedAtEpoch` ON `vod_favorites` (`addedAtEpoch`)")
        sqliteV4.execSQL("CREATE INDEX `index_vod_favorites_tmdbId_mediaType` ON `vod_favorites` (`tmdbId`, `mediaType`)")

        sqliteV4.execSQL(
            "INSERT INTO `iptv_sources` (`id`, `name`, `type`, `serverUrl`, `isEnabled`, `status`, `createdAtEpoch`) " +
                "VALUES (1, 'Legacy IPTV', 'XTREAM', 'https://legacy.example.invalid', 1, 'CONNECTED', 1700000000)",
        )
        sqliteV4.execSQL(
            "INSERT INTO `categories` (`id`, `sourceId`, `externalId`, `name`, `type`, `sortOrder`) " +
                "VALUES (10, 1, 'cat-1', 'News', 'LIVE', 0)",
        )
        sqliteV4.execSQL(
            "INSERT INTO `channels` (`id`, `sourceId`, `categoryId`, `externalId`, `epgChannelId`, `name`, `streamUrl`, `channelNumber`, `isFavorite`, `isHidden`, `sortOrder`) " +
                "VALUES (100, 1, 10, 'ch-1', 'orig.news', 'Original News', 'https://legacy.example.invalid/1.ts', 5, 1, 0, 0)",
        )
        sqliteV4.execSQL(
            "INSERT INTO `addons` (`id`, `name`, `manifestUrl`, `version`, `isEnabled`, `priority`, `installedAtEpoch`) " +
                "VALUES ('addon_1', 'Test Addon', 'https://addon.example.invalid/manifest.json', '1.0.0', 1, 0, 1700000000)",
        )
        sqliteV4.version = 4
        sqliteV4.close()

        val migratedDb = Room
            .databaseBuilder(context, NexTVDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .addMigrations(
                NexTVDatabase.MIGRATION_1_2,
                NexTVDatabase.MIGRATION_2_3,
                NexTVDatabase.MIGRATION_3_4,
                NexTVDatabase.MIGRATION_4_5,
                NexTVDatabase.MIGRATION_5_6,
            )
            .build()

        try {
            val sources = migratedDb.iptvSourceDao().getAllOnce()
            assertEquals(1, sources.size)
            assertEquals("Legacy IPTV", sources.first().name)
            assertEquals(0, sources.first().epgOffsetMinutes)

            val secondId = migratedDb.iptvSourceDao().insert(
                IptvSourceEntity(
                    profileId = "profile-backup",
                    name = "Backup M3U",
                    type = "M3U",
                    serverUrl = "vault://m3u",
                    epgOffsetMinutes = 120,
                    createdAtEpoch = 1_700_000_100L,
                ),
            )
            assertEquals(120, migratedDb.iptvSourceDao().getById(secondId)?.epgOffsetMinutes)
            assertEquals("profile-backup", migratedDb.iptvSourceDao().getByProfileId("profile-backup")?.profileId)

            migratedDb.categoryDao().setHidden(10L, true)
            assertTrue(migratedDb.categoryDao().getBySourceOnce(1L).first().isHidden)

            migratedDb.channelDao().updateEdits(
                channelId = 100L,
                customName = "My Custom News",
                customNumber = 42,
                customEpgChannelId = "custom.news.hd",
                isHidden = false,
            )
            val updatedCh = migratedDb.channelDao().getById(100L)!!
            assertEquals("My Custom News", updatedCh.effectiveName)
            assertEquals(42, updatedCh.effectiveChannelNumber)
            assertEquals("custom.news.hd", updatedCh.effectiveEpgChannelId)
            assertTrue(updatedCh.isFavorite)
            assertEquals(listOf(100L), migratedDb.channelDao().getByEpgChannelId("custom.news.hd").map { it.id })

            migratedDb.addonDao().updateManifestMetadata(
                id = "addon_1",
                name = "Test Addon",
                version = "1.1.0",
                description = "Updated",
                resourcesJson = """["catalog"]""",
                catalogsJson = """[{"type":"movie","id":"top","name":"Top"}]""",
            )
            assertEquals(
                """[{"type":"movie","id":"top","name":"Top"}]""",
                migratedDb.addonDao().getById("addon_1")?.catalogsJson,
            )
        } finally {
            migratedDb.close()
            if (dbFile.exists()) dbFile.delete()
        }
    }

    @Test
    fun migration5To6_createsWatchedItemsAndSeriesEpisodeCachePreservingExistingData() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_5_6.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        val sqliteV5 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqliteV5.execSQL(
            """
            CREATE TABLE `iptv_sources` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `profileId` TEXT,
                `name` TEXT NOT NULL,
                `type` TEXT NOT NULL,
                `serverUrl` TEXT NOT NULL,
                `epgUrl` TEXT,
                `epgOffsetMinutes` INTEGER NOT NULL DEFAULT 0,
                `credentialKey` TEXT,
                `isEnabled` INTEGER NOT NULL,
                `lastSyncedEpoch` INTEGER,
                `status` TEXT NOT NULL,
                `createdAtEpoch` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        sqliteV5.execSQL("CREATE INDEX `index_iptv_sources_profileId` ON `iptv_sources` (`profileId`)")
        sqliteV5.execSQL(
            """
            CREATE TABLE `categories` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `externalId` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `type` TEXT NOT NULL,
                `sortOrder` INTEGER NOT NULL,
                `isHidden` INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY(`sourceId`) REFERENCES `iptv_sources`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        sqliteV5.execSQL("CREATE UNIQUE INDEX `index_categories_sourceId_externalId_type` ON `categories` (`sourceId`, `externalId`, `type`)")
        sqliteV5.execSQL(
            """
            CREATE TABLE `channels` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `categoryId` INTEGER,
                `externalId` TEXT NOT NULL,
                `epgChannelId` TEXT,
                `name` TEXT NOT NULL,
                `customName` TEXT,
                `streamUrl` TEXT NOT NULL,
                `logoUrl` TEXT,
                `channelNumber` INTEGER,
                `customNumber` INTEGER,
                `customEpgChannelId` TEXT,
                `isFavorite` INTEGER NOT NULL,
                `isHidden` INTEGER NOT NULL,
                `sortOrder` INTEGER NOT NULL,
                FOREIGN KEY(`sourceId`) REFERENCES `iptv_sources`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
            )
            """.trimIndent(),
        )
        sqliteV5.execSQL("CREATE INDEX `index_channels_sourceId` ON `channels` (`sourceId`)")
        sqliteV5.execSQL("CREATE INDEX `index_channels_categoryId` ON `channels` (`categoryId`)")
        sqliteV5.execSQL("CREATE INDEX `index_channels_epgChannelId` ON `channels` (`epgChannelId`)")
        sqliteV5.execSQL("CREATE INDEX `index_channels_name` ON `channels` (`name`)")
        sqliteV5.execSQL(
            """
            CREATE TABLE `epg_programs` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `epgChannelId` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `description` TEXT,
                `category` TEXT,
                `startEpoch` INTEGER NOT NULL,
                `endEpoch` INTEGER NOT NULL,
                `iconUrl` TEXT
            )
            """.trimIndent(),
        )
        sqliteV5.execSQL("CREATE INDEX `index_epg_programs_epgChannelId_startEpoch_endEpoch` ON `epg_programs` (`epgChannelId`, `startEpoch`, `endEpoch`)")
        sqliteV5.execSQL(
            """
            CREATE TABLE `watch_progress` (
                `mediaKey` TEXT NOT NULL,
                `mediaType` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `posterUrl` TEXT,
                `positionMs` INTEGER NOT NULL,
                `durationMs` INTEGER NOT NULL,
                `updatedAtEpoch` INTEGER NOT NULL,
                `isCompleted` INTEGER NOT NULL,
                PRIMARY KEY(`mediaKey`)
            )
            """.trimIndent(),
        )
        sqliteV5.execSQL("CREATE INDEX `index_watch_progress_updatedAtEpoch` ON `watch_progress` (`updatedAtEpoch`)")
        sqliteV5.execSQL(
            """
            CREATE TABLE `addons` (
                `id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `manifestUrl` TEXT NOT NULL,
                `version` TEXT NOT NULL,
                `description` TEXT,
                `resourcesJson` TEXT,
                `catalogsJson` TEXT,
                `isEnabled` INTEGER NOT NULL,
                `priority` INTEGER NOT NULL,
                `installedAtEpoch` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        sqliteV5.execSQL("CREATE INDEX `index_addons_isEnabled_priority` ON `addons` (`isEnabled`, `priority`)")
        sqliteV5.execSQL(
            """
            CREATE TABLE `vod_favorites` (
                `mediaKey` TEXT NOT NULL,
                `tmdbId` INTEGER NOT NULL,
                `mediaType` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `posterUrl` TEXT,
                `backdropUrl` TEXT,
                `releaseYear` TEXT,
                `rating` REAL,
                `addedAtEpoch` INTEGER NOT NULL,
                PRIMARY KEY(`mediaKey`)
            )
            """.trimIndent(),
        )
        sqliteV5.execSQL("CREATE INDEX `index_vod_favorites_addedAtEpoch` ON `vod_favorites` (`addedAtEpoch`)")
        sqliteV5.execSQL("CREATE INDEX `index_vod_favorites_tmdbId_mediaType` ON `vod_favorites` (`tmdbId`, `mediaType`)")

        sqliteV5.execSQL(
            "INSERT INTO `iptv_sources` (`id`, `name`, `type`, `serverUrl`, `epgOffsetMinutes`, `isEnabled`, `status`, `createdAtEpoch`) " +
                "VALUES (1, 'Main IPTV', 'XTREAM', 'https://example.invalid', 0, 1, 'CONNECTED', 1700000000)",
        )
        sqliteV5.execSQL(
            "INSERT INTO `channels` (`id`, `sourceId`, `externalId`, `name`, `streamUrl`, `isFavorite`, `isHidden`, `sortOrder`) " +
                "VALUES (10, 1, 'ch-10', 'Preserved Live', 'https://example.invalid/10.ts', 1, 0, 0)",
        )
        sqliteV5.execSQL(
            "INSERT INTO `watch_progress` (`mediaKey`, `mediaType`, `title`, `positionMs`, `durationMs`, `updatedAtEpoch`, `isCompleted`) " +
                "VALUES ('tv:500:s1:e2', 'tv', 'Preserved Show', 60000, 3000000, 1700000000, 0)",
        )
        sqliteV5.execSQL(
            "INSERT INTO `vod_favorites` (`mediaKey`, `tmdbId`, `mediaType`, `title`, `addedAtEpoch`) " +
                "VALUES ('tv:500', 500, 'tv', 'Preserved Show', 1700000000)",
        )
        sqliteV5.execSQL(
            "INSERT INTO `addons` (`id`, `name`, `manifestUrl`, `version`, `isEnabled`, `priority`, `installedAtEpoch`) " +
                "VALUES ('addon_keep', 'Keep Addon', 'https://example.invalid/manifest.json', '1.0.0', 1, 0, 1700000000)",
        )
        sqliteV5.version = 5
        sqliteV5.close()

        val migratedDb = Room
            .databaseBuilder(context, NexTVDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .addMigrations(
                NexTVDatabase.MIGRATION_1_2,
                NexTVDatabase.MIGRATION_2_3,
                NexTVDatabase.MIGRATION_3_4,
                NexTVDatabase.MIGRATION_4_5,
                NexTVDatabase.MIGRATION_5_6,
            )
            .build()

        try {
            assertEquals("Preserved Live", migratedDb.channelDao().getById(10L)?.name)
            assertEquals("Preserved Show", migratedDb.watchProgressDao().getByMediaKey("tv:500:s1:e2")?.title)
            assertEquals("Preserved Show", migratedDb.vodFavoriteDao().getByMediaKey("tv:500")?.title)
            assertEquals("Keep Addon", migratedDb.addonDao().getById("addon_keep")?.name)

            migratedDb.watchedItemDao().upsert(
                WatchedItemEntity(
                    mediaKey = "tv:500:s1:e1",
                    tmdbId = 500,
                    mediaType = "tv",
                    seasonNumber = 1,
                    episodeNumber = 1,
                    watchedAtEpoch = 1_700_001_000L,
                ),
            )
            assertEquals(listOf("tv:500:s1:e1"), migratedDb.watchedItemDao().observeWatchedEpisodeKeysForSeries(500).first())

            migratedDb.seriesEpisodeCacheDao().upsert(
                SeriesEpisodeCacheEntity(
                    tmdbId = 500,
                    totalAiredEpisodes = 10,
                    latestSeasonNumber = 1,
                    latestEpisodeNumber = 10,
                    lastSyncedEpoch = 1_700_001_000L,
                ),
            )
            assertEquals(10, migratedDb.seriesEpisodeCacheDao().getByTmdbId(500)?.totalAiredEpisodes)
        } finally {
            migratedDb.close()
            if (dbFile.exists()) dbFile.delete()
        }
    }
}

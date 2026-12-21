package com.nextv.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.nextv.data.db.dao.AddonDao
import com.nextv.data.db.dao.CategoryDao
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.dao.VodFavoriteDao
import com.nextv.data.db.dao.WatchProgressDao
import com.nextv.data.db.entity.AddonEntity
import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.EpgProgramEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.db.entity.VodFavoriteEntity
import com.nextv.data.db.entity.WatchProgressEntity

@Database(
    entities = [
        IptvSourceEntity::class,
        CategoryEntity::class,
        ChannelEntity::class,
        EpgProgramEntity::class,
        WatchProgressEntity::class,
        AddonEntity::class,
        VodFavoriteEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
abstract class NexTVDatabase : RoomDatabase() {
    abstract fun iptvSourceDao(): IptvSourceDao

    abstract fun categoryDao(): CategoryDao

    abstract fun channelDao(): ChannelDao

    abstract fun epgProgramDao(): EpgProgramDao

    abstract fun watchProgressDao(): WatchProgressDao

    abstract fun addonDao(): AddonDao

    abstract fun vodFavoriteDao(): VodFavoriteDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE iptv_sources ADD COLUMN status TEXT NOT NULL DEFAULT 'IDLE'")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE addons ADD COLUMN resourcesJson TEXT")
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vod_favorites` (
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
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_vod_favorites_addedAtEpoch` ON `vod_favorites` (`addedAtEpoch`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_vod_favorites_tmdbId_mediaType` ON `vod_favorites` (`tmdbId`, `mediaType`)")
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `iptv_sources` ADD COLUMN `profileId` TEXT")
                db.execSQL("ALTER TABLE `iptv_sources` ADD COLUMN `epgOffsetMinutes` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_iptv_sources_profileId` ON `iptv_sources` (`profileId`)")
                db.execSQL("ALTER TABLE `categories` ADD COLUMN `isHidden` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `channels` ADD COLUMN `customName` TEXT")
                db.execSQL("ALTER TABLE `channels` ADD COLUMN `customNumber` INTEGER")
                db.execSQL("ALTER TABLE `channels` ADD COLUMN `customEpgChannelId` TEXT")
                db.execSQL("ALTER TABLE `addons` ADD COLUMN `catalogsJson` TEXT")
            }
        }
    }
}

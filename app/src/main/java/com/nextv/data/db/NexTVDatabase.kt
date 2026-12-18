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
import com.nextv.data.db.dao.WatchProgressDao
import com.nextv.data.db.entity.AddonEntity
import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.EpgProgramEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.db.entity.WatchProgressEntity

@Database(
    entities = [
        IptvSourceEntity::class,
        CategoryEntity::class,
        ChannelEntity::class,
        EpgProgramEntity::class,
        WatchProgressEntity::class,
        AddonEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class NexTVDatabase : RoomDatabase() {
    abstract fun iptvSourceDao(): IptvSourceDao

    abstract fun categoryDao(): CategoryDao

    abstract fun channelDao(): ChannelDao

    abstract fun epgProgramDao(): EpgProgramDao

    abstract fun watchProgressDao(): WatchProgressDao

    abstract fun addonDao(): AddonDao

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
    }
}

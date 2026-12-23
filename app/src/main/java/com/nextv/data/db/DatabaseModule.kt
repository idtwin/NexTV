package com.nextv.data.db

import android.content.Context
import androidx.room.Room
import com.nextv.data.db.dao.AddonDao
import com.nextv.data.db.dao.CategoryDao
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.dao.SeriesEpisodeCacheDao
import com.nextv.data.db.dao.VodFavoriteDao
import com.nextv.data.db.dao.WatchProgressDao
import com.nextv.data.db.dao.WatchedItemDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideNexTVDatabase(
        @ApplicationContext context: Context,
    ): NexTVDatabase =
        Room
            .databaseBuilder(context, NexTVDatabase::class.java, "nextv.db")
            .addMigrations(
                NexTVDatabase.MIGRATION_1_2,
                NexTVDatabase.MIGRATION_2_3,
                NexTVDatabase.MIGRATION_3_4,
                NexTVDatabase.MIGRATION_4_5,
                NexTVDatabase.MIGRATION_5_6,
            )
            .build()

    @Provides
    fun provideIptvSourceDao(db: NexTVDatabase): IptvSourceDao = db.iptvSourceDao()

    @Provides
    fun provideCategoryDao(db: NexTVDatabase): CategoryDao = db.categoryDao()

    @Provides
    fun provideChannelDao(db: NexTVDatabase): ChannelDao = db.channelDao()

    @Provides
    fun provideEpgProgramDao(db: NexTVDatabase): EpgProgramDao = db.epgProgramDao()

    @Provides
    fun provideWatchProgressDao(db: NexTVDatabase): WatchProgressDao = db.watchProgressDao()

    @Provides
    fun provideAddonDao(db: NexTVDatabase): AddonDao = db.addonDao()

    @Provides
    fun provideVodFavoriteDao(db: NexTVDatabase): VodFavoriteDao = db.vodFavoriteDao()

    @Provides
    fun provideWatchedItemDao(db: NexTVDatabase): WatchedItemDao = db.watchedItemDao()

    @Provides
    fun provideSeriesEpisodeCacheDao(db: NexTVDatabase): SeriesEpisodeCacheDao = db.seriesEpisodeCacheDao()
}

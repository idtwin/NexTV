package com.nextv.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nextv.data.db.entity.SeriesEpisodeCacheEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SeriesEpisodeCacheDao {
    @Query("SELECT * FROM series_episode_cache")
    fun observeAll(): Flow<List<SeriesEpisodeCacheEntity>>

    @Query("SELECT * FROM series_episode_cache WHERE tmdbId = :tmdbId LIMIT 1")
    suspend fun getByTmdbId(tmdbId: Int): SeriesEpisodeCacheEntity?

    @Query("SELECT * FROM series_episode_cache WHERE tmdbId IN (:tmdbIds)")
    suspend fun getByTmdbIds(tmdbIds: List<Int>): List<SeriesEpisodeCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SeriesEpisodeCacheEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<SeriesEpisodeCacheEntity>)
}

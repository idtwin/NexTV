package com.nextv.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nextv.data.db.entity.WatchedItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchedItemDao {
    @Query("SELECT * FROM watched_items ORDER BY watchedAtEpoch DESC")
    fun observeAll(): Flow<List<WatchedItemEntity>>

    @Query("SELECT * FROM watched_items ORDER BY watchedAtEpoch DESC")
    suspend fun getAllOnce(): List<WatchedItemEntity>

    @Query("SELECT mediaKey FROM watched_items")
    fun observeAllKeys(): Flow<List<String>>

    @Query("SELECT mediaKey FROM watched_items WHERE tmdbId = :tmdbId AND mediaType = 'tv'")
    fun observeWatchedEpisodeKeysForSeries(tmdbId: Int): Flow<List<String>>

    @Query("SELECT * FROM watched_items WHERE mediaKey = :mediaKey LIMIT 1")
    suspend fun getByMediaKey(mediaKey: String): WatchedItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WatchedItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<WatchedItemEntity>)

    @Query("DELETE FROM watched_items WHERE mediaKey = :mediaKey")
    suspend fun deleteByMediaKey(mediaKey: String)

    @Query("DELETE FROM watched_items WHERE tmdbId = :tmdbId AND mediaType = 'tv' AND seasonNumber = :seasonNumber")
    suspend fun deleteForSeriesSeason(tmdbId: Int, seasonNumber: Int)
}

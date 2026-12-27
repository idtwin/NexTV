package com.nextv.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.nextv.data.db.entity.WatchProgressEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchProgressDao {
    @Upsert
    suspend fun upsert(progress: WatchProgressEntity)

    @Query("SELECT * FROM watch_progress ORDER BY updatedAtEpoch DESC LIMIT :limit")
    fun getRecent(limit: Int): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE mediaKey = :mediaKey")
    suspend fun getByMediaKey(mediaKey: String): WatchProgressEntity?

    @Query("DELETE FROM watch_progress WHERE mediaKey = :mediaKey")
    suspend fun deleteByMediaKey(mediaKey: String)

    @Query("DELETE FROM watch_progress WHERE mediaKey = :mediaKey")
    suspend fun deleteByItem(mediaKey: String)

    @Query("DELETE FROM watch_progress")
    suspend fun deleteAll()
}

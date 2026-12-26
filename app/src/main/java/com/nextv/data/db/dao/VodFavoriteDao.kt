package com.nextv.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.nextv.data.db.entity.VodFavoriteEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface VodFavoriteDao {
    @Upsert
    suspend fun upsert(item: VodFavoriteEntity)

    @Upsert
    suspend fun upsertAll(items: List<VodFavoriteEntity>)

    @Query("SELECT * FROM vod_favorites ORDER BY addedAtEpoch DESC")
    fun getAll(): Flow<List<VodFavoriteEntity>>

    @Query("SELECT * FROM vod_favorites ORDER BY addedAtEpoch DESC")
    suspend fun getAllOnce(): List<VodFavoriteEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM vod_favorites WHERE mediaKey = :mediaKey)")
    fun observeIsFavorite(mediaKey: String): Flow<Boolean>

    @Query("SELECT * FROM vod_favorites WHERE mediaKey = :mediaKey")
    suspend fun getByMediaKey(mediaKey: String): VodFavoriteEntity?

    @Query("DELETE FROM vod_favorites WHERE mediaKey = :mediaKey")
    suspend fun deleteByMediaKey(mediaKey: String)
}

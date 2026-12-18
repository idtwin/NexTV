package com.nextv.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.nextv.data.db.entity.ChannelEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ChannelDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(channel: ChannelEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(channels: List<ChannelEntity>): List<Long>

    @Upsert
    suspend fun upsertAll(channels: List<ChannelEntity>): List<Long>

    @Query("SELECT * FROM channels WHERE isHidden = 0 ORDER BY sortOrder ASC, name ASC")
    fun getAll(): Flow<List<ChannelEntity>>

    @Query(
        "SELECT * FROM channels WHERE categoryId = :categoryId AND isHidden = 0 " +
            "ORDER BY sortOrder ASC, name ASC",
    )
    fun getByCategory(categoryId: Long): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE epgChannelId = :epgChannelId ORDER BY sortOrder ASC, name ASC")
    suspend fun getByEpgChannelId(epgChannelId: String): List<ChannelEntity>

    @Query(
        "SELECT * FROM channels WHERE isHidden = 0 AND name LIKE '%' || :query || '%' " +
            "ORDER BY sortOrder ASC, name ASC",
    )
    fun searchByName(query: String): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE isFavorite = 1 AND isHidden = 0 ORDER BY sortOrder ASC, name ASC")
    fun getFavorites(): Flow<List<ChannelEntity>>

    @Query("SELECT COUNT(*) FROM channels WHERE isHidden = 0")
    fun countAll(): Flow<Int>

    @Query("UPDATE channels SET isFavorite = :isFavorite WHERE id = :channelId")
    suspend fun setFavorite(channelId: Long, isFavorite: Boolean)

    @Query("SELECT externalId FROM channels WHERE sourceId = :sourceId AND isFavorite = 1")
    suspend fun getFavoriteExternalIds(sourceId: Long): List<String>

    @Query("SELECT streamUrl FROM channels WHERE sourceId = :sourceId AND isFavorite = 1")
    suspend fun getFavoriteStreamUrls(sourceId: Long): List<String>

    @Query("DELETE FROM channels WHERE sourceId = :sourceId")
    suspend fun deleteBySource(sourceId: Long)

    @Query("SELECT COUNT(*) FROM channels WHERE sourceId = :sourceId AND isHidden = 0")
    suspend fun countBySource(sourceId: Long): Int
}

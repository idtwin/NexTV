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

    @Query("SELECT * FROM channels ORDER BY sortOrder ASC, name ASC")
    fun getAllIncludingHidden(): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId ORDER BY sortOrder ASC, name ASC")
    fun getBySource(sourceId: Long): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId ORDER BY sortOrder ASC, name ASC")
    suspend fun getBySourceOnce(sourceId: Long): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE id = :channelId LIMIT 1")
    suspend fun getById(channelId: Long): ChannelEntity?

    @Query(
        "SELECT * FROM channels WHERE categoryId = :categoryId AND isHidden = 0 " +
            "ORDER BY sortOrder ASC, name ASC",
    )
    fun getByCategory(categoryId: Long): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE epgChannelId = :epgChannelId OR customEpgChannelId = :epgChannelId ORDER BY sortOrder ASC, name ASC")
    suspend fun getByEpgChannelId(epgChannelId: String): List<ChannelEntity>

    @Query(
        "SELECT * FROM channels WHERE isHidden = 0 AND " +
            "(name LIKE '%' || :query || '%' OR customName LIKE '%' || :query || '%') " +
            "ORDER BY sortOrder ASC, name ASC",
    )
    fun searchByName(query: String): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE isFavorite = 1 AND isHidden = 0 ORDER BY sortOrder ASC, name ASC")
    fun getFavorites(): Flow<List<ChannelEntity>>

    @Query("SELECT COUNT(*) FROM channels WHERE isHidden = 0")
    fun countAll(): Flow<Int>

    @Query("SELECT COUNT(*) FROM channels WHERE sourceId = :sourceId")
    suspend fun countAllBySource(sourceId: Long): Int

    @Query("UPDATE channels SET isFavorite = :isFavorite WHERE id = :channelId")
    suspend fun setFavorite(channelId: Long, isFavorite: Boolean)

    @Query("UPDATE channels SET isHidden = :isHidden WHERE id = :channelId")
    suspend fun setHidden(channelId: Long, isHidden: Boolean)

    @Query("UPDATE channels SET isHidden = :isHidden WHERE id IN (:channelIds)")
    suspend fun setHiddenByIds(channelIds: List<Long>, isHidden: Boolean)

    @Query(
        "UPDATE channels SET customName = :customName, customNumber = :customNumber, " +
            "customEpgChannelId = :customEpgChannelId, isHidden = :isHidden WHERE id = :channelId",
    )
    suspend fun updateEdits(
        channelId: Long,
        customName: String?,
        customNumber: Int?,
        customEpgChannelId: String?,
        isHidden: Boolean,
    )

    @Query(
        "UPDATE channels SET isFavorite = :isFavorite, isHidden = :isHidden, " +
            "customName = :customName, customNumber = :customNumber, " +
            "customEpgChannelId = :customEpgChannelId, sortOrder = :sortOrder " +
            "WHERE id = :channelId",
    )
    suspend fun applyBackupOverride(
        channelId: Long,
        isFavorite: Boolean,
        isHidden: Boolean,
        customName: String?,
        customNumber: Int?,
        customEpgChannelId: String?,
        sortOrder: Int,
    )

    @Query("SELECT externalId FROM channels WHERE sourceId = :sourceId AND isFavorite = 1")
    suspend fun getFavoriteExternalIds(sourceId: Long): List<String>

    @Query("SELECT streamUrl FROM channels WHERE sourceId = :sourceId AND isFavorite = 1")
    suspend fun getFavoriteStreamUrls(sourceId: Long): List<String>

    @Query("DELETE FROM channels WHERE sourceId = :sourceId")
    suspend fun deleteBySource(sourceId: Long)

    @Query("SELECT COUNT(*) FROM channels WHERE sourceId = :sourceId AND isHidden = 0")
    suspend fun countBySource(sourceId: Long): Int

    @Query("SELECT * FROM channels WHERE isHidden = 1 ORDER BY name ASC")
    fun getHiddenChannels(): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE isHidden = 1 ORDER BY name ASC")
    suspend fun getHiddenChannelsOnce(): List<ChannelEntity>

    @Query("UPDATE channels SET isHidden = 0 WHERE isHidden = 1")
    suspend fun restoreAllHidden()

    @Query("UPDATE channels SET epgChannelId = :epgChannelId WHERE id = :channelId")
    suspend fun updateAutoMatchedEpgChannelId(channelId: Long, epgChannelId: String?)

    @Query("UPDATE channels SET customEpgChannelId = :customEpgChannelId WHERE id = :channelId")
    suspend fun updateCustomEpgChannelId(channelId: Long, customEpgChannelId: String?)
}

package com.nextv.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.nextv.data.db.entity.IptvSourceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface IptvSourceDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(source: IptvSourceEntity): Long

    @Upsert
    suspend fun upsert(source: IptvSourceEntity): Long

    @Query("SELECT * FROM iptv_sources ORDER BY createdAtEpoch ASC")
    fun getAll(): Flow<List<IptvSourceEntity>>

    @Query("SELECT * FROM iptv_sources ORDER BY createdAtEpoch ASC")
    suspend fun getAllOnce(): List<IptvSourceEntity>

    @Query("SELECT * FROM iptv_sources WHERE isEnabled = 1 ORDER BY createdAtEpoch ASC")
    suspend fun getEnabledOnce(): List<IptvSourceEntity>

    @Query("SELECT * FROM iptv_sources WHERE id = :id")
    suspend fun getById(id: Long): IptvSourceEntity?

    @Query("SELECT * FROM iptv_sources WHERE profileId = :profileId LIMIT 1")
    suspend fun getByProfileId(profileId: String): IptvSourceEntity?

    @Query("SELECT * FROM iptv_sources ORDER BY createdAtEpoch ASC LIMIT 1")
    suspend fun getPrimary(): IptvSourceEntity?

    @Query("SELECT * FROM iptv_sources ORDER BY createdAtEpoch ASC LIMIT 1")
    fun observePrimary(): Flow<IptvSourceEntity?>

    @Query("UPDATE iptv_sources SET lastSyncedEpoch = :lastSyncedEpoch, status = :status WHERE id = :id")
    suspend fun updateSyncStatus(id: Long, lastSyncedEpoch: Long?, status: String)

    @Query("UPDATE iptv_sources SET isEnabled = :isEnabled WHERE id = :id")
    suspend fun updateEnabled(id: Long, isEnabled: Boolean)

    @Query("UPDATE iptv_sources SET epgOffsetMinutes = :epgOffsetMinutes WHERE id = :id")
    suspend fun updateEpgOffset(id: Long, epgOffsetMinutes: Int)

    @Query("DELETE FROM iptv_sources WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM iptv_sources WHERE profileId = :profileId")
    suspend fun deleteByProfileId(profileId: String)

    @Query("DELETE FROM iptv_sources")
    suspend fun deleteAll()
}

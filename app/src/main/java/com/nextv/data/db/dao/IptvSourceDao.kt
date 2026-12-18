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

    @Query("SELECT * FROM iptv_sources WHERE id = :id")
    suspend fun getById(id: Long): IptvSourceEntity?

    @Query("SELECT * FROM iptv_sources ORDER BY createdAtEpoch ASC LIMIT 1")
    suspend fun getPrimary(): IptvSourceEntity?

    @Query("SELECT * FROM iptv_sources ORDER BY createdAtEpoch ASC LIMIT 1")
    fun observePrimary(): Flow<IptvSourceEntity?>

    @Query("UPDATE iptv_sources SET lastSyncedEpoch = :lastSyncedEpoch, status = :status WHERE id = :id")
    suspend fun updateSyncStatus(id: Long, lastSyncedEpoch: Long?, status: String)

    @Query("DELETE FROM iptv_sources WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM iptv_sources")
    suspend fun deleteAll()
}

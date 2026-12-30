package com.nextv.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nextv.data.db.entity.EpgProgramEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface EpgProgramDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(programs: List<EpgProgramEntity>)

    @Query(
        """
        SELECT * FROM epg_programs
        WHERE epgChannelId = :epgChannelId
          AND endEpoch > :windowStartEpoch
          AND startEpoch < :windowEndEpoch
        ORDER BY startEpoch ASC
        """,
    )
    suspend fun getProgramsInWindow(
        epgChannelId: String,
        windowStartEpoch: Long,
        windowEndEpoch: Long,
    ): List<EpgProgramEntity>

    @Query(
        """
        SELECT * FROM epg_programs
        WHERE epgChannelId IN (:epgChannelIds)
          AND endEpoch > :windowStartEpoch
          AND startEpoch < :windowEndEpoch
        ORDER BY epgChannelId ASC, startEpoch ASC
        """,
    )
    suspend fun getProgramsForChannelsInWindow(
        epgChannelIds: List<String>,
        windowStartEpoch: Long,
        windowEndEpoch: Long,
    ): List<EpgProgramEntity>

    @Query("DELETE FROM epg_programs WHERE endEpoch < :cutoffEpoch")
    suspend fun deleteExpiredBefore(cutoffEpoch: Long)

    @Query("DELETE FROM epg_programs WHERE epgChannelId IN (:epgChannelIds)")
    suspend fun deleteByChannelIds(epgChannelIds: List<String>)

    @Query("DELETE FROM epg_programs")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM epg_programs")
    suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM epg_programs WHERE endEpoch > :nowEpochMillis")
    suspend fun countUpcomingPrograms(nowEpochMillis: Long): Int

    @Query("SELECT COUNT(*) FROM epg_programs")
    fun observeCount(): Flow<Int>

    @Query("SELECT DISTINCT epgChannelId FROM epg_programs ORDER BY epgChannelId ASC")
    suspend fun getDistinctChannelIds(): List<String>

    @Query("SELECT COUNT(*) FROM epg_programs WHERE epgChannelId = :epgChannelId")
    suspend fun countForChannel(epgChannelId: String): Int
}

package com.nextv.data.iptv

import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.entity.EpgProgramEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared IO-bound EPG query and progress formatting helper that chunks channel IDs
 * safely below SQLite's bind-parameter limit.
 */
@Singleton
class EpgQueryHelper @Inject constructor(
    private val epgProgramDao: EpgProgramDao,
) {
    suspend fun loadProgramsInWindow(
        epgChannelIds: Collection<String>,
        windowStartEpoch: Long,
        windowEndEpoch: Long,
    ): Map<String, List<EpgProgramEntity>> = withContext(Dispatchers.IO) {
        val cleanIds = epgChannelIds
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
        if (cleanIds.isEmpty()) return@withContext emptyMap()

        val result = LinkedHashMap<String, MutableList<EpgProgramEntity>>(cleanIds.size)
        for (chunk in cleanIds.chunked(SQLITE_BIND_CHUNK_SIZE)) {
            val programs = epgProgramDao.getProgramsForChannelsInWindow(
                epgChannelIds = chunk,
                windowStartEpoch = windowStartEpoch,
                windowEndEpoch = windowEndEpoch,
            )
            for (program in programs) {
                result.getOrPut(program.epgChannelId) { mutableListOf() }.add(program)
            }
        }
        result
    }

    companion object {
        private const val SQLITE_BIND_CHUNK_SIZE = 400
        private val ShortClockFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a")

        fun computeElapsedProgress(
            startEpoch: Long,
            endEpoch: Long,
            nowEpoch: Long,
        ): Float {
            val duration = endEpoch - startEpoch
            if (duration <= 0L) return 0f
            return ((nowEpoch - startEpoch).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        }

        fun formatClock(
            epochMillis: Long,
            zoneId: ZoneId = ZoneId.systemDefault(),
        ): String = Instant.ofEpochMilli(epochMillis).atZone(zoneId).format(ShortClockFormatter)

        fun formatClockRange(
            startEpoch: Long,
            endEpoch: Long,
            zoneId: ZoneId = ZoneId.systemDefault(),
        ): String = "${formatClock(startEpoch, zoneId)} – ${formatClock(endEpoch, zoneId)}"
    }
}

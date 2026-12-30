package com.nextv.data.iptv

import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.entity.ChannelEntity
import kotlinx.coroutines.flow.first

/**
 * Formatted alternate/backup feed match returned by [ChannelBackupFinder].
 */
data class ChannelBackupCandidate(
    val channel: ChannelEntity,
    val displayName: String,
    val qualityBadges: List<String>,
    val groupName: String?,
)

/**
 * Finds alternate/backup live feeds for a channel by normalized core name using the bounded
 * SQL search query (`ChannelDao.searchVisibleChannels`, `LIMIT 25`), excluding the target
 * channel itself and any hidden channels.
 */
object ChannelBackupFinder {
    const val MAX_RESULTS: Int = 25

    suspend fun findBackups(
        targetChannel: ChannelEntity,
        channelDao: ChannelDao,
        categoryNamesById: Map<Long, String>,
        useSourceFilter: Int = 0,
        sourceIds: List<Long> = listOf(-1L),
        limit: Int = MAX_RESULTS,
    ): List<ChannelBackupCandidate> {
        val coreQuery = ChannelDisplayFormatter.normalizedCoreName(targetChannel.name)
            .ifBlank { ChannelDisplayFormatter.normalizedCoreName(targetChannel.effectiveName) }
        if (coreQuery.isBlank()) return emptyList()

        val matches = channelDao.searchVisibleChannels(
            useSourceFilter = useSourceFilter,
            sourceIds = sourceIds,
            categoryId = null,
            favoritesOnly = 0,
            query = coreQuery,
            limit = limit,
        ).first()

        return matches
            .asSequence()
            .filter { !it.isHidden && it.id != targetChannel.id }
            .distinctBy { it.id }
            .map { ch ->
                val formatted = ChannelDisplayFormatter.format(ch.effectiveName)
                val exactCore = ChannelDisplayFormatter.normalizedCoreName(ch.name) == coreQuery ||
                    ChannelDisplayFormatter.normalizedCoreName(ch.effectiveName) == coreQuery
                RankedBackup(
                    candidate = ChannelBackupCandidate(
                        channel = ch,
                        displayName = formatted.displayName,
                        qualityBadges = formatted.qualityBadges,
                        groupName = ch.categoryId?.let { categoryNamesById[it] },
                    ),
                    exactCoreMatch = exactCore,
                    qualityRank = qualityRank(formatted.qualityBadges),
                )
            }
            .sortedWith(
                compareByDescending<RankedBackup> { it.exactCoreMatch }
                    .thenBy { it.qualityRank }
                    .thenBy { it.candidate.displayName.lowercase() },
            )
            .map { it.candidate }
            .toList()
    }

    private fun qualityRank(badges: List<String>): Int = when {
        "4K" in badges -> 0
        "FHD" in badges -> 1
        "HD" in badges -> 2
        else -> 3
    }

    private data class RankedBackup(
        val candidate: ChannelBackupCandidate,
        val exactCoreMatch: Boolean,
        val qualityRank: Int,
    )
}

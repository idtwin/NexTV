package com.nextv.data.iptv

import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.entity.ChannelEntity

/**
 * Formatted alternate/backup feed match returned by [ChannelBackupFinder].
 */
data class ChannelBackupCandidate(
    val channel: ChannelEntity,
    val displayName: String,
    val qualityBadges: List<String>,
    val groupName: String?,
    val isHiddenCategory: Boolean = false,
)

/**
 * Finds alternate/backup live feeds for a channel by normalized core name across ALL categories
 * of the active IPTV source(s) (including hidden categories), using bounded SQL search
 * (`ChannelDao.searchBackupChannelsAcrossAllCategories`, `LIMIT 40` before ranking top `25`),
 * excluding the failed target channel itself and any individually hidden channels.
 */
object ChannelBackupFinder {
    const val MAX_CANDIDATES_QUERY: Int = 40
    const val MAX_RESULTS: Int = 25

    suspend fun findBackups(
        targetChannel: ChannelEntity,
        channelDao: ChannelDao,
        categoryNamesById: Map<Long, String>,
        hiddenCategoryIds: Set<Long> = emptySet(),
        useSourceFilter: Int = 0,
        sourceIds: List<Long> = listOf(-1L),
        limit: Int = MAX_RESULTS,
    ): List<ChannelBackupCandidate> {
        val coreQuery = ChannelDisplayFormatter.normalizedCoreName(targetChannel.name)
            .ifBlank { ChannelDisplayFormatter.normalizedCoreName(targetChannel.effectiveName) }
        if (coreQuery.isBlank()) return emptyList()

        val queryCap = maxOf(limit, MAX_CANDIDATES_QUERY)
        val merged = LinkedHashMap<Long, ChannelEntity>()
        val primaryMatches = channelDao.searchBackupChannelsAcrossAllCategories(
            useSourceFilter = useSourceFilter,
            sourceIds = sourceIds,
            excludeChannelId = targetChannel.id,
            query = coreQuery,
            limit = queryCap,
        )
        for (ch in primaryMatches) {
            merged.putIfAbsent(ch.id, ch)
        }

        if (merged.size < limit && coreQuery.contains(' ')) {
            val fallbackToken = coreQuery.split(' ')
                .firstOrNull { it.length >= 3 }
            if (fallbackToken != null && fallbackToken != coreQuery) {
                val secondaryMatches = channelDao.searchBackupChannelsAcrossAllCategories(
                    useSourceFilter = useSourceFilter,
                    sourceIds = sourceIds,
                    excludeChannelId = targetChannel.id,
                    query = fallbackToken,
                    limit = queryCap,
                )
                for (ch in secondaryMatches) {
                    if (merged.size >= queryCap) break
                    merged.putIfAbsent(ch.id, ch)
                }
            }
        }

        return rankCandidates(
            targetChannel = targetChannel,
            candidates = merged.values.toList(),
            categoryNamesById = categoryNamesById,
            hiddenCategoryIds = hiddenCategoryIds,
            maxResults = limit,
        )
    }

    internal fun rankCandidates(
        targetChannel: ChannelEntity,
        candidates: List<ChannelEntity>,
        categoryNamesById: Map<Long, String>,
        hiddenCategoryIds: Set<Long> = emptySet(),
        maxResults: Int = MAX_RESULTS,
    ): List<ChannelBackupCandidate> {
        val targetCore = ChannelDisplayFormatter.normalizedCoreName(targetChannel.name)
            .ifBlank { ChannelDisplayFormatter.normalizedCoreName(targetChannel.effectiveName) }
        if (targetCore.isBlank()) return emptyList()
        val targetCompact = targetCore.replace(" ", "")

        return candidates
            .asSequence()
            .filter { !it.isHidden && it.id != targetChannel.id }
            .distinctBy { it.id }
            .mapNotNull { ch ->
                val rawCore = ChannelDisplayFormatter.normalizedCoreName(ch.name)
                val effCore = ChannelDisplayFormatter.normalizedCoreName(ch.effectiveName)
                val rawCompact = rawCore.replace(" ", "")
                val effCompact = effCore.replace(" ", "")

                val exactMatch = rawCore == targetCore ||
                    effCore == targetCore ||
                    rawCompact == targetCompact ||
                    effCompact == targetCompact
                val containsMatch = exactMatch ||
                    rawCore.contains(targetCore) ||
                    targetCore.contains(rawCore).takeIf { rawCore.length >= 3 } == true ||
                    effCore.contains(targetCore) ||
                    targetCore.contains(effCore).takeIf { effCore.length >= 3 } == true ||
                    rawCompact.contains(targetCompact) ||
                    effCompact.contains(targetCompact)
                if (!containsMatch) return@mapNotNull null

                val formatted = ChannelDisplayFormatter.format(ch.effectiveName)
                val isHiddenCat = ch.categoryId?.let { it in hiddenCategoryIds } == true
                RankedBackup(
                    candidate = ChannelBackupCandidate(
                        channel = ch,
                        displayName = formatted.displayName,
                        qualityBadges = formatted.qualityBadges,
                        groupName = ch.categoryId?.let { categoryNamesById[it] },
                        isHiddenCategory = isHiddenCat,
                    ),
                    exactCoreMatch = exactMatch,
                    qualityTier = qualityTier(formatted.qualityBadges),
                )
            }
            .sortedWith(
                compareByDescending<RankedBackup> { it.exactCoreMatch }
                    .thenBy { it.candidate.isHiddenCategory }
                    .thenByDescending { it.qualityTier }
                    .thenBy { it.candidate.displayName.lowercase() },
            )
            .take(maxResults)
            .map { it.candidate }
            .toList()
    }

    private fun qualityTier(badges: List<String>): Int = when {
        "4K" in badges -> 3
        "FHD" in badges -> 2
        "HD" in badges -> 1
        else -> 0
    }

    private data class RankedBackup(
        val candidate: ChannelBackupCandidate,
        val exactCoreMatch: Boolean,
        val qualityTier: Int,
    )
}

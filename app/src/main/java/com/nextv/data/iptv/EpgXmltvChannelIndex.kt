package com.nextv.data.iptv

import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lightweight thread-safe searchable index of parsed XMLTV `<channel>` entries across synced
 * feeds, merged with distinct IDs stored in Room when presenting manual **Assign EPG Guide...**.
 */
@Singleton
class EpgXmltvChannelIndex @Inject constructor() {
    private val entriesByIdLower = ConcurrentHashMap<String, XmltvChannelEntry>()

    fun recordChannels(entries: Collection<XmltvChannelEntry>) {
        for (entry in entries) {
            val cleanId = entry.id.trim()
            if (cleanId.isEmpty()) continue
            val key = cleanId.lowercase()
            entriesByIdLower.compute(key) { _, existing ->
                val mergedNames = buildList {
                    existing?.displayNames?.forEach { if (it.isNotBlank()) add(it.trim()) }
                    entry.displayNames.forEach { if (it.isNotBlank()) add(it.trim()) }
                }.distinct()
                XmltvChannelEntry(
                    id = existing?.id ?: cleanId,
                    displayNames = mergedNames.ifEmpty { listOf(cleanId) },
                )
            }
        }
    }

    fun clear() {
        entriesByIdLower.clear()
    }

    fun findCanonicalId(idLower: String): String? =
        entriesByIdLower[idLower.trim().lowercase()]?.id

    fun allEntries(): List<XmltvChannelEntry> =
        entriesByIdLower.values.sortedBy { it.displayNames.firstOrNull()?.lowercase() ?: it.id.lowercase() }

    fun search(
        query: String,
        fallbackChannelIds: Collection<String> = emptyList(),
        channelNameHint: String? = null,
        limit: Int = 80,
    ): List<XmltvChannelEntry> {
        val merged = LinkedHashMap<String, XmltvChannelEntry>(entriesByIdLower.size + fallbackChannelIds.size)
        entriesByIdLower.forEach { (key, value) -> merged[key] = value }
        fallbackChannelIds.forEach { rawId ->
            val cleanId = rawId.trim()
            if (cleanId.isNotEmpty()) {
                merged.putIfAbsent(cleanId.lowercase(), XmltvChannelEntry(id = cleanId, displayNames = listOf(cleanId)))
            }
        }

        val cleanQuery = query.trim().lowercase()
        val filtered = if (cleanQuery.isEmpty()) {
            merged.values.toList()
        } else {
            merged.values.filter { entry ->
                entry.id.lowercase().contains(cleanQuery) ||
                    entry.displayNames.any { it.lowercase().contains(cleanQuery) }
            }
        }

        val hintDesc = channelNameHint?.takeIf { it.isNotBlank() }?.let {
            EpgChannelMatcher.normalizeChannelName(it)
        }

        val sorted = if (hintDesc != null && hintDesc.compactName.isNotEmpty() && cleanQuery.isEmpty()) {
            filtered.sortedWith(
                compareByDescending<XmltvChannelEntry> { entry ->
                    var best = 0.0
                    for (name in entry.displayNames + entry.id.substringBefore('@')) {
                        val sim = EpgChannelMatcher.computeSimilarity(
                            hintDesc,
                            EpgChannelMatcher.normalizeChannelName(name, rawTvgId = entry.id),
                        )
                        if (sim > best) best = sim
                    }
                    best
                }.thenBy { it.displayNames.firstOrNull()?.lowercase() ?: it.id.lowercase() },
            )
        } else {
            filtered.sortedBy { it.displayNames.firstOrNull()?.lowercase() ?: it.id.lowercase() }
        }

        return sorted.take(limit.coerceAtLeast(1))
    }
}

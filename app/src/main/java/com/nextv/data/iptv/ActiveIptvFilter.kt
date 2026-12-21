package com.nextv.data.iptv

import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.IptvSourceEntity

data class FilteredIptvData(
    val categories: List<CategoryEntity>,
    val channels: List<ChannelEntity>,
)

/**
 * Applies active IPTV profile scoping plus category/channel hidden flags uniformly across
 * Live TV, EPG, and Home screens.
 */
object ActiveIptvFilter {
    fun filter(
        sources: List<IptvSourceEntity>,
        categories: List<CategoryEntity>,
        channels: List<ChannelEntity>,
        activeProfileId: String?,
    ): FilteredIptvData {
        val cleanProfileId = activeProfileId?.trim()?.takeIf { it.isNotEmpty() }
        val allowedSourceIds = if (sources.isEmpty()) {
            null
        } else {
            val matching = if (cleanProfileId == null) {
                sources.filter { it.isEnabled }
            } else {
                sources.filter { it.profileId == cleanProfileId && it.isEnabled }
            }
            matching.mapTo(HashSet(matching.size)) { it.id }
        }

        val scopedCategories = if (allowedSourceIds == null) {
            categories
        } else {
            categories.filter { it.sourceId in allowedSourceIds }
        }
        val hiddenCategoryIds = scopedCategories
            .filter { it.isHidden }
            .mapTo(HashSet()) { it.id }
        val visibleCategories = scopedCategories.filterNot { it.isHidden }

        val visibleChannels = channels.filter { channel ->
            if (channel.isHidden) return@filter false
            if (allowedSourceIds != null && channel.sourceId !in allowedSourceIds) return@filter false
            val catId = channel.categoryId
            if (catId != null && catId in hiddenCategoryIds) return@filter false
            true
        }

        return FilteredIptvData(
            categories = visibleCategories,
            channels = visibleChannels,
        )
    }
}

package com.nextv.feature.livetv

import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.iptv.ActiveIptvFilter

enum class LiveTvSortOption(val label: String) {
    CHANNEL_NUMBER("Channel Number"),
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    FAVORITES_FIRST("Favorites First"),
}

data class LiveTvProfileOption(
    val id: String?,
    val name: String,
) {
    companion object {
        val ALL_ENABLED = LiveTvProfileOption(id = null, name = "All Enabled Profiles")
    }
}

data class LiveTvFilterState(
    val profileId: String? = null,
    val categoryId: Long = LiveTvUiState.ALL_CATEGORY_ID,
    val favoritesOnly: Boolean = false,
    val hasLiveEpgOnly: Boolean = false,
    val sortOption: LiveTvSortOption = LiveTvSortOption.CHANNEL_NUMBER,
) {
    val isDefault: Boolean
        get() = profileId == null &&
            categoryId == LiveTvUiState.ALL_CATEGORY_ID &&
            !favoritesOnly &&
            !hasLiveEpgOnly &&
            sortOption == LiveTvSortOption.CHANNEL_NUMBER

    fun activeFilterCount(): Int {
        var count = 0
        if (profileId != null) count++
        if (categoryId != LiveTvUiState.ALL_CATEGORY_ID) count++
        if (favoritesOnly) count++
        if (hasLiveEpgOnly) count++
        if (sortOption != LiveTvSortOption.CHANNEL_NUMBER) count++
        return count
    }
}

data class NumberedChannelItem(
    val channel: ChannelEntity,
    val displayNumber: Int,
)

data class LiveTvFilterResult(
    val profileChannels: List<ChannelEntity>,
    val categoryItems: List<LiveTvCategoryItem>,
    val resolvedCategoryId: Long,
    val matchingChannels: List<NumberedChannelItem>,
)

/**
 * Pure filtering, real-time search (name, custom name, channel number, live EPG show title),
 * and sorting logic shared by Live TV and EPG screens.
 */
object LiveTvFilterEngine {

    fun buildProfileOptions(sources: List<IptvSourceEntity>): List<LiveTvProfileOption> {
        val enabled = sources
            .filter { it.isEnabled }
            .sortedBy { it.name.lowercase() }
            .distinctBy { it.profileId ?: "source:${it.id}" }
            .map { source ->
                LiveTvProfileOption(
                    id = source.profileId,
                    name = source.name.ifBlank { "IPTV Profile" },
                )
            }
            .filter { it.id != null }
        return listOf(LiveTvProfileOption.ALL_ENABLED) + enabled
    }

    fun buildCategoriesForProfile(
        sources: List<IptvSourceEntity>,
        categories: List<CategoryEntity>,
        channels: List<ChannelEntity>,
        profileId: String?,
        pinnedCategories: List<String> = emptyList(),
    ): List<LiveTvCategoryItem> {
        val scoped = ActiveIptvFilter.filter(
            sources = sources,
            categories = categories,
            channels = channels,
            activeProfileId = profileId,
        )
        return buildCategoryItems(scoped.categories, scoped.channels, pinnedCategories)
    }

    fun filterAndSort(
        sources: List<IptvSourceEntity>,
        categories: List<CategoryEntity>,
        channels: List<ChannelEntity>,
        activeProgramTitlesByChannelId: Map<Long, String>,
        filter: LiveTvFilterState,
        searchQuery: String,
        pinnedCategories: List<String> = emptyList(),
    ): LiveTvFilterResult {
        val scoped = ActiveIptvFilter.filter(
            sources = sources,
            categories = categories,
            channels = channels,
            activeProfileId = filter.profileId,
        )
        val profileChannels = scoped.channels
        val categoryItems = buildCategoryItems(scoped.categories, profileChannels, pinnedCategories)

        val resolvedCategoryId = if (categoryItems.any { it.id == filter.categoryId }) {
            filter.categoryId
        } else {
            LiveTvUiState.ALL_CATEGORY_ID
        }

        val rawPositiveNumbers = profileChannels.mapNotNull { it.channelNumber?.takeIf { n -> n > 0 } }
        val rawNumbersCollapsed = profileChannels.size > 1 && rawPositiveNumbers.isNotEmpty() && rawPositiveNumbers.distinct().size == 1
        val numberedAll = profileChannels.mapIndexed { index, channel ->
            val explicitCustom = channel.customNumber?.takeIf { it > 0 }
            val safeRaw = if (rawNumbersCollapsed) null else channel.channelNumber?.takeIf { it > 0 }
            NumberedChannelItem(
                channel = channel,
                displayNumber = explicitCustom ?: safeRaw ?: (index + 1),
            )
        }

        val cleanQuery = searchQuery.trim().lowercase()

        val filtered = numberedAll.filter { item ->
            val ch = item.channel
            val matchesCategory = when (resolvedCategoryId) {
                LiveTvUiState.ALL_CATEGORY_ID -> true
                LiveTvUiState.FAVORITES_CATEGORY_ID -> ch.isFavorite
                else -> ch.categoryId == resolvedCategoryId
            }
            if (!matchesCategory) return@filter false
            if (filter.favoritesOnly && !ch.isFavorite) return@filter false

            val activeTitle = activeProgramTitlesByChannelId[ch.id].orEmpty()
            if (filter.hasLiveEpgOnly && activeTitle.isBlank()) return@filter false

            if (cleanQuery.isNotEmpty()) {
                val numberText = item.displayNumber.toString()
                val paddedNumber = "%03d".format(item.displayNumber)
                val matchesSearch = ch.name.lowercase().contains(cleanQuery) ||
                    ch.customName.orEmpty().lowercase().contains(cleanQuery) ||
                    numberText.contains(cleanQuery) ||
                    paddedNumber.contains(cleanQuery) ||
                    activeTitle.lowercase().contains(cleanQuery)
                if (!matchesSearch) return@filter false
            }
            true
        }

        val sorted = when (filter.sortOption) {
            LiveTvSortOption.CHANNEL_NUMBER -> filtered.sortedWith(
                compareBy<NumberedChannelItem>({ it.displayNumber }, { it.channel.effectiveName.lowercase() }),
            )
            LiveTvSortOption.NAME_ASC -> filtered.sortedWith(
                compareBy<NumberedChannelItem>({ it.channel.effectiveName.lowercase() }, { it.displayNumber }),
            )
            LiveTvSortOption.NAME_DESC -> filtered.sortedWith(
                compareByDescending<NumberedChannelItem> { it.channel.effectiveName.lowercase() }
                    .thenBy { it.displayNumber },
            )
            LiveTvSortOption.FAVORITES_FIRST -> filtered.sortedWith(
                compareByDescending<NumberedChannelItem> { it.channel.isFavorite }
                    .thenBy { it.displayNumber }
                    .thenBy { it.channel.effectiveName.lowercase() },
            )
        }

        return LiveTvFilterResult(
            profileChannels = profileChannels,
            categoryItems = categoryItems,
            resolvedCategoryId = resolvedCategoryId,
            matchingChannels = sorted,
        )
    }

    private fun buildCategoryItems(
        dbCategories: List<CategoryEntity>,
        allChannels: List<ChannelEntity>,
        pinnedCategories: List<String> = emptyList(),
    ): List<LiveTvCategoryItem> {
        val countsByCat = allChannels
            .mapNotNull { it.categoryId }
            .groupingBy { it }
            .eachCount()
        val favoritesCount = allChannels.count { it.isFavorite }
        val pinnedSet = pinnedCategories
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()

        val eligible = dbCategories.mapNotNull { cat ->
            val count = countsByCat[cat.id] ?: 0
            if (count > 0 || cat.type.equals("LIVE", ignoreCase = true)) {
                val isPinned = cat.name.trim().lowercase() in pinnedSet
                LiveTvCategoryItem(
                    id = cat.id,
                    name = cat.name,
                    channelCount = count,
                    isPinned = isPinned,
                )
            } else {
                null
            }
        }
        val (pinnedItems, unpinnedItems) = eligible.partition { it.isPinned }
        val orderedCategories = pinnedItems.sortedBy { it.name.lowercase() } +
            unpinnedItems.sortedBy { it.name.lowercase() }

        return buildList {
            add(
                LiveTvCategoryItem(
                    id = LiveTvUiState.ALL_CATEGORY_ID,
                    name = "All Channels",
                    channelCount = allChannels.size,
                ),
            )
            add(
                LiveTvCategoryItem(
                    id = LiveTvUiState.FAVORITES_CATEGORY_ID,
                    name = "Favorites",
                    channelCount = favoritesCount,
                ),
            )
            addAll(orderedCategories)
        }
    }
}

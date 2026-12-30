package com.nextv.feature.home

import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.WatchProgressEntity
import com.nextv.data.db.entity.isEpisodeWatchlistKey
import com.nextv.data.db.entity.normalizeVodMediaType
import com.nextv.data.metadata.WatchTrackingKeys

const val HOME_SPOTLIGHT_MAX_ITEMS = 6
const val HOME_TOP_TEN_MAX_ITEMS = 10
const val HOME_QUICK_JUMP_LIVE_MAX_ITEMS = 12
const val HOME_BYW_MAX_SEED_ROWS = 2
const val HOME_BYW_MAX_ITEMS_PER_ROW = 16
const val HOME_HERO_AUTO_ADVANCE_MS = 8_000L
const val HOME_HERO_HEIGHT_DP = 320
const val HOME_LIVE_CARD_WIDTH_DP = 228
const val HOME_LIVE_CARD_HEIGHT_DP = 104
const val HOME_LIVE_CARD_SPACING_DP = 14
const val HOME_TOP_TEN_SPACING_DP = 18

data class HomeBecauseYouWatchedSeed(
    val tmdbId: Long,
    val mediaType: String,
    val title: String,
)

data class HomeBecauseYouWatchedRow(
    val seedTmdbId: Long,
    val seedMediaType: String,
    val seedTitle: String,
    val items: List<HomeOnDemandItem>,
) {
    val rowKey: String
        get() = "home_byw:$seedMediaType:$seedTmdbId"

    val headerTitle: String
        get() = "Because You Watched $seedTitle"
}

sealed interface HomeShelfRow {
    val rowKey: String

    data class ContinueWatching(
        val items: List<HomeContinueWatchingItem>,
    ) : HomeShelfRow {
        override val rowKey: String = "home_cw"
    }

    data class QuickJumpLive(
        val items: List<HomeLiveChannelCard>,
    ) : HomeShelfRow {
        override val rowKey: String = "home_live_channels"
    }

    data class TopTen(
        val items: List<HomeOnDemandItem>,
    ) : HomeShelfRow {
        override val rowKey: String = "home_top_10"
    }

    data class NewEpisodes(
        val items: List<HomeOnDemandItem>,
    ) : HomeShelfRow {
        override val rowKey: String = "home_new_episodes"
    }

    data class BecauseYouWatched(
        val row: HomeBecauseYouWatchedRow,
    ) : HomeShelfRow {
        override val rowKey: String = row.rowKey
    }
}

fun canonicalVodKey(mediaType: String, tmdbId: Long): String =
    "${normalizeVodMediaType(mediaType)}:$tmdbId"

fun buildBlendedTrendingItems(
    movies: List<HomeOnDemandItem>,
    tvSeries: List<HomeOnDemandItem>,
    maxItems: Int = HOME_TOP_TEN_MAX_ITEMS,
): List<HomeOnDemandItem> {
    if (maxItems <= 0) return emptyList()
    val maxLen = maxOf(movies.size, tvSeries.size)
    val seen = HashSet<String>(maxItems * 2)
    val result = ArrayList<HomeOnDemandItem>(minOf(maxItems, movies.size + tvSeries.size))
    for (i in 0 until maxLen) {
        if (i < movies.size) {
            val movie = movies[i]
            if (movie.tmdbId > 0L && seen.add(canonicalVodKey(movie.mediaType, movie.tmdbId))) {
                result.add(movie)
                if (result.size >= maxItems) return result
            }
        }
        if (i < tvSeries.size) {
            val show = tvSeries[i]
            if (show.tmdbId > 0L && seen.add(canonicalVodKey(show.mediaType, show.tmdbId))) {
                result.add(show)
                if (result.size >= maxItems) return result
            }
        }
    }
    return result
}

fun deriveSpotlightItems(
    blendedTrending: List<HomeOnDemandItem>,
    maxItems: Int = HOME_SPOTLIGHT_MAX_ITEMS,
): List<HomeOnDemandItem> = dedupeAndCapOnDemand(blendedTrending, maxItems)

fun deriveTopTenItems(
    blendedTrending: List<HomeOnDemandItem>,
    maxItems: Int = HOME_TOP_TEN_MAX_ITEMS,
): List<HomeOnDemandItem> = dedupeAndCapOnDemand(blendedTrending, maxItems)

private fun dedupeAndCapOnDemand(
    items: List<HomeOnDemandItem>,
    maxItems: Int,
): List<HomeOnDemandItem> {
    if (maxItems <= 0 || items.isEmpty()) return emptyList()
    val seen = HashSet<String>(minOf(items.size, maxItems) * 2)
    val result = ArrayList<HomeOnDemandItem>(minOf(items.size, maxItems))
    for (item in items) {
        if (item.tmdbId <= 0L) continue
        if (seen.add(canonicalVodKey(item.mediaType, item.tmdbId))) {
            result.add(item)
            if (result.size >= maxItems) break
        }
    }
    return result
}

fun selectQuickJumpLiveChannels(
    channels: List<ChannelEntity>,
    recentChannelIds: List<Long> = emptyList(),
    maxItems: Int = HOME_QUICK_JUMP_LIVE_MAX_ITEMS,
): List<ChannelEntity> {
    if (maxItems <= 0 || channels.isEmpty()) return emptyList()
    val recencyRank = HashMap<Long, Int>(recentChannelIds.size * 2)
    recentChannelIds.forEachIndexed { index, id ->
        if (id > 0L) recencyRank.putIfAbsent(id, index)
    }
    return channels
        .asSequence()
        .filterNot { it.isHidden }
        .distinctBy { it.id }
        .sortedWith(
            compareByDescending<ChannelEntity> { it.isFavorite }
                .thenBy { recencyRank[it.id] ?: Int.MAX_VALUE }
                .thenBy { it.sortOrder }
                .thenBy { it.effectiveChannelNumber ?: Int.MAX_VALUE }
                .thenBy { it.effectiveName.lowercase() },
        )
        .take(maxItems)
        .toList()
}

fun filterWatchlistNewEpisodes(
    watchlistItems: List<HomeOnDemandItem>,
): List<HomeOnDemandItem> {
    if (watchlistItems.isEmpty()) return emptyList()
    val seenTmdbIds = HashSet<Long>()
    return watchlistItems
        .asSequence()
        .filter { item ->
            normalizeVodMediaType(item.mediaType) == "tv" &&
                !isEpisodeWatchlistKey(item.key) &&
                item.tmdbId > 0L &&
                item.newEpisodeCount > 0 &&
                seenTmdbIds.add(item.tmdbId)
        }
        .sortedByDescending { it.newEpisodeCount }
        .toList()
}

fun selectBecauseYouWatchedSeeds(
    recentProgress: List<WatchProgressEntity>,
    maxSeeds: Int = HOME_BYW_MAX_SEED_ROWS,
): List<HomeBecauseYouWatchedSeed> {
    if (maxSeeds <= 0 || recentProgress.isEmpty()) return emptyList()
    val seen = HashSet<String>(maxSeeds * 2)
    val seeds = ArrayList<HomeBecauseYouWatchedSeed>(maxSeeds)
    for (entry in recentProgress) {
        val cleanTitle = entry.title.trim()
        if (cleanTitle.isEmpty()) continue
        val epCoords = WatchTrackingKeys.parseEpisodeCoords(entry.mediaKey)
        val parsedTmdbId = epCoords?.first
            ?: WatchTrackingKeys.parseSeriesTmdbId(entry.mediaKey)
            ?: WatchTrackingKeys.parseMovieTmdbId(entry.mediaKey)
            ?: continue
        if (parsedTmdbId <= 0) continue
        val isSeries = epCoords != null ||
            entry.mediaType.equals("tv", ignoreCase = true) ||
            entry.mediaType.equals("series", ignoreCase = true)
        val normalizedType = if (isSeries) "tv" else "movie"
        val key = canonicalVodKey(normalizedType, parsedTmdbId.toLong())
        if (seen.add(key)) {
            seeds.add(
                HomeBecauseYouWatchedSeed(
                    tmdbId = parsedTmdbId.toLong(),
                    mediaType = normalizedType,
                    title = cleanTitle,
                ),
            )
            if (seeds.size >= maxSeeds) break
        }
    }
    return seeds
}

fun deduplicateBecauseYouWatchedItems(
    candidates: List<HomeOnDemandItem>,
    seedTmdbId: Long,
    seedMediaType: String,
    excludedCanonicalKeys: Set<String>,
    maxItems: Int = HOME_BYW_MAX_ITEMS_PER_ROW,
): List<HomeOnDemandItem> {
    if (maxItems <= 0 || candidates.isEmpty()) return emptyList()
    val seedKey = canonicalVodKey(seedMediaType, seedTmdbId)
    val seen = HashSet<String>(excludedCanonicalKeys.size + minOf(candidates.size, maxItems) * 2)
    seen.addAll(excludedCanonicalKeys)
    seen.add(seedKey)
    val result = ArrayList<HomeOnDemandItem>(minOf(candidates.size, maxItems))
    for (item in candidates) {
        if (item.tmdbId <= 0L || item.title.isBlank()) continue
        if (seen.add(canonicalVodKey(item.mediaType, item.tmdbId))) {
            result.add(item)
            if (result.size >= maxItems) break
        }
    }
    return result
}

fun buildHomeCuratedShelfRows(
    continueWatching: List<HomeContinueWatchingItem>,
    quickJumpLive: List<HomeLiveChannelCard>,
    topTen: List<HomeOnDemandItem>,
    newEpisodes: List<HomeOnDemandItem>,
    becauseYouWatched: List<HomeBecauseYouWatchedRow>,
): List<HomeShelfRow> = buildList {
    if (continueWatching.isNotEmpty()) {
        add(HomeShelfRow.ContinueWatching(continueWatching))
    }
    if (quickJumpLive.isNotEmpty()) {
        add(HomeShelfRow.QuickJumpLive(quickJumpLive))
    }
    if (topTen.isNotEmpty()) {
        add(HomeShelfRow.TopTen(topTen))
    }
    if (newEpisodes.isNotEmpty()) {
        add(HomeShelfRow.NewEpisodes(newEpisodes))
    }
    becauseYouWatched.forEach { row ->
        if (row.items.isNotEmpty()) {
            add(HomeShelfRow.BecauseYouWatched(row))
        }
    }
}

fun formatHomeSpotlightMetadata(item: HomeOnDemandItem): String {
    val typeLabel = if (normalizeVodMediaType(item.mediaType) == "tv") "Series" else "Movie"
    return buildList {
        add(typeLabel)
        item.yearLabel?.takeIf { it.isNotBlank() }?.let(::add)
        item.ratingLabel?.takeIf { it.isNotBlank() }?.let(::add)
        if (item.genreNames.isNotEmpty()) {
            add(item.genreNames.take(2).joinToString(", "))
        }
    }.joinToString("  •  ")
}

fun shouldShowHomeEmptySetupState(
    hasTmdbKey: Boolean,
    isIptvConfigured: Boolean,
    hasQuickJumpLiveChannels: Boolean,
    hasSpotlightItems: Boolean,
    hasContinueWatching: Boolean,
): Boolean = !hasTmdbKey &&
    !isIptvConfigured &&
    !hasQuickJumpLiveChannels &&
    !hasSpotlightItems &&
    !hasContinueWatching

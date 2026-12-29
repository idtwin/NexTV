package com.nextv.feature.vod

import com.nextv.data.db.entity.normalizeVodMediaType

const val VOD_MAX_TMDB_PAGES = 5
const val VOD_PREFETCH_THRESHOLD_ITEMS = 10

/**
 * Pure-Kotlin pagination state for TMDB Movies/Series grids.
 * Caps automatic paging at [VOD_MAX_TMDB_PAGES] (~100 titles per view) and stops
 * auto-retrying whenever [loadMoreError] is non-null until the user changes filters or retries.
 */
data class VodPaginationState(
    val currentPage: Int = 1,
    val totalPages: Int = 1,
    val isLoadingMore: Boolean = false,
    val loadMoreError: String? = null,
    val supportsPaging: Boolean = false,
) {
    val effectiveTotalPages: Int
        get() = totalPages.coerceIn(1, VOD_MAX_TMDB_PAGES)

    val hasMorePages: Boolean
        get() = supportsPaging && currentPage < effectiveTotalPages

    val canLoadMore: Boolean
        get() = hasMorePages && !isLoadingMore && loadMoreError == null
}

/**
 * Returns true when scrolling near the end of the loaded VOD grid should prefetch the next page.
 */
fun shouldPrefetchNextPage(
    lastVisibleItemIndex: Int,
    totalItemCount: Int,
    isLoading: Boolean,
    pagination: VodPaginationState,
    thresholdItems: Int = VOD_PREFETCH_THRESHOLD_ITEMS,
): Boolean {
    if (isLoading || totalItemCount <= 0 || lastVisibleItemIndex < 0) return false
    if (!pagination.canLoadMore) return false
    return lastVisibleItemIndex >= (totalItemCount - thresholdItems.coerceAtLeast(1))
}

/**
 * Appends [incoming] items after [existing], deduplicating by `mediaKey` and non-zero
 * `(normalizedMediaType, tmdbId)` while preserving existing item order verbatim so
 * focused cards never shift or jump during infinite scrolling.
 */
fun mergePaginatedVodItems(
    existing: List<VodPosterItem>,
    incoming: List<VodPosterItem>,
): List<VodPosterItem> {
    if (incoming.isEmpty()) return existing
    val seenKeys = HashSet<String>(existing.size + incoming.size)
    val seenTmdb = HashSet<String>(existing.size + incoming.size)
    val merged = ArrayList<VodPosterItem>(existing.size + incoming.size)

    fun register(item: VodPosterItem): Boolean {
        val key = item.mediaKey
        val tmdbToken = if (item.tmdbId > 0L) {
            "${normalizeVodMediaType(item.mediaType)}:${item.tmdbId}"
        } else {
            null
        }
        val keyAdded = seenKeys.add(key)
        val tmdbAdded = tmdbToken == null || seenTmdb.add(tmdbToken)
        if (!keyAdded || !tmdbAdded) return false
        merged.add(item)
        return true
    }

    existing.forEach(::register)
    incoming.forEach(::register)
    return merged
}

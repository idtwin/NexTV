package com.nextv.feature.vod

/**
 * Display mode for Movies and TV Series browse screens:
 * - [SHELF_HUB]: Default HBO-style stacked vertical list of independent horizontal category shelves.
 * - [GRID]: Paginated vertical poster grid used strictly for active filters, search, or "See All".
 */
enum class VodBrowseMode {
    SHELF_HUB,
    GRID,
}

const val VOD_SHELF_INITIAL_PREFETCH_COUNT = 3
const val VOD_SHELF_LOOKAHEAD_ROWS = 2
const val VOD_SHELF_ROW_PREFETCH_THRESHOLD = 5

const val VOD_FAST_SHELF_TTL_MS = 30L * 60L * 1_000L
const val VOD_SLOW_SHELF_TTL_MS = 6L * 60L * 60L * 1_000L

/**
 * Stale-while-revalidate refresh TTL per shelf:
 * - Fast-moving shelves (Trending, New Releases, Airing Today): **30 minutes**.
 * - Slower genre / top-rated / limited shelves: **6 hours**.
 */
fun vodShelfRefreshTtlMs(subcategory: VodSubcategory): Long = when (subcategory) {
    VodSubcategory.MOVIE_TRENDING,
    VodSubcategory.MOVIE_NEW_RELEASES,
    VodSubcategory.SERIES_TRENDING,
    VodSubcategory.SERIES_AIRING_TODAY,
    -> VOD_FAST_SHELF_TTL_MS
    else -> VOD_SLOW_SHELF_TTL_MS
}

/**
 * Merges a quiet page-1 background refresh with already-loaded shelf items without wiping
 * paginated page 2+ entries or jumping focus.
 */
fun mergeRefreshedShelfPageOne(
    freshPageOne: List<VodPosterItem>,
    existingItems: List<VodPosterItem>,
    currentPage: Int,
): List<VodPosterItem> {
    if (freshPageOne.isEmpty()) return existingItems
    if (currentPage <= 1 || existingItems.isEmpty()) return freshPageOne
    val freshKeys = freshPageOne.mapTo(HashSet(freshPageOne.size)) { it.mediaKey }
    val merged = ArrayList<VodPosterItem>(freshPageOne.size + existingItems.size)
    merged.addAll(freshPageOne)
    for (item in existingItems) {
        if (freshKeys.add(item.mediaKey)) {
            merged.add(item)
        }
    }
    return merged
}

const val VOD_HUB_CONTENT_START_DP = 66
const val VOD_HUB_SHELF_END_PADDING_DP = 48
const val VOD_HUB_VERTICAL_PIVOT_DP = 8
const val VOD_HERO_BACKDROP_DEBOUNCE_MS = 320L
const val VOD_RAPID_STEP_THRESHOLD_MS = 190L

/**
 * Deterministic Back-key resolution inside Movies / TV Series browse screens.
 */
enum class VodBrowseBackAction {
    CANCEL_SMART_PLAY,
    DISMISS_OVERLAY,
    EXIT_SEE_ALL,
    FOCUS_RAIL,
    DELEGATE_TO_SHELL,
}

fun resolveVodBrowseBackAction(
    hasSmartPlayCurtain: Boolean,
    hasOverlayOpen: Boolean,
    hasSeeAllSubcategory: Boolean,
    browseMode: VodBrowseMode,
    isRailFocused: Boolean,
): VodBrowseBackAction = when {
    hasSmartPlayCurtain -> VodBrowseBackAction.CANCEL_SMART_PLAY
    hasOverlayOpen -> VodBrowseBackAction.DISMISS_OVERLAY
    hasSeeAllSubcategory -> VodBrowseBackAction.EXIT_SEE_ALL
    browseMode == VodBrowseMode.SHELF_HUB && !isRailFocused -> VodBrowseBackAction.FOCUS_RAIL
    else -> VodBrowseBackAction.DELEGATE_TO_SHELL
}

/**
 * Independent state for one horizontal subcategory shelf inside [VodBrowseMode.SHELF_HUB].
 */
data class VodShelfState(
    val subcategory: VodSubcategory,
    val items: List<VodPosterItem> = emptyList(),
    val isLoading: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val errorMessage: String? = null,
    val pagination: VodPaginationState = VodPaginationState(),
    val lastFocusedMediaKey: String? = null,
)

/**
 * Decides whether Movies/Series renders the default stacked [VodBrowseMode.SHELF_HUB]
 * or switches into the Batch 4 paginated [VodBrowseMode.GRID].
 */
fun resolveVodBrowseMode(
    filterState: VodFilterState,
    searchQuery: String,
    seeAllSubcategory: VodSubcategory?,
    hasTmdbKey: Boolean = true,
    defaultStremioCatalogKey: String? = null,
): VodBrowseMode {
    if (seeAllSubcategory != null) return VodBrowseMode.GRID
    if (searchQuery.trim().length >= 2) return VodBrowseMode.GRID
    if (filterState.sort != VodSortOption.TRENDING) return VodBrowseMode.GRID
    if (filterState.effectiveGenres.isNotEmpty()) return VodBrowseMode.GRID
    if (filterState.minRating != null) return VodBrowseMode.GRID
    if (filterState.seasonalCollection != com.nextv.data.metadata.SeasonalCollection.NONE) {
        return VodBrowseMode.GRID
    }
    if (filterState.network != VodNetworkFacet.ALL) return VodBrowseMode.GRID
    if (filterState.decade != VodDecadeFacet.ALL) return VodBrowseMode.GRID
    val sub = filterState.subcategory
    if (sub != null && !sub.isDefaultForKind(sub.kind)) return VodBrowseMode.GRID
    val source = filterState.catalogSource
    if (source is VodCatalogSource.StremioCatalog) {
        val isAutoFallbackDefault = !hasTmdbKey &&
            defaultStremioCatalogKey != null &&
            source.key == defaultStremioCatalogKey
        if (!isAutoFallbackDefault) {
            return VodBrowseMode.GRID
        }
    }
    return VodBrowseMode.SHELF_HUB
}

/**
 * Returns the inclusive range of shelf indices that should be loaded/prefetched for the
 * current vertical viewport position. Loads the first [initialCount] shelves immediately,
 * then lazily fetches deeper shelves within [lookaheadRows] of [visibleShelfIndex].
 */
fun resolveShelfIndicesToLoad(
    visibleShelfIndex: Int,
    totalShelfCount: Int,
    initialCount: Int = VOD_SHELF_INITIAL_PREFETCH_COUNT,
    lookaheadRows: Int = VOD_SHELF_LOOKAHEAD_ROWS,
): IntRange {
    if (totalShelfCount <= 0) return IntRange.EMPTY
    val safeVisible = visibleShelfIndex.coerceAtLeast(0)
    val lastIndex = (totalShelfCount - 1).coerceAtLeast(0)
    val endInclusive = minOf(
        lastIndex,
        maxOf(initialCount.coerceAtLeast(1) - 1, safeVisible + lookaheadRows.coerceAtLeast(0)),
    )
    return 0..endInclusive
}

/**
 * Picks the deterministic poster card key to focus when entering or returning to a shelf:
 * prefers [lastFocusedKey] if visible (or if layout metrics aren't ready yet and it exists in [items]),
 * else the first visible card key present in [items], else the first item's key.
 */
fun resolveShelfFocusMediaKey(
    items: List<VodPosterItem>,
    visibleKeys: List<String>,
    lastFocusedKey: String?,
): String? {
    if (items.isEmpty()) return null
    val itemKeys = items.mapTo(HashSet(items.size)) { it.mediaKey }
    val validVisible = visibleKeys.filter { it in itemKeys }
    return when {
        lastFocusedKey != null && lastFocusedKey in itemKeys &&
            (validVisible.isEmpty() || lastFocusedKey in validVisible) -> lastFocusedKey
        validVisible.isNotEmpty() -> validVisible.first()
        else -> items.first().mediaKey
    }
}

/**
 * Filters out empty shelves after they finish loading with no error so Cinemeta-only or
 * sparse catalogs never display dead blank frames, while preserving loading and errored shelves.
 */
fun visibleHubShelves(shelves: List<VodShelfState>): List<VodShelfState> {
    if (shelves.isEmpty()) return emptyList()
    val filtered = shelves.filter { shelf ->
        !shelf.hasLoadedOnce || shelf.isLoading || shelf.items.isNotEmpty() || shelf.errorMessage != null
    }
    return if (filtered.isNotEmpty()) filtered else listOf(shelves.first())
}

enum class HorizontalShelfScrollMode {
    ANIMATED_SHORT,
    IMMEDIATE_LOCKSTEP,
}

/**
 * Picks immediate synchronous lockstep scrolling during held key repeats or rapid bursts
 * (`< 190ms` between consecutive moves) so rows never stall behind repeatedly cancelled
 * animations; isolated single taps keep a crisp short tween.
 */
fun resolveHorizontalScrollMode(
    keyRepeatCount: Int,
    elapsedSinceLastMoveMs: Long,
    rapidThresholdMs: Long = VOD_RAPID_STEP_THRESHOLD_MS,
): HorizontalShelfScrollMode = if (
    keyRepeatCount > 0 || (elapsedSinceLastMoveMs in 0L until rapidThresholdMs)
) {
    HorizontalShelfScrollMode.IMMEDIATE_LOCKSTEP
} else {
    HorizontalShelfScrollMode.ANIMATED_SHORT
}

/**
 * Computes the minimal horizontal scroll delta needed to keep an item completely inside
 * `[startMarginPx, containerSizePx - endMarginPx]`. Returns `0f` when already fully visible
 * so posters remain stationary as focus moves naturally across visible columns.
 */
fun computeEdgeOnlyScrollDelta(
    itemStartPx: Float,
    itemSizePx: Float,
    containerSizePx: Float,
    startMarginPx: Float,
    endMarginPx: Float,
): Float {
    if (!itemStartPx.isFinite() || !itemSizePx.isFinite() || !containerSizePx.isFinite()) return 0f
    if (containerSizePx <= 0f || itemSizePx <= 0f) return 0f
    val itemEndPx = itemStartPx + itemSizePx
    val visibleEndPx = (containerSizePx - endMarginPx).coerceAtLeast(startMarginPx + itemSizePx)
    val delta = when {
        itemStartPx < startMarginPx -> itemStartPx - startMarginPx
        itemEndPx > visibleEndPx -> itemEndPx - visibleEndPx
        else -> 0f
    }
    return if (kotlin.math.abs(delta) < 0.5f) 0f else delta
}

/**
 * Off-screen-safe minimal edge-scroll delta: when [targetIndex] is already laid out in
 * `visibleItemsInfo`, delegates directly to [computeEdgeOnlyScrollDelta]. If the target is
 * temporarily outside `visibleItemsInfo`, estimates its offset from the nearest visible anchor
 * and returns the minimal trailing-edge (forward) or leading-edge (backward) delta so rows
 * never teleport a full page to Slot 0.
 */
fun computeEdgeOnlyScrollDeltaForTarget(
    targetIndex: Int,
    visibleItemStartPx: Float?,
    visibleItemSizePx: Float?,
    anchorIndex: Int?,
    anchorStartPx: Float?,
    slotStridePx: Float,
    defaultItemSizePx: Float,
    containerSizePx: Float,
    startMarginPx: Float,
    endMarginPx: Float,
): Float {
    if (visibleItemStartPx != null && visibleItemSizePx != null) {
        return computeEdgeOnlyScrollDelta(
            itemStartPx = visibleItemStartPx,
            itemSizePx = visibleItemSizePx,
            containerSizePx = containerSizePx,
            startMarginPx = startMarginPx,
            endMarginPx = endMarginPx,
        )
    }
    if (anchorIndex == null || anchorStartPx == null || !anchorStartPx.isFinite() ||
        !slotStridePx.isFinite() || slotStridePx <= 0f ||
        !defaultItemSizePx.isFinite() || defaultItemSizePx <= 0f
    ) {
        return 0f
    }
    val estimatedStartPx = anchorStartPx + (targetIndex - anchorIndex) * slotStridePx
    return computeEdgeOnlyScrollDelta(
        itemStartPx = estimatedStartPx,
        itemSizePx = defaultItemSizePx,
        containerSizePx = containerSizePx,
        startMarginPx = startMarginPx,
        endMarginPx = endMarginPx,
    )
}

/**
 * Computes the vertical scroll delta to glide a shelf row's top edge cleanly onto [targetPivotPx]
 * inside a `LazyColumn` viewport with [beforeContentPaddingPx].
 */
fun computeVerticalShelfPivotDelta(
    itemOffsetPx: Float,
    beforeContentPaddingPx: Float,
    targetPivotPx: Float,
): Float {
    val delta = (itemOffsetPx + beforeContentPaddingPx) - targetPivotPx
    return if (kotlin.math.abs(delta) < 0.5f) 0f else delta
}

/**
 * Deterministic focus entry target when moving from the `NavigationRail` (`DPAD_RIGHT`) into
 * [VodBrowseMode.SHELF_HUB]. Guarantees `contentFocusRequester` is always attached to a
 * mounted node on both Movies and TV Series.
 */
sealed interface HubContentEntryTarget {
    data class Card(val subcategory: VodSubcategory, val mediaKey: String) : HubContentEntryTarget
    data class LoadingShelf(val subcategory: VodSubcategory) : HubContentEntryTarget
    data object HeaderFilter : HubContentEntryTarget
}

fun resolveHubContentEntryTarget(
    shelves: List<VodShelfState>,
    visibleShelfKeys: Set<String>,
    activeShelfSubcategory: VodSubcategory?,
    visibleCardKeysByShelf: Map<VodSubcategory, List<String>> = emptyMap(),
): HubContentEntryTarget {
    if (shelves.isEmpty()) return HubContentEntryTarget.HeaderFilter
    val isShelfVisible: (VodShelfState) -> Boolean = { shelf ->
        visibleShelfKeys.isEmpty() || "shelf:${shelf.subcategory.name}" in visibleShelfKeys
    }
    val preferred = activeShelfSubcategory?.let { sub ->
        shelves.firstOrNull { it.subcategory == sub && isShelfVisible(it) }
    } ?: shelves.firstOrNull(isShelfVisible) ?: shelves.first()

    if (preferred.items.isNotEmpty()) {
        val chosenKey = resolveShelfFocusMediaKey(
            items = preferred.items,
            visibleKeys = visibleCardKeysByShelf[preferred.subcategory].orEmpty(),
            lastFocusedKey = preferred.lastFocusedMediaKey,
        )
        if (chosenKey != null) {
            return HubContentEntryTarget.Card(preferred.subcategory, chosenKey)
        }
    }
    return if (!preferred.hasLoadedOnce || preferred.isLoading || preferred.errorMessage != null) {
        HubContentEntryTarget.LoadingShelf(preferred.subcategory)
    } else {
        HubContentEntryTarget.HeaderFilter
    }
}


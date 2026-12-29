package com.nextv.feature.vod

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed as lazyListItemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nextv.data.metadata.SeasonalCollection
import com.nextv.data.metadata.TmdbGenreCatalog
import com.nextv.data.metadata.WatchTrackingKeys
import com.nextv.player.PlaybackRequest
import com.nextv.player.ui.NexTVCinemaCurtain
import com.nextv.ui.components.LocalIsPlayerOverlayActive
import com.nextv.ui.components.LocalIsRailFocused
import com.nextv.ui.components.LocalPlaybackReturnTick
import com.nextv.ui.components.MinimalFilterMenuOption
import com.nextv.ui.components.LocalTopStatusBarEndClearance
import com.nextv.ui.components.ObsidianFilterDrawer
import com.nextv.ui.components.ObsidianFilterSearchCluster
import com.nextv.ui.components.ObsidianInlineSearchOverlay
import com.nextv.ui.components.ObsidianSettingsTokens
import com.nextv.ui.components.SettingsHairlineActionRow
import com.nextv.ui.components.SettingsHairlineSelectRow
import com.nextv.ui.components.TopStatusBarLayout
import com.nextv.ui.components.VodQuickActionTarget
import com.nextv.ui.components.VodQuickActionsSheet
import com.nextv.ui.components.rememberBrowseBackdropImageRequest
import com.nextv.ui.components.rememberClearLogoImageRequest
import com.nextv.ui.components.tvLongPressAndMenu
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.CinematicGlassPillButton
import com.nextv.ui.theme.CinematicPosterCard
import com.nextv.ui.theme.CinematicPrimaryPillButton
import com.nextv.ui.theme.NexTVLiveRed
import com.nextv.ui.theme.appleTvFocusBloom
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

private val VodSingleTapHorizontalScrollSpec = tween<Float>(
    durationMillis = 120,
    easing = LinearOutSlowInEasing,
)

private val VodVerticalScrollSpec = tween<Float>(
    durationMillis = 150,
    easing = LinearOutSlowInEasing,
)

/**
 * Plain mutable tracker (zero Compose state invalidations) used to distinguish isolated single
 * taps from held D-pad repeats or rapid key bursts across shelf navigation.
 */
private class ShelfScrollTracker {
    var lastNavRepeatCount: Int = 0
    var lastNavEventAtMs: Long = 0L
    var lastHorizontalSub: VodSubcategory? = null
    var lastHorizontalCardIndex: Int = -1
    var lastHorizontalMoveAtMs: Long = 0L
    var lastVerticalShelfIndex: Int = -1
    var lastVerticalMoveAtMs: Long = 0L
}

@OptIn(ExperimentalFoundationApi::class)
private val VodNoOpBringIntoViewSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
    ): Float = 0f
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun VodBrowseScreen(
    kind: VodCatalogKind,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit,
    onOpenVodDetailWithPicker: (tmdbId: Long, mediaType: String) -> Unit = onOpenVodDetail,
    onOpenStremioVodDetail: (stremioId: String, mediaType: String, addonId: String?) -> Unit = { _, _, _ -> },
    onOpenStremioVodDetailWithPicker: (stremioId: String, mediaType: String, addonId: String?) -> Unit = onOpenStremioVodDetail,
    onLaunchPlayback: (PlaybackRequest) -> Unit = {},
    viewModel: VodBrowseViewModel = hiltViewModel(),
) {
    LaunchedEffect(kind) {
        viewModel.initialize(kind)
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.pendingPlaybackRequest) {
        val req = uiState.pendingPlaybackRequest ?: return@LaunchedEffect
        onLaunchPlayback(req)
        viewModel.consumePendingPlaybackRequest()
    }

    val isPlayerOverlayActive = LocalIsPlayerOverlayActive.current
    BackHandler(enabled = !isPlayerOverlayActive && uiState.smartPlayCurtain != null) {
        viewModel.cancelSmartPlay()
    }

    LaunchedEffect(uiState.pendingDetailNav) {
        val nav = uiState.pendingDetailNav ?: return@LaunchedEffect
        if (nav.tmdbId > 0L) {
            if (nav.autoOpenStreamPicker) {
                onOpenVodDetailWithPicker(nav.tmdbId, nav.mediaType)
            } else {
                onOpenVodDetail(nav.tmdbId, nav.mediaType)
            }
        } else if (!nav.stremioId.isNullOrBlank()) {
            if (nav.autoOpenStreamPicker) {
                onOpenStremioVodDetailWithPicker(nav.stremioId, nav.mediaType, nav.stremioAddonId)
            } else {
                onOpenStremioVodDetail(nav.stremioId, nav.mediaType, nav.stremioAddonId)
            }
        }
        viewModel.consumePendingDetailNav()
    }

    if (!uiState.canBrowse) {
        VodUnconfiguredState(
            kind = kind,
            contentFocusRequester = contentFocusRequester,
            railFocusRequester = railFocusRequester,
            onOpenSettings = onOpenSettings,
        )
        return
    }

    var isFilterDrawerOpen by remember { mutableStateOf(false) }
    var wasFilterDrawerOpen by remember { mutableStateOf(false) }
    var filterSnapshotOnDrawerOpen by remember { mutableStateOf<Pair<VodFilterState, String>?>(null) }
    var isSearchOverlayOpen by remember { mutableStateOf(false) }
    var wasSearchOverlayOpen by remember { mutableStateOf(false) }
    var searchSnapshotOnOverlayOpen by remember { mutableStateOf<String?>(null) }
    var drawerRestoreTarget by remember { mutableStateOf<FocusRequester?>(null) }
    var quickActionItem by remember { mutableStateOf<VodPosterItem?>(null) }
    var lastQuickActionRequester by remember { mutableStateOf<FocusRequester?>(null) }
    var wasQuickActionOpen by remember { mutableStateOf(false) }
    var previousBrowseMode by remember(kind) { mutableStateOf(uiState.browseMode) }
    val posterRequesters = remember { mutableMapOf<String, FocusRequester>() }

    val filterButtonRequester = remember { FocusRequester() }
    val searchButtonRequester = remember { FocusRequester() }
    val clearFiltersRequester = remember { FocusRequester() }
    val errorRetryRequester = remember { FocusRequester() }
    val heroPlayRequester = remember { FocusRequester() }
    val heroWatchlistRequester = remember { FocusRequester() }
    val heroInfoRequester = remember { FocusRequester() }
    val heroSeeAllRequester = remember { FocusRequester() }
    val gridRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    val hubListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var verticalScrollJob by remember(kind) { mutableStateOf<Job?>(null) }
    val horizontalScrollJobs = remember(kind) { mutableMapOf<VodSubcategory, Job>() }
    val scrollTracker = remember(kind) { ShelfScrollTracker() }
    DisposableEffect(kind) {
        onDispose {
            verticalScrollJob?.cancel()
            horizontalScrollJobs.values.forEach { it.cancel() }
            horizontalScrollJobs.clear()
        }
    }
    val visibleHubKeys by remember(hubListState) {
        derivedStateOf {
            hubListState.layoutInfo.visibleItemsInfo.mapTo(HashSet()) { it.key as? String ?: "" }
        }
    }
    val shelfRowStates = remember(kind) { mutableMapOf<VodSubcategory, LazyListState>() }
    val shelfCardRequesters = remember(kind) { mutableMapOf<Pair<VodSubcategory, String>, FocusRequester>() }
    val shelfSeeAllRequesters = remember(kind) { mutableMapOf<VodSubcategory, FocusRequester>() }
    val shelfLoadingRequesters = remember(kind) { mutableMapOf<VodSubcategory, FocusRequester>() }
    val restorePosterRequester = remember { FocusRequester() }
    val visibleShelves = remember(uiState.shelves) { visibleHubShelves(uiState.shelves) }
    var hasStageFocus by remember { mutableStateOf(false) }
    var focusedShelfSubcategory by remember(kind) { mutableStateOf<VodSubcategory?>(null) }
    var lastStageFocusedMediaKey by remember { mutableStateOf<String?>(null) }
    var pendingRestoreAfterLoad by remember { mutableStateOf(false) }
    var lastFilterSnapshot by remember {
        mutableStateOf(uiState.filterState to uiState.searchQuery.trim())
    }
    val itemKeysSignature = remember(uiState.items) { uiState.items.map { it.mediaKey } }
    var previousItemKeys by remember { mutableStateOf(itemKeysSignature) }
    var resumeRestoreTrigger by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val playbackReturnTick = LocalPlaybackReturnTick.current
    val isRailFocused = LocalIsRailFocused.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeRestoreTrigger++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val validRestoreMediaKey = uiState.lastFocusedMediaKey?.takeIf { key ->
        uiState.items.any { it.mediaKey == key }
    }
    val visibleEntryMediaKey by remember(gridState, uiState.items, validRestoreMediaKey) {
        derivedStateOf {
            val visibleKeys = gridState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }
            when {
                validRestoreMediaKey != null &&
                    (visibleKeys.isEmpty() || validRestoreMediaKey in visibleKeys) -> validRestoreMediaKey
                visibleKeys.isNotEmpty() -> visibleKeys.first()
                else -> uiState.items.firstOrNull()?.mediaKey
            }
        }
    }
    val entryOnHeader = uiState.items.isEmpty() && uiState.isLoading && uiState.errorMessage == null

    LaunchedEffect(uiState.items) {
        val liveKeys = uiState.items.mapTo(HashSet(uiState.items.size)) { it.mediaKey }
        posterRequesters.keys.retainAll(liveKeys)
    }

    val isOverlayOpen = isFilterDrawerOpen ||
        isSearchOverlayOpen ||
        uiState.smartPlayCurtain != null ||
        quickActionItem != null

    val openSeeAllSafely: (VodSubcategory) -> Unit = { sub ->
        runCatching { filterButtonRequester.requestFocus() }
        viewModel.openSeeAll(sub)
    }
    val exitSeeAllSafely: () -> Unit = {
        runCatching { filterButtonRequester.requestFocus() }
        viewModel.exitSeeAll()
    }

    val backAction = resolveVodBrowseBackAction(
        hasSmartPlayCurtain = uiState.smartPlayCurtain != null,
        hasOverlayOpen = isOverlayOpen,
        hasSeeAllSubcategory = uiState.seeAllSubcategory != null,
        browseMode = uiState.browseMode,
        isRailFocused = isRailFocused,
    )

    BackHandler(enabled = !isPlayerOverlayActive && backAction == VodBrowseBackAction.EXIT_SEE_ALL) {
        exitSeeAllSafely()
    }

    val jumpToRailFromHub: () -> Unit = {
        verticalScrollJob?.cancel()
        horizontalScrollJobs.values.forEach { it.cancel() }
        horizontalScrollJobs.clear()
        runCatching { railFocusRequester.requestFocus() }
    }

    BackHandler(enabled = !isPlayerOverlayActive && backAction == VodBrowseBackAction.FOCUS_RAIL) {
        jumpToRailFromHub()
    }

    fun resolveShelfTargetRequester(shelf: VodShelfState): FocusRequester {
        if (shelf.items.isEmpty()) {
            return shelfLoadingRequesters.getOrPut(shelf.subcategory) { FocusRequester() }
        }
        val rowState = shelfRowStates[shelf.subcategory]
        val prefix = "${shelf.subcategory.name}:"
        val visibleKeys = rowState?.layoutInfo?.visibleItemsInfo
            ?.mapNotNull { info ->
                val rawKey = info.key as? String ?: return@mapNotNull null
                if (rawKey.startsWith(prefix)) rawKey.removePrefix(prefix) else null
            }
            .orEmpty()
        val chosenKey = resolveShelfFocusMediaKey(
            items = shelf.items,
            visibleKeys = visibleKeys,
            lastFocusedKey = shelf.lastFocusedMediaKey,
        )
        return if (chosenKey != null) {
            shelfCardRequesters.getOrPut(shelf.subcategory to chosenKey) { FocusRequester() }
        } else {
            shelfSeeAllRequesters.getOrPut(shelf.subcategory) { FocusRequester() }
        }
    }

    val latestItems by rememberUpdatedState(uiState.items)
    val latestValidRestoreKey by rememberUpdatedState(validRestoreMediaKey)
    val latestIsLoading by rememberUpdatedState(uiState.isLoading)
    val latestErrorMessage by rememberUpdatedState(uiState.errorMessage)
    val latestHasStageFocus by rememberUpdatedState(hasStageFocus)
    val latestIsOverlayOpen by rememberUpdatedState(isOverlayOpen)
    val latestIsRailFocused by rememberUpdatedState(isRailFocused)
    val latestBrowseMode by rememberUpdatedState(uiState.browseMode)
    val latestVisibleShelves by rememberUpdatedState(visibleShelves)
    val latestActiveShelfSub by rememberUpdatedState(uiState.activeShelfSubcategory)

    suspend fun restoreVodFocus(
        preferGrid: Boolean = true,
        fallbackRequester: FocusRequester = filterButtonRequester,
    ) {
        if (latestIsOverlayOpen || latestIsRailFocused) return
        withFrameNanos { }
        withFrameNanos { }
        if (latestIsOverlayOpen || latestIsRailFocused) return

        suspend fun attemptFocusOnce(): Boolean {
            if (latestIsOverlayOpen || latestIsRailFocused) return false
            val candidates = buildList {
                if (latestBrowseMode == VodBrowseMode.SHELF_HUB) {
                    val shelves = latestVisibleShelves
                    if (preferGrid && shelves.isNotEmpty()) {
                        val activeShelf = latestActiveShelfSub?.let { sub ->
                            shelves.firstOrNull { it.subcategory == sub }
                        } ?: shelves.firstOrNull()
                        if (activeShelf != null) {
                            add(resolveShelfTargetRequester(activeShelf))
                        }
                        shelves.firstOrNull()?.let { firstShelf ->
                            val firstReq = resolveShelfTargetRequester(firstShelf)
                            if (firstReq !in this) add(firstReq)
                        }
                    }
                } else {
                    val items = latestItems
                    if (preferGrid && items.isNotEmpty()) {
                        val visibleKeys = gridState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }
                        val restoreKey = latestValidRestoreKey
                        if (restoreKey != null && (visibleKeys.isEmpty() || restoreKey in visibleKeys)) {
                            posterRequesters[restoreKey]?.let(::add)
                        }
                        visibleKeys.firstOrNull()?.let { firstVisKey ->
                            posterRequesters[firstVisKey]?.let(::add)
                        }
                        items.firstOrNull()?.mediaKey?.let { firstKey ->
                            posterRequesters[firstKey]?.let(::add)
                        }
                        add(restorePosterRequester)
                        add(gridRequester)
                    }
                    if (items.isEmpty() && latestErrorMessage != null) {
                        add(errorRetryRequester)
                    } else if (items.isEmpty() && !latestIsLoading) {
                        add(clearFiltersRequester)
                    }
                }
                add(fallbackRequester)
                if (fallbackRequester !== filterButtonRequester) {
                    add(filterButtonRequester)
                }
            }
            for (target in candidates) {
                if (runCatching { target.requestFocus() }.getOrElse { false }) {
                    return true
                }
            }
            return false
        }

        for (attempt in 0 until 6) {
            if (latestIsOverlayOpen || latestIsRailFocused) return
            val requested = attemptFocusOnce()
            withFrameNanos { }
            if (requested && latestHasStageFocus) return
        }
        if (!latestIsOverlayOpen && !latestIsRailFocused && !latestHasStageFocus) {
            delay(60L)
            withFrameNanos { }
            if (!latestIsOverlayOpen && !latestIsRailFocused && !latestHasStageFocus) {
                attemptFocusOnce()
            }
        }
    }

    LaunchedEffect(isFilterDrawerOpen) {
        if (!wasFilterDrawerOpen && isFilterDrawerOpen) {
            filterSnapshotOnDrawerOpen = uiState.filterState to uiState.searchQuery.trim()
        } else if (wasFilterDrawerOpen && !isFilterDrawerOpen) {
            val currentSnapshot = uiState.filterState to uiState.searchQuery.trim()
            val filterChanged = filterSnapshotOnDrawerOpen != null && filterSnapshotOnDrawerOpen != currentSnapshot
            filterSnapshotOnDrawerOpen = null
            if (filterChanged && uiState.items.isNotEmpty()) {
                runCatching { gridState.scrollToItem(0) }
            }
            if (filterChanged && uiState.isLoading) {
                pendingRestoreAfterLoad = true
                restoreVodFocus(
                    preferGrid = false,
                    fallbackRequester = drawerRestoreTarget ?: filterButtonRequester,
                )
            } else {
                pendingRestoreAfterLoad = false
                restoreVodFocus(
                    preferGrid = filterChanged || uiState.items.isNotEmpty(),
                    fallbackRequester = drawerRestoreTarget ?: filterButtonRequester,
                )
            }
        }
        wasFilterDrawerOpen = isFilterDrawerOpen
    }

    LaunchedEffect(isSearchOverlayOpen) {
        if (!wasSearchOverlayOpen && isSearchOverlayOpen) {
            searchSnapshotOnOverlayOpen = uiState.searchQuery.trim()
        } else if (wasSearchOverlayOpen && !isSearchOverlayOpen) {
            val currentQuery = uiState.searchQuery.trim()
            val queryChanged = searchSnapshotOnOverlayOpen != null && searchSnapshotOnOverlayOpen != currentQuery
            searchSnapshotOnOverlayOpen = null
            if (queryChanged && uiState.items.isNotEmpty()) {
                runCatching { gridState.scrollToItem(0) }
            }
            if (queryChanged && uiState.isLoading) {
                pendingRestoreAfterLoad = true
                restoreVodFocus(
                    preferGrid = false,
                    fallbackRequester = searchButtonRequester,
                )
            } else {
                pendingRestoreAfterLoad = false
                restoreVodFocus(
                    preferGrid = queryChanged || uiState.items.isNotEmpty(),
                    fallbackRequester = searchButtonRequester,
                )
            }
        }
        wasSearchOverlayOpen = isSearchOverlayOpen
    }

    LaunchedEffect(quickActionItem) {
        val isOpen = quickActionItem != null
        if (wasQuickActionOpen && !isOpen && uiState.smartPlayCurtain == null) {
            restoreVodFocus(
                preferGrid = true,
                fallbackRequester = lastQuickActionRequester ?: restorePosterRequester,
            )
        }
        wasQuickActionOpen = isOpen
    }

    LaunchedEffect(uiState.isLoading, itemKeysSignature, uiState.errorMessage, isOverlayOpen) {
        val currentSnapshot = uiState.filterState to uiState.searchQuery.trim()
        val snapshotChanged = currentSnapshot != lastFilterSnapshot
        if (snapshotChanged) {
            lastFilterSnapshot = currentSnapshot
            if (uiState.items.isNotEmpty()) {
                runCatching { gridState.scrollToItem(0) }
            }
        }
        val listChanged = itemKeysSignature != previousItemKeys
        val focusedCardRemoved = listChanged &&
            lastStageFocusedMediaKey != null &&
            lastStageFocusedMediaKey in previousItemKeys &&
            lastStageFocusedMediaKey !in itemKeysSignature
        val transitionedEmptyNonEmpty = listChanged &&
            (previousItemKeys.isEmpty() != itemKeysSignature.isEmpty())
        previousItemKeys = itemKeysSignature

        if (isOverlayOpen || isRailFocused) return@LaunchedEffect

        val shouldRestoreAfterLoad = pendingRestoreAfterLoad && !uiState.isLoading
        val shouldRecoverDisposedCard = !hasStageFocus && (focusedCardRemoved || transitionedEmptyNonEmpty)
        if (shouldRestoreAfterLoad || shouldRecoverDisposedCard) {
            if (!uiState.isLoading) {
                pendingRestoreAfterLoad = false
            }
            restoreVodFocus(
                preferGrid = true,
                fallbackRequester = filterButtonRequester,
            )
        }
    }

    LaunchedEffect(resumeRestoreTrigger, playbackReturnTick) {
        if ((resumeRestoreTrigger > 0 || playbackReturnTick > 0) &&
            !isOverlayOpen &&
            !isRailFocused &&
            !hasStageFocus
        ) {
            restoreVodFocus(
                preferGrid = true,
                fallbackRequester = filterButtonRequester,
            )
        }
    }

    var displayedBackdropItem by remember(kind) { mutableStateOf(uiState.focusedItem) }
    LaunchedEffect(uiState.focusedItem?.mediaKey, uiState.focusedItem?.backdropUrl) {
        val latest = uiState.focusedItem
        if (latest == null) {
            displayedBackdropItem = null
        } else if (displayedBackdropItem == null) {
            displayedBackdropItem = latest
            viewModel.loadFocusedClearLogo(latest)
        } else if (displayedBackdropItem?.mediaKey != latest.mediaKey ||
            displayedBackdropItem?.backdropUrl != latest.backdropUrl
        ) {
            delay(VOD_HERO_BACKDROP_DEBOUNCE_MS)
            displayedBackdropItem = latest
            viewModel.loadFocusedClearLogo(latest)
        }
    }

    LaunchedEffect(
        hubListState,
        uiState.browseMode,
        uiState.kind,
        uiState.hasTmdbKey,
        uiState.stremioCatalogs.size,
    ) {
        if (uiState.browseMode != VodBrowseMode.SHELF_HUB) return@LaunchedEffect
        viewModel.ensureShelvesLoadedAround(0)
        snapshotFlow {
            hubListState.isScrollInProgress to (hubListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0).coerceAtLeast(0)
        }
            .filter { (scrolling, _) -> !scrolling }
            .distinctUntilChanged()
            .collectLatest { (_, lastVisibleShelfIndex) ->
                delay(180L)
                if (!hubListState.isScrollInProgress) {
                    viewModel.ensureShelvesLoadedAround(lastVisibleShelfIndex)
                }
            }
    }

    LaunchedEffect(uiState.browseMode, uiState.seeAllSubcategory) {
        val enteredGridFromHub = previousBrowseMode == VodBrowseMode.SHELF_HUB &&
            uiState.browseMode == VodBrowseMode.GRID
        previousBrowseMode = uiState.browseMode
        if (enteredGridFromHub && !latestIsOverlayOpen) {
            for (attempt in 0 until 8) {
                withFrameNanos { }
                val items = latestItems
                val target = when {
                    items.isNotEmpty() -> {
                        val restoreKey = latestValidRestoreKey
                        (restoreKey?.let { posterRequesters[it] })
                            ?: items.firstOrNull()?.mediaKey?.let { posterRequesters[it] }
                            ?: restorePosterRequester
                    }
                    latestErrorMessage != null -> errorRetryRequester
                    !latestIsLoading -> clearFiltersRequester
                    else -> filterButtonRequester
                }
                val ok = runCatching { target.requestFocus() }.getOrElse { false }
                if (ok) break
            }
        }
    }

    LaunchedEffect(uiState.browseMode, uiState.returnToShelfAfterGrid) {
        val returnTarget = uiState.returnToShelfAfterGrid ?: return@LaunchedEffect
        if (uiState.browseMode != VodBrowseMode.SHELF_HUB) return@LaunchedEffect
        val (targetSub, targetMediaKey) = returnTarget
        val targetShelfIndex = visibleShelves.indexOfFirst { it.subcategory == targetSub }
        if (targetShelfIndex >= 0) {
            runCatching { hubListState.scrollToItem(targetShelfIndex) }
        }
        withFrameNanos { }
        withFrameNanos { }
        if (!isOverlayOpen && !isRailFocused) {
            val shelf = visibleShelves.getOrNull(targetShelfIndex)
            val primaryTarget = if (targetMediaKey != null) {
                shelfCardRequesters[targetSub to targetMediaKey]
            } else {
                null
            } ?: shelf?.let(::resolveShelfTargetRequester) ?: filterButtonRequester
            for (attempt in 0 until 6) {
                val ok = runCatching { primaryTarget.requestFocus() }.getOrElse { false }
                if (ok) break
                withFrameNanos { }
            }
        }
        viewModel.consumeReturnToShelfAfterGrid()
    }

    LaunchedEffect(
        gridState,
        uiState.browseMode,
        uiState.items.size,
        uiState.isLoading,
        uiState.isLoadingMore,
        uiState.canLoadMore,
        uiState.loadMoreError,
        uiState.currentPage,
        uiState.totalPages,
    ) {
        if (uiState.browseMode != VodBrowseMode.GRID) return@LaunchedEffect
        val pagination = VodPaginationState(
            currentPage = uiState.currentPage,
            totalPages = uiState.totalPages,
            isLoadingMore = uiState.isLoadingMore,
            loadMoreError = uiState.loadMoreError,
            supportsPaging = uiState.hasTmdbKey && uiState.filterState.catalogSource is VodCatalogSource.TmdbDiscover,
        )
        snapshotFlow {
            gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        }
            .distinctUntilChanged()
            .collect { lastVisibleIndex ->
                if (shouldPrefetchNextPage(
                        lastVisibleItemIndex = lastVisibleIndex,
                        totalItemCount = uiState.items.size,
                        isLoading = uiState.isLoading,
                        pagination = pagination,
                        thresholdItems = GRID_COLUMNS * 2,
                    )
                ) {
                    viewModel.loadNextPage()
                }
            }
    }

    val activeFilterChips = remember(uiState.filterState, uiState.searchQuery, uiState.seeAllSubcategory, uiState.browseMode, kind) {
        if (uiState.browseMode == VodBrowseMode.SHELF_HUB) {
            emptyList()
        } else {
            buildList {
                val activeSub = uiState.seeAllSubcategory ?: uiState.filterState.subcategory
                if (activeSub != null && (uiState.seeAllSubcategory != null || !activeSub.isDefaultForKind(kind))) {
                    add(activeSub.label)
                }
                if (uiState.filterState.seasonalCollection != SeasonalCollection.NONE) {
                    add(uiState.filterState.seasonalCollection.label)
                }
                if (uiState.filterState.effectiveGenres.isNotEmpty()) {
                    add(uiState.filterState.effectiveGenres.joinToString(", "))
                }
                if (uiState.filterState.network != VodNetworkFacet.ALL) {
                    add(uiState.filterState.network.label)
                }
                if (uiState.filterState.decade != VodDecadeFacet.ALL) {
                    add(uiState.filterState.decade.label)
                }
                if (uiState.filterState.catalogSource is VodCatalogSource.StremioCatalog) {
                    add(uiState.filterState.catalogSource.label)
                }
                if (uiState.filterState.sort != VodSortOption.TRENDING) {
                    add(uiState.filterState.sort.label)
                }
                val cleanQuery = uiState.searchQuery.trim()
                if (cleanQuery.isNotEmpty()) {
                    add("\"$cleanQuery\"")
                }
            }
        }
    }
    val hasActiveFilter = uiState.browseMode == VodBrowseMode.GRID && !uiState.filterState.isDefault
    val hasActiveSearch = uiState.searchQuery.isNotBlank()
    val hasAnyFilterOrSearch = hasActiveFilter || hasActiveSearch || uiState.seeAllSubcategory != null
    val immediateHeroItem = uiState.focusedItem
    val activeBackdropUrl = if (uiState.browseMode == VodBrowseMode.SHELF_HUB) {
        (displayedBackdropItem ?: immediateHeroItem)?.backdropUrl
    } else {
        immediateHeroItem?.backdropUrl
    }
    val activeClearLogoUrl = if (uiState.browseMode == VodBrowseMode.SHELF_HUB) {
        uiState.focusedClearLogoUrl?.takeIf {
            displayedBackdropItem?.mediaKey == immediateHeroItem?.mediaKey &&
                uiState.focusedClearLogoMediaKey == immediateHeroItem?.mediaKey
        }
    } else {
        uiState.focusedClearLogoUrl?.takeIf {
            uiState.focusedClearLogoMediaKey == immediateHeroItem?.mediaKey
        }
    }
    val focused = immediateHeroItem
    val statusBarEndClearance = LocalTopStatusBarEndClearance.current
    val headerEndPadding = TopStatusBarLayout.headerEndPaddingDp(
        clearanceDp = statusBarEndClearance,
        parentEndPaddingDp = 24.dp,
        minPaddingDp = 84.dp,
    )
    val density = LocalDensity.current
    val shelfStartMarginPx = remember(density) { with(density) { VOD_HUB_CONTENT_START_DP.dp.toPx() } }
    val shelfEndMarginPx = remember(density) { with(density) { VOD_HUB_SHELF_END_PADDING_DP.dp.toPx() } }
    val cardWidthPx = remember(density) { with(density) { 142.dp.toPx() } }
    val slotStridePx = remember(density) { with(density) { (142 + 14).dp.toPx() } }
    val verticalPivotPx = remember(density) { with(density) { VOD_HUB_VERTICAL_PIVOT_DP.dp.toPx() } }

    val glideShelfIntoView: (VodSubcategory, Int, Int) -> Unit = remember(
        coroutineScope,
        hubListState,
        shelfRowStates,
        scrollTracker,
        shelfStartMarginPx,
        shelfEndMarginPx,
        cardWidthPx,
        slotStridePx,
        verticalPivotPx,
    ) {
        { sub, shelfIndex, cardIndex ->
            val nowMs = SystemClock.uptimeMillis()
            val effectiveRepeat = if (nowMs - scrollTracker.lastNavEventAtMs <= 120L) {
                scrollTracker.lastNavRepeatCount
            } else {
                0
            }

            val verticalChanged = scrollTracker.lastVerticalShelfIndex != shelfIndex
            val verticalElapsedMs = if (verticalChanged && scrollTracker.lastVerticalMoveAtMs > 0L) {
                nowMs - scrollTracker.lastVerticalMoveAtMs
            } else {
                Long.MAX_VALUE
            }
            if (verticalChanged) {
                scrollTracker.lastVerticalShelfIndex = shelfIndex
                scrollTracker.lastVerticalMoveAtMs = nowMs
            }
            val verticalScrollMode = resolveHorizontalScrollMode(
                keyRepeatCount = effectiveRepeat,
                elapsedSinceLastMoveMs = verticalElapsedMs,
            )

            verticalScrollJob?.cancel()
            verticalScrollJob = coroutineScope.launch {
                suspend fun applyVerticalDelta(delta: Float) {
                    if (delta == 0f) return
                    if (verticalScrollMode == HorizontalShelfScrollMode.IMMEDIATE_LOCKSTEP) {
                        hubListState.scrollBy(delta)
                    } else {
                        hubListState.animateScrollBy(delta, animationSpec = VodVerticalScrollSpec)
                    }
                }
                val layoutInfo = hubListState.layoutInfo
                val targetInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == shelfIndex }
                if (targetInfo != null) {
                    applyVerticalDelta(
                        computeVerticalShelfPivotDelta(
                            itemOffsetPx = targetInfo.offset.toFloat(),
                            beforeContentPaddingPx = layoutInfo.beforeContentPadding.toFloat(),
                            targetPivotPx = verticalPivotPx,
                        ),
                    )
                } else {
                    withFrameNanos { }
                    val retryLayout = hubListState.layoutInfo
                    val retryInfo = retryLayout.visibleItemsInfo.firstOrNull { it.index == shelfIndex }
                    if (retryInfo != null) {
                        applyVerticalDelta(
                            computeVerticalShelfPivotDelta(
                                itemOffsetPx = retryInfo.offset.toFloat(),
                                beforeContentPaddingPx = retryLayout.beforeContentPadding.toFloat(),
                                targetPivotPx = verticalPivotPx,
                            ),
                        )
                    } else {
                        runCatching { hubListState.scrollToItem(shelfIndex) }
                    }
                }
            }

            if (cardIndex >= 0) {
                val rowState = shelfRowStates[sub] ?: return@remember
                val sameRowStep = scrollTracker.lastHorizontalSub == sub &&
                    scrollTracker.lastHorizontalCardIndex != cardIndex
                val elapsedMs = if (sameRowStep && scrollTracker.lastHorizontalMoveAtMs > 0L) {
                    nowMs - scrollTracker.lastHorizontalMoveAtMs
                } else {
                    Long.MAX_VALUE
                }
                scrollTracker.lastHorizontalSub = sub
                scrollTracker.lastHorizontalCardIndex = cardIndex
                scrollTracker.lastHorizontalMoveAtMs = nowMs
                val scrollMode = resolveHorizontalScrollMode(
                    keyRepeatCount = effectiveRepeat,
                    elapsedSinceLastMoveMs = elapsedMs,
                )

                horizontalScrollJobs[sub]?.cancel()
                horizontalScrollJobs[sub] = coroutineScope.launch {
                    fun computeDeltaForRow(): Pair<Float, Boolean> {
                        val rowLayout = rowState.layoutInfo
                        val visibleItems = rowLayout.visibleItemsInfo
                        if (visibleItems.isEmpty()) return 0f to false
                        val beforePad = rowLayout.beforeContentPadding.toFloat()
                        val containerSize = (rowLayout.viewportEndOffset - rowLayout.viewportStartOffset).toFloat()
                        val cardInfo = visibleItems.firstOrNull { it.index == cardIndex }
                        val anchor = if (cardIndex > visibleItems.last().index) {
                            visibleItems.last()
                        } else {
                            visibleItems.first()
                        }
                        val delta = computeEdgeOnlyScrollDeltaForTarget(
                            targetIndex = cardIndex,
                            visibleItemStartPx = cardInfo?.let { it.offset.toFloat() + beforePad },
                            visibleItemSizePx = cardInfo?.size?.toFloat(),
                            anchorIndex = anchor.index,
                            anchorStartPx = anchor.offset.toFloat() + beforePad,
                            slotStridePx = slotStridePx,
                            defaultItemSizePx = cardWidthPx,
                            containerSizePx = containerSize,
                            startMarginPx = shelfStartMarginPx,
                            endMarginPx = shelfEndMarginPx,
                        )
                        return delta to (cardInfo != null)
                    }

                    val (initialDelta, foundDirectly) = computeDeltaForRow()
                    val deltaToApply = if (foundDirectly || initialDelta != 0f) {
                        initialDelta
                    } else {
                        withFrameNanos { }
                        val (retryDelta, retryFound) = computeDeltaForRow()
                        if (!retryFound && retryDelta == 0f && rowState.layoutInfo.visibleItemsInfo.isEmpty()) {
                            runCatching { rowState.scrollToItem(cardIndex) }
                            return@launch
                        }
                        retryDelta
                    }
                    if (deltaToApply != 0f) {
                        if (scrollMode == HorizontalShelfScrollMode.IMMEDIATE_LOCKSTEP) {
                            rowState.scrollBy(deltaToApply)
                        } else {
                            rowState.animateScrollBy(
                                value = deltaToApply,
                                animationSpec = VodSingleTapHorizontalScrollSpec,
                            )
                        }
                    }
                }
            }
        }
    }

    val activeShelfForSeeAll = uiState.activeShelfSubcategory
        ?.takeIf { sub -> visibleShelves.any { it.subcategory == sub } }
        ?: visibleShelves.firstOrNull()?.subcategory
        ?: VodSubcategory.defaultFor(kind)
    val shelfZeroTarget: FocusRequester = visibleShelves.firstOrNull()
        ?.let(::resolveShelfTargetRequester)
        ?: filterButtonRequester
    val sharedHeaderDownTarget: FocusRequester? = when {
        uiState.browseMode == VodBrowseMode.SHELF_HUB -> shelfZeroTarget
        focused != null -> heroPlayRequester
        uiState.items.isNotEmpty() -> visibleEntryMediaKey?.let { posterRequesters[it] } ?: restorePosterRequester
        uiState.errorMessage != null -> errorRetryRequester
        !uiState.isLoading -> clearFiltersRequester
        else -> contentFocusRequester
    }
    val headerNeedsEntryRequester = if (uiState.browseMode == VodBrowseMode.SHELF_HUB) {
        visibleShelves.isEmpty()
    } else {
        entryOnHeader
    }
    val filterLeftTarget = when {
        uiState.browseMode == VodBrowseMode.SHELF_HUB && immediateHeroItem != null -> heroSeeAllRequester
        else -> railFocusRequester
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinematicGlass.ObsidianGround)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (keyEvent.key) {
                    Key.DirectionRight, Key.DirectionLeft, Key.DirectionUp, Key.DirectionDown -> {
                        scrollTracker.lastNavRepeatCount = keyEvent.nativeKeyEvent.repeatCount
                        scrollTracker.lastNavEventAtMs = SystemClock.uptimeMillis()
                        false
                    }
                    Key.Back, Key.Escape -> when {
                        uiState.smartPlayCurtain != null -> {
                            viewModel.cancelSmartPlay()
                            true
                        }
                        keyEvent.key == Key.Escape && backAction == VodBrowseBackAction.FOCUS_RAIL -> {
                            jumpToRailFromHub()
                            true
                        }
                        else -> false
                    }
                    else -> false
                }
            },
    ) {
        // Tall seamless hero backdrop (single keyed layer: zero stacking/overlap during fast holds)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(if (uiState.browseMode == VodBrowseMode.SHELF_HUB) 0.64f else 0.56f)
                .align(Alignment.TopCenter),
        ) {
            key(activeBackdropUrl) {
                var backdropReady by remember(activeBackdropUrl) { mutableStateOf(false) }
                val backdropAlpha by animateFloatAsState(
                    targetValue = if (backdropReady) 1f else 0f,
                    animationSpec = tween(durationMillis = 160, easing = CinematicGlass.SmoothDecelEasing),
                    label = "vodBrowseBackdropAlpha",
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(CinematicGlass.ObsidianGround),
                ) {
                    val backdropRequest = rememberBrowseBackdropImageRequest(activeBackdropUrl)
                    if (backdropRequest != null) {
                        AsyncImage(
                            model = backdropRequest,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            filterQuality = FilterQuality.Medium,
                            alignment = Alignment.TopEnd,
                            onSuccess = { backdropReady = true },
                            onError = { backdropReady = false },
                            modifier = Modifier
                                .fillMaxWidth(0.80f)
                                .fillMaxHeight()
                                .align(Alignment.TopEnd)
                                .graphicsLayer { alpha = backdropAlpha },
                        )
                    }
                }
            }
            // Smooth left-side horizontal obsidian scrim for crisp text legibility
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.00f to CinematicGlass.ObsidianGround,
                            0.22f to CinematicGlass.ObsidianGround.copy(alpha = 0.96f),
                            0.40f to CinematicGlass.ObsidianGround.copy(alpha = 0.78f),
                            0.58f to CinematicGlass.ObsidianGround.copy(alpha = 0.34f),
                            0.76f to CinematicGlass.ObsidianGround.copy(alpha = 0.08f),
                            1.00f to Color.Transparent,
                        ),
                    ),
            )
            // Silky tall multi-stop vertical obsidian fade (zero harsh cut line)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.00f to CinematicGlass.ObsidianGround.copy(alpha = 0.32f),
                            0.18f to Color.Transparent,
                            0.38f to CinematicGlass.ObsidianGround.copy(alpha = 0.22f),
                            0.58f to CinematicGlass.ObsidianGround.copy(alpha = 0.58f),
                            0.74f to CinematicGlass.ObsidianGround.copy(alpha = 0.80f),
                            0.88f to CinematicGlass.ObsidianGround.copy(alpha = 0.95f),
                            1.00f to CinematicGlass.ObsidianGround,
                        ),
                    ),
            )
        }

        if (uiState.browseMode == VodBrowseMode.SHELF_HUB) {
            // Mode A: Hybrid Locked Pinned Upper Showcase (214.dp) + Lower Zero-Bounce Shelf Viewport
            // Only query rowState visibleItemsInfo when focus is on the NavigationRail (zero scroll-frame recompositions while browsing)
            val hubEntryTarget = remember(
                visibleShelves,
                visibleHubKeys,
                uiState.activeShelfSubcategory,
                isRailFocused,
            ) {
                val visibleCardKeysByShelf = if (isRailFocused) {
                    visibleShelves.associate { shelf ->
                        val rowState = shelfRowStates[shelf.subcategory]
                        val prefix = "${shelf.subcategory.name}:"
                        shelf.subcategory to rowState?.layoutInfo?.visibleItemsInfo
                            ?.mapNotNull { info ->
                                val rawKey = info.key as? String ?: return@mapNotNull null
                                if (rawKey.startsWith(prefix)) rawKey.removePrefix(prefix) else null
                            }
                            .orEmpty()
                    }
                } else {
                    emptyMap()
                }
                resolveHubContentEntryTarget(
                    shelves = visibleShelves,
                    visibleShelfKeys = visibleHubKeys,
                    activeShelfSubcategory = uiState.activeShelfSubcategory,
                    visibleCardKeysByShelf = visibleCardKeysByShelf,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .focusProperties { canFocus = !isOverlayOpen }
                    .onFocusChanged { focusState ->
                        hasStageFocus = focusState.hasFocus
                    },
            ) {
                // Strictly locked pinned upper showcase (214.dp total; fixed-height slots prevent 1px bounce)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(214.dp)
                        .padding(start = VOD_HUB_CONTENT_START_DP.dp, top = 24.dp, end = 24.dp),
                ) {
                    val hero = immediateHeroItem
                    val hasWatchlistBtn = hero != null && hero.tmdbId > 0L

                    // Eyebrow slot (16.dp fixed)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.62f)
                            .height(16.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = if (kind == VodCatalogKind.MOVIES) "MOVIES" else "TV SERIES",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 1.6.sp,
                            ),
                            color = Color.White.copy(alpha = 0.56f),
                            maxLines = 1,
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))

                    // Title / ClearLogo slot (46.dp fixed)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.62f)
                            .height(46.dp),
                        contentAlignment = Alignment.BottomStart,
                    ) {
                        if (hero != null) {
                            SpotlightTitleOrClearLogo(
                                title = hero.title,
                                clearLogoUrl = activeClearLogoUrl,
                                maxLogoHeightDp = 42,
                                titleFontSizeSp = 21,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))

                    // Metadata slot (18.dp fixed)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.62f)
                            .height(18.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (hero != null) {
                            val metadataParts = buildList {
                                hero.yearLabel?.let(::add)
                                hero.ratingLabel?.let(::add)
                                add(activeShelfForSeeAll.label)
                                if (hero.genreNames.isNotEmpty()) {
                                    add(hero.genreNames.take(2).joinToString(", "))
                                }
                            }
                            if (metadataParts.isNotEmpty()) {
                                Text(
                                    text = metadataParts.joinToString("  •  "),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 12.5.sp,
                                        letterSpacing = 0.2.sp,
                                    ),
                                    color = Color(0xFF9AA0AC),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(5.dp))

                    // Overview slot (34.dp fixed, 2 lines max)
                    Box(
                        modifier = Modifier
                            .widthIn(max = 480.dp)
                            .height(34.dp),
                        contentAlignment = Alignment.TopStart,
                    ) {
                        if (hero != null && hero.overview.isNotBlank()) {
                            Text(
                                text = hero.overview,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 12.5.sp,
                                    lineHeight = 16.5.sp,
                                ),
                                color = Color(0xD8F2F4F7),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(11.dp))

                    // Action plane (36.dp fixed at exact y = 164.dp; right 156.dp reserved for Filter + Search cluster)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .padding(end = 156.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (hero != null) {
                            val isInWatchlist = hero.mediaKey in uiState.favoriteKeys
                            CinematicPrimaryPillButton(
                                label = if (uiState.isResolvingDetail) "Opening..." else "Play",
                                icon = Icons.Rounded.PlayArrow,
                                onClick = { viewModel.onSpotlightPlayClicked(hero) },
                                height = 36.dp,
                                modifier = Modifier
                                    .focusRequester(heroPlayRequester)
                                    .focusProperties {
                                        left = railFocusRequester
                                        right = if (hasWatchlistBtn) heroWatchlistRequester else heroInfoRequester
                                        up = FocusRequester.Cancel
                                        down = shelfZeroTarget
                                    },
                            )
                            if (hasWatchlistBtn) {
                                CinematicGlassPillButton(
                                    label = "Watchlist",
                                    leadingIcon = if (isInWatchlist) Icons.Rounded.Check else Icons.Rounded.Add,
                                    isSelected = isInWatchlist,
                                    onClick = { viewModel.toggleWatchlist(hero) },
                                    height = 36.dp,
                                    modifier = Modifier
                                        .focusRequester(heroWatchlistRequester)
                                        .focusProperties {
                                            left = heroPlayRequester
                                            right = heroInfoRequester
                                            up = FocusRequester.Cancel
                                            down = shelfZeroTarget
                                        },
                                )
                            }
                            CinematicGlassPillButton(
                                label = "Info",
                                leadingIcon = Icons.Rounded.Info,
                                onClick = { viewModel.onPosterClicked(hero) },
                                height = 36.dp,
                                modifier = Modifier
                                    .focusRequester(heroInfoRequester)
                                    .focusProperties {
                                        left = if (hasWatchlistBtn) heroWatchlistRequester else heroPlayRequester
                                        right = heroSeeAllRequester
                                        up = FocusRequester.Cancel
                                        down = shelfZeroTarget
                                    },
                            )
                            CinematicGlassPillButton(
                                label = "See All ${activeShelfForSeeAll.label}",
                                leadingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                                onClick = { openSeeAllSafely(activeShelfForSeeAll) },
                                height = 36.dp,
                                modifier = Modifier
                                    .focusRequester(heroSeeAllRequester)
                                    .focusProperties {
                                        left = heroInfoRequester
                                        right = filterButtonRequester
                                        up = FocusRequester.Cancel
                                        down = shelfZeroTarget
                                    },
                            )
                        }
                    }
                }

                // Lower Shelf Viewport (transparent background so tall hero gradient dissolves seamlessly)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    CompositionLocalProvider(LocalBringIntoViewSpec provides VodNoOpBringIntoViewSpec) {
                        LazyColumn(
                            state = hubListState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 8.dp, bottom = 140.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            lazyListItemsIndexed(
                                items = visibleShelves,
                                key = { _, shelf -> "shelf:${shelf.subcategory.name}" },
                                contentType = { _, _ -> "vod_shelf_row" },
                            ) { shelfIndex, shelf ->
                                val rowState = shelfRowStates.getOrPut(shelf.subcategory) { LazyListState() }
                                val prevShelfVisible = shelfIndex > 0 &&
                                    "shelf:${visibleShelves[shelfIndex - 1].subcategory.name}" in visibleHubKeys
                                val nextShelfVisible = shelfIndex < visibleShelves.lastIndex &&
                                    "shelf:${visibleShelves[shelfIndex + 1].subcategory.name}" in visibleHubKeys
                                val upTarget: FocusRequester? = when {
                                    shelfIndex == 0 -> if (immediateHeroItem != null) {
                                        heroPlayRequester
                                    } else {
                                        filterButtonRequester
                                    }
                                    prevShelfVisible -> resolveShelfTargetRequester(visibleShelves[shelfIndex - 1])
                                    else -> null
                                }
                                val downTarget: FocusRequester? = if (nextShelfVisible) {
                                    resolveShelfTargetRequester(visibleShelves[shelfIndex + 1])
                                } else {
                                    null
                                }
                                val loadReq = shelfLoadingRequesters.getOrPut(shelf.subcategory) { FocusRequester() }
                                val seeAllReq = shelfSeeAllRequesters.getOrPut(shelf.subcategory) { FocusRequester() }

                                val entryCardMediaKey = (hubEntryTarget as? HubContentEntryTarget.Card)
                                    ?.takeIf { it.subcategory == shelf.subcategory }
                                    ?.mediaKey
                                val isEntryLoadingShelf = hubEntryTarget is HubContentEntryTarget.LoadingShelf &&
                                    hubEntryTarget.subcategory == shelf.subcategory

                                VodHubShelfRow(
                                    shelf = shelf,
                                    shelfIndex = shelfIndex,
                                    rowState = rowState,
                                    hasRealDebridToken = uiState.hasRealDebridToken,
                                    watchedKeys = uiState.watchedKeys,
                                    unwatchedEpisodeCounts = uiState.unwatchedEpisodeCounts,
                                    isRailFocused = isRailFocused,
                                    isActiveShelf = shelf.subcategory == activeShelfForSeeAll,
                                    anyShelfFocused = focusedShelfSubcategory != null,
                                    entryCardMediaKey = entryCardMediaKey,
                                    isEntryLoadingShelf = isEntryLoadingShelf,
                                    contentFocusRequester = contentFocusRequester,
                                    railFocusRequester = railFocusRequester,
                                    upTarget = upTarget,
                                    downTarget = downTarget,
                                    loadingRequester = loadReq,
                                    seeAllRequester = seeAllReq,
                                    cardRequesterFor = { item ->
                                        shelfCardRequesters.getOrPut(shelf.subcategory to item.mediaKey) {
                                            FocusRequester()
                                        }
                                    },
                                    onShelfFocusChanged = { hasFocus ->
                                        if (hasFocus) {
                                            focusedShelfSubcategory = shelf.subcategory
                                        } else if (focusedShelfSubcategory == shelf.subcategory) {
                                            focusedShelfSubcategory = null
                                        }
                                    },
                                    onCardFocused = { cardIndex, item ->
                                        lastStageFocusedMediaKey = item.mediaKey
                                        viewModel.rememberFocusedShelfItem(shelf.subcategory, item)
                                        glideShelfIntoView(shelf.subcategory, shelfIndex, cardIndex)
                                    },
                                    onUtilityFocused = { indexInRow ->
                                        glideShelfIntoView(shelf.subcategory, shelfIndex, indexInRow)
                                    },
                                    onCardClicked = viewModel::onPosterClicked,
                                    onQuickActions = { cardReq, item ->
                                        lastQuickActionRequester = cardReq
                                        viewModel.rememberFocusedShelfItem(shelf.subcategory, item)
                                        quickActionItem = item
                                    },
                                    onRetryShelf = { viewModel.ensureShelvesLoadedAround(shelfIndex) },
                                    onLoadNextPage = { viewModel.loadNextPageForShelf(shelf.subcategory) },
                                    onOpenSeeAll = { openSeeAllSafely(shelf.subcategory) },
                                )
                            }
                        }
                    }

                    // Subtle left-edge vignette beside the slim 50.dp rail (keeps Slot 0 at 66.dp untouched)
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxHeight()
                            .width(56.dp)
                            .focusProperties { canFocus = false }
                            .background(
                                Brush.horizontalGradient(
                                    0.00f to CinematicGlass.ObsidianGround.copy(alpha = 0.78f),
                                    0.68f to CinematicGlass.ObsidianGround.copy(alpha = 0.24f),
                                    1.00f to Color.Transparent,
                                ),
                            ),
                    )
                }
            }
        } else {
        // Mode B: Two-Zone Vertical Paginated Grid (Filter / Search / See All)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = !isOverlayOpen }
                .onFocusChanged { focusState ->
                    hasStageFocus = focusState.hasFocus
                },
        ) {
            // Zone 1: Unobstructed left spotlight (header bar is hoisted above mode switch)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(228.dp)
                    .padding(start = VOD_HUB_CONTENT_START_DP.dp, top = 58.dp, end = 24.dp),
            ) {
                val heroDownTarget: FocusRequester? = if (uiState.items.isNotEmpty()) {
                    visibleEntryMediaKey?.let { posterRequesters[it] } ?: restorePosterRequester
                } else if (uiState.errorMessage != null) {
                    errorRetryRequester
                } else if (!uiState.isLoading) {
                    clearFiltersRequester
                } else {
                    null
                }

                if (focused != null) {
                    val isInWatchlist = focused.mediaKey in uiState.favoriteKeys
                    val metadataParts = buildList {
                        focused.yearLabel?.let(::add)
                        focused.ratingLabel?.let(::add)
                        if (focused.genreNames.isNotEmpty()) {
                            add(focused.genreNames.take(3).joinToString(", "))
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .widthIn(max = 460.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
                    ) {
                        SpotlightTitleOrClearLogo(
                            title = focused.title,
                            clearLogoUrl = activeClearLogoUrl,
                        )

                        if (metadataParts.isNotEmpty()) {
                            Text(
                                text = metadataParts.joinToString("  •  "),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 13.sp,
                                    letterSpacing = 0.2.sp,
                                ),
                                color = Color(0xFF9AA0AC),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (focused.overview.isNotBlank()) {
                            Text(
                                text = focused.overview,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                ),
                                color = Color(0xD8F2F4F7),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 440.dp),
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(bottom = 12.dp),
                        ) {
                            CinematicPrimaryPillButton(
                                label = if (uiState.isResolvingDetail) "Opening..." else "Play",
                                icon = Icons.Rounded.PlayArrow,
                                onClick = { viewModel.onSpotlightPlayClicked(focused) },
                                height = 38.dp,
                                modifier = Modifier
                                    .focusRequester(heroPlayRequester)
                                    .focusProperties {
                                        left = railFocusRequester
                                        up = filterButtonRequester
                                        if (heroDownTarget != null) down = heroDownTarget
                                    },
                            )

                            if (focused.tmdbId > 0L) {
                                CinematicGlassPillButton(
                                    label = "Watchlist",
                                    leadingIcon = if (isInWatchlist) Icons.Rounded.Check else Icons.Rounded.Add,
                                    isSelected = isInWatchlist,
                                    onClick = { viewModel.toggleWatchlist(focused) },
                                    height = 38.dp,
                                    modifier = Modifier.focusProperties {
                                        up = filterButtonRequester
                                        if (heroDownTarget != null) down = heroDownTarget
                                    },
                                )
                            }

                            CinematicGlassPillButton(
                                label = "Info",
                                leadingIcon = Icons.Rounded.Info,
                                onClick = { viewModel.onPosterClicked(focused) },
                                height = 38.dp,
                                modifier = Modifier.focusProperties {
                                    up = filterButtonRequester
                                    if (heroDownTarget != null) down = heroDownTarget
                                },
                            )
                        }
                    }
                }
            }

            // Zone 2: Transparent poster grid so the tall hero gradient dissolves seamlessly
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = (VOD_HUB_CONTENT_START_DP - 8).dp, end = 24.dp),
            ) {
                when {
                    uiState.isLoading && uiState.items.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp, vertical = 12.dp)
                                .clip(CinematicGlass.DialogShape)
                                .background(CinematicGlass.GlassSurfaceCard)
                                .border(
                                    CinematicGlass.TopLitGlassStrokeWidth,
                                    CinematicGlass.TopLitGlassBorderBrush,
                                    CinematicGlass.DialogShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (uiState.searchQuery.trim().length >= 2) {
                                    "Searching ${kind.screenTitle.lowercase()} for \"${uiState.searchQuery.trim()}\"..."
                                } else {
                                    "Loading ${kind.screenTitle}..."
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White.copy(alpha = 0.76f),
                            )
                        }
                    }

                    uiState.errorMessage != null && uiState.items.isEmpty() -> {
                        VodErrorCard(
                            message = uiState.errorMessage.orEmpty(),
                            contentFocusRequester = contentFocusRequester,
                            extraFocusRequester = errorRetryRequester,
                            railFocusRequester = railFocusRequester,
                            upFocusRequester = filterButtonRequester,
                            onRetry = {
                                pendingRestoreAfterLoad = true
                                viewModel.retry()
                            },
                        )
                    }

                    uiState.items.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp, vertical = 12.dp)
                                .clip(CinematicGlass.DialogShape)
                                .background(CinematicGlass.GlassSurfaceCard)
                                .border(
                                    CinematicGlass.TopLitGlassStrokeWidth,
                                    CinematicGlass.TopLitGlassBorderBrush,
                                    CinematicGlass.DialogShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(24.dp),
                            ) {
                                val emptyMessage = if (uiState.searchQuery.trim().length >= 2) {
                                    "No ${kind.screenTitle.lowercase()} match \"${uiState.searchQuery.trim()}\"."
                                } else {
                                    "No ${kind.screenTitle} matched your current filters."
                                }
                                Text(
                                    text = emptyMessage,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White.copy(alpha = 0.82f),
                                )
                                CinematicPrimaryPillButton(
                                    label = "Clear Filters",
                                    icon = Icons.Rounded.RestartAlt,
                                    onClick = {
                                        pendingRestoreAfterLoad = true
                                        viewModel.clearSearchQuery()
                                        viewModel.resetFilter()
                                    },
                                    height = 38.dp,
                                    modifier = Modifier
                                        .focusRequester(contentFocusRequester)
                                        .focusRequester(clearFiltersRequester)
                                        .focusProperties {
                                            left = railFocusRequester
                                            up = filterButtonRequester
                                        },
                                )
                            }
                        }
                    }

                    else -> {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(GRID_COLUMNS),
                            modifier = Modifier
                                .fillMaxSize()
                                .focusRequester(gridRequester)
                                .focusRestorer(restorePosterRequester),
                            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            itemsIndexed(
                                items = uiState.items,
                                key = { _, item -> item.mediaKey },
                                contentType = { _, _ -> "vod_grid_poster" },
                            ) { index, item ->
                                val isEntryTarget = item.mediaKey == visibleEntryMediaKey
                                val isRestoreTarget = isEntryTarget
                                val isWatched = item.mediaType == "movie" &&
                                    item.tmdbId > 0L &&
                                    WatchTrackingKeys.movieKey(item.tmdbId) in uiState.watchedKeys
                                val newEpCount = if (item.mediaType == "tv" && item.tmdbId > 0L) {
                                    uiState.unwatchedEpisodeCounts[item.tmdbId.toInt()] ?: 0
                                } else {
                                    0
                                }
                                val posterRequester = posterRequesters.getOrPut(item.mediaKey) { FocusRequester() }
                                VodGridPosterCard(
                                    item = item,
                                    showDebridBadge = uiState.hasRealDebridToken,
                                    isWatched = isWatched,
                                    newEpisodeCount = newEpCount,
                                    showCaptionBelow = true,
                                    modifier = Modifier
                                        .focusRequester(posterRequester)
                                        .then(
                                            if (isRestoreTarget) {
                                                Modifier.focusRequester(restorePosterRequester)
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .then(
                                            if (isEntryTarget) {
                                                Modifier.focusRequester(contentFocusRequester)
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .focusProperties {
                                            if (index % GRID_COLUMNS == 0) {
                                                left = railFocusRequester
                                            }
                                            if (index < GRID_COLUMNS) {
                                                up = if (focused != null) heroPlayRequester else filterButtonRequester
                                            }
                                        }
                                        .onFocusChanged { focusState ->
                                            if (focusState.isFocused) {
                                                lastStageFocusedMediaKey = item.mediaKey
                                                viewModel.rememberFocusedItem(item)
                                            }
                                        },
                                    onClick = { viewModel.onPosterClicked(item) },
                                    onQuickActions = {
                                        lastQuickActionRequester = posterRequester
                                        viewModel.rememberFocusedItem(item)
                                        quickActionItem = item
                                    },
                                )
                            }

                            if (uiState.isLoadingMore || !uiState.loadMoreError.isNullOrBlank()) {
                                item(
                                    key = "vod_pagination_footer",
                                    span = { GridItemSpan(GRID_COLUMNS) },
                                ) {
                                    VodPaginationFooter(
                                        isLoadingMore = uiState.isLoadingMore,
                                        errorMessage = uiState.loadMoreError,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        // GRID-only left title + active filter chips strip (Shelf Hub keeps top header completely free)
        if (uiState.browseMode == VodBrowseMode.GRID) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(
                        start = VOD_HUB_CONTENT_START_DP.dp,
                        top = 16.dp,
                        end = 24.dp + headerEndPadding + 148.dp,
                    )
                    .height(32.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = kind.screenTitle,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = (-0.2).sp,
                    ),
                    color = Color(0xFFF2F4F7),
                    maxLines = 1,
                )
                if (activeFilterChips.isNotEmpty()) {
                    Text(
                        text = "  ·  " + activeFilterChips.joinToString("  ·  "),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Normal,
                        ),
                        color = CinematicGlass.MutedMeta,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Single persistent Filter + Search cluster mounted outside the mode switch so
        // `filterButtonRequester` never unmounts during SHELF_HUB <-> GRID transitions.
        ObsidianFilterSearchCluster(
            hasActiveFilter = hasActiveFilter,
            hasActiveSearch = hasActiveSearch,
            filterFocusRequester = filterButtonRequester,
            extraFilterFocusRequester = if (headerNeedsEntryRequester) contentFocusRequester else null,
            searchFocusRequester = searchButtonRequester,
            leftFocusRequester = filterLeftTarget,
            upFocusRequester = FocusRequester.Cancel,
            downFocusRequester = sharedHeaderDownTarget,
            buttonHeight = 36.dp,
            onOpenFilter = {
                drawerRestoreTarget = filterButtonRequester
                isFilterDrawerOpen = true
            },
            onOpenSearch = { isSearchOverlayOpen = true },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(
                    top = if (uiState.browseMode == VodBrowseMode.SHELF_HUB) 164.dp else 12.dp,
                    end = if (uiState.browseMode == VodBrowseMode.SHELF_HUB) 24.dp else 24.dp + headerEndPadding,
                )
                .focusProperties { canFocus = !isOverlayOpen },
        )

        // Slide-over Obsidian Filter Drawer (reuses Phase 16 Settings hairline controls)
        val collectionOptions = remember {
            SeasonalCollection.entries.map { MinimalFilterMenuOption(value = it, label = it.label) }
        }
        val currentSource = uiState.filterState.catalogSource
        val genreOptions = remember(kind, currentSource) {
            val base = if (currentSource is VodCatalogSource.StremioCatalog && currentSource.option.genres.isNotEmpty()) {
                currentSource.option.genres
            } else {
                TmdbGenreCatalog.browseGenres.map { it.label }
            }
            listOf(MinimalFilterMenuOption(value = "All", label = "All Genres")) +
                base.filterNot { it.equals("All", ignoreCase = true) }
                    .map { MinimalFilterMenuOption(value = it, label = it) }
        }
        val catalogOptions = remember(uiState.stremioCatalogs, uiState.hasTmdbKey) {
            buildList {
                if (uiState.hasTmdbKey) {
                    add(
                        MinimalFilterMenuOption<VodCatalogSource>(
                            value = VodCatalogSource.TmdbDiscover,
                            label = "TMDB Discover",
                        ),
                    )
                }
                uiState.stremioCatalogs.forEach { catalog ->
                    add(
                        MinimalFilterMenuOption<VodCatalogSource>(
                            value = VodCatalogSource.StremioCatalog(catalog),
                            label = catalog.displayLabel,
                        ),
                    )
                }
            }
        }
        val sortOptions = remember {
            VodSortOption.entries.map { MinimalFilterMenuOption(value = it, label = it.dropdownLabel) }
        }
        val networkOptions = remember {
            VodNetworkFacet.entries.map { MinimalFilterMenuOption(value = it, label = it.label) }
        }
        val decadeOptions = remember {
            VodDecadeFacet.entries.map { MinimalFilterMenuOption(value = it, label = it.label) }
        }
        val selectedGenre = uiState.filterState.effectiveGenres.firstOrNull() ?: "All"

        ObsidianFilterDrawer(
            isOpen = isFilterDrawerOpen,
            subtitle = kind.screenTitle,
            onDismiss = { isFilterDrawerOpen = false },
        ) { firstItemRequester ->
            item(key = "filter_collection") {
                SettingsHairlineSelectRow(
                    title = "Collection",
                    valueLabel = if (uiState.filterState.seasonalCollection == SeasonalCollection.NONE) {
                        "All"
                    } else {
                        uiState.filterState.seasonalCollection.label
                    },
                    options = collectionOptions,
                    selectedValue = uiState.filterState.seasonalCollection,
                    onSelect = { collection ->
                        viewModel.applyFilter(
                            uiState.filterState.copy(
                                seasonalCollection = collection,
                                catalogSource = if (collection != SeasonalCollection.NONE) {
                                    VodCatalogSource.TmdbDiscover
                                } else {
                                    uiState.filterState.catalogSource
                                },
                            ),
                        )
                    },
                    focusRequester = firstItemRequester,
                    leftFocusRequester = FocusRequester.Cancel,
                )
            }
            item(key = "filter_genre") {
                SettingsHairlineSelectRow(
                    title = "Genre",
                    valueLabel = selectedGenre,
                    options = genreOptions,
                    selectedValue = selectedGenre,
                    onSelect = { genre ->
                        viewModel.applyFilter(
                            uiState.filterState.copy(
                                genreLabel = genre,
                                selectedGenres = if (genre == "All") emptySet() else setOf(genre),
                            ),
                        )
                    },
                    leftFocusRequester = FocusRequester.Cancel,
                )
            }
            if (uiState.hasTmdbKey && currentSource is VodCatalogSource.TmdbDiscover) {
                item(key = "filter_network") {
                    SettingsHairlineSelectRow(
                        title = if (kind == VodCatalogKind.SERIES) "Network" else "Provider",
                        valueLabel = uiState.filterState.network.label,
                        options = networkOptions,
                        selectedValue = uiState.filterState.network,
                        onSelect = { networkFacet ->
                            viewModel.applyFilter(uiState.filterState.copy(network = networkFacet))
                        },
                        leftFocusRequester = FocusRequester.Cancel,
                    )
                }
            }
            item(key = "filter_decade") {
                SettingsHairlineSelectRow(
                    title = "Decade",
                    valueLabel = uiState.filterState.decade.label,
                    options = decadeOptions,
                    selectedValue = uiState.filterState.decade,
                    onSelect = { decadeFacet ->
                        viewModel.applyFilter(uiState.filterState.copy(decade = decadeFacet))
                    },
                    leftFocusRequester = FocusRequester.Cancel,
                )
            }
            if (catalogOptions.isNotEmpty()) {
                item(key = "filter_catalog") {
                    SettingsHairlineSelectRow(
                        title = "Catalog",
                        valueLabel = uiState.filterState.catalogSource.label,
                        options = catalogOptions,
                        selectedValue = uiState.filterState.catalogSource,
                        dialogSubtitle = if (uiState.stremioCatalogs.isEmpty()) {
                            "Add Stremio add-ons in Settings for more catalogs"
                        } else {
                            "${uiState.stremioCatalogs.size} add-on catalog(s) available"
                        },
                        onSelect = { source ->
                            viewModel.applyFilter(
                                uiState.filterState.copy(
                                    catalogSource = source,
                                    seasonalCollection = if (source is VodCatalogSource.StremioCatalog) {
                                        SeasonalCollection.NONE
                                    } else {
                                        uiState.filterState.seasonalCollection
                                    },
                                    genreLabel = "All",
                                    selectedGenres = emptySet(),
                                ),
                            )
                        },
                        leftFocusRequester = FocusRequester.Cancel,
                    )
                }
            }
            item(key = "filter_sort") {
                SettingsHairlineSelectRow(
                    title = "Sort",
                    valueLabel = uiState.filterState.sort.label,
                    options = sortOptions,
                    selectedValue = uiState.filterState.sort,
                    onSelect = { sortOption ->
                        viewModel.applyFilter(uiState.filterState.copy(sort = sortOption))
                    },
                    leftFocusRequester = FocusRequester.Cancel,
                    showBottomDivider = hasAnyFilterOrSearch,
                )
            }
            if (hasAnyFilterOrSearch) {
                item(key = "filter_reset") {
                    SettingsHairlineActionRow(
                        title = "Reset All Filters",
                        showChevron = false,
                        leftFocusRequester = FocusRequester.Cancel,
                        showBottomDivider = false,
                        onClick = {
                            viewModel.clearSearchQuery()
                            viewModel.resetFilter()
                            isFilterDrawerOpen = false
                        },
                    )
                }
            }
        }

        ObsidianInlineSearchOverlay(
            isOpen = isSearchOverlayOpen,
            query = uiState.searchQuery,
            placeholder = if (kind == VodCatalogKind.MOVIES) {
                "Search movies..."
            } else {
                "Search TV series..."
            },
            onQueryChange = viewModel::updateSearchQuery,
            onClear = viewModel::clearSearchQuery,
            onDismiss = { isSearchOverlayOpen = false },
        )

        quickActionItem?.let { item ->
            val watchedKey = if (item.mediaType == "tv") {
                WatchTrackingKeys.seriesKey(item.tmdbId)
            } else {
                WatchTrackingKeys.movieKey(item.tmdbId)
            }
            val isWatched = item.tmdbId > 0L && watchedKey in uiState.watchedKeys
            val isInWatchlist = item.mediaKey in uiState.favoriteKeys
            VodQuickActionsSheet(
                target = VodQuickActionTarget(
                    tmdbId = item.tmdbId,
                    mediaType = item.mediaType,
                    title = item.title,
                    subtitle = listOfNotNull(item.yearLabel, item.ratingLabel).joinToString(" • ").ifBlank { null },
                    posterUrl = item.posterUrl,
                    backdropUrl = item.backdropUrl,
                    releaseYear = item.yearLabel,
                    rawRating = item.rawRating,
                    stremioId = item.stremioId,
                    stremioAddonId = item.stremioAddonId,
                    isResume = item.progressFraction > 0.01f,
                ),
                isWatched = isWatched,
                isInWatchlist = isInWatchlist,
                onPlayBestSource = { viewModel.onSpotlightPlayClicked(item) },
                onChooseSource = { viewModel.onChooseSourceClicked(item) },
                onOpenDetails = { viewModel.onPosterClicked(item) },
                onToggleWatched = { viewModel.toggleWatched(item) },
                onToggleWatchlist = { viewModel.toggleWatchlist(item) },
                onDismiss = { quickActionItem = null },
            )
        }

        uiState.smartPlayCurtain?.let { curtain ->
            NexTVCinemaCurtain(
                visible = true,
                title = curtain.title,
                subtitle = curtain.subtitle,
                backdropUrl = curtain.backdropUrl,
                clearLogoUrl = curtain.clearLogoUrl,
                stage = curtain.stage,
            )
        }
    }
}

@Composable
private fun VodHubShelfRow(
    shelf: VodShelfState,
    shelfIndex: Int,
    rowState: LazyListState,
    hasRealDebridToken: Boolean,
    watchedKeys: Set<String>,
    unwatchedEpisodeCounts: Map<Int, Int>,
    isRailFocused: Boolean,
    isActiveShelf: Boolean,
    anyShelfFocused: Boolean,
    entryCardMediaKey: String?,
    isEntryLoadingShelf: Boolean,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    upTarget: FocusRequester?,
    downTarget: FocusRequester?,
    loadingRequester: FocusRequester,
    seeAllRequester: FocusRequester,
    cardRequesterFor: (VodPosterItem) -> FocusRequester,
    onShelfFocusChanged: (Boolean) -> Unit,
    onCardFocused: (cardIndex: Int, item: VodPosterItem) -> Unit,
    onUtilityFocused: (indexInRow: Int) -> Unit,
    onCardClicked: (VodPosterItem) -> Unit,
    onQuickActions: (FocusRequester, VodPosterItem) -> Unit,
    onRetryShelf: () -> Unit,
    onLoadNextPage: () -> Unit,
    onOpenSeeAll: () -> Unit,
) {
    var isRowFocused by remember { mutableStateOf(false) }
    val isRowActive = isRowFocused && !isRailFocused
    val titleAlpha = when {
        isRowActive -> 1.0f
        !anyShelfFocused && isActiveShelf -> 0.88f
        else -> 0.72f
    }
    val posterVeilAlpha = when {
        isRowActive -> 0.10f
        !anyShelfFocused && isActiveShelf -> 0.12f
        else -> 0.22f
    }
    val captionAlpha = when {
        isRowActive -> 0.94f
        !anyShelfFocused && isActiveShelf -> 0.84f
        else -> 0.68f
    }

    LaunchedEffect(rowState, shelf.items.size, shelf.pagination) {
        snapshotFlow {
            rowState.isScrollInProgress to (rowState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1)
        }
            .filter { (scrolling, _) -> !scrolling }
            .distinctUntilChanged()
            .collectLatest { (_, lastVisibleIdx) ->
                delay(180L)
                if (!rowState.isScrollInProgress &&
                    shouldPrefetchNextPage(
                        lastVisibleItemIndex = lastVisibleIdx,
                        totalItemCount = shelf.items.size,
                        isLoading = shelf.isLoading,
                        pagination = shelf.pagination,
                        thresholdItems = VOD_SHELF_ROW_PREFETCH_THRESHOLD,
                    )
                ) {
                    onLoadNextPage()
                }
            }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focusState ->
                val hasFocus = focusState.hasFocus
                if (isRowFocused != hasFocus) {
                    isRowFocused = hasFocus
                    onShelfFocusChanged(hasFocus)
                }
            },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = shelf.subcategory.label,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.1.sp,
            ),
            color = Color(0xFFF2F4F7).copy(alpha = titleAlpha),
            maxLines = 1,
            modifier = Modifier.padding(start = VOD_HUB_CONTENT_START_DP.dp, end = 24.dp),
        )

        LazyRow(
            state = rowState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                start = VOD_HUB_CONTENT_START_DP.dp,
                end = VOD_HUB_SHELF_END_PADDING_DP.dp,
                top = 8.dp,
                bottom = 8.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!shelf.hasLoadedOnce || (shelf.isLoading && shelf.items.isEmpty())) {
                val isEntryLoader = isEntryLoadingShelf
                item(
                    key = "${shelf.subcategory.name}:skeleton_0",
                    contentType = "vod_shelf_skeleton",
                ) {
                    VodShelfPlaceholderCard(
                        focusable = true,
                        cardWidthDp = 142,
                        modifier = Modifier
                            .focusRequester(loadingRequester)
                            .then(
                                if (isEntryLoader) {
                                    Modifier.focusRequester(contentFocusRequester)
                                } else {
                                    Modifier
                                },
                            )
                            .focusProperties {
                                left = railFocusRequester
                                if (upTarget != null) up = upTarget
                                if (downTarget != null) down = downTarget
                            }
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused) onUtilityFocused(0)
                            },
                    )
                }
                items(
                    count = 5,
                    key = { i -> "${shelf.subcategory.name}:skeleton_${i + 1}" },
                    contentType = { "vod_shelf_skeleton" },
                ) {
                    VodShelfPlaceholderCard(
                        focusable = false,
                        cardWidthDp = 142,
                    )
                }
            } else if (shelf.errorMessage != null && shelf.items.isEmpty()) {
                val isEntryRetry = isEntryLoadingShelf
                item(
                    key = "${shelf.subcategory.name}:error",
                    contentType = "vod_shelf_utility",
                ) {
                    VodSeeAllTile(
                        label = "Retry",
                        subtitle = "Load failed",
                        cardWidthDp = 142,
                        modifier = Modifier
                            .focusRequester(loadingRequester)
                            .then(
                                if (isEntryRetry) {
                                    Modifier.focusRequester(contentFocusRequester)
                                } else {
                                    Modifier
                                },
                            )
                            .focusProperties {
                                left = railFocusRequester
                                if (upTarget != null) up = upTarget
                                if (downTarget != null) down = downTarget
                            }
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused) onUtilityFocused(0)
                            },
                        onClick = onRetryShelf,
                    )
                }
            } else {
                lazyListItemsIndexed(
                    items = shelf.items,
                    key = { _, item -> "${shelf.subcategory.name}:${item.mediaKey}" },
                    contentType = { _, _ -> "vod_shelf_poster" },
                ) { cardIndex, item ->
                    val isWatched = item.mediaType == "movie" &&
                        item.tmdbId > 0L &&
                        WatchTrackingKeys.movieKey(item.tmdbId) in watchedKeys
                    val newEpCount = if (item.mediaType == "tv" && item.tmdbId > 0L) {
                        unwatchedEpisodeCounts[item.tmdbId.toInt()] ?: 0
                    } else {
                        0
                    }
                    val cardRequester = cardRequesterFor(item)
                    val isShellEntryCard = entryCardMediaKey == item.mediaKey

                    VodGridPosterCard(
                        item = item,
                        cardWidthDp = 142,
                        showDebridBadge = hasRealDebridToken,
                        isWatched = isWatched,
                        newEpisodeCount = newEpCount,
                        showCaptionBelow = true,
                        unfocusedVeilAlpha = posterVeilAlpha,
                        captionAlpha = captionAlpha,
                        modifier = Modifier
                            .focusRequester(cardRequester)
                            .then(
                                if (isShellEntryCard) {
                                    Modifier.focusRequester(contentFocusRequester)
                                } else {
                                    Modifier
                                },
                            )
                            .focusProperties {
                                if (cardIndex == 0) {
                                    left = railFocusRequester
                                }
                                if (upTarget != null) up = upTarget
                                if (downTarget != null) down = downTarget
                            }
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused) {
                                    onCardFocused(cardIndex, item)
                                }
                            },
                        onClick = { onCardClicked(item) },
                        onQuickActions = { onQuickActions(cardRequester, item) },
                    )
                }

                if (shelf.pagination.isLoadingMore) {
                    item(
                        key = "${shelf.subcategory.name}:loading_tail",
                        contentType = "vod_shelf_skeleton",
                    ) {
                        VodShelfPlaceholderCard(
                            focusable = false,
                            cardWidthDp = 142,
                        )
                    }
                }

                if (shelf.items.isNotEmpty()) {
                    val seeAllIndex = shelf.items.size + if (shelf.pagination.isLoadingMore) 1 else 0
                    item(
                        key = "${shelf.subcategory.name}:see_all",
                        contentType = "vod_shelf_utility",
                    ) {
                        VodSeeAllTile(
                            label = "See All",
                            subtitle = shelf.subcategory.label,
                            cardWidthDp = 142,
                            modifier = Modifier
                                .focusRequester(seeAllRequester)
                                .focusProperties {
                                    if (upTarget != null) up = upTarget
                                    if (downTarget != null) down = downTarget
                                }
                                .onFocusChanged { focusState ->
                                    if (focusState.isFocused) onUtilityFocused(seeAllIndex)
                                },
                            onClick = onOpenSeeAll,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SpotlightTitleOrClearLogo(
    title: String,
    clearLogoUrl: String?,
    maxLogoHeightDp: Int = 46,
    titleFontSizeSp: Int = 26,
) {
    val logoRequest = rememberClearLogoImageRequest(clearLogoUrl)
    var logoLoaded by remember(clearLogoUrl) { mutableStateOf(false) }
    var logoFailed by remember(clearLogoUrl) { mutableStateOf(false) }
    val showLogo = logoRequest != null && !logoFailed

    if (showLogo) {
        key(clearLogoUrl) {
            AsyncImage(
                model = logoRequest,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                filterQuality = FilterQuality.Medium,
                alignment = Alignment.BottomStart,
                onSuccess = { logoLoaded = true },
                onError = { logoFailed = true },
                modifier = Modifier
                    .heightIn(max = maxLogoHeightDp.dp)
                    .widthIn(max = 340.dp)
                    .graphicsLayer { alpha = if (logoLoaded) 1f else 0f },
            )
        }
    }
    if (!showLogo || !logoLoaded) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.displayMedium.copy(
                fontSize = titleFontSizeSp.sp,
                lineHeight = (titleFontSizeSp + 1).sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.8.sp,
            ),
            color = Color(0xFFF2F4F7),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 440.dp),
        )
    }
}

@Composable
fun VodGridPosterCard(
    item: VodPosterItem,
    modifier: Modifier = Modifier,
    cardWidthDp: Int = 0,
    showDebridBadge: Boolean = false,
    isWatched: Boolean = false,
    newEpisodeCount: Int = 0,
    progressFraction: Float = item.progressFraction,
    showCaptionBelow: Boolean = false,
    unfocusedVeilAlpha: Float = 0f,
    captionAlpha: Float = 1f,
    onClick: () -> Unit,
    onQuickActions: (() -> Unit)? = null,
) {
    val fallbackIcon = if (item.mediaType == "tv") Icons.Rounded.Tv else Icons.Rounded.Movie
    val posterHeight = if (showCaptionBelow) 172.dp else 186.dp
    val cardModifier = (if (cardWidthDp > 0) {
        Modifier.size(width = cardWidthDp.dp, height = posterHeight)
    } else {
        Modifier
            .fillMaxWidth()
            .height(posterHeight)
    }).tvLongPressAndMenu(
        enabled = onQuickActions != null,
        onTrigger = { onQuickActions?.invoke() },
    )

    if (showCaptionBelow) {
        var isCardFocused by remember { mutableStateOf(false) }
        Column(
            modifier = if (cardWidthDp > 0) Modifier.width(cardWidthDp.dp) else Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CinematicPosterCard(
                title = item.title,
                posterUrl = item.posterUrl,
                fallbackIcon = fallbackIcon,
                typeBadge = item.typeBadgeLabel,
                showDebridBadge = showDebridBadge,
                isWatched = isWatched,
                newEpisodeCount = newEpisodeCount,
                progressFraction = progressFraction,
                unfocusedVeilAlpha = unfocusedVeilAlpha,
                modifier = modifier
                    .onFocusChanged { isCardFocused = it.isFocused }
                    .then(cardModifier),
                onClick = onClick,
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = Color(0xFFF2F4F7).copy(alpha = if (isCardFocused) 1f else captionAlpha),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!item.yearLabel.isNullOrBlank()) {
                    Text(
                        text = item.yearLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = CinematicGlass.MutedMeta.copy(alpha = if (isCardFocused) 1f else captionAlpha),
                        maxLines = 1,
                    )
                }
            }
        }
    } else {
        CinematicPosterCard(
            title = item.title,
            posterUrl = item.posterUrl,
            fallbackIcon = fallbackIcon,
            typeBadge = item.typeBadgeLabel,
            showDebridBadge = showDebridBadge,
            isWatched = isWatched,
            newEpisodeCount = newEpisodeCount,
            progressFraction = progressFraction,
            unfocusedVeilAlpha = unfocusedVeilAlpha,
            modifier = modifier.then(cardModifier),
            onClick = onClick,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun VodUnconfiguredState(
    kind: VodCatalogKind,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinematicGlass.AmbientObsidianBackdrop)
            .padding(start = 84.dp, end = 24.dp, top = 66.dp, bottom = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(560.dp)
                .clip(CinematicGlass.DrawerShape)
                .background(CinematicGlass.GlassDrawerFill)
                .background(CinematicGlass.RailSheen)
                .border(
                    CinematicGlass.TopLitGlassStrokeWidth,
                    CinematicGlass.TopLitGlassBorderBrush,
                    CinematicGlass.DrawerShape,
                )
                .padding(28.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column {
                        Text(
                            text = kind.screenTitle,
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White,
                        )
                        Text(
                            text = "Personal TMDB Metadata or Stremio Catalog Required",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.68f),
                        )
                    }
                }

                Text(
                    text = "Add your personal TMDB API key or a BYO Stremio add-on with catalogs in Settings to browse ${kind.screenTitle.lowercase()} with seasonal collections, genre filtering, and stream resolution.",
                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 21.sp),
                    color = Color.White.copy(alpha = 0.78f),
                )

                CinematicPrimaryPillButton(
                    label = "Open Settings",
                    icon = Icons.Rounded.Settings,
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .focusRequester(contentFocusRequester)
                        .focusProperties { left = railFocusRequester },
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun VodErrorCard(
    message: String,
    contentFocusRequester: FocusRequester,
    extraFocusRequester: FocusRequester? = null,
    railFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    onRetry: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            onClick = onRetry,
            modifier = Modifier
                .width(520.dp)
                .appleTvFocusBloom(
                    isFocused = isFocused,
                    cornerRadius = 22.dp,
                    focusedScale = 1.02f,
                    maxAlpha = 0.22f,
                    spread = 10.dp,
                )
                .focusRequester(contentFocusRequester)
                .then(
                    if (extraFocusRequester != null) {
                        Modifier.focusRequester(extraFocusRequester)
                    } else {
                        Modifier
                    },
                )
                .focusProperties {
                    left = railFocusRequester
                    up = upFocusRequester
                }
                .onFocusChanged { isFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = CinematicGlass.DrawerShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = CinematicGlass.GlassDrawerFill,
                contentColor = Color.White,
                focusedContainerColor = CinematicGlass.GlassSurfaceCardFocused,
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        NexTVLiveRed.copy(alpha = 0.65f),
                    ),
                    shape = CinematicGlass.DrawerShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = CinematicGlass.DrawerShape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = NexTVLiveRed,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = "Unable to Load Catalog",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                    )
                }
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.76f),
                )
                Text(
                    text = "Select to Retry",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun VodShelfPlaceholderCard(
    focusable: Boolean,
    modifier: Modifier = Modifier,
    cardWidthDp: Int = 126,
) {
    val transition = rememberInfiniteTransition(label = "vodShelfSkeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 880),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "vodShelfSkeletonAlpha",
    )
    val shape = CinematicGlass.PosterShape
    val baseBorder = remember {
        Border(
            border = BorderStroke(0.75.dp, Color(0x16FFFFFF)),
            shape = shape,
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (focusable) {
            Surface(
                onClick = {},
                modifier = modifier
                    .size(width = cardWidthDp.dp, height = 172.dp),
                shape = ClickableSurfaceDefaults.shape(shape = shape),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color.White.copy(alpha = alpha),
                    contentColor = Color.White,
                    focusedContainerColor = Color.White.copy(alpha = alpha + 0.05f),
                    focusedContentColor = Color.White,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = baseBorder,
                    focusedBorder = Border(
                        border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                        shape = shape,
                    ),
                ),
                glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
            ) {
                Box(modifier = Modifier.fillMaxSize())
            }
        } else {
            Box(
                modifier = modifier
                    .size(width = cardWidthDp.dp, height = 172.dp)
                    .clip(shape)
                    .background(Color.White.copy(alpha = alpha))
                    .border(0.75.dp, Color(0x16FFFFFF), shape)
                    .focusProperties { canFocus = false },
            )
        }
        Box(
            modifier = Modifier
                .width((cardWidthDp * 0.66f).dp)
                .height(10.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.White.copy(alpha = alpha * 0.8f)),
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun VodSeeAllTile(
    label: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    cardWidthDp: Int = 126,
    onClick: () -> Unit,
) {
    val shape = CinematicGlass.PosterShape
    var isFocused by remember { mutableStateOf(false) }
    val baseBorder = remember {
        Border(
            border = BorderStroke(
                CinematicGlass.PillBorderWidth,
                CinematicGlass.TopLitGlassBorderBrush,
            ),
            shape = shape,
        )
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .size(width = cardWidthDp.dp, height = 172.dp)
            .appleTvFocusBloom(
                isFocused = isFocused,
                cornerRadius = 10.dp,
                focusedScale = 1.0f,
                maxAlpha = 0.24f,
                spread = 7.dp,
                durationMillis = 120,
            )
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = CinematicGlass.GlassButtonFill,
            contentColor = Color(0xFFF2F4F7),
            focusedContainerColor = CinematicGlass.GlassButtonFocusedFill,
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = baseBorder,
            focusedBorder = Border(
                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                shape = shape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = label,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = CinematicGlass.MutedMeta,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun VodPaginationFooter(
    isLoadingMore: Boolean,
    errorMessage: String?,
) {
    val transition = rememberInfiniteTransition(label = "vodPageFooterShimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.32f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 820),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "vodPageFooterAlpha",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .focusProperties { canFocus = false },
        contentAlignment = Alignment.Center,
    ) {
        if (isLoadingMore) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(ObsidianSettingsTokens.SwitchAmber.copy(alpha = alpha)),
                )
                Text(
                    text = "Loading more titles…",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = Color.White.copy(alpha = 0.68f),
                )
            }
        } else if (!errorMessage.isNullOrBlank()) {
            Text(
                text = "Couldn't load more titles right now.",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = CinematicGlass.MutedMeta,
            )
        }
    }
}

private const val GRID_COLUMNS = 6

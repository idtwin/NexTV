package com.nextv.feature.home

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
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
import com.nextv.data.db.entity.vodEpisodeWatchlistKey
import com.nextv.data.db.entity.vodMediaKey
import com.nextv.data.metadata.WatchTrackingKeys
import com.nextv.feature.vod.HorizontalShelfScrollMode
import com.nextv.feature.vod.VOD_HUB_CONTENT_START_DP
import com.nextv.feature.vod.VOD_HUB_FIRST_ROW_TOP_PIVOT_DP
import com.nextv.feature.vod.VOD_HUB_SHELF_END_PADDING_DP
import com.nextv.feature.vod.VOD_POSTER_CARD_HEIGHT_DP
import com.nextv.feature.vod.VOD_POSTER_CARD_SPACING_DP
import com.nextv.feature.vod.VOD_POSTER_CARD_WIDTH_DP
import com.nextv.feature.vod.computeCenteredShelfVerticalDelta
import com.nextv.feature.vod.computeEdgeOnlyScrollDeltaForTarget
import com.nextv.feature.vod.nextHeroCarouselIndex
import com.nextv.feature.vod.resolveHorizontalScrollMode
import com.nextv.feature.vod.shouldAutoAdvanceHeroCarousel
import com.nextv.player.PlaybackRequest
import com.nextv.player.ui.NexTVCinemaCurtain
import com.nextv.ui.components.ContinueWatchingLandscapeCard
import com.nextv.ui.components.LocalIsPlayerOverlayActive
import com.nextv.ui.components.LocalIsRailFocused
import com.nextv.ui.components.LocalIsTabActive
import com.nextv.ui.components.LocalPlaybackReturnTick
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.components.ObsidianSettingsTokens
import com.nextv.ui.components.VodQuickActionTarget
import com.nextv.ui.components.VodQuickActionsSheet
import com.nextv.ui.components.rememberBrowseBackdropImageRequest
import com.nextv.ui.components.rememberClearLogoImageRequest
import com.nextv.ui.components.tvLongPressAndMenu
import com.nextv.ui.navigation.NexTVRoute
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.CinematicGlassPillButton
import com.nextv.ui.theme.CinematicPosterCard
import com.nextv.ui.theme.CinematicPrimaryPillButton
import com.nextv.ui.theme.appleTvFocusBloom
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val HomeSingleTapHorizontalScrollSpec = tween<Float>(
    durationMillis = 120,
    easing = LinearOutSlowInEasing,
)

private val HomeVerticalScrollSpec = tween<Float>(
    durationMillis = 150,
    easing = LinearOutSlowInEasing,
)

@OptIn(ExperimentalFoundationApi::class)
private val HomeNoOpBringIntoViewSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
    ): Float = 0f
}

private class HomeScrollTracker {
    var lastNavRepeatCount: Int = 0
    var lastNavEventAtMs: Long = 0L
    var lastHorizontalRowKey: String? = null
    var lastHorizontalCardIndex: Int = -1
    var lastHorizontalMoveAtMs: Long = 0L
    var lastVerticalShelfIndex: Int = -1
    var lastVerticalMoveAtMs: Long = 0L
}

private sealed interface HomeFocusTarget {
    data object HeroPlay : HomeFocusTarget
    data class Card(val rowKey: String, val itemKey: String) : HomeFocusTarget
}

private fun HomeShelfRow.itemKeys(): List<String> = when (this) {
    is HomeShelfRow.ContinueWatching -> items.map { it.mediaKey }
    is HomeShelfRow.QuickJumpLive -> items.map { "ch:${it.channel.id}" }
    is HomeShelfRow.TopTen -> items.map { "top10:${it.key}" }
    is HomeShelfRow.NewEpisodes -> items.map { "newep:${it.key}" }
    is HomeShelfRow.BecauseYouWatched -> itemsKeyList(row)
}

private fun itemsKeyList(row: HomeBecauseYouWatchedRow): List<String> =
    row.items.map { "${row.rowKey}:${it.key}" }

private fun HomeShelfRow.isVodOptionsRow(): Boolean = this !is HomeShelfRow.QuickJumpLive

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onNavigateToRoute: (NexTVRoute) -> Unit,
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit,
    onOpenVodDetailWithPicker: (tmdbId: Long, mediaType: String) -> Unit = onOpenVodDetail,
    onLaunchPlayback: (PlaybackRequest) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isTabActive = LocalIsTabActive.current
    val isRailFocused = LocalIsRailFocused.current
    val isPlayerOverlayActive = LocalIsPlayerOverlayActive.current
    val playbackReturnTick = LocalPlaybackReturnTick.current

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val scrollTracker = remember { HomeScrollTracker() }
    var verticalScrollJob by remember { mutableStateOf<Job?>(null) }
    val horizontalScrollJobs = remember { mutableMapOf<String, Job>() }
    val rowStates = remember { mutableMapOf<String, LazyListState>() }
    val cardRequesters = remember { mutableMapOf<Pair<String, String>, FocusRequester>() }
    val rowLastFocusedKey = remember { mutableMapOf<String, String>() }

    val heroPlayRequester = remember { FocusRequester() }
    val heroInfoRequester = remember { FocusRequester() }
    val heroDotsRequester = remember { FocusRequester() }
    val heroFallbackRequester = remember { FocusRequester() }

    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var heroSlideIndex by remember { mutableIntStateOf(0) }
    var isHeroFocused by remember { mutableStateOf(false) }
    var focusedRowKey by remember { mutableStateOf<String?>(null) }
    var lastFocusedTarget by remember { mutableStateOf<HomeFocusTarget?>(null) }
    var hasScreenFocus by remember { mutableStateOf(false) }

    var quickActionTarget by remember { mutableStateOf<VodQuickActionTarget?>(null) }
    var lastQuickActionRequester by remember { mutableStateOf<FocusRequester?>(null) }
    var wasQuickActionOpen by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            verticalScrollJob?.cancel()
            horizontalScrollJobs.values.forEach { it.cancel() }
            horizontalScrollJobs.clear()
        }
    }

    val spotlightItems = uiState.spotlightItems
    if (spotlightItems.isNotEmpty() && heroSlideIndex >= spotlightItems.size) {
        heroSlideIndex = 0
    }
    val activeHero = spotlightItems.getOrNull(heroSlideIndex)
    val shelfRows = uiState.shelfRows
    val isOverlayOpen = quickActionTarget != null || uiState.smartPlayCurtain != null

    val isScrolledBelowHero by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 140
        }
    }
    val visibleListKeys by remember(listState) {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.mapTo(HashSet()) { it.key as? String ?: "" }
        }
    }

    // Show clean setup empty state ONLY when nothing is configured/hydrated
    val showEmptySetup = shouldShowHomeEmptySetupState(
        hasTmdbKey = uiState.hasTmdbKey,
        isIptvConfigured = uiState.isIptvConfigured,
        hasQuickJumpLiveChannels = uiState.quickJumpLiveChannels.isNotEmpty(),
        hasSpotlightItems = spotlightItems.isNotEmpty(),
        hasContinueWatching = uiState.continueWatchingItems.isNotEmpty(),
    )

    // Auto-cycle blended Spotlight carousel every 8s when idle & active
    LaunchedEffect(
        spotlightItems.size,
        isTabActive,
        isRailFocused,
        isHeroFocused,
        isScrolledBelowHero,
        isOverlayOpen,
        heroSlideIndex,
    ) {
        if (!shouldAutoAdvanceHeroCarousel(
                itemCount = spotlightItems.size,
                isTabActive = isTabActive,
                isRailFocused = isRailFocused,
                isHeroFocused = isHeroFocused,
                isScrolledBelowHero = isScrolledBelowHero,
                isOverlayOpen = isOverlayOpen,
            )
        ) {
            return@LaunchedEffect
        }
        delay(HOME_HERO_AUTO_ADVANCE_MS)
        heroSlideIndex = nextHeroCarouselIndex(
            currentIndex = heroSlideIndex,
            itemCount = spotlightItems.size,
            delta = 1,
        )
    }

    LaunchedEffect(activeHero?.key, uiState.hasTmdbKey) {
        if (uiState.hasTmdbKey && activeHero != null) {
            viewModel.loadHeroClearLogo(activeHero)
            viewModel.selectSpotlight(activeHero.key)
        }
    }

    LaunchedEffect(uiState.continueWatchingItems.map { it.mediaKey }, uiState.hasTmdbKey) {
        if (uiState.hasTmdbKey && uiState.continueWatchingItems.isNotEmpty()) {
            viewModel.loadContinueWatchingArtwork(uiState.continueWatchingItems)
        }
    }

    LaunchedEffect(uiState.pendingPlaybackRequest) {
        val req = uiState.pendingPlaybackRequest ?: return@LaunchedEffect
        onLaunchPlayback(req)
        viewModel.consumePendingPlaybackRequest()
    }

    LaunchedEffect(uiState.pendingDetailFallback) {
        val (tmdbId, mediaType) = uiState.pendingDetailFallback ?: return@LaunchedEffect
        onOpenVodDetail(tmdbId, mediaType)
        viewModel.consumePendingDetailFallback()
    }

    LaunchedEffect(uiState.pendingPickerDetail) {
        val (tmdbId, mediaType) = uiState.pendingPickerDetail ?: return@LaunchedEffect
        onOpenVodDetailWithPicker(tmdbId, mediaType)
        viewModel.consumePendingPickerDetail()
    }

    BackHandler(enabled = !isPlayerOverlayActive && uiState.smartPlayCurtain != null) {
        viewModel.cancelSmartPlay()
    }

    fun resolveRowTargetRequester(row: HomeShelfRow): FocusRequester {
        val keys = row.itemKeys()
        if (keys.isEmpty()) return heroFallbackRequester
        val rowState = rowStates[row.rowKey]
        val visibleKeys = rowState?.layoutInfo?.visibleItemsInfo
            ?.mapNotNull { it.key as? String }
            .orEmpty()
        val remembered = rowLastFocusedKey[row.rowKey]
        val chosen = when {
            remembered != null && remembered in keys &&
                (visibleKeys.isEmpty() || remembered in visibleKeys) -> remembered
            visibleKeys.isNotEmpty() -> visibleKeys.firstOrNull { it in keys } ?: keys.first()
            else -> keys.first()
        }
        return cardRequesters.getOrPut(row.rowKey to chosen) { FocusRequester() }
    }

    val entryTarget: HomeFocusTarget = remember(
        lastFocusedTarget,
        shelfRows,
        visibleListKeys,
        spotlightItems.isNotEmpty(),
    ) {
        val remembered = lastFocusedTarget
        if (remembered is HomeFocusTarget.Card) {
            val row = shelfRows.firstOrNull { it.rowKey == remembered.rowKey }
            val isRowVisible = visibleListKeys.isEmpty() || remembered.rowKey in visibleListKeys
            if (row != null && isRowVisible && remembered.itemKey in row.itemKeys()) {
                return@remember remembered
            }
        }
        val heroVisible = visibleListKeys.isEmpty() || HOME_HERO_KEY in visibleListKeys
        if (spotlightItems.isNotEmpty() && heroVisible) {
            HomeFocusTarget.HeroPlay
        } else {
            val firstVisibleRow = shelfRows.firstOrNull { row ->
                visibleListKeys.isEmpty() || row.rowKey in visibleListKeys
            } ?: shelfRows.firstOrNull()
            val firstKey = firstVisibleRow?.itemKeys()?.firstOrNull()
            if (firstVisibleRow != null && firstKey != null) {
                HomeFocusTarget.Card(firstVisibleRow.rowKey, firstKey)
            } else {
                HomeFocusTarget.HeroPlay
            }
        }
    }

    val latestEntryTarget by rememberUpdatedState(entryTarget)
    val latestIsOverlayOpen by rememberUpdatedState(isOverlayOpen)
    val latestIsRailFocused by rememberUpdatedState(isRailFocused)
    val latestHasScreenFocus by rememberUpdatedState(hasScreenFocus)
    val latestShelfRows by rememberUpdatedState(shelfRows)
    val latestHasSpotlight by rememberUpdatedState(spotlightItems.isNotEmpty())

    // Deterministic focus restore after returning from playback (Live Channel or VOD)
    LaunchedEffect(playbackReturnTick) {
        if (playbackReturnTick <= 0 || !isTabActive) return@LaunchedEffect
        for (attempt in 0 until 6) {
            withFrameNanos { }
            if (latestIsOverlayOpen || latestIsRailFocused) return@LaunchedEffect
            val targetRequester = when (val target = latestEntryTarget) {
                is HomeFocusTarget.Card -> cardRequesters[target.rowKey to target.itemKey]
                HomeFocusTarget.HeroPlay -> if (latestHasSpotlight) heroPlayRequester else heroFallbackRequester
            } ?: contentFocusRequester
            val ok = runCatching { targetRequester.requestFocus() }.getOrElse { false }
            if (ok && latestHasScreenFocus) break
        }
    }

    // Restore focus cleanly when Quick Actions sheet closes (or if focused CW item was removed)
    LaunchedEffect(quickActionTarget) {
        val isOpen = quickActionTarget != null
        if (wasQuickActionOpen && !isOpen && uiState.smartPlayCurtain == null) {
            withFrameNanos { }
            withFrameNanos { }
            if (!latestIsRailFocused) {
                val restored = runCatching {
                    (lastQuickActionRequester ?: contentFocusRequester).requestFocus()
                }.getOrElse { false }
                if (!restored) {
                    val fallbackRow = latestShelfRows.firstOrNull()?.let(::resolveRowTargetRequester)
                    val fallback = when {
                        fallbackRow != null && runCatching { fallbackRow.requestFocus() }.getOrElse { false } -> true
                        latestHasSpotlight && runCatching { heroPlayRequester.requestFocus() }.getOrElse { false } -> true
                        else -> runCatching { heroFallbackRequester.requestFocus() }.getOrElse { false }
                    }
                    if (!fallback) {
                        runCatching { contentFocusRequester.requestFocus() }
                    }
                }
            }
        }
        wasQuickActionOpen = isOpen
    }

    val density = LocalDensity.current
    val shelfStartMarginPx = remember(density) { with(density) { VOD_HUB_CONTENT_START_DP.dp.toPx() } }
    val shelfEndMarginPx = remember(density) { with(density) { VOD_HUB_SHELF_END_PADDING_DP.dp.toPx() } }
    val firstRowTopPivotPx = remember(density) { with(density) { VOD_HUB_FIRST_ROW_TOP_PIVOT_DP.dp.toPx() } }
    val cwWidthPx = remember(density) { with(density) { 280.dp.toPx() } }
    val cwStridePx = remember(density) { with(density) { (280 + 16).dp.toPx() } }
    val liveWidthPx = remember(density) { with(density) { HOME_LIVE_CARD_WIDTH_DP.dp.toPx() } }
    val liveStridePx = remember(density) { with(density) { (HOME_LIVE_CARD_WIDTH_DP + HOME_LIVE_CARD_SPACING_DP).dp.toPx() } }
    val posterWidthPx = remember(density) { with(density) { VOD_POSTER_CARD_WIDTH_DP.dp.toPx() } }
    val posterStridePx = remember(density) { with(density) { (VOD_POSTER_CARD_WIDTH_DP + VOD_POSTER_CARD_SPACING_DP).dp.toPx() } }
    val topTenWidthPx = remember(density) { with(density) { (VOD_POSTER_CARD_WIDTH_DP + 42).dp.toPx() } }
    val topTenStridePx = remember(density) { with(density) { (VOD_POSTER_CARD_WIDTH_DP + 42 + HOME_TOP_TEN_SPACING_DP).dp.toPx() } }

    val scrollToHeroTop: () -> Unit = remember(coroutineScope, listState) {
        {
            verticalScrollJob?.cancel()
            verticalScrollJob = coroutineScope.launch {
                val layout = listState.layoutInfo
                val heroInfo = layout.visibleItemsInfo.firstOrNull { it.index == 0 }
                if (heroInfo != null) {
                    val delta = heroInfo.offset.toFloat() + layout.beforeContentPadding.toFloat()
                    if (kotlin.math.abs(delta) >= 0.5f) {
                        listState.animateScrollBy(delta, animationSpec = HomeVerticalScrollSpec)
                    }
                } else {
                    runCatching { listState.animateScrollToItem(0) }
                }
            }
        }
    }

    val glideRowIntoView: (String, Int, Int, Float, Float) -> Unit = remember(
        coroutineScope,
        listState,
        rowStates,
        scrollTracker,
        shelfStartMarginPx,
        shelfEndMarginPx,
        firstRowTopPivotPx,
    ) {
        { rowKey, shelfRowIndex, cardIndex, cardW, strideW ->
            val nowMs = SystemClock.uptimeMillis()
            val effectiveRepeat = if (nowMs - scrollTracker.lastNavEventAtMs <= 120L) {
                scrollTracker.lastNavRepeatCount
            } else {
                0
            }
            val lazyColumnIndex = shelfRowIndex + 1

            val verticalChanged = scrollTracker.lastVerticalShelfIndex != lazyColumnIndex
            val verticalElapsedMs = if (verticalChanged && scrollTracker.lastVerticalMoveAtMs > 0L) {
                nowMs - scrollTracker.lastVerticalMoveAtMs
            } else {
                Long.MAX_VALUE
            }
            if (verticalChanged) {
                scrollTracker.lastVerticalShelfIndex = lazyColumnIndex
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
                        listState.scrollBy(delta)
                    } else {
                        listState.animateScrollBy(delta, animationSpec = HomeVerticalScrollSpec)
                    }
                }
                val layoutInfo = listState.layoutInfo
                val vpHeight = (if (viewportHeightPx > 0) viewportHeightPx else (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset)).toFloat()
                val targetInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == lazyColumnIndex }
                if (targetInfo != null) {
                    applyVerticalDelta(
                        computeCenteredShelfVerticalDelta(
                            shelfRowIndex = shelfRowIndex,
                            itemOffsetPx = targetInfo.offset.toFloat(),
                            itemSizePx = targetInfo.size.toFloat(),
                            viewportHeightPx = vpHeight,
                            beforeContentPaddingPx = layoutInfo.beforeContentPadding.toFloat(),
                            firstRowTopPivotPx = firstRowTopPivotPx,
                        ),
                    )
                } else {
                    withFrameNanos { }
                    val retryLayout = listState.layoutInfo
                    val retryVp = (if (viewportHeightPx > 0) viewportHeightPx else (retryLayout.viewportEndOffset - retryLayout.viewportStartOffset)).toFloat()
                    val retryInfo = retryLayout.visibleItemsInfo.firstOrNull { it.index == lazyColumnIndex }
                    if (retryInfo != null) {
                        applyVerticalDelta(
                            computeCenteredShelfVerticalDelta(
                                shelfRowIndex = shelfRowIndex,
                                itemOffsetPx = retryInfo.offset.toFloat(),
                                itemSizePx = retryInfo.size.toFloat(),
                                viewportHeightPx = retryVp,
                                beforeContentPaddingPx = retryLayout.beforeContentPadding.toFloat(),
                                firstRowTopPivotPx = firstRowTopPivotPx,
                            ),
                        )
                    } else {
                        runCatching { listState.scrollToItem(lazyColumnIndex) }
                    }
                }
            }

            if (cardIndex >= 0) {
                val rowState = rowStates[rowKey] ?: return@remember
                val sameRowStep = scrollTracker.lastHorizontalRowKey == rowKey &&
                    scrollTracker.lastHorizontalCardIndex != cardIndex
                val elapsedMs = if (sameRowStep && scrollTracker.lastHorizontalMoveAtMs > 0L) {
                    nowMs - scrollTracker.lastHorizontalMoveAtMs
                } else {
                    Long.MAX_VALUE
                }
                scrollTracker.lastHorizontalRowKey = rowKey
                scrollTracker.lastHorizontalCardIndex = cardIndex
                scrollTracker.lastHorizontalMoveAtMs = nowMs
                val scrollMode = resolveHorizontalScrollMode(
                    keyRepeatCount = effectiveRepeat,
                    elapsedSinceLastMoveMs = elapsedMs,
                )

                horizontalScrollJobs[rowKey]?.cancel()
                horizontalScrollJobs[rowKey] = coroutineScope.launch {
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
                            slotStridePx = strideW,
                            defaultItemSizePx = cardW,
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
                                animationSpec = HomeSingleTapHorizontalScrollSpec,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEmptySetup) {
        HomeEmptySetupState(
            contentFocusRequester = contentFocusRequester,
            railFocusRequester = railFocusRequester,
            onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
            onOpenLiveTv = { onNavigateToRoute(NexTVRoute.LiveTv) },
        )
        return
    }

    val firstShelfDownTarget = shelfRows.firstOrNull()?.let(::resolveRowTargetRequester)
    val showQuickActionHint = focusedRowKey != null &&
        !isOverlayOpen &&
        !isRailFocused &&
        shelfRows.firstOrNull { it.rowKey == focusedRowKey }?.isVodOptionsRow() == true

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinematicGlass.ObsidianGround)
            .onSizeChanged { viewportHeightPx = it.height }
            .onFocusChanged { hasScreenFocus = it.hasFocus }
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (keyEvent.key) {
                    Key.DirectionRight, Key.DirectionLeft, Key.DirectionUp, Key.DirectionDown -> {
                        scrollTracker.lastNavRepeatCount = keyEvent.nativeKeyEvent.repeatCount
                        scrollTracker.lastNavEventAtMs = SystemClock.uptimeMillis()
                        false
                    }
                    else -> false
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = !isOverlayOpen },
        ) {
            CompositionLocalProvider(LocalBringIntoViewSpec provides HomeNoOpBringIntoViewSpec) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 0.dp, bottom = 160.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Item 0: Scrollable Auto-Cycling Blended Spotlight Hero (scrolls completely off-screen on DPAD_DOWN)
                    item(
                        key = HOME_HERO_KEY,
                        contentType = "home_spotlight_hero",
                    ) {
                        HomeSpotlightHeroCarousel(
                            spotlightItems = spotlightItems,
                            activeIndex = heroSlideIndex,
                            clearLogoUrl = activeHero?.let { uiState.heroClearLogos[it.key] },
                            hasTmdbKey = uiState.hasTmdbKey,
                            isTmdbLoading = uiState.isTmdbLoading,
                            tmdbError = uiState.tmdbError,
                            playRequester = heroPlayRequester,
                            infoRequester = heroInfoRequester,
                            dotsRequester = heroDotsRequester,
                            fallbackRequester = heroFallbackRequester,
                            contentFocusRequester = if (entryTarget == HomeFocusTarget.HeroPlay) {
                                contentFocusRequester
                            } else {
                                null
                            },
                            railFocusRequester = railFocusRequester,
                            downTarget = firstShelfDownTarget,
                            onHeroFocusChanged = { focusedNow ->
                                isHeroFocused = focusedNow
                                if (focusedNow) {
                                    focusedRowKey = null
                                    lastFocusedTarget = HomeFocusTarget.HeroPlay
                                    scrollToHeroTop()
                                }
                            },
                            onStepSlide = { delta ->
                                heroSlideIndex = nextHeroCarouselIndex(
                                    currentIndex = heroSlideIndex,
                                    itemCount = spotlightItems.size,
                                    delta = delta,
                                )
                            },
                            onPlayHero = { item -> viewModel.smartPlaySpotlight(item) },
                            onInfoHero = { item -> onOpenVodDetail(item.tmdbId, item.mediaType) },
                            onRetryTmdb = viewModel::retryTmdbFetch,
                            onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                            onOpenLiveTv = { onNavigateToRoute(NexTVRoute.LiveTv) },
                        )
                    }

                    // Items 1..N: Curated Theater Shelf Stack
                    itemsIndexed(
                        items = shelfRows,
                        key = { _, row -> row.rowKey },
                        contentType = { _, row -> row::class.simpleName ?: "home_shelf" },
                    ) { shelfRowIndex, row ->
                        val prevRowVisible = shelfRowIndex > 0 && shelfRows[shelfRowIndex - 1].rowKey in visibleListKeys
                        val nextRowVisible = shelfRowIndex < shelfRows.lastIndex && shelfRows[shelfRowIndex + 1].rowKey in visibleListKeys
                        val upTarget: FocusRequester? = when {
                            shelfRowIndex == 0 -> if (spotlightItems.isNotEmpty()) heroPlayRequester else heroFallbackRequester
                            prevRowVisible -> resolveRowTargetRequester(shelfRows[shelfRowIndex - 1])
                            else -> null
                        }
                        val downTarget: FocusRequester? = if (nextRowVisible) {
                            resolveRowTargetRequester(shelfRows[shelfRowIndex + 1])
                        } else {
                            null
                        }
                        val rowState = rowStates.getOrPut(row.rowKey) { LazyListState() }
                        val entryCardKey = (entryTarget as? HomeFocusTarget.Card)
                            ?.takeIf { it.rowKey == row.rowKey }
                            ?.itemKey

                        when (row) {
                            is HomeShelfRow.ContinueWatching -> {
                                HomeContinueWatchingRow(
                                    rowKey = row.rowKey,
                                    items = row.items,
                                    rowState = rowState,
                                    isRailFocused = isRailFocused,
                                    entryCardKey = entryCardKey,
                                    contentFocusRequester = contentFocusRequester,
                                    railFocusRequester = railFocusRequester,
                                    upTarget = upTarget,
                                    downTarget = downTarget,
                                    cardRequesterFor = { key ->
                                        cardRequesters.getOrPut(row.rowKey to key) { FocusRequester() }
                                    },
                                    onRowFocusChanged = { hasFocus ->
                                        if (hasFocus) focusedRowKey = row.rowKey
                                        else if (focusedRowKey == row.rowKey) focusedRowKey = null
                                    },
                                    onCardFocused = { cardIndex, item ->
                                        rowLastFocusedKey[row.rowKey] = item.mediaKey
                                        lastFocusedTarget = HomeFocusTarget.Card(row.rowKey, item.mediaKey)
                                        glideRowIntoView(row.rowKey, shelfRowIndex, cardIndex, cwWidthPx, cwStridePx)
                                    },
                                    onCardClick = viewModel::smartPlayContinueWatching,
                                    onQuickActions = { cardReq, item ->
                                        lastQuickActionRequester = cardReq
                                        quickActionTarget = VodQuickActionTarget(
                                            tmdbId = item.tmdbId?.toLong() ?: 0L,
                                            mediaType = item.mediaType,
                                            title = item.title,
                                            subtitle = item.subtitle,
                                            posterUrl = item.imageUrl,
                                            backdropUrl = item.backdropUrl ?: item.imageUrl,
                                            continueWatchingMediaKey = item.mediaKey,
                                            isResume = true,
                                            seasonNumber = item.seasonNumber,
                                            episodeNumber = item.episodeNumber,
                                        )
                                    },
                                )
                            }

                            is HomeShelfRow.QuickJumpLive -> {
                                HomeQuickJumpLiveRow(
                                    rowKey = row.rowKey,
                                    items = row.items,
                                    rowState = rowState,
                                    isRailFocused = isRailFocused,
                                    entryCardKey = entryCardKey,
                                    contentFocusRequester = contentFocusRequester,
                                    railFocusRequester = railFocusRequester,
                                    upTarget = upTarget,
                                    downTarget = downTarget,
                                    cardRequesterFor = { key ->
                                        cardRequesters.getOrPut(row.rowKey to key) { FocusRequester() }
                                    },
                                    onRowFocusChanged = { hasFocus ->
                                        if (hasFocus) focusedRowKey = row.rowKey
                                        else if (focusedRowKey == row.rowKey) focusedRowKey = null
                                    },
                                    onCardFocused = { cardIndex, itemKey ->
                                        rowLastFocusedKey[row.rowKey] = itemKey
                                        lastFocusedTarget = HomeFocusTarget.Card(row.rowKey, itemKey)
                                        glideRowIntoView(row.rowKey, shelfRowIndex, cardIndex, liveWidthPx, liveStridePx)
                                    },
                                    onCardClick = { card ->
                                        viewModel.recordLiveChannelLaunched(card.channel.id)
                                        onLaunchPlayback(card.playbackRequest)
                                    },
                                )
                            }

                            is HomeShelfRow.TopTen -> {
                                HomeTopTenRow(
                                    rowKey = row.rowKey,
                                    items = row.items,
                                    rowState = rowState,
                                    isRailFocused = isRailFocused,
                                    entryCardKey = entryCardKey,
                                    contentFocusRequester = contentFocusRequester,
                                    railFocusRequester = railFocusRequester,
                                    upTarget = upTarget,
                                    downTarget = downTarget,
                                    cardRequesterFor = { key ->
                                        cardRequesters.getOrPut(row.rowKey to key) { FocusRequester() }
                                    },
                                    onRowFocusChanged = { hasFocus ->
                                        if (hasFocus) focusedRowKey = row.rowKey
                                        else if (focusedRowKey == row.rowKey) focusedRowKey = null
                                    },
                                    onCardFocused = { cardIndex, itemKey ->
                                        rowLastFocusedKey[row.rowKey] = itemKey
                                        lastFocusedTarget = HomeFocusTarget.Card(row.rowKey, itemKey)
                                        glideRowIntoView(row.rowKey, shelfRowIndex, cardIndex, topTenWidthPx, topTenStridePx)
                                    },
                                    onCardClick = { item -> onOpenVodDetail(item.tmdbId, item.mediaType) },
                                    onQuickActions = { cardReq, item ->
                                        lastQuickActionRequester = cardReq
                                        quickActionTarget = item.toQuickActionTarget()
                                    },
                                )
                            }

                            is HomeShelfRow.NewEpisodes -> {
                                HomePosterShelfRow(
                                    rowKey = row.rowKey,
                                    title = "New Episodes",
                                    keyPrefix = "newep:",
                                    items = row.items,
                                    rowState = rowState,
                                    isRailFocused = isRailFocused,
                                    entryCardKey = entryCardKey,
                                    contentFocusRequester = contentFocusRequester,
                                    railFocusRequester = railFocusRequester,
                                    upTarget = upTarget,
                                    downTarget = downTarget,
                                    cardRequesterFor = { key ->
                                        cardRequesters.getOrPut(row.rowKey to key) { FocusRequester() }
                                    },
                                    onRowFocusChanged = { hasFocus ->
                                        if (hasFocus) focusedRowKey = row.rowKey
                                        else if (focusedRowKey == row.rowKey) focusedRowKey = null
                                    },
                                    onCardFocused = { cardIndex, itemKey ->
                                        rowLastFocusedKey[row.rowKey] = itemKey
                                        lastFocusedTarget = HomeFocusTarget.Card(row.rowKey, itemKey)
                                        glideRowIntoView(row.rowKey, shelfRowIndex, cardIndex, posterWidthPx, posterStridePx)
                                    },
                                    onCardClick = { item -> onOpenVodDetail(item.tmdbId, item.mediaType) },
                                    onQuickActions = { cardReq, item ->
                                        lastQuickActionRequester = cardReq
                                        quickActionTarget = item.toQuickActionTarget()
                                    },
                                )
                            }

                            is HomeShelfRow.BecauseYouWatched -> {
                                val byw = row.row
                                HomePosterShelfRow(
                                    rowKey = byw.rowKey,
                                    title = byw.headerTitle,
                                    keyPrefix = "${byw.rowKey}:",
                                    items = byw.items,
                                    rowState = rowState,
                                    isRailFocused = isRailFocused,
                                    entryCardKey = entryCardKey,
                                    contentFocusRequester = contentFocusRequester,
                                    railFocusRequester = railFocusRequester,
                                    upTarget = upTarget,
                                    downTarget = downTarget,
                                    cardRequesterFor = { key ->
                                        cardRequesters.getOrPut(byw.rowKey to key) { FocusRequester() }
                                    },
                                    onRowFocusChanged = { hasFocus ->
                                        if (hasFocus) focusedRowKey = byw.rowKey
                                        else if (focusedRowKey == byw.rowKey) focusedRowKey = null
                                    },
                                    onCardFocused = { cardIndex, itemKey ->
                                        rowLastFocusedKey[byw.rowKey] = itemKey
                                        lastFocusedTarget = HomeFocusTarget.Card(byw.rowKey, itemKey)
                                        glideRowIntoView(byw.rowKey, shelfRowIndex, cardIndex, posterWidthPx, posterStridePx)
                                    },
                                    onCardClick = { item -> onOpenVodDetail(item.tmdbId, item.mediaType) },
                                    onQuickActions = { cardReq, item ->
                                        lastQuickActionRequester = cardReq
                                        quickActionTarget = item.toQuickActionTarget()
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Subtle left-edge vignette beside slim 50.dp rail
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(56.dp)
                    .focusProperties { canFocus = false }
                    .background(
                        Brush.horizontalGradient(
                            0.00f to CinematicGlass.ObsidianGround.copy(alpha = 0.72f),
                            0.68f to CinematicGlass.ObsidianGround.copy(alpha = 0.20f),
                            1.00f to Color.Transparent,
                        ),
                    ),
            )
        }

        // Quiet low-contrast bottom-right quick-action hint matching Movies/Series
        if (showQuickActionHint) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = 14.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xB30D1015))
                    .border(1.dp, Color(0x1CFFFFFF), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .focusProperties { canFocus = false },
            ) {
                Text(
                    text = "Hold OK for options",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        letterSpacing = 0.2.sp,
                    ),
                    color = Color.White.copy(alpha = 0.56f),
                    maxLines = 1,
                )
            }
        }

        quickActionTarget?.let { target ->
            val watchedKey = when {
                target.continueWatchingMediaKey != null -> {
                    val coords = WatchTrackingKeys.parseEpisodeCoords(target.continueWatchingMediaKey)
                    if (coords != null) {
                        WatchTrackingKeys.episodeKey(coords.first, coords.second, coords.third)
                    } else {
                        WatchTrackingKeys.movieKey(target.tmdbId)
                    }
                }
                target.mediaType == "tv" -> WatchTrackingKeys.seriesKey(target.tmdbId)
                else -> WatchTrackingKeys.movieKey(target.tmdbId)
            }
            val isWatched = target.tmdbId > 0L && watchedKey in uiState.watchedKeys
            val isInWatchlist = target.tmdbId > 0L &&
                vodMediaKey(target.mediaType, target.tmdbId) in uiState.favoriteVodKeys
            val isEpisodeInWatchlist = target.tmdbId > 0L &&
                target.mediaType == "tv" &&
                target.seasonNumber != null &&
                target.episodeNumber != null &&
                vodEpisodeWatchlistKey(target.tmdbId, target.seasonNumber, target.episodeNumber) in uiState.favoriteVodKeys

            VodQuickActionsSheet(
                target = target,
                isWatched = isWatched,
                isInWatchlist = isInWatchlist,
                isEpisodeInWatchlist = isEpisodeInWatchlist,
                playNowLabel = if (target.continueWatchingMediaKey != null) "Resume" else "Play Now",
                detailsLabel = "Details",
                watchlistAddLabel = "+ Watchlist",
                onPlayBestSource = { viewModel.smartPlayQuickAction(target) },
                onChooseSource = {
                    if (target.tmdbId > 0L) {
                        viewModel.openPickerDetail(target.tmdbId, target.mediaType)
                    }
                },
                onOpenDetails = {
                    if (target.tmdbId > 0L) {
                        onOpenVodDetail(target.tmdbId, target.mediaType)
                    }
                },
                onToggleWatched = {
                    viewModel.toggleWatched(
                        tmdbId = target.tmdbId,
                        mediaType = target.mediaType,
                        continueWatchingMediaKey = target.continueWatchingMediaKey,
                    )
                },
                onToggleWatchlist = {
                    viewModel.toggleWatchlistByTarget(target)
                },
                onToggleEpisodeWatchlist = if (target.mediaType == "tv" &&
                    target.seasonNumber != null &&
                    target.episodeNumber != null
                ) {
                    { viewModel.toggleEpisodeWatchlistByTarget(target) }
                } else {
                    null
                },
                onRemoveFromContinueWatching = target.continueWatchingMediaKey?.let { key ->
                    {
                        if (uiState.continueWatchingItems.size <= 1) {
                            lastQuickActionRequester = null
                            lastFocusedTarget = null
                        }
                        viewModel.removeFromContinueWatching(key)
                    }
                },
                onDismiss = { quickActionTarget = null },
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

private fun HomeOnDemandItem.toQuickActionTarget(): VodQuickActionTarget = VodQuickActionTarget(
    tmdbId = tmdbId,
    mediaType = mediaType,
    title = title,
    subtitle = listOfNotNull(yearLabel, ratingLabel).joinToString(" • ").ifBlank { null },
    posterUrl = posterUrl,
    backdropUrl = backdropUrl,
    releaseYear = yearLabel,
    rawRating = rawRating,
    isResume = progressFraction > 0.01f,
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HomeSpotlightHeroCarousel(
    spotlightItems: List<HomeOnDemandItem>,
    activeIndex: Int,
    clearLogoUrl: String?,
    hasTmdbKey: Boolean,
    isTmdbLoading: Boolean,
    tmdbError: String?,
    playRequester: FocusRequester,
    infoRequester: FocusRequester,
    dotsRequester: FocusRequester,
    fallbackRequester: FocusRequester,
    contentFocusRequester: FocusRequester?,
    railFocusRequester: FocusRequester,
    downTarget: FocusRequester?,
    onHeroFocusChanged: (Boolean) -> Unit,
    onStepSlide: (Int) -> Unit,
    onPlayHero: (HomeOnDemandItem) -> Unit,
    onInfoHero: (HomeOnDemandItem) -> Unit,
    onRetryTmdb: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLiveTv: () -> Unit,
) {
    val safeIndex = if (spotlightItems.isNotEmpty()) activeIndex.coerceIn(0, spotlightItems.lastIndex) else 0
    val hero = spotlightItems.getOrNull(safeIndex)
    var isDotsFocused by remember { mutableStateOf(false) }

    val heroHeight = when {
        hero != null -> HOME_HERO_HEIGHT_DP.dp
        hasTmdbKey -> HOME_HERO_HEIGHT_DP.dp
        else -> 176.dp
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight)
            .onFocusChanged { onHeroFocusChanged(it.hasFocus) },
    ) {
        if (hero != null) {
            val backdropUrl = hero.backdropUrl ?: hero.posterUrl
            key(backdropUrl) {
                var backdropReady by remember(backdropUrl) { mutableStateOf(false) }
                val backdropAlpha by animateFloatAsState(
                    targetValue = if (backdropReady) 1f else 0f,
                    animationSpec = tween(durationMillis = 220, easing = CinematicGlass.SmoothDecelEasing),
                    label = "homeHeroBackdropAlpha",
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(CinematicGlass.ObsidianGround),
                ) {
                    val backdropRequest = rememberBrowseBackdropImageRequest(backdropUrl)
                    if (backdropRequest != null) {
                        AsyncImage(
                            model = backdropRequest,
                            contentDescription = hero.title,
                            contentScale = ContentScale.Crop,
                            filterQuality = FilterQuality.Medium,
                            alignment = Alignment.TopEnd,
                            onSuccess = { backdropReady = true },
                            onError = { backdropReady = false },
                            modifier = Modifier
                                .fillMaxWidth(0.84f)
                                .fillMaxHeight()
                                .align(Alignment.TopEnd)
                                .graphicsLayer { alpha = backdropAlpha },
                        )
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CinematicGlass.AmbientObsidianBackdrop),
            )
        }

        // Left horizontal obsidian scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.00f to CinematicGlass.ObsidianGround,
                        0.22f to CinematicGlass.ObsidianGround.copy(alpha = 0.96f),
                        0.42f to CinematicGlass.ObsidianGround.copy(alpha = 0.72f),
                        0.62f to CinematicGlass.ObsidianGround.copy(alpha = 0.24f),
                        0.82f to Color.Transparent,
                    ),
                ),
        )
        // Bottom vertical obsidian fade blending cleanly into Row 1
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.00f to CinematicGlass.ObsidianGround.copy(alpha = 0.30f),
                        0.22f to Color.Transparent,
                        0.58f to CinematicGlass.ObsidianGround.copy(alpha = 0.38f),
                        0.82f to CinematicGlass.ObsidianGround.copy(alpha = 0.84f),
                        1.00f to CinematicGlass.ObsidianGround,
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = VOD_HUB_CONTENT_START_DP.dp, end = 24.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when {
                hero != null -> {
                    Text(
                        text = "FEATURED  •  TRENDING NOW",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.5.sp,
                        ),
                        color = Color.White.copy(alpha = 0.62f),
                        maxLines = 1,
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.58f)
                            .height(54.dp),
                        contentAlignment = Alignment.BottomStart,
                    ) {
                        HomeSpotlightTitleOrClearLogo(
                            title = hero.title,
                            clearLogoUrl = clearLogoUrl,
                            maxLogoHeightDp = 50,
                            titleFontSizeSp = 28,
                        )
                    }

                    val metadataLine = formatHomeSpotlightMetadata(hero)
                    if (metadataLine.isNotBlank()) {
                        Text(
                            text = metadataLine,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 12.5.sp,
                                letterSpacing = 0.2.sp,
                            ),
                            color = Color(0xFFAAB0BC),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (hero.overview.isNotBlank()) {
                        Text(
                            text = hero.overview,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            ),
                            color = Color(0xDDF2F4F7),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 480.dp),
                        )
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CinematicPrimaryPillButton(
                                label = "Play",
                                icon = Icons.Rounded.PlayArrow,
                                height = 36.dp,
                                onClick = { onPlayHero(hero) },
                                modifier = Modifier
                                    .then(
                                        if (contentFocusRequester != null) {
                                            Modifier.focusRequester(contentFocusRequester)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .focusRequester(playRequester)
                                    .focusProperties {
                                        left = railFocusRequester
                                        right = infoRequester
                                        if (downTarget != null) down = downTarget
                                    },
                            )
                            CinematicGlassPillButton(
                                label = "Info",
                                leadingIcon = Icons.Rounded.Info,
                                height = 36.dp,
                                onClick = { onInfoHero(hero) },
                                modifier = Modifier
                                    .focusRequester(infoRequester)
                                    .focusProperties {
                                        left = playRequester
                                        if (spotlightItems.size > 1) right = dotsRequester
                                        if (downTarget != null) down = downTarget
                                    },
                            )
                        }

                        if (spotlightItems.size > 1) {
                            val dotsShape = RoundedCornerShape(12.dp)
                            Surface(
                                onClick = { onStepSlide(1) },
                                modifier = Modifier
                                    .focusRequester(dotsRequester)
                                    .focusProperties {
                                        left = infoRequester
                                        if (downTarget != null) down = downTarget
                                    }
                                    .onFocusChanged { isDotsFocused = it.isFocused }
                                    .onPreviewKeyEvent { keyEvent ->
                                        if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when (keyEvent.key) {
                                            Key.DirectionLeft -> {
                                                if (safeIndex > 0) {
                                                    onStepSlide(-1)
                                                    true
                                                } else {
                                                    false
                                                }
                                            }
                                            Key.DirectionRight -> {
                                                onStepSlide(1)
                                                true
                                            }
                                            else -> false
                                        }
                                    },
                                shape = ClickableSurfaceDefaults.shape(shape = dotsShape),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = Color(0x990D1015),
                                    contentColor = Color.White,
                                    focusedContainerColor = Color(0xCC1B1F27),
                                    focusedContentColor = Color.White,
                                ),
                                border = ClickableSurfaceDefaults.border(
                                    border = Border(
                                        border = BorderStroke(1.dp, Color(0x26FFFFFF)),
                                        shape = dotsShape,
                                    ),
                                    focusedBorder = Border(
                                        border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                                        shape = dotsShape,
                                    ),
                                ),
                                glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    spotlightItems.forEachIndexed { idx, _ ->
                                        val isActiveDot = idx == safeIndex
                                        Box(
                                            modifier = Modifier
                                                .width(if (isActiveDot) 18.dp else 6.dp)
                                                .height(6.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    when {
                                                        isActiveDot -> ObsidianSettingsTokens.SwitchAmber
                                                        isDotsFocused -> Color.White.copy(alpha = 0.56f)
                                                        else -> Color.White.copy(alpha = 0.34f)
                                                    },
                                                ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                hasTmdbKey && isTmdbLoading -> {
                    // Batch 7 cold-start invariant: calm obsidian placeholder while TMDB hydrates (never flash Live TV hero)
                    Text(
                        text = "VIGIL THEATER",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.5.sp,
                        ),
                        color = Color.White.copy(alpha = 0.45f),
                    )
                    Text(
                        text = "Curating Tonight's Lineup…",
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontSize = 26.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                    )
                }

                hasTmdbKey && tmdbError != null -> {
                    Text(
                        text = "TMDB FEED UNAVAILABLE",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            letterSpacing = 1.4.sp,
                        ),
                        color = Color.White.copy(alpha = 0.62f),
                    )
                    Text(
                        text = tmdbError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.80f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 520.dp),
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CinematicPrimaryPillButton(
                            label = "Retry",
                            icon = Icons.Rounded.Refresh,
                            height = 36.dp,
                            onClick = onRetryTmdb,
                            modifier = Modifier
                                .then(
                                    if (contentFocusRequester != null) {
                                        Modifier.focusRequester(contentFocusRequester)
                                    } else {
                                        Modifier
                                    },
                                )
                                .focusRequester(fallbackRequester)
                                .focusProperties {
                                    left = railFocusRequester
                                    if (downTarget != null) down = downTarget
                                },
                        )
                        CinematicGlassPillButton(
                            label = "Settings",
                            leadingIcon = Icons.Rounded.Settings,
                            height = 36.dp,
                            onClick = onOpenSettings,
                            modifier = Modifier.focusProperties {
                                if (downTarget != null) down = downTarget
                            },
                        )
                    }
                }

                else -> {
                    // IPTV-only user (no TMDB key): compact Vigil header above Quick-Jump Live Channels
                    Text(
                        text = "VIGIL  •  LIVE & ON-DEMAND",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.5.sp,
                        ),
                        color = Color.White.copy(alpha = 0.62f),
                    )
                    Text(
                        text = "Add a TMDB API key in Settings for curated spotlights and recommendations.",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = Color(0xCCEEF1F6),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CinematicPrimaryPillButton(
                            label = "Open Settings",
                            icon = Icons.Rounded.Settings,
                            height = 36.dp,
                            onClick = onOpenSettings,
                            modifier = Modifier
                                .then(
                                    if (contentFocusRequester != null) {
                                        Modifier.focusRequester(contentFocusRequester)
                                    } else {
                                        Modifier
                                    },
                                )
                                .focusRequester(fallbackRequester)
                                .focusProperties {
                                    left = railFocusRequester
                                    if (downTarget != null) down = downTarget
                                },
                        )
                        CinematicGlassPillButton(
                            label = "Live TV",
                            leadingIcon = Icons.Rounded.LiveTv,
                            height = 36.dp,
                            onClick = onOpenLiveTv,
                            modifier = Modifier.focusProperties {
                                if (downTarget != null) down = downTarget
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeSpotlightTitleOrClearLogo(
    title: String,
    clearLogoUrl: String?,
    maxLogoHeightDp: Int = 50,
    titleFontSizeSp: Int = 28,
) {
    var logoLoaded by remember(clearLogoUrl) { mutableStateOf(false) }
    var logoFailed by remember(clearLogoUrl) { mutableStateOf(false) }
    val logoRequest = rememberClearLogoImageRequest(clearLogoUrl)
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
                lineHeight = (titleFontSizeSp + 2).sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.8.sp,
            ),
            color = Color(0xFFF2F4F7),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 460.dp),
        )
    }
}

@Composable
private fun HomeContinueWatchingRow(
    rowKey: String,
    items: List<HomeContinueWatchingItem>,
    rowState: LazyListState,
    isRailFocused: Boolean,
    entryCardKey: String?,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    upTarget: FocusRequester?,
    downTarget: FocusRequester?,
    cardRequesterFor: (String) -> FocusRequester,
    onRowFocusChanged: (Boolean) -> Unit,
    onCardFocused: (Int, HomeContinueWatchingItem) -> Unit,
    onCardClick: (HomeContinueWatchingItem) -> Unit,
    onQuickActions: (FocusRequester, HomeContinueWatchingItem) -> Unit,
) {
    var isRowFocused by remember { mutableStateOf(false) }
    val isRowActive = isRowFocused && !isRailFocused

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { state ->
                if (isRowFocused != state.hasFocus) {
                    isRowFocused = state.hasFocus
                    onRowFocusChanged(state.hasFocus)
                }
            },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HomeShelfTitle(
            title = "Continue Watching",
            isRowActive = isRowActive,
        )
        LazyRow(
            state = rowState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                start = VOD_HUB_CONTENT_START_DP.dp,
                end = VOD_HUB_SHELF_END_PADDING_DP.dp,
                top = 6.dp,
                bottom = 8.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            itemsIndexed(
                items = items,
                key = { _, item -> item.mediaKey },
                contentType = { _, _ -> "home_cw_card" },
            ) { cardIndex, item ->
                val cardRequester = cardRequesterFor(item.mediaKey)
                val isEntry = entryCardKey == item.mediaKey
                ContinueWatchingLandscapeCard(
                    title = item.title,
                    caption = item.subtitle,
                    backdropUrl = item.backdropUrl ?: item.imageUrl,
                    clearLogoUrl = item.clearLogoUrl,
                    progressFraction = item.progressFraction,
                    newEpisodeCount = item.newEpisodeCount,
                    modifier = Modifier
                        .focusRequester(cardRequester)
                        .then(if (isEntry) Modifier.focusRequester(contentFocusRequester) else Modifier)
                        .focusProperties {
                            if (cardIndex == 0) left = railFocusRequester
                            if (upTarget != null) up = upTarget
                            if (downTarget != null) down = downTarget
                        }
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) onCardFocused(cardIndex, item)
                        },
                    onClick = { onCardClick(item) },
                    onQuickActions = { onQuickActions(cardRequester, item) },
                )
            }
        }
    }
}

@Composable
private fun HomeQuickJumpLiveRow(
    rowKey: String,
    items: List<HomeLiveChannelCard>,
    rowState: LazyListState,
    isRailFocused: Boolean,
    entryCardKey: String?,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    upTarget: FocusRequester?,
    downTarget: FocusRequester?,
    cardRequesterFor: (String) -> FocusRequester,
    onRowFocusChanged: (Boolean) -> Unit,
    onCardFocused: (Int, String) -> Unit,
    onCardClick: (HomeLiveChannelCard) -> Unit,
) {
    var isRowFocused by remember { mutableStateOf(false) }
    val isRowActive = isRowFocused && !isRailFocused

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { state ->
                if (isRowFocused != state.hasFocus) {
                    isRowFocused = state.hasFocus
                    onRowFocusChanged(state.hasFocus)
                }
            },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HomeShelfTitle(
            title = "Quick-Jump Live Channels",
            isRowActive = isRowActive,
        )
        LazyRow(
            state = rowState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                start = VOD_HUB_CONTENT_START_DP.dp,
                end = VOD_HUB_SHELF_END_PADDING_DP.dp,
                top = 6.dp,
                bottom = 8.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(HOME_LIVE_CARD_SPACING_DP.dp),
        ) {
            itemsIndexed(
                items = items,
                key = { _, card -> "ch:${card.channel.id}" },
                contentType = { _, _ -> "home_live_card" },
            ) { cardIndex, card ->
                val itemKey = "ch:${card.channel.id}"
                val cardRequester = cardRequesterFor(itemKey)
                val isEntry = entryCardKey == itemKey
                HomeQuickJumpLiveCard(
                    item = card,
                    modifier = Modifier
                        .focusRequester(cardRequester)
                        .then(if (isEntry) Modifier.focusRequester(contentFocusRequester) else Modifier)
                        .focusProperties {
                            if (cardIndex == 0) left = railFocusRequester
                            if (upTarget != null) up = upTarget
                            if (downTarget != null) down = downTarget
                        }
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) onCardFocused(cardIndex, itemKey)
                        },
                    onClick = { onCardClick(card) },
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HomeQuickJumpLiveCard(
    item: HomeLiveChannelCard,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = modifier
            .size(width = HOME_LIVE_CARD_WIDTH_DP.dp, height = HOME_LIVE_CARD_HEIGHT_DP.dp)
            .appleTvFocusBloom(
                isFocused = isFocused,
                cornerRadius = 10.dp,
                focusedScale = 1.0f,
                maxAlpha = 0.24f,
                spread = 9.dp,
                durationMillis = 120,
            )
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = CinematicGlass.CardShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = CinematicGlass.GlassButtonFill,
            contentColor = Color(0xFFF2F4F7),
            focusedContainerColor = Color(0xE6181B22),
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    CinematicGlass.PillBorderWidth,
                    CinematicGlass.TopLitGlassBorderBrush,
                ),
                shape = CinematicGlass.CardShape,
            ),
            focusedBorder = Border(
                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                shape = CinematicGlass.CardShape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NexTVAsyncImage(
                    url = item.channel.logoUrl,
                    contentDescription = item.channel.effectiveName,
                    fallbackIcon = Icons.Rounded.LiveTv,
                    fallbackLabel = item.channel.effectiveName,
                    filterQuality = FilterQuality.Medium,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(7.dp)),
                )
                Text(
                    text = item.channel.effectiveName,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(ObsidianSettingsTokens.SwitchAmber),
                    )
                    Text(
                        text = "LIVE",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                        ),
                        color = ObsidianSettingsTokens.SwitchAmber,
                        maxLines = 1,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = item.programTitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = if (isFocused) Color(0xFFE5E9F0) else CinematicGlass.MutedMeta,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f)),
                ) {
                    val clamped = if (item.hasGuideData) item.progressFraction.coerceIn(0.02f, 1f) else 0f
                    if (clamped > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(clamped)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(ObsidianSettingsTokens.SwitchAmber),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeTopTenRow(
    rowKey: String,
    items: List<HomeOnDemandItem>,
    rowState: LazyListState,
    isRailFocused: Boolean,
    entryCardKey: String?,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    upTarget: FocusRequester?,
    downTarget: FocusRequester?,
    cardRequesterFor: (String) -> FocusRequester,
    onRowFocusChanged: (Boolean) -> Unit,
    onCardFocused: (Int, String) -> Unit,
    onCardClick: (HomeOnDemandItem) -> Unit,
    onQuickActions: (FocusRequester, HomeOnDemandItem) -> Unit,
) {
    var isRowFocused by remember { mutableStateOf(false) }
    val isRowActive = isRowFocused && !isRailFocused

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { state ->
                if (isRowFocused != state.hasFocus) {
                    isRowFocused = state.hasFocus
                    onRowFocusChanged(state.hasFocus)
                }
            },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HomeShelfTitle(
            title = "Top 10 Right Now",
            isRowActive = isRowActive,
        )
        LazyRow(
            state = rowState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                start = VOD_HUB_CONTENT_START_DP.dp,
                end = VOD_HUB_SHELF_END_PADDING_DP.dp,
                top = 6.dp,
                bottom = 8.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(HOME_TOP_TEN_SPACING_DP.dp),
        ) {
            itemsIndexed(
                items = items,
                key = { _, item -> "top10:${item.key}" },
                contentType = { _, _ -> "home_top10_card" },
            ) { cardIndex, item ->
                val itemKey = "top10:${item.key}"
                val cardRequester = cardRequesterFor(itemKey)
                val isEntry = entryCardKey == itemKey
                HomeTopTenPosterCard(
                    rank = cardIndex + 1,
                    item = item,
                    unfocusedVeilAlpha = if (isRowActive) 0f else 0.16f,
                    modifier = Modifier
                        .focusRequester(cardRequester)
                        .then(if (isEntry) Modifier.focusRequester(contentFocusRequester) else Modifier)
                        .focusProperties {
                            if (cardIndex == 0) left = railFocusRequester
                            if (upTarget != null) up = upTarget
                            if (downTarget != null) down = downTarget
                        }
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) onCardFocused(cardIndex, itemKey)
                        },
                    onClick = { onCardClick(item) },
                    onQuickActions = { onQuickActions(cardRequester, item) },
                )
            }
        }
    }
}

@Composable
private fun HomeTopTenPosterCard(
    rank: Int,
    item: HomeOnDemandItem,
    unfocusedVeilAlpha: Float,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onQuickActions: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val leadingOffsetDp = if (rank >= 10) 54.dp else 38.dp
    val totalWidthDp = leadingOffsetDp + VOD_POSTER_CARD_WIDTH_DP.dp

    Box(
        modifier = Modifier
            .width(totalWidthDp)
            .height(VOD_POSTER_CARD_HEIGHT_DP.dp),
    ) {
        Text(
            text = rank.toString(),
            style = MaterialTheme.typography.displayLarge.copy(
                fontSize = 76.sp,
                lineHeight = 76.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-3).sp,
            ),
            color = if (isFocused) {
                Color.White.copy(alpha = 0.88f)
            } else {
                Color.White.copy(alpha = 0.30f)
            },
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(bottom = 0.dp)
                .zIndex(0f),
        )

        CinematicPosterCard(
            title = item.title,
            posterUrl = item.posterUrl,
            fallbackIcon = if (item.mediaType == "tv") Icons.Rounded.Tv else Icons.Rounded.Movie,
            isWatched = item.isWatched,
            newEpisodeCount = item.newEpisodeCount,
            progressFraction = item.progressFraction,
            unfocusedVeilAlpha = unfocusedVeilAlpha,
            modifier = modifier
                .align(Alignment.CenterEnd)
                .size(width = VOD_POSTER_CARD_WIDTH_DP.dp, height = VOD_POSTER_CARD_HEIGHT_DP.dp)
                .zIndex(1f)
                .onFocusChanged { isFocused = it.isFocused }
                .tvLongPressAndMenu(onTrigger = onQuickActions),
            onClick = onClick,
        )
    }
}

@Composable
private fun HomePosterShelfRow(
    rowKey: String,
    title: String,
    keyPrefix: String,
    items: List<HomeOnDemandItem>,
    rowState: LazyListState,
    isRailFocused: Boolean,
    entryCardKey: String?,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    upTarget: FocusRequester?,
    downTarget: FocusRequester?,
    cardRequesterFor: (String) -> FocusRequester,
    onRowFocusChanged: (Boolean) -> Unit,
    onCardFocused: (Int, String) -> Unit,
    onCardClick: (HomeOnDemandItem) -> Unit,
    onQuickActions: (FocusRequester, HomeOnDemandItem) -> Unit,
) {
    var isRowFocused by remember { mutableStateOf(false) }
    val isRowActive = isRowFocused && !isRailFocused

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { state ->
                if (isRowFocused != state.hasFocus) {
                    isRowFocused = state.hasFocus
                    onRowFocusChanged(state.hasFocus)
                }
            },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HomeShelfTitle(
            title = title,
            isRowActive = isRowActive,
        )
        LazyRow(
            state = rowState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                start = VOD_HUB_CONTENT_START_DP.dp,
                end = VOD_HUB_SHELF_END_PADDING_DP.dp,
                top = 6.dp,
                bottom = 8.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(VOD_POSTER_CARD_SPACING_DP.dp),
        ) {
            itemsIndexed(
                items = items,
                key = { _, item -> "$keyPrefix${item.key}" },
                contentType = { _, _ -> "home_poster_card" },
            ) { cardIndex, item ->
                val itemKey = "$keyPrefix${item.key}"
                val cardRequester = cardRequesterFor(itemKey)
                val isEntry = entryCardKey == itemKey
                CinematicPosterCard(
                    title = item.title,
                    posterUrl = item.posterUrl,
                    fallbackIcon = if (item.mediaType == "tv") Icons.Rounded.Tv else Icons.Rounded.Movie,
                    isWatched = item.isWatched,
                    newEpisodeCount = item.newEpisodeCount,
                    progressFraction = item.progressFraction,
                    unfocusedVeilAlpha = if (isRowActive) 0f else 0.16f,
                    modifier = Modifier
                        .size(width = VOD_POSTER_CARD_WIDTH_DP.dp, height = VOD_POSTER_CARD_HEIGHT_DP.dp)
                        .focusRequester(cardRequester)
                        .then(if (isEntry) Modifier.focusRequester(contentFocusRequester) else Modifier)
                        .focusProperties {
                            if (cardIndex == 0) left = railFocusRequester
                            if (upTarget != null) up = upTarget
                            if (downTarget != null) down = downTarget
                        }
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) onCardFocused(cardIndex, itemKey)
                        }
                        .tvLongPressAndMenu(
                            onTrigger = { onQuickActions(cardRequester, item) },
                        ),
                    onClick = { onCardClick(item) },
                )
            }
        }
    }
}

@Composable
private fun HomeShelfTitle(
    title: String,
    isRowActive: Boolean,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.1.sp,
        ),
        color = Color(0xFFF2F4F7).copy(alpha = if (isRowActive) 1.0f else 0.78f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = VOD_HUB_CONTENT_START_DP.dp, end = 24.dp),
    )
}

@Composable
private fun HomeEmptySetupState(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
    onOpenLiveTv: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinematicGlass.AmbientObsidianBackdrop)
            .padding(start = VOD_HUB_CONTENT_START_DP.dp, end = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(520.dp)
                .clip(CinematicGlass.DialogShape)
                .background(CinematicGlass.GlassDrawerFill)
                .border(1.dp, Color(0x26FFFFFF), CinematicGlass.DialogShape)
                .padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "VIGIL",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    letterSpacing = 2.0.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = ObsidianSettingsTokens.SwitchAmber,
            )
            Text(
                text = "Bring Your Own Sources",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color(0xFFF2F4F7),
            )
            Text(
                text = "Connect your TMDB API key, Real-Debrid token, Stremio add-ons, or IPTV playlists in Settings to populate your curated home theater.",
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                color = CinematicGlass.MutedMeta,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CinematicPrimaryPillButton(
                    label = "Set Up Sources",
                    icon = Icons.Rounded.Settings,
                    height = 38.dp,
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .focusRequester(contentFocusRequester)
                        .focusProperties { left = railFocusRequester },
                )
                CinematicGlassPillButton(
                    label = "Live TV",
                    leadingIcon = Icons.Rounded.LiveTv,
                    height = 38.dp,
                    onClick = onOpenLiveTv,
                )
            }
        }
    }
}

private const val HOME_HERO_KEY = "home_spotlight_hero"

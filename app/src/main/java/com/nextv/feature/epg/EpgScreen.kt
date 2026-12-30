package com.nextv.feature.epg

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.ContentFrame
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.data.iptv.XmltvChannelEntry
import com.nextv.feature.livetv.ChannelAlphaIndex
import com.nextv.feature.livetv.ChannelAlphaIndexer
import com.nextv.feature.livetv.LiveTvSortOption
import com.nextv.feature.livetv.LiveTvUiState
import com.nextv.player.LivePiPState
import com.nextv.player.PlaybackRequest
import com.nextv.ui.components.AssignEpgGuideDialog
import com.nextv.ui.components.ChannelQuickActionTarget
import com.nextv.ui.components.ChannelQuickActionsSheet
import com.nextv.ui.components.LocalIsPlayerOverlayActive
import com.nextv.ui.components.LocalTopStatusBarEndClearance
import com.nextv.ui.components.MinimalFilterMenuOption
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.components.ObsidianBrowseHeaderBar
import com.nextv.ui.components.ObsidianCenterToast
import com.nextv.ui.components.ObsidianFilterDrawer
import com.nextv.ui.components.ObsidianInlineSearchOverlay
import com.nextv.ui.components.SettingsHairlineActionRow
import com.nextv.ui.components.SettingsHairlineSelectRow
import com.nextv.ui.components.SettingsHairlineToggleRow
import com.nextv.ui.components.TopStatusBarLayout
import com.nextv.ui.components.tvLongPressAndMenu
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.CinematicPrimaryPillButton
import com.nextv.ui.theme.appleTvFocusBloom
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val PinnedChannelColumnWidth = 176.dp
private val EpgRowHeight = 62.dp
private val TimeRulerHeight = 32.dp
private val EpgPipHeaderHeight = 146.dp
private val EpgPipPreviewWidth = 260.dp

/**
 * Pure-Kotlin helper governing the EPG header `A–Z` jump picker overlay.
 * Reuses [ChannelAlphaIndex] so unpopulated/blank buckets are strict no-ops.
 */
object EpgAzPickerPolicy {
    fun selectBucket(
        alphaIndex: ChannelAlphaIndex,
        bucketLabel: String,
    ): Int? = alphaIndex.findIndexForBucket(bucketLabel)

    fun initialFocusBucketLabel(
        alphaIndex: ChannelAlphaIndex,
        activeBucket: String?,
    ): String? {
        if (!activeBucket.isNullOrBlank() && alphaIndex.findIndexForBucket(activeBucket) != null) {
            return activeBucket.trim().uppercase()
        }
        return alphaIndex.enabledBuckets.firstOrNull()?.label
    }
}

/**
 * Neutral obsidian glass palette aligned 1:1 with Fast Guide (`CinematicChannelDrawer`,
 * `ChannelGlassRow`, and `CinematicGlassTokens`).
 */
private object EpgObsidianPalette {
    val Ground = Color(0xFF08090C)
    val Panel = Color(0xFF101216)
    val PanelElevated = Color(0xFF181B21)
    val PanelRecessed = Color(0xFF0B0D10)
    val PanelPast = Color(0xFF0D0F13)
    val CellLive = Color(0xFF15181D)
    val CellFocused = Color(0xFF1F2228)
    val LogoContainer = Color(0x14FFFFFF)
    val Hairline = Color(0x1FFFFFFF)
    val HairlineSubtle = Color(0x16FFFFFF)
    val HairlineSelected = Color(0x4DFFFFFF)
    val HairlineLive = Color(0x38FFFFFF)
    val FocusRim = Color.White
    val AmberAccent = Color(0xFFE5A93C)
    val TextPrimary = Color(0xFFF2F4F7)
    val TextSecondary = Color(0xBDF2F4F7)
    val TextMuted = Color(0x8AF2F4F7)
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun EpgScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
    onNavigateBack: () -> Unit = {},
    onLaunchPlayback: (PlaybackRequest) -> Unit,
    viewModel: EpgViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val livePiPState by viewModel.livePiPState.collectAsStateWithLifecycle()
    val livePiPPlayer by viewModel.livePiPPlayer.collectAsStateWithLifecycle()
    val isPlayerOverlayActive = LocalIsPlayerOverlayActive.current

    if (uiState.totalUnfilteredChannelCount == 0) {
        BackHandler(enabled = !isPlayerOverlayActive) { onNavigateBack() }
        EpgEmptyState(
            contentFocusRequester = contentFocusRequester,
            railFocusRequester = railFocusRequester,
            onConfigure = onOpenSettings,
        )
        return
    }

    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val lazyListState = rememberLazyListState()
    val cellFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val horizontalScrollPx = remember { Animatable(0f) }

    var isFilterDrawerOpen by remember { mutableStateOf(false) }
    var wasFilterDrawerOpen by remember { mutableStateOf(false) }
    var isSearchOverlayOpen by remember { mutableStateOf(false) }
    var wasSearchOverlayOpen by remember { mutableStateOf(false) }
    var isAzPickerOpen by remember { mutableStateOf(false) }
    var wasAzPickerOpen by remember { mutableStateOf(false) }
    var azDismissedBySelection by remember { mutableStateOf(false) }
    var drawerRestoreTarget by remember { mutableStateOf<FocusRequester?>(null) }
    var focusedGridRowForActions by remember { mutableStateOf<EpgChannelRow?>(null) }
    var focusedGridCellKey by remember { mutableStateOf<String?>(null) }
    var channelQuickActionTarget by remember { mutableStateOf<ChannelQuickActionTarget?>(null) }
    var lastChannelActionCellKey by remember { mutableStateOf<String?>(null) }
    var wasChannelActionOpen by remember { mutableStateOf(false) }
    var assignEpgTarget by remember { mutableStateOf<ChannelEntity?>(null) }
    var assignEpgEntries by remember { mutableStateOf<List<XmltvChannelEntry>>(emptyList()) }
    var wasAssignEpgOpen by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var pendingRemovalFocus by remember { mutableStateOf<Triple<Long, String?, Boolean>?>(null) }

    val azButtonRequester = remember { FocusRequester() }
    val filterButtonRequester = remember { FocusRequester() }
    val searchButtonRequester = remember { FocusRequester() }
    val clearFiltersRequester = remember { FocusRequester() }
    val pipPreviewRequester = remember { FocusRequester() }
    val launchLiveFullscreen: (PlaybackRequest.LiveChannel) -> Unit = { request ->
        val prepared = viewModel.prepareFullscreenExpansion(request)
        onLaunchPlayback(prepared)
    }
    val isPipVisible = livePiPState.isEpgPipActive
    val statusBarEndClearance = LocalTopStatusBarEndClearance.current
    val headerEndPadding = TopStatusBarLayout.headerEndPaddingDp(
        clearanceDp = statusBarEndClearance,
        parentEndPaddingDp = 20.dp,
    )
    val channelNames = remember(uiState.rows) { uiState.rows.map { it.channel.effectiveName } }
    val alphaIndex = remember(channelNames) { ChannelAlphaIndexer.buildIndex(channelNames) }
    val hasAlphaBuckets = alphaIndex.enabledBuckets.isNotEmpty()
    val activeAlphaBucket by remember(lazyListState, channelNames) {
        derivedStateOf {
            ChannelAlphaIndexer.activeBucketForIndex(
                channelNames = channelNames,
                index = lazyListState.firstVisibleItemIndex,
            )
        }
    }

    LaunchedEffect(toastMessage) {
        if (!toastMessage.isNullOrBlank()) {
            delay(2_400L)
            toastMessage = null
        }
    }

    LaunchedEffect(isFilterDrawerOpen) {
        if (wasFilterDrawerOpen && !isFilterDrawerOpen) {
            val target = drawerRestoreTarget ?: filterButtonRequester
            for (attempt in 0 until 4) {
                withFrameNanos { }
                if (runCatching { target.requestFocus() }.getOrElse { false }) break
            }
        }
        wasFilterDrawerOpen = isFilterDrawerOpen
    }

    LaunchedEffect(isSearchOverlayOpen) {
        if (wasSearchOverlayOpen && !isSearchOverlayOpen) {
            for (attempt in 0 until 4) {
                withFrameNanos { }
                if (runCatching { searchButtonRequester.requestFocus() }.getOrElse { false }) break
            }
        }
        wasSearchOverlayOpen = isSearchOverlayOpen
    }

    LaunchedEffect(isAzPickerOpen) {
        if (wasAzPickerOpen && !isAzPickerOpen && !azDismissedBySelection) {
            for (attempt in 0 until 4) {
                withFrameNanos { }
                if (runCatching { azButtonRequester.requestFocus() }.getOrElse { false }) break
            }
        }
        wasAzPickerOpen = isAzPickerOpen
    }

    var viewportWidthPx by remember { mutableIntStateOf(0) }
    var preserveNextAnchor by remember { mutableStateOf(false) }
    var pendingVerticalFocusKey by remember { mutableStateOf<String?>(null) }

    val hasActiveFilter = !uiState.filterState.isDefault
    val hasActiveSearch = uiState.searchQuery.isNotBlank()
    val hasAnyFilterOrSearch = hasActiveFilter || hasActiveSearch
    val activeProfileName = remember(uiState.profileOptions, uiState.filterState.profileId) {
        uiState.profileOptions.firstOrNull { it.id == uiState.filterState.profileId }?.name
    }
    val categoriesForActiveProfile = remember(uiState.filterState.profileId, uiState.rows.size) {
        viewModel.getCategoriesForProfile(uiState.filterState.profileId)
    }
    val activeCategoryName = remember(categoriesForActiveProfile, uiState.filterState.categoryId) {
        categoriesForActiveProfile.firstOrNull { it.id == uiState.filterState.categoryId }?.name ?: "All"
    }
    val activeFilterChips = remember(uiState.filterState, activeProfileName, activeCategoryName, uiState.searchQuery) {
        buildList {
            if (uiState.filterState.profileId != null && !activeProfileName.isNullOrBlank()) {
                add(activeProfileName)
            }
            if (uiState.filterState.categoryId != LiveTvUiState.ALL_CATEGORY_ID) {
                add(activeCategoryName)
            }
            if (uiState.filterState.favoritesOnly) add("Favorites")
            if (uiState.filterState.hasLiveEpgOnly) add("Live EPG")
            if (uiState.filterState.sortOption != LiveTvSortOption.CHANNEL_NUMBER) {
                add(uiState.filterState.sortOption.label)
            }
            val cleanQuery = uiState.searchQuery.trim()
            if (cleanQuery.isNotEmpty()) add("\"$cleanQuery\"")
        }
    }

    val timeline = uiState.timeline
    val totalTimelineWidthPx = with(density) { timeline.totalWidthDp.dp.toPx() }
    val edgePaddingPx = with(density) { 28.dp.toPx() }
    val slotWidthDp = (timeline.dpPerMinute * 30f).dp

    val ensureCellVisible: (EpgProgramCell) -> Unit = { cell ->
        if (viewportWidthPx > 0) {
            val startPx = with(density) { cell.startOffsetDp.dp.toPx() }
            val endPx = startPx + with(density) { cell.widthDp.dp.toPx() }
            val maxScroll = maxOf(0f, totalTimelineWidthPx - viewportWidthPx.toFloat())
            val current = horizontalScrollPx.value
            val desired = when {
                startPx - edgePaddingPx < current -> startPx - edgePaddingPx
                endPx + edgePaddingPx > current + viewportWidthPx -> endPx + edgePaddingPx - viewportWidthPx
                else -> current
            }.coerceIn(0f, maxScroll)

            if (kotlin.math.abs(desired - current) > 1f) {
                coroutineScope.launch {
                    horizontalScrollPx.animateTo(desired, animationSpec = tween(durationMillis = 160))
                }
            }
        }
    }

    val initialEntryKey = remember(uiState.rows) {
        val firstRow = uiState.rows.firstOrNull() ?: return@remember null
        val bestIdx = EpgGridBuilder.findBestCellIndexForAnchor(firstRow.cells, timeline.nowMs)
        firstRow.cells.getOrNull(bestIdx)?.cellKey
    }
    val visibleEntryCellKey by remember(lazyListState, uiState.rows, initialEntryKey, timeline.nowMs) {
        derivedStateOf {
            val firstVisibleRowId = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull()?.key as? Long
            val row = uiState.rows.firstOrNull { it.channel.id == firstVisibleRowId }
                ?: uiState.rows.firstOrNull()
                ?: return@derivedStateOf initialEntryKey
            val bestIdx = EpgGridBuilder.findBestCellIndexForAnchor(row.cells, timeline.nowMs)
            row.cells.getOrNull(bestIdx)?.cellKey ?: initialEntryKey
        }
    }

    val isInWindowOverlayOpen = isFilterDrawerOpen || isSearchOverlayOpen || isAzPickerOpen
    val isAnyOverlayOpen = isInWindowOverlayOpen ||
        channelQuickActionTarget != null ||
        assignEpgTarget != null

    BackHandler(enabled = !isPlayerOverlayActive && !isAnyOverlayOpen && uiState.futureNotice == null) {
        onNavigateBack()
    }

    LaunchedEffect(channelQuickActionTarget, assignEpgTarget, pendingRemovalFocus) {
        val quickOpen = channelQuickActionTarget != null
        val assignOpen = assignEpgTarget != null
        if ((wasChannelActionOpen || wasAssignEpgOpen) && !quickOpen && !assignOpen && pendingRemovalFocus == null) {
            delay(60L)
            withFrameNanos { }
            val candidates = listOfNotNull(
                lastChannelActionCellKey?.let { cellFocusRequesters[it] },
                visibleEntryCellKey?.let { cellFocusRequesters[it] },
                filterButtonRequester,
            )
            for (target in candidates) {
                if (runCatching { target.requestFocus() }.getOrElse { false }) break
            }
        }
        wasChannelActionOpen = quickOpen
        wasAssignEpgOpen = assignOpen
    }

    LaunchedEffect(uiState.rows, pendingRemovalFocus, isAnyOverlayOpen) {
        val pending = pendingRemovalFocus ?: return@LaunchedEffect
        if (isAnyOverlayOpen) return@LaunchedEffect
        val (removedId, survivingCellKey, fallbackToHeader) = pending
        if (uiState.rows.any { it.channel.id == removedId }) return@LaunchedEffect
        pendingRemovalFocus = null
        val target = when {
            !fallbackToHeader && survivingCellKey != null ->
                cellFocusRequesters[survivingCellKey] ?: filterButtonRequester
            uiState.rows.isEmpty() && hasAnyFilterOrSearch -> clearFiltersRequester
            else -> filterButtonRequester
        }
        withFrameNanos { }
        runCatching { target.requestFocus() }
        delay(80L)
        withFrameNanos { }
        if (!fallbackToHeader && survivingCellKey != null && focusedGridCellKey != survivingCellKey) {
            val retryTarget = cellFocusRequesters[survivingCellKey] ?: filterButtonRequester
            runCatching { retryTarget.requestFocus() }
        }
    }

    val openRowQuickActions: (EpgChannelRow, EpgProgramCell?) -> Unit = { row, cell ->
        lastChannelActionCellKey = cell?.cellKey ?: focusedGridCellKey
        channelQuickActionTarget = ChannelQuickActionTarget(
            channel = row.channel,
            playbackRequest = PlaybackRequest.LiveChannel(
                channelId = row.channel.id,
                streamUrl = row.channel.streamUrl,
                channelName = row.channel.effectiveName,
                logoUrl = row.channel.logoUrl,
                currentProgramTitle = cell?.title?.takeUnless { cell.isPlaceholder },
                categoryId = row.channel.categoryId,
                channelIdsOrder = uiState.rows.map { it.channel.id },
            ),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(EpgObsidianPalette.Ground)
            .onPreviewKeyEvent { keyEvent ->
                if (!isAnyOverlayOpen && keyEvent.type == KeyEventType.KeyDown) {
                    when (keyEvent.key) {
                        Key.Search -> {
                            isSearchOverlayOpen = true
                            true
                        }
                        Key.Menu -> {
                            val activeRow = focusedGridRowForActions
                            if (activeRow != null) {
                                val activeCell = activeRow.cells.firstOrNull { it.cellKey == focusedGridCellKey }
                                    ?: activeRow.cells.firstOrNull()
                                openRowQuickActions(activeRow, activeCell)
                            } else {
                                drawerRestoreTarget = filterButtonRequester
                                isFilterDrawerOpen = true
                            }
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = !isInWindowOverlayOpen }
                .padding(horizontal = 20.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ObsidianBrowseHeaderBar(
                title = "TV Guide",
                activeFilterChips = activeFilterChips,
                hasActiveFilter = hasActiveFilter,
                hasActiveSearch = hasActiveSearch,
                filterFocusRequester = filterButtonRequester,
                searchFocusRequester = searchButtonRequester,
                leftFocusRequester = railFocusRequester,
                azFocusRequester = if (hasAlphaBuckets) azButtonRequester else null,
                rightFocusRequester = null,
                downFocusRequester = when {
                    isPipVisible -> pipPreviewRequester
                    uiState.rows.isEmpty() -> clearFiltersRequester
                    else -> initialEntryKey?.let { cellFocusRequesters[it] }
                },
                onOpenAzJump = if (hasAlphaBuckets) {
                    {
                        azDismissedBySelection = false
                        isAzPickerOpen = true
                    }
                } else {
                    null
                },
                onOpenFilter = {
                    drawerRestoreTarget = filterButtonRequester
                    isFilterDrawerOpen = true
                },
                onOpenSearch = { isSearchOverlayOpen = true },
                modifier = Modifier.padding(end = headerEndPadding),
            )

            if (uiState.rows.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(EpgObsidianPalette.Panel)
                        .border(CinematicGlass.TopLitGlassStrokeWidth, EpgObsidianPalette.Hairline, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Text(
                            text = "No matching channels",
                            style = MaterialTheme.typography.titleMedium,
                            color = EpgObsidianPalette.TextPrimary,
                        )
                        Text(
                            text = "Adjust your search query or filter selections to display guide listings.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = EpgObsidianPalette.TextSecondary,
                        )
                        CinematicPrimaryPillButton(
                            label = "Clear Filters",
                            icon = Icons.Rounded.RestartAlt,
                            onClick = viewModel::resetFilters,
                            height = 38.dp,
                            modifier = Modifier
                                .focusRequester(clearFiltersRequester)
                                .focusRequester(contentFocusRequester)
                                .focusProperties {
                                    left = railFocusRequester
                                    up = filterButtonRequester
                                },
                        )
                    }
                }
            } else {
                val topRowEntryRequester = initialEntryKey?.let { cellFocusRequesters[it] } ?: filterButtonRequester
                if (isPipVisible) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(EpgPipHeaderHeight),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EpgLivePiPCard(
                            pipState = livePiPState,
                            player = livePiPPlayer,
                            previewRequester = pipPreviewRequester,
                            leftRequester = railFocusRequester,
                            upRequester = if (hasAlphaBuckets) azButtonRequester else filterButtonRequester,
                            downRequester = topRowEntryRequester,
                            onFullscreen = {
                                livePiPState.activeRequest?.let(launchLiveFullscreen)
                            },
                        )
                        EpgDetailHeader(
                            channel = uiState.focusedChannel,
                            cell = uiState.focusedCell,
                            nowMs = timeline.nowMs,
                            futureNotice = uiState.futureNotice,
                            headerHeight = EpgPipHeaderHeight,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    EpgDetailHeader(
                        channel = uiState.focusedChannel,
                        cell = uiState.focusedCell,
                        nowMs = timeline.nowMs,
                        futureNotice = uiState.futureNotice,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(TimeRulerHeight),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(PinnedChannelColumnWidth)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .background(EpgObsidianPalette.Panel)
                            .border(CinematicGlass.TopLitGlassStrokeWidth, EpgObsidianPalette.Hairline, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = "CHANNELS",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = EpgObsidianPalette.TextMuted,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clipToBounds()
                            .onSizeChanged { viewportWidthPx = it.width },
                    ) {
                        Row(
                            modifier = Modifier
                                .wrapContentWidth(unbounded = true, align = Alignment.Start)
                                .width(timeline.totalWidthDp.dp)
                                .fillMaxHeight()
                                .offset { IntOffset(-horizontalScrollPx.value.roundToInt(), 0) },
                        ) {
                            timeline.halfHourTicks.forEach { tickMs ->
                                val isCurrentHalfHour = tickMs == EpgGridBuilder.floorToHalfHour(timeline.nowMs)
                                Box(
                                    modifier = Modifier
                                        .width(slotWidthDp)
                                        .fillMaxHeight()
                                        .border(
                                            width = 0.5.dp,
                                            color = EpgObsidianPalette.HairlineSubtle,
                                        )
                                        .background(
                                            if (isCurrentHalfHour) {
                                                EpgObsidianPalette.AmberAccent.copy(alpha = 0.12f)
                                            } else {
                                                EpgObsidianPalette.Panel
                                            },
                                        )
                                        .padding(horizontal = 8.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    Text(
                                        text = EpgQueryHelper.formatClock(tickMs),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = if (isCurrentHalfHour) {
                                            EpgObsidianPalette.AmberAccent
                                        } else {
                                            EpgObsidianPalette.TextMuted
                                        },
                                        maxLines = 1,
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .offset {
                                    val nowPx = with(density) { timeline.nowOffsetDp.dp.toPx() }
                                    IntOffset((nowPx - horizontalScrollPx.value - with(density) { 2.dp.toPx() }).roundToInt(), 0)
                                }
                                .fillMaxHeight(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(EpgObsidianPalette.AmberAccent),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .width(1.5.dp)
                                    .fillMaxHeight()
                                    .background(EpgObsidianPalette.AmberAccent),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                LazyColumn(
                    state = lazyListState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(
                        items = uiState.rows,
                        key = { idx, row ->
                            if (row.channel.id > 0L) "epg_ch_${row.channel.id}" else "epg_idx_${idx}_${row.channel.externalId}"
                        },
                    ) { rowIndex, row ->
                        val isChannelFocused = uiState.focusedChannel?.id == row.channel.id

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(EpgRowHeight),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            EpgPinnedChannelCell(
                                channel = row.channel,
                                isFocused = isChannelFocused,
                                isPlayingInPip = isPipVisible && livePiPState.channelId == row.channel.id,
                                modifier = Modifier
                                    .width(PinnedChannelColumnWidth)
                                    .fillMaxHeight()
                                    .padding(vertical = 3.dp),
                            )

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clipToBounds(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .wrapContentWidth(unbounded = true, align = Alignment.Start)
                                        .width(timeline.totalWidthDp.dp)
                                        .fillMaxHeight()
                                        .offset { IntOffset(-horizontalScrollPx.value.roundToInt(), 0) },
                                ) {
                                    row.cells.forEachIndexed { cellIndex, cell ->
                                        val cellRequester = cellFocusRequesters.getOrPut(cell.cellKey) { FocusRequester() }
                                        DisposableEffect(cell.cellKey) {
                                            onDispose {
                                                cellFocusRequesters.remove(cell.cellKey)
                                            }
                                        }

                                        LaunchedEffect(cell.cellKey, pendingVerticalFocusKey) {
                                            if (pendingVerticalFocusKey == cell.cellKey) {
                                                pendingVerticalFocusKey = null
                                                runCatching { cellRequester.requestFocus() }
                                            }
                                        }

                                        val nowInCellDp = (timeline.nowOffsetDp - cell.startOffsetDp).takeIf { offset ->
                                            offset >= 0f && offset <= cell.widthDp
                                        }

                                        EpgProgramGridCell(
                                            cell = cell,
                                            nowMs = timeline.nowMs,
                                            nowOffsetInCellDp = nowInCellDp,
                                            modifier = Modifier
                                                .width(cell.widthDp.dp)
                                                .fillMaxHeight()
                                                .padding(top = 3.dp, bottom = 3.dp, end = 4.dp)
                                                .focusRequester(cellRequester)
                                                .then(
                                                    if (cell.cellKey == visibleEntryCellKey) {
                                                        Modifier.focusRequester(contentFocusRequester)
                                                    } else {
                                                        Modifier
                                                    },
                                                )
                                                .then(
                                                    if (cellIndex == 0) {
                                                        Modifier.focusProperties { left = railFocusRequester }
                                                    } else {
                                                        Modifier
                                                    },
                                                )
                                                .onFocusChanged { state ->
                                                    if (state.isFocused) {
                                                        focusedGridRowForActions = row
                                                        focusedGridCellKey = cell.cellKey
                                                        val preserve = preserveNextAnchor
                                                        preserveNextAnchor = false
                                                        viewModel.onCellFocused(
                                                            channel = row.channel,
                                                            cell = cell,
                                                            preserveAnchor = preserve,
                                                        )
                                                        ensureCellVisible(cell)
                                                    } else if (focusedGridCellKey == cell.cellKey) {
                                                        focusedGridCellKey = null
                                                        if (focusedGridRowForActions?.channel?.id == row.channel.id) {
                                                            focusedGridRowForActions = null
                                                        }
                                                    }
                                                }
                                                .tvLongPressAndMenu(
                                                    enabled = true,
                                                    onTrigger = { openRowQuickActions(row, cell) },
                                                )
                                                .onPreviewKeyEvent { keyEvent ->
                                                    if (keyEvent.type != KeyEventType.KeyDown) {
                                                        return@onPreviewKeyEvent false
                                                    }
                                                    when (keyEvent.key) {
                                                        Key.DirectionUp -> {
                                                            if (rowIndex > 0) {
                                                                val targetRow = uiState.rows[rowIndex - 1]
                                                                val targetIdx = EpgGridBuilder.findBestCellIndexForAnchor(
                                                                    cells = targetRow.cells,
                                                                    anchorEpochMs = uiState.anchorEpochMs,
                                                                )
                                                                val targetCell = targetRow.cells.getOrNull(targetIdx)
                                                                if (targetCell != null) {
                                                                    preserveNextAnchor = true
                                                                    val visible = lazyListState.layoutInfo.visibleItemsInfo.any {
                                                                        it.index == rowIndex - 1
                                                                    }
                                                                    val targetReq = cellFocusRequesters[targetCell.cellKey]
                                                                    if (visible && targetReq != null) {
                                                                        runCatching { targetReq.requestFocus() }
                                                                    } else {
                                                                        pendingVerticalFocusKey = targetCell.cellKey
                                                                        coroutineScope.launch {
                                                                            lazyListState.animateScrollToItem(rowIndex - 1)
                                                                        }
                                                                    }
                                                                }
                                                            } else {
                                                                val upTarget = if (isPipVisible) {
                                                                    pipPreviewRequester
                                                                } else {
                                                                    filterButtonRequester
                                                                }
                                                                runCatching { upTarget.requestFocus() }
                                                            }
                                                            true
                                                        }

                                                        Key.DirectionDown -> {
                                                            if (rowIndex < uiState.rows.lastIndex) {
                                                                val targetRow = uiState.rows[rowIndex + 1]
                                                                val targetIdx = EpgGridBuilder.findBestCellIndexForAnchor(
                                                                    cells = targetRow.cells,
                                                                    anchorEpochMs = uiState.anchorEpochMs,
                                                                )
                                                                val targetCell = targetRow.cells.getOrNull(targetIdx)
                                                                if (targetCell != null) {
                                                                    preserveNextAnchor = true
                                                                    val visible = lazyListState.layoutInfo.visibleItemsInfo.any {
                                                                        it.index == rowIndex + 1
                                                                    }
                                                                    val targetReq = cellFocusRequesters[targetCell.cellKey]
                                                                    if (visible && targetReq != null) {
                                                                        runCatching { targetReq.requestFocus() }
                                                                    } else {
                                                                        pendingVerticalFocusKey = targetCell.cellKey
                                                                        coroutineScope.launch {
                                                                            lazyListState.animateScrollToItem(rowIndex + 1)
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                            true
                                                        }

                                                        else -> false
                                                    }
                                                },
                                            onClick = {
                                                if (cell.isFuture && !cell.isPlaceholder) {
                                                    viewModel.onFutureProgramSelected(row.channel, cell)
                                                } else {
                                                    val channelRequest = PlaybackRequest.LiveChannel(
                                                        channelId = row.channel.id,
                                                        streamUrl = row.channel.streamUrl,
                                                        channelName = row.channel.effectiveName,
                                                        logoUrl = row.channel.logoUrl,
                                                        currentProgramTitle = cell.title.takeUnless { cell.isPlaceholder },
                                                        categoryId = row.channel.categoryId,
                                                        channelIdsOrder = uiState.rows.map { it.channel.id },
                                                    )
                                                    if (isPipVisible) {
                                                        if (livePiPState.channelId == row.channel.id) {
                                                            launchLiveFullscreen(livePiPState.activeRequest ?: channelRequest)
                                                        } else {
                                                            viewModel.swapPipChannel(channelRequest)
                                                        }
                                                    } else {
                                                        launchLiveFullscreen(channelRequest)
                                                    }
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }
        }

        val profileOptions = remember(uiState.profileOptions) {
            uiState.profileOptions.map { option ->
                MinimalFilterMenuOption(value = option.id, label = option.name)
            }
        }
        val categoryOptions = remember(categoriesForActiveProfile) {
            categoriesForActiveProfile.map { cat ->
                MinimalFilterMenuOption(
                    value = cat.id,
                    label = cat.name,
                    subtitle = "${cat.channelCount} channels",
                )
            }
        }
        val sortOptions = remember {
            LiveTvSortOption.entries.map { sort ->
                MinimalFilterMenuOption(value = sort, label = sort.label)
            }
        }

        ObsidianFilterDrawer(
            isOpen = isFilterDrawerOpen,
            subtitle = "TV Guide",
            onDismiss = { isFilterDrawerOpen = false },
        ) { firstItemRequester ->
            item(key = "epg_filter_profile") {
                SettingsHairlineSelectRow(
                    title = "Profile",
                    valueLabel = activeProfileName ?: "All",
                    options = profileOptions,
                    selectedValue = uiState.filterState.profileId,
                    onSelect = { profileId ->
                        viewModel.applyFilter(
                            uiState.filterState.copy(
                                profileId = profileId,
                                categoryId = LiveTvUiState.ALL_CATEGORY_ID,
                            ),
                        )
                    },
                    focusRequester = firstItemRequester,
                    leftFocusRequester = FocusRequester.Cancel,
                )
            }
            item(key = "epg_filter_category") {
                SettingsHairlineSelectRow(
                    title = "Category",
                    valueLabel = activeCategoryName,
                    options = categoryOptions,
                    selectedValue = uiState.filterState.categoryId,
                    onSelect = { categoryId ->
                        viewModel.applyFilter(uiState.filterState.copy(categoryId = categoryId))
                    },
                    leftFocusRequester = FocusRequester.Cancel,
                )
            }
            item(key = "epg_filter_favorites") {
                SettingsHairlineToggleRow(
                    title = "Favorites Only",
                    checked = uiState.filterState.favoritesOnly,
                    onCheckedChange = { checked ->
                        viewModel.applyFilter(uiState.filterState.copy(favoritesOnly = checked))
                    },
                    leftFocusRequester = FocusRequester.Cancel,
                )
            }
            item(key = "epg_filter_epg") {
                SettingsHairlineToggleRow(
                    title = "With Live EPG Only",
                    checked = uiState.filterState.hasLiveEpgOnly,
                    onCheckedChange = { checked ->
                        viewModel.applyFilter(uiState.filterState.copy(hasLiveEpgOnly = checked))
                    },
                    leftFocusRequester = FocusRequester.Cancel,
                )
            }
            item(key = "epg_filter_sort") {
                SettingsHairlineSelectRow(
                    title = "Sort",
                    valueLabel = uiState.filterState.sortOption.label,
                    options = sortOptions,
                    selectedValue = uiState.filterState.sortOption,
                    onSelect = { sortOption ->
                        viewModel.applyFilter(uiState.filterState.copy(sortOption = sortOption))
                    },
                    leftFocusRequester = FocusRequester.Cancel,
                    showBottomDivider = hasAnyFilterOrSearch,
                )
            }
            if (hasAnyFilterOrSearch) {
                item(key = "epg_filter_reset") {
                    SettingsHairlineActionRow(
                        title = "Reset All Filters",
                        showChevron = false,
                        leftFocusRequester = FocusRequester.Cancel,
                        showBottomDivider = false,
                        onClick = {
                            viewModel.resetFilters()
                            isFilterDrawerOpen = false
                        },
                    )
                }
            }
        }

        ObsidianInlineSearchOverlay(
            isOpen = isSearchOverlayOpen,
            query = uiState.searchQuery,
            placeholder = "Search channels, #, or airing shows...",
            onQueryChange = viewModel::updateSearchQuery,
            onClear = viewModel::clearSearchQuery,
            onDismiss = { isSearchOverlayOpen = false },
        )

        if (isAzPickerOpen) {
            EpgAzJumpPickerDialog(
                alphaIndex = alphaIndex,
                activeBucket = activeAlphaBucket,
                onSelectBucket = { bucketLabel ->
                    val targetRowIdx = EpgAzPickerPolicy.selectBucket(alphaIndex, bucketLabel)
                    if (targetRowIdx != null && targetRowIdx in uiState.rows.indices) {
                        azDismissedBySelection = true
                        isAzPickerOpen = false
                        val targetRow = uiState.rows[targetRowIdx]
                        val bestIdx = EpgGridBuilder.findBestCellIndexForAnchor(
                            cells = targetRow.cells,
                            anchorEpochMs = uiState.anchorEpochMs,
                        )
                        val targetCell = targetRow.cells.getOrNull(bestIdx)
                        if (targetCell != null) {
                            preserveNextAnchor = true
                            val visible = lazyListState.layoutInfo.visibleItemsInfo.any { it.index == targetRowIdx }
                            val targetReq = cellFocusRequesters[targetCell.cellKey]
                            if (visible && targetReq != null) {
                                coroutineScope.launch {
                                    withFrameNanos { }
                                    runCatching { targetReq.requestFocus() }
                                }
                            } else {
                                pendingVerticalFocusKey = targetCell.cellKey
                                coroutineScope.launch {
                                    lazyListState.scrollToItem(targetRowIdx)
                                }
                            }
                        }
                    }
                },
                onDismiss = {
                    azDismissedBySelection = false
                    isAzPickerOpen = false
                },
            )
        }

        channelQuickActionTarget?.let { target ->
            ChannelQuickActionsSheet(
                target = target,
                onPlay = { launchLiveFullscreen(target.playbackRequest) },
                onToggleFavorite = {
                    viewModel.toggleFavorite(
                        channelId = target.channel.id,
                        isCurrentlyFavorite = target.channel.isFavorite,
                    )
                },
                onAssignEpg = {
                    val ch = target.channel
                    assignEpgTarget = ch
                    coroutineScope.launch {
                        assignEpgEntries = viewModel.loadAssignableEpgChannels(ch.effectiveName)
                    }
                },
                onRemoveFromPlaylist = {
                    val ch = target.channel
                    val currentRows = uiState.rows
                    val idx = currentRows.indexOfFirst { it.channel.id == ch.id }
                    val survivingRow = if (idx >= 0) {
                        currentRows.getOrNull(idx + 1) ?: currentRows.getOrNull(idx - 1)
                    } else {
                        null
                    }
                    val survivingCellKey = survivingRow?.let { sRow ->
                        val cellIdx = EpgGridBuilder.findBestCellIndexForAnchor(
                            cells = sRow.cells,
                            anchorEpochMs = uiState.anchorEpochMs,
                        )
                        sRow.cells.getOrNull(cellIdx)?.cellKey
                    }
                    pendingRemovalFocus = Triple(ch.id, survivingCellKey, survivingCellKey == null)
                    focusedGridRowForActions = null
                    focusedGridCellKey = null
                    viewModel.hideChannel(ch.id)
                    toastMessage = "Removed \"${ch.effectiveName}\""
                },
                onDismiss = { channelQuickActionTarget = null },
            )
        }

        assignEpgTarget?.let { targetChannel ->
            AssignEpgGuideDialog(
                channel = targetChannel,
                entries = assignEpgEntries,
                onAssign = { xmltvId ->
                    viewModel.assignCustomEpgChannelId(targetChannel.id, xmltvId)
                    toastMessage = "Assigned EPG \"$xmltvId\""
                },
                onClearOverride = {
                    viewModel.assignCustomEpgChannelId(targetChannel.id, null)
                    toastMessage = "Cleared manual EPG override"
                },
                onDismiss = {
                    assignEpgTarget = null
                    assignEpgEntries = emptyList()
                },
            )
        }

        ObsidianCenterToast(
            message = toastMessage,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 14.dp),
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EpgDetailHeader(
    channel: ChannelEntity?,
    cell: EpgProgramCell?,
    nowMs: Long,
    futureNotice: EpgFutureNotice?,
    headerHeight: Dp = 80.dp,
    modifier: Modifier = Modifier,
) {
    val badgeText: String
    val badgeFill: Color
    val badgeBorder: Color
    val badgeTextColor: Color
    when {
        cell == null || cell.isPlaceholder -> {
            badgeText = "GUIDE"
            badgeFill = Color(0x0EFFFFFF)
            badgeBorder = EpgObsidianPalette.HairlineSubtle
            badgeTextColor = EpgObsidianPalette.TextMuted
        }
        cell.isLiveNow -> {
            badgeText = "LIVE"
            badgeFill = EpgObsidianPalette.AmberAccent.copy(alpha = 0.16f)
            badgeBorder = EpgObsidianPalette.AmberAccent.copy(alpha = 0.55f)
            badgeTextColor = EpgObsidianPalette.AmberAccent
        }
        cell.isFuture -> {
            badgeText = "UPCOMING"
            badgeFill = Color(0x14FFFFFF)
            badgeBorder = EpgObsidianPalette.Hairline
            badgeTextColor = EpgObsidianPalette.TextSecondary
        }
        else -> {
            badgeText = "AIRED"
            badgeFill = Color(0x0EFFFFFF)
            badgeBorder = EpgObsidianPalette.HairlineSubtle
            badgeTextColor = EpgObsidianPalette.TextMuted
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(headerHeight)
            .clip(RoundedCornerShape(10.dp))
            .background(EpgObsidianPalette.Panel)
            .border(
                CinematicGlass.TopLitGlassStrokeWidth,
                CinematicGlass.TopLitGlassBorderBrush,
                RoundedCornerShape(10.dp),
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            NexTVAsyncImage(
                url = channel?.logoUrl,
                contentDescription = channel?.name,
                fallbackIcon = Icons.Rounded.LiveTv,
                fallbackLabel = channel?.name,
                containerColor = EpgObsidianPalette.LogoContainer,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(badgeFill)
                            .border(0.75.dp, badgeBorder, RoundedCornerShape(5.dp))
                            .padding(horizontal = 7.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = badgeTextColor,
                        )
                    }
                    Text(
                        text = channel?.effectiveName.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = EpgObsidianPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (cell != null) {
                        Text(
                            text = EpgQueryHelper.formatClockRange(cell.startEpoch, cell.endEpoch),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = EpgObsidianPalette.TextMuted,
                            maxLines = 1,
                        )
                    }
                }

                Text(
                    text = cell?.title ?: EpgGridBuilder.NO_GUIDE_TITLE,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                val desc = cell?.description
                val synopsis: String = when {
                    futureNotice != null ->
                        "Scheduled: ${futureNotice.programTitle} on ${futureNotice.channelName} (${futureNotice.timeRange}) — select a Live slot to watch now."
                    !desc.isNullOrBlank() -> desc
                    cell?.isFuture == true && !cell.isPlaceholder ->
                        "Upcoming broadcast — select for details or switch to LIVE block to tune in."
                    else -> "Use D-pad arrows to scan channels and half-hour schedule slots."
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (futureNotice != null) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = EpgObsidianPalette.AmberAccent,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Text(
                        text = synopsis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (futureNotice != null) EpgObsidianPalette.AmberAccent else EpgObsidianPalette.TextSecondary,
                        maxLines = if (headerHeight >= 130.dp) 3 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        val liveFraction = if (cell != null && !cell.isPlaceholder && cell.isLiveNow) {
            EpgQueryHelper.computeElapsedProgress(cell.startEpoch, cell.endEpoch, nowMs)
        } else {
            0f
        }
        if (cell != null && !cell.isPlaceholder && cell.isLiveNow && liveFraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(EpgObsidianPalette.Hairline),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(liveFraction)
                        .fillMaxHeight()
                        .background(EpgObsidianPalette.AmberAccent),
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EpgLivePiPCard(
    pipState: LivePiPState,
    player: ExoPlayer?,
    previewRequester: FocusRequester,
    leftRequester: FocusRequester,
    upRequester: FocusRequester,
    downRequester: FocusRequester,
    onFullscreen: () -> Unit,
) {
    val cardShape = RoundedCornerShape(10.dp)
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onFullscreen,
        modifier = Modifier
            .width(EpgPipPreviewWidth)
            .height(EpgPipHeaderHeight)
            .focusRequester(previewRequester)
            .appleTvFocusBloom(
                isFocused = isFocused,
                cornerRadius = 10.dp,
                focusedScale = 1.025f,
                maxAlpha = 0.24f,
                spread = 7.dp,
            )
            .focusProperties {
                left = leftRequester
                right = FocusRequester.Cancel
                up = upRequester
                down = downRequester
            }
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = cardShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Black,
            contentColor = Color.White,
            focusedContainerColor = Color.Black,
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, EpgObsidianPalette.AmberAccent.copy(alpha = 0.65f)),
                shape = cardShape,
            ),
            focusedBorder = Border(
                border = BorderStroke(CinematicGlass.FocusRimWidth, EpgObsidianPalette.FocusRim),
                shape = cardShape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (player != null) {
                ContentFrame(
                    player = player,
                    modifier = Modifier
                        .fillMaxSize()
                        .focusProperties { canFocus = false },
                    contentScale = ContentScale.Fit,
                    keepContentOnReset = false,
                    shutter = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black),
                        )
                    },
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black),
                )
            }

            if (pipState.isBuffering) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(20.dp),
                    strokeWidth = 2.dp,
                    color = Color.White,
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(EpgObsidianPalette.AmberAccent),
                )
                Text(
                    text = pipState.channelName,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EpgPinnedChannelCell(
    channel: ChannelEntity,
    isFocused: Boolean,
    isPlayingInPip: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (isFocused || isPlayingInPip) EpgObsidianPalette.PanelElevated else EpgObsidianPalette.Panel,
            )
            .border(
                width = CinematicGlass.TopLitGlassStrokeWidth,
                color = when {
                    isPlayingInPip -> EpgObsidianPalette.AmberAccent.copy(alpha = 0.65f)
                    isFocused -> EpgObsidianPalette.HairlineSelected
                    else -> EpgObsidianPalette.Hairline
                },
                shape = RoundedCornerShape(10.dp),
            )
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        NexTVAsyncImage(
            url = channel.logoUrl,
            contentDescription = channel.effectiveName,
            fallbackIcon = Icons.Rounded.LiveTv,
            fallbackLabel = channel.effectiveName,
            containerColor = EpgObsidianPalette.LogoContainer,
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(6.dp)),
        )
        Text(
            text = channel.effectiveName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = if (isFocused || isPlayingInPip) Color.White else EpgObsidianPalette.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (isPlayingInPip) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(EpgObsidianPalette.AmberAccent),
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EpgProgramGridCell(
    cell: EpgProgramCell,
    nowMs: Long,
    nowOffsetInCellDp: Float?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val density = LocalDensity.current
    val shape = RoundedCornerShape(10.dp)
    var isFocused by remember { mutableStateOf(false) }
    val containerColor = when {
        cell.isLiveNow && !cell.isPlaceholder -> EpgObsidianPalette.CellLive
        cell.isPlaceholder -> EpgObsidianPalette.PanelRecessed
        cell.isPast -> EpgObsidianPalette.PanelPast
        else -> EpgObsidianPalette.Panel
    }
    val borderColor = when {
        cell.isLiveNow && !cell.isPlaceholder -> EpgObsidianPalette.HairlineLive
        else -> EpgObsidianPalette.HairlineSubtle
    }
    val liveProgressFraction = if (cell.isLiveNow && !cell.isPlaceholder) {
        EpgQueryHelper.computeElapsedProgress(cell.startEpoch, cell.endEpoch, nowMs)
    } else {
        0f
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .appleTvFocusBloom(
                isFocused = isFocused,
                cornerRadius = 10.dp,
                focusedScale = 1.02f,
                maxAlpha = 0.18f,
                spread = 6.dp,
            )
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = containerColor,
            contentColor = if (cell.isPlaceholder || cell.isPast) {
                EpgObsidianPalette.TextMuted
            } else {
                EpgObsidianPalette.TextPrimary
            },
            focusedContainerColor = EpgObsidianPalette.CellFocused,
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(CinematicGlass.TopLitGlassStrokeWidth, borderColor),
                shape = shape,
            ),
            focusedBorder = Border(
                border = BorderStroke(CinematicGlass.FocusRimWidth, EpgObsidianPalette.FocusRim),
                shape = shape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (nowOffsetInCellDp != null) {
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(with(density) { nowOffsetInCellDp.dp.roundToPx() }, 0)
                        }
                        .width(1.5.dp)
                        .fillMaxHeight()
                        .background(EpgObsidianPalette.AmberAccent.copy(alpha = 0.45f)),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = cell.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (cell.isLiveNow && !cell.isPlaceholder) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!cell.isPlaceholder) {
                    Text(
                        text = EpgQueryHelper.formatClockRange(cell.startEpoch, cell.endEpoch),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = when {
                            isFocused -> EpgObsidianPalette.TextSecondary
                            cell.isLiveNow -> EpgObsidianPalette.AmberAccent
                            else -> EpgObsidianPalette.TextMuted
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (liveProgressFraction > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(EpgObsidianPalette.Hairline),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(liveProgressFraction.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(EpgObsidianPalette.AmberAccent),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EpgAzJumpPickerDialog(
    alphaIndex: ChannelAlphaIndex,
    activeBucket: String?,
    onSelectBucket: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val initialLabel = remember(alphaIndex, activeBucket) {
        EpgAzPickerPolicy.initialFocusBucketLabel(alphaIndex, activeBucket)
    }
    val initialRequester = remember { FocusRequester() }
    val rows = remember(alphaIndex) { alphaIndex.buckets.chunked(9) }
    val dialogShape = RoundedCornerShape(16.dp)
    val tileShape = RoundedCornerShape(9.dp)

    LaunchedEffect(initialLabel) {
        if (initialLabel != null) {
            for (attempt in 0 until 4) {
                withFrameNanos { }
                if (runCatching { initialRequester.requestFocus() }.getOrElse { false }) break
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler(enabled = true) { onDismiss() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f))
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        (keyEvent.key == Key.Back || keyEvent.key == Key.Escape)
                    ) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .width(520.dp)
                    .clip(dialogShape)
                    .background(Color(0xF5101216))
                    .border(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderStrongBrush,
                        dialogShape,
                    )
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Jump to Channel",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = EpgObsidianPalette.TextPrimary,
                    )
                    Text(
                        text = "${alphaIndex.enabledBuckets.size} groups",
                        style = MaterialTheme.typography.labelSmall,
                        color = EpgObsidianPalette.TextMuted,
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    rows.forEach { rowBuckets ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            rowBuckets.forEach { bucket ->
                                val isEnabled = bucket.isEnabled
                                val isActive = bucket.label == activeBucket
                                val isInitial = bucket.label == initialLabel

                                if (isEnabled) {
                                    var isFocused by remember { mutableStateOf(false) }
                                    Surface(
                                        onClick = { onSelectBucket(bucket.label) },
                                        modifier = Modifier
                                            .size(width = 46.dp, height = 42.dp)
                                            .then(
                                                if (isInitial) Modifier.focusRequester(initialRequester) else Modifier,
                                            )
                                            .appleTvFocusBloom(
                                                isFocused = isFocused,
                                                cornerRadius = 9.dp,
                                                focusedScale = 1.06f,
                                                maxAlpha = 0.24f,
                                                spread = 6.dp,
                                            )
                                            .onFocusChanged { isFocused = it.isFocused },
                                        shape = ClickableSurfaceDefaults.shape(shape = tileShape),
                                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                                        colors = ClickableSurfaceDefaults.colors(
                                            containerColor = if (isActive) {
                                                EpgObsidianPalette.AmberAccent.copy(alpha = 0.16f)
                                            } else {
                                                Color(0x14FFFFFF)
                                            },
                                            contentColor = if (isActive) {
                                                EpgObsidianPalette.AmberAccent
                                            } else {
                                                EpgObsidianPalette.TextPrimary
                                            },
                                            focusedContainerColor = Color.White,
                                            focusedContentColor = EpgObsidianPalette.Ground,
                                        ),
                                        border = ClickableSurfaceDefaults.border(
                                            border = Border(
                                                border = BorderStroke(
                                                    0.75.dp,
                                                    if (isActive) {
                                                        EpgObsidianPalette.AmberAccent.copy(alpha = 0.60f)
                                                    } else {
                                                        EpgObsidianPalette.Hairline
                                                    },
                                                ),
                                                shape = tileShape,
                                            ),
                                            focusedBorder = Border(
                                                border = BorderStroke(
                                                    CinematicGlass.FocusRimWidth,
                                                    EpgObsidianPalette.FocusRim,
                                                ),
                                                shape = tileShape,
                                            ),
                                        ),
                                        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                                    ) {
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = bucket.label,
                                                style = MaterialTheme.typography.titleSmall.copy(
                                                    fontWeight = if (isFocused || isActive) FontWeight.Bold else FontWeight.Medium,
                                                ),
                                                textAlign = TextAlign.Center,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(width = 46.dp, height = 42.dp)
                                            .focusProperties { canFocus = false }
                                            .clip(tileShape)
                                            .background(Color(0x0AFFFFFF))
                                            .border(0.5.dp, Color(0x0FFFFFFF), tileShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = bucket.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = Color(0x38F2F4F7),
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EpgEmptyState(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onConfigure: () -> Unit,
) {
    val cardShape = CinematicGlass.DialogShape
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(EpgObsidianPalette.Ground)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            onClick = onConfigure,
            modifier = Modifier
                .width(560.dp)
                .appleTvFocusBloom(
                    isFocused = isFocused,
                    cornerRadius = 14.dp,
                    focusedScale = 1.02f,
                    maxAlpha = 0.22f,
                    spread = 10.dp,
                )
                .focusRequester(contentFocusRequester)
                .focusProperties { left = railFocusRequester }
                .onFocusChanged { isFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = cardShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = EpgObsidianPalette.Panel,
                contentColor = EpgObsidianPalette.TextPrimary,
                focusedContainerColor = EpgObsidianPalette.PanelElevated,
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                    ),
                    shape = cardShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, EpgObsidianPalette.FocusRim),
                    shape = cardShape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CalendarViewWeek,
                        contentDescription = null,
                        tint = EpgObsidianPalette.AmberAccent,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = "TV Guide (EPG)",
                        style = MaterialTheme.typography.headlineSmall,
                        color = EpgObsidianPalette.TextPrimary,
                    )
                }
                Text(
                    text = "Sync your IPTV source and XMLTV feed in Settings to browse live channels and upcoming half-hour program listings.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = EpgObsidianPalette.TextSecondary,
                )
                Text(
                    text = "Configure EPG",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = EpgObsidianPalette.AmberAccent,
                )
            }
        }
    }
}

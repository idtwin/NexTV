package com.nextv.feature.epg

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
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Stop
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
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
import com.nextv.feature.livetv.LiveTvSortOption
import com.nextv.feature.livetv.LiveTvUiState
import com.nextv.player.LivePiPState
import com.nextv.player.PlaybackRequest
import com.nextv.ui.components.AssignEpgGuideDialog
import com.nextv.ui.components.ChannelQuickActionTarget
import com.nextv.ui.components.ChannelQuickActionsSheet
import com.nextv.ui.components.MinimalFilterMenuOption
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.components.ObsidianBrowseHeaderBar
import com.nextv.ui.components.ObsidianCenterToast
import com.nextv.ui.components.ObsidianFilterDrawer
import com.nextv.ui.components.ObsidianInlineSearchOverlay
import com.nextv.ui.components.SettingsHairlineActionRow
import com.nextv.ui.components.SettingsHairlineSelectRow
import com.nextv.ui.components.SettingsHairlineToggleRow
import com.nextv.ui.components.tvLongPressAndMenu
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.CinematicGlassPillButton
import com.nextv.ui.theme.CinematicPrimaryPillButton
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVBackground
import com.nextv.ui.theme.NexTVBorder
import com.nextv.ui.theme.NexTVFocusRing
import com.nextv.ui.theme.NexTVLiveRed
import com.nextv.ui.theme.NexTVSurface
import com.nextv.ui.theme.NexTVSurfaceElevated
import com.nextv.ui.theme.NexTVTextMuted
import com.nextv.ui.theme.NexTVTextPrimary
import com.nextv.ui.theme.NexTVTextSecondary
import com.nextv.ui.theme.appleTvFocusBloom
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val PinnedChannelColumnWidth = 176.dp
private val EpgRowHeight = 62.dp
private val TimeRulerHeight = 32.dp

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun EpgScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
    onLaunchPlayback: (PlaybackRequest) -> Unit,
    viewModel: EpgViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val livePiPState by viewModel.livePiPState.collectAsStateWithLifecycle()
    val livePiPPlayer by viewModel.livePiPPlayer.collectAsStateWithLifecycle()

    if (uiState.totalUnfilteredChannelCount == 0) {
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

    val filterButtonRequester = remember { FocusRequester() }
    val searchButtonRequester = remember { FocusRequester() }
    val clearFiltersRequester = remember { FocusRequester() }
    val pipFullscreenRequester = remember { FocusRequester() }
    val pipStopRequester = remember { FocusRequester() }
    val isPipVisible = livePiPState.isEpgPipActive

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

    val isInWindowOverlayOpen = isFilterDrawerOpen || isSearchOverlayOpen
    val isAnyOverlayOpen = isInWindowOverlayOpen ||
        channelQuickActionTarget != null ||
        assignEpgTarget != null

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
            .background(NexTVBackground)
            .onPreviewKeyEvent { keyEvent ->
                if (!isAnyOverlayOpen &&
                    keyEvent.type == KeyEventType.KeyDown &&
                    keyEvent.key == Key.Menu
                ) {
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
                downFocusRequester = when {
                    isPipVisible -> pipFullscreenRequester
                    uiState.rows.isEmpty() -> clearFiltersRequester
                    else -> initialEntryKey?.let { cellFocusRequesters[it] }
                },
                onOpenFilter = {
                    drawerRestoreTarget = filterButtonRequester
                    isFilterDrawerOpen = true
                },
                onOpenSearch = { isSearchOverlayOpen = true },
                modifier = Modifier.padding(end = 88.dp),
            )

            if (uiState.rows.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(NexTVSurface)
                        .border(1.dp, NexTVBorder, RoundedCornerShape(14.dp)),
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
                            color = NexTVTextPrimary,
                        )
                        Text(
                            text = "Adjust your search query or filter selections to display guide listings.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = NexTVTextSecondary,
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
                            .height(104.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EpgDetailHeader(
                            channel = uiState.focusedChannel,
                            cell = uiState.focusedCell,
                            nowMs = timeline.nowMs,
                            futureNotice = uiState.futureNotice,
                            headerHeight = 104.dp,
                            modifier = Modifier.weight(1f),
                        )
                        EpgLivePiPCard(
                            pipState = livePiPState,
                            player = livePiPPlayer,
                            fullscreenRequester = pipFullscreenRequester,
                            stopRequester = pipStopRequester,
                            upRequester = filterButtonRequester,
                            downRequester = topRowEntryRequester,
                            onFullscreen = {
                                livePiPState.activeRequest?.let { req ->
                                    onLaunchPlayback(req)
                                }
                            },
                            onStop = viewModel::stopPip,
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
                            .background(NexTVSurface)
                            .border(1.dp, NexTVBorder, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = "CHANNELS",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = NexTVTextSecondary,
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
                                            color = NexTVBorder,
                                        )
                                        .background(
                                            if (isCurrentHalfHour) NexTVAmber.copy(alpha = 0.14f) else NexTVSurface,
                                        )
                                        .padding(horizontal = 8.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    Text(
                                        text = EpgQueryHelper.formatClock(tickMs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isCurrentHalfHour) NexTVAmber else NexTVTextSecondary,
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
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(NexTVLiveRed),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .width(2.dp)
                                    .fillMaxHeight()
                                    .background(NexTVLiveRed),
                            )
                        }
                    }
                }

                LazyColumn(
                    state = lazyListState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(
                        items = uiState.rows,
                        key = { _, row -> row.channel.id },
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
                                                                runCatching { filterButtonRequester.requestFocus() }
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
                                                            onLaunchPlayback(livePiPState.activeRequest ?: channelRequest)
                                                        } else {
                                                            viewModel.swapPipChannel(channelRequest)
                                                        }
                                                    } else {
                                                        onLaunchPlayback(channelRequest)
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

        channelQuickActionTarget?.let { target ->
            ChannelQuickActionsSheet(
                target = target,
                onPlay = { onLaunchPlayback(target.playbackRequest) },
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
    val badgeColor: Color
    when {
        cell == null || cell.isPlaceholder -> {
            badgeText = "GUIDE"
            badgeColor = NexTVTextSecondary
        }
        cell.isLiveNow -> {
            badgeText = "LIVE"
            badgeColor = NexTVLiveRed
        }
        cell.isFuture -> {
            badgeText = "UPCOMING"
            badgeColor = NexTVAmber
        }
        else -> {
            badgeText = "AIRED"
            badgeColor = NexTVTextMuted
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(headerHeight)
            .clip(RoundedCornerShape(10.dp))
            .background(NexTVSurface)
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
                            .background(badgeColor.copy(alpha = 0.2f))
                            .border(1.dp, badgeColor.copy(alpha = 0.7f), RoundedCornerShape(5.dp))
                            .padding(horizontal = 7.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                        )
                    }
                    Text(
                        text = channel?.effectiveName.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = NexTVAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (cell != null) {
                        Text(
                            text = EpgQueryHelper.formatClockRange(cell.startEpoch, cell.endEpoch),
                            style = MaterialTheme.typography.labelSmall,
                            color = CinematicGlass.MutedMeta,
                            maxLines = 1,
                        )
                    }
                }

                Text(
                    text = cell?.title ?: EpgGridBuilder.NO_GUIDE_TITLE,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = NexTVTextPrimary,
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
                            tint = NexTVAmber,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Text(
                        text = synopsis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (futureNotice != null) NexTVAmber else CinematicGlass.MutedMeta,
                        maxLines = 1,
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
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0x1FFFFFFF)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(liveFraction)
                        .fillMaxHeight()
                        .background(NexTVLiveRed),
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
    fullscreenRequester: FocusRequester,
    stopRequester: FocusRequester,
    upRequester: FocusRequester,
    downRequester: FocusRequester,
    onFullscreen: () -> Unit,
    onStop: () -> Unit,
) {
    Row(
        modifier = Modifier.height(104.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.End,
        ) {
            CinematicPrimaryPillButton(
                label = "Fullscreen",
                icon = Icons.Rounded.Fullscreen,
                onClick = onFullscreen,
                height = 38.dp,
                modifier = Modifier
                    .focusRequester(fullscreenRequester)
                    .focusProperties {
                        up = upRequester
                        down = stopRequester
                    },
            )
            CinematicGlassPillButton(
                label = "Stop",
                leadingIcon = Icons.Rounded.Stop,
                onClick = onStop,
                height = 38.dp,
                modifier = Modifier
                    .focusRequester(stopRequester)
                    .focusProperties {
                        up = fullscreenRequester
                        down = downRequester
                    },
            )
        }

        Box(
            modifier = Modifier
                .width(184.dp)
                .height(104.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black)
                .border(1.5.dp, NexTVLiveRed.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
                .focusProperties { canFocus = false },
        ) {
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

            if (pipState.isBuffering) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(22.dp),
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
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(NexTVLiveRed),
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
            .background(if (isFocused) NexTVSurfaceElevated else NexTVSurface)
            .border(
                width = CinematicGlass.TopLitGlassStrokeWidth,
                color = when {
                    isPlayingInPip -> NexTVLiveRed.copy(alpha = 0.85f)
                    isFocused -> NexTVAmber.copy(alpha = 0.75f)
                    else -> Color(0x1FFFFFFF)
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
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(6.dp)),
        )
        Text(
            text = channel.effectiveName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = if (isFocused || isPlayingInPip) NexTVTextPrimary else NexTVTextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (isPlayingInPip) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(NexTVLiveRed),
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EpgProgramGridCell(
    cell: EpgProgramCell,
    nowOffsetInCellDp: Float?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val density = LocalDensity.current
    val shape = RoundedCornerShape(10.dp)
    var isFocused by remember { mutableStateOf(false) }
    val containerColor = when {
        cell.isLiveNow && !cell.isPlaceholder -> NexTVLiveRed.copy(alpha = 0.14f)
        cell.isPlaceholder -> Color(0xFF0C0E12)
        else -> Color(0xFF111318)
    }
    val borderColor = when {
        cell.isLiveNow && !cell.isPlaceholder -> NexTVLiveRed.copy(alpha = 0.48f)
        else -> Color(0x16FFFFFF)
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
            contentColor = if (cell.isPlaceholder || cell.isPast) NexTVTextMuted else NexTVTextPrimary,
            focusedContainerColor = Color(0xFF1D2028),
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(CinematicGlass.TopLitGlassStrokeWidth, borderColor),
                shape = shape,
            ),
            focusedBorder = Border(
                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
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
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(NexTVLiveRed.copy(alpha = 0.42f)),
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
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!cell.isPlaceholder) {
                    Text(
                        text = EpgQueryHelper.formatClockRange(cell.startEpoch, cell.endEpoch),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (cell.isLiveNow) NexTVAmber else CinematicGlass.MutedMeta,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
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
            .background(NexTVBackground)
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
                containerColor = NexTVSurface,
                contentColor = NexTVTextPrimary,
                focusedContainerColor = NexTVSurfaceElevated,
                focusedContentColor = NexTVTextPrimary,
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
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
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
                        tint = NexTVAmber,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = "TV Guide (EPG)",
                        style = MaterialTheme.typography.headlineSmall,
                        color = NexTVTextPrimary,
                    )
                }
                Text(
                    text = "Sync your IPTV source and XMLTV feed in Settings to browse live channels and upcoming half-hour program listings.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = NexTVTextSecondary,
                )
                Text(
                    text = "Configure EPG",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = NexTVAmber,
                )
            }
        }
    }
}

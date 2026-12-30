package com.nextv.feature.livetv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import com.nextv.data.iptv.ChannelBackupCandidate
import com.nextv.data.iptv.ChannelDisplayFormatter
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.data.iptv.IptvSyncProgress
import com.nextv.data.iptv.IptvSyncState
import com.nextv.data.iptv.XmltvChannelEntry
import com.nextv.feature.epg.EpgProgramCell
import com.nextv.feature.epg.EpgTimelineWindow
import com.nextv.player.LivePiPState
import com.nextv.player.PlaybackRequest
import com.nextv.ui.components.AssignEpgGuideDialog
import com.nextv.ui.components.ChannelBackupPickerDialog
import com.nextv.ui.components.ChannelQuickActionTarget
import com.nextv.ui.components.ChannelQuickActionsSheet
import com.nextv.ui.components.LocalIsPlayerOverlayActive
import com.nextv.ui.components.LocalIsTabActive
import com.nextv.ui.components.LocalPlaybackReturnTick
import com.nextv.ui.components.LocalTopStatusBarEndClearance
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.components.ObsidianActionSheetDialog
import com.nextv.ui.components.ObsidianActionSheetOption
import com.nextv.ui.components.ObsidianCenterToast
import com.nextv.ui.components.ObsidianInlineSearchOverlay
import com.nextv.ui.components.TopStatusBarLayout
import com.nextv.ui.components.tvLongPressAndMenu
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.NexTVLiveRed
import com.nextv.ui.theme.NexTVSurface
import com.nextv.ui.theme.NexTVSurfaceElevated
import com.nextv.ui.theme.NexTVTextPrimary
import com.nextv.ui.theme.NexTVTextSecondary
import com.nextv.ui.theme.appleTvFocusBloom
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

private val TheaterObsidianGround = Color(0xFF08090C)
private val TheaterSurface = Color(0xFF101216)
private val TheaterPillBg = Color(0xCC0D1015)
private val TheaterCellBg = Color(0xFF0E1117)
private val TheaterCellLiveBg = Color(0xFF141820)
private val TheaterCellFocusedBg = Color(0xFF1F2430)
private val TheaterBorder = Color(0x1FFFFFFF)
private val TheaterHairline = Color(0x14FFFFFF)
private val TheaterAmber = Color(0xFFE5A93C)
private val TheaterTextPrimary = Color(0xFFF2F4F7)
private val TheaterTextSecondary = Color(0xB8F2F4F7)
private val TheaterTextMuted = Color(0x7EF2F4F7)
private val TIME_LABEL_FORMATTER = DateTimeFormatter.ofPattern("HH:mm")

private data class StageFocusInfo(
    val row: LiveTvChannelRowUi,
    val focusedCell: EpgProgramCell? = null,
)

object LiveTvGroupsRailFocusPolicy {
    fun isBackgroundFocusable(
        isGroupsRailOpen: Boolean,
        isPlayerOverlayActive: Boolean = false,
    ): Boolean = !isGroupsRailOpen && !isPlayerOverlayActive

    fun resolveTargetGroupIndex(
        categories: List<LiveTvCategoryItem>,
        selectedCategoryId: Long,
    ): Int {
        if (categories.isEmpty()) return -1
        val selectedIdx = categories.indexOfFirst { it.id == selectedCategoryId }
        return if (selectedIdx >= 0) selectedIdx else 0
    }
}

internal fun resolveLiveTvEntryChannelId(
    channels: List<LiveTvChannelRowUi>,
    lastFocusedChannelId: Long?,
    stageFocusedChannelId: Long?,
    visibleIndexRange: IntRange?,
    fallbackFirstIndex: Int = 0,
): Long? {
    if (channels.isEmpty()) return null
    val effectiveRange = visibleIndexRange?.let { range ->
        val start = range.first.coerceIn(0, channels.lastIndex)
        val end = range.last.coerceIn(start, channels.lastIndex)
        start..end
    } ?: run {
        val start = fallbackFirstIndex.coerceIn(0, channels.lastIndex)
        val end = (start + 8).coerceAtMost(channels.lastIndex)
        start..end
    }
    fun isInVisibleRange(targetId: Long?): Boolean {
        if (targetId == null) return false
        val idx = channels.indexOfFirst { it.channel.id == targetId }
        return idx in effectiveRange
    }
    return when {
        isInVisibleRange(lastFocusedChannelId) -> lastFocusedChannelId
        isInVisibleRange(stageFocusedChannelId) -> stageFocusedChannelId
        else -> channels[effectiveRange.first].channel.id
    }
}

/**
 * Minimal TiviMate-class Live TV Theater:
 * - Ultra-clean header with active group title + only `Groups` and `Search` pills.
 * - Top compact 16:9 Live Mini PiP + focused show details stage.
 * - Full-width channel list with inline horizontal Now & Upcoming timeline cells (single calm bar when no EPG).
 * - TiviMate-style `OK`: 1st `OK` previews in Mini PiP; 2nd `OK` on same healthy channel expands fullscreen
 *   with zero re-buffering via [LiveTvViewModel.prepareFullscreenExpansion].
 * - `LEFT` from slot 0 opens the minimal slide-over Groups Rail (with Long-Press `OK` Pin/Hide & `Manage Groups...`).
 */
@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LiveTvScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
    onLaunchPlayback: (PlaybackRequest) -> Unit,
    viewModel: LiveTvViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val livePiPState by viewModel.livePiPState.collectAsStateWithLifecycle()
    val livePiPPlayer by viewModel.livePiPPlayer.collectAsStateWithLifecycle()
    val syncState by viewModel.syncState.collectAsStateWithLifecycle()
    val syncProgress by viewModel.syncProgress.collectAsStateWithLifecycle()
    val isSyncing = syncState is IptvSyncState.SyncingChannels || syncState is IptvSyncState.SyncingEpg
    val numFmt = remember { NumberFormat.getIntegerInstance(Locale.US) }
    val statusBarEndClearance = LocalTopStatusBarEndClearance.current
    val headerEndPadding = TopStatusBarLayout.headerEndPaddingDp(
        clearanceDp = statusBarEndClearance,
        parentEndPaddingDp = 20.dp,
    )
    val isTabActive = LocalIsTabActive.current
    val isPlayerOverlayActive = LocalIsPlayerOverlayActive.current
    val playbackReturnTick = LocalPlaybackReturnTick.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    val launchLiveFullscreen: (PlaybackRequest.LiveChannel) -> Unit = { request ->
        val prepared = viewModel.prepareFullscreenExpansion(request)
        onLaunchPlayback(prepared)
    }

    // Release shared ExoPlayer cleanly when the Activity stops while Live TV is showing
    // (never kill the stream during Mini PiP -> Fullscreen overlay handoff).
    val latestIsTabActive by rememberUpdatedState(isTabActive)
    val latestIsPlayerOverlayActive by rememberUpdatedState(isPlayerOverlayActive)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP &&
                latestIsTabActive &&
                !latestIsPlayerOverlayActive
            ) {
                viewModel.stopPipIfEpgMode()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (uiState.totalUnfilteredChannelCount == 0) {
        if (isSyncing) {
            LiveTvSyncingState(
                stage = syncProgress?.stage?.ifBlank { null }
                    ?: if (syncState is IptvSyncState.SyncingEpg) "Syncing TV Guide" else "Syncing Live Channels",
                detail = syncProgress?.detail?.ifBlank { null } ?: "Large playlists can take a moment…",
                profileName = syncProgress?.profileName.orEmpty(),
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = railFocusRequester,
                onOpenSettings = onOpenSettings,
            )
        } else {
            val errorMsg = (syncState as? IptvSyncState.Error)?.message
            LiveTvEmptyState(
                title = "Live TV (IPTV)",
                message = errorMsg?.takeIf { it.isNotBlank() }
                    ?.let { "Last sync failed: $it\nOpen Settings to check your playlist URL or retry." }
                    ?: "No IPTV channels are synced yet. Configure Xtream Codes or M3U/XMLTV in Settings and run Sync Now.",
                actionLabel = "Go to Settings",
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = railFocusRequester,
                onAction = onOpenSettings,
            )
        }
        return
    }

    var isGroupsRailOpen by remember { mutableStateOf(false) }
    var isManageGroupsOpen by remember { mutableStateOf(false) }
    var isSearchOverlayOpen by remember { mutableStateOf(false) }
    var wasSearchOverlayOpen by remember { mutableStateOf(false) }
    var wasManageGroupsOpen by remember { mutableStateOf(false) }
    var groupActionTarget by remember { mutableStateOf<LiveTvCategoryItem?>(null) }
    var channelQuickActionTarget by remember { mutableStateOf<ChannelQuickActionTarget?>(null) }
    var backupPickerTarget by remember { mutableStateOf<ChannelEntity?>(null) }
    var backupPickerLoading by remember { mutableStateOf(false) }
    var backupCandidates by remember { mutableStateOf<List<ChannelBackupCandidate>>(emptyList()) }
    var assignEpgTarget by remember { mutableStateOf<ChannelEntity?>(null) }
    var assignEpgEntries by remember { mutableStateOf<List<XmltvChannelEntry>>(emptyList()) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var stageFocus by remember { mutableStateOf<StageFocusInfo?>(null) }

    val groupsButtonRequester = remember { FocusRequester() }
    val searchButtonRequester = remember { FocusRequester() }
    val clearSearchRequester = remember { FocusRequester() }
    val pipBoxRequester = remember { FocusRequester() }
    val groupsRailEntryRequester = remember { FocusRequester() }
    val manageGroupsBtnRequester = remember { FocusRequester() }
    val alphaRailEntryRequester = remember { FocusRequester() }
    val alphaRailTopJumpRequester = remember { FocusRequester() }
    val rowRequesters = remember { HashMap<Long, FocusRequester>() }
    val channelListState = rememberLazyListState()

    val latestRows by rememberUpdatedState(uiState.channels)
    val latestPipState by rememberUpdatedState(livePiPState)

    val selectedCategory = remember(uiState.categories, uiState.selectedCategoryId) {
        uiState.categories.firstOrNull { it.id == uiState.selectedCategoryId }
    }
    val activeGroupTitle = remember(uiState.searchQuery, uiState.alphaJumpLetter, selectedCategory) {
        when {
            uiState.searchQuery.isNotBlank() -> "Search: \"${uiState.searchQuery.trim()}\""
            uiState.alphaJumpLetter != null -> "${selectedCategory?.name ?: "All Channels"} · ${uiState.alphaJumpLetter}"
            else -> selectedCategory?.name ?: "All Channels"
        }
    }
    val isSqlAlphaJumpMode = uiState.isChannelListTruncated || uiState.alphaJumpLetter != null
    val alphaIndex = remember(uiState.channels, isSqlAlphaJumpMode, uiState.sqlAlphaBuckets) {
        if (isSqlAlphaJumpMode && uiState.sqlAlphaBuckets.isNotEmpty()) {
            val bucketSet = uiState.sqlAlphaBuckets.toSet()
            val buckets = ChannelAlphaIndexer.ALL_BUCKETS.mapIndexed { idx, label ->
                AlphaBucket(
                    label = label,
                    firstChannelIndex = if (label in bucketSet) idx else null,
                    count = if (label in bucketSet) 1 else 0,
                )
            }
            val firstMap = buckets.filter { it.isEnabled }.associate { it.label to (it.firstChannelIndex ?: 0) }
            ChannelAlphaIndex(buckets = buckets, firstIndexByBucket = firstMap)
        } else {
            ChannelAlphaIndexer.buildIndex(uiState.channels.map { it.channel.effectiveName })
        }
    }
    val showAlphaRail = (isSqlAlphaJumpMode && alphaIndex.enabledBuckets.size > 1) ||
        (uiState.channels.size > 25 && alphaIndex.enabledBuckets.size > 1)
    val firstVisibleIndex by remember { derivedStateOf { channelListState.firstVisibleItemIndex } }
    val visibleIndexRange by remember {
        derivedStateOf {
            val visible = channelListState.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) null else visible.first().index..visible.last().index
        }
    }
    val entryChannelId = remember(
        uiState.channels,
        uiState.lastFocusedChannelId,
        stageFocus?.row?.channel?.id,
        visibleIndexRange,
        firstVisibleIndex,
    ) {
        resolveLiveTvEntryChannelId(
            channels = uiState.channels,
            lastFocusedChannelId = uiState.lastFocusedChannelId,
            stageFocusedChannelId = stageFocus?.row?.channel?.id,
            visibleIndexRange = visibleIndexRange,
            fallbackFirstIndex = firstVisibleIndex,
        )
    }
    val activeBucketLabel = remember(uiState.channels, uiState.alphaJumpLetter, firstVisibleIndex) {
        uiState.alphaJumpLetter ?: uiState.channels.getOrNull(firstVisibleIndex)?.let {
            ChannelAlphaIndexer.bucketForChannelName(it.channel.effectiveName)
        }
    }

    // Keep stageFocus pointing at a valid row when category/search changes
    LaunchedEffect(uiState.channels) {
        val rows = uiState.channels
        val currentId = stageFocus?.row?.channel?.id
        val matching = rows.firstOrNull { it.channel.id == currentId }
        stageFocus = when {
            matching != null -> {
                val cellKey = stageFocus?.focusedCell?.cellKey
                val updatedCell = matching.timelineCells.firstOrNull { it.cellKey == cellKey }
                StageFocusInfo(row = matching, focusedCell = updatedCell)
            }
            rows.isNotEmpty() -> StageFocusInfo(row = rows.first(), focusedCell = rows.first().timelineCells.firstOrNull())
            else -> null
        }
    }

    // Report visible index window to ViewModel so EPG hydrates lazily for visible rows only
    LaunchedEffect(channelListState, uiState.channels.size) {
        snapshotFlow {
            val info = channelListState.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull()?.index ?: 0
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: first
            first to last
        }
            .distinctUntilChanged()
            .collect { (first, last) ->
                viewModel.updateVisibleChannelRange(first, last)
            }
    }

    // Auto-dismiss quiet toast
    LaunchedEffect(toastMessage) {
        if (!toastMessage.isNullOrBlank()) {
            delay(2_400L)
            toastMessage = null
        }
    }

    // Restore focus cleanly after closing Search overlay
    LaunchedEffect(isSearchOverlayOpen) {
        if (wasSearchOverlayOpen && !isSearchOverlayOpen) {
            withFrameNanos { }
            runCatching { searchButtonRequester.requestFocus() }
        }
        wasSearchOverlayOpen = isSearchOverlayOpen
    }

    // Restore focus cleanly after closing Manage Groups dialog (2-frame wait prevents focus strand)
    LaunchedEffect(isManageGroupsOpen) {
        if (wasManageGroupsOpen && !isManageGroupsOpen) {
            withFrameNanos { }
            withFrameNanos { }
            if (isGroupsRailOpen) {
                runCatching { manageGroupsBtnRequester.requestFocus() }
            } else {
                val targetRowId = stageFocus?.row?.channel?.id ?: latestRows.firstOrNull()?.channel?.id
                val focused = targetRowId?.let { id -> runCatching { rowRequesters[id]?.requestFocus() }.isSuccess } == true
                if (!focused) {
                    runCatching { groupsButtonRequester.requestFocus() }
                }
            }
        }
        wasManageGroupsOpen = isManageGroupsOpen
    }

    // Restore focus to active PiP / last focused channel row on return from fullscreen playback
    // Only fires when playbackReturnTick > 0 so hovering NavigationRail tabs never steals focus.
    LaunchedEffect(playbackReturnTick, isTabActive) {
        if (!isTabActive || playbackReturnTick <= 0) return@LaunchedEffect
        val targetId = viewModel.resolveReturnChannelId(
            visibleChannels = latestRows,
            activePipChannelId = latestPipState.channelId,
        ) ?: run {
            withFrameNanos { }
            runCatching { pipBoxRequester.requestFocus() }
            return@LaunchedEffect
        }
        val targetIndex = latestRows.indexOfFirst { it.channel.id == targetId }
        if (targetIndex >= 0) {
            runCatching { channelListState.scrollToItem(targetIndex) }
        }
        withFrameNanos { }
        withFrameNanos { }
        val restored = runCatching { rowRequesters[targetId]?.requestFocus() }.getOrNull() != null
        if (!restored) {
            delay(32L)
            val retryOk = runCatching { rowRequesters[targetId]?.requestFocus() }.getOrNull() != null
            if (!retryOk) {
                runCatching { pipBoxRequester.requestFocus() }
                    .onFailure { runCatching { contentFocusRequester.requestFocus() } }
            }
        }
    }

    // Back handling hierarchy: modal dialogs -> groups rail -> allow shell double-back
    BackHandler(enabled = isGroupsRailOpen && !isManageGroupsOpen && groupActionTarget == null) {
        isGroupsRailOpen = false
        val restoreId = stageFocus?.row?.channel?.id ?: uiState.channels.firstOrNull()?.channel?.id
        coroutineScope.launch {
            withFrameNanos { }
            withFrameNanos { }
            runCatching {
                if (restoreId != null) rowRequesters[restoreId]?.requestFocus()
                else groupsButtonRequester.requestFocus()
            }
        }
    }

    val backgroundCanFocus = LiveTvGroupsRailFocusPolicy.isBackgroundFocusable(
        isGroupsRailOpen = isGroupsRailOpen,
        isPlayerOverlayActive = isPlayerOverlayActive,
    )
    val activeStageRow = stageFocus?.row ?: uiState.channels.firstOrNull()
    val focusedCell = stageFocus?.focusedCell

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TheaterObsidianGround),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = backgroundCanFocus }
                .padding(end = headerEndPadding.coerceAtMost(20.dp)),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 1. Ultra-minimal Header Bar (Active Group + ONLY Groups & Search pills)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .padding(end = (headerEndPadding - 20.dp).coerceAtLeast(0.dp)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = activeGroupTitle,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp,
                        ),
                        color = TheaterTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val countLabel = when {
                        uiState.isChannelListTruncated ->
                            "Showing first ${numFmt.format(uiState.channels.size)} of ${numFmt.format(uiState.totalChannelCount)}"
                        uiState.searchQuery.isBlank() &&
                            uiState.alphaJumpLetter == null &&
                            uiState.selectedCategoryId != LiveTvUiState.ALL_CATEGORY_ID &&
                            uiState.totalChannelCount > uiState.channels.size ->
                            "${numFmt.format(uiState.channels.size)} ch · ${numFmt.format(uiState.totalChannelCount)} total"
                        else -> "${numFmt.format(uiState.channels.size)} ch"
                    }
                    Text(
                        text = countLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = TheaterTextMuted,
                        maxLines = 1,
                        softWrap = false,
                    )
                    if (isSyncing) {
                        val pillText = syncProgress?.detail?.takeIf { it.isNotBlank() }
                            ?: syncProgress?.stage?.takeIf { it.isNotBlank() }
                            ?: if (syncState is IptvSyncState.SyncingEpg) "Syncing guide…" else "Syncing…"
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xCC0D1015))
                                .border(1.dp, TheaterAmber.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            CircularProgressIndicator(
                                color = TheaterAmber,
                                strokeWidth = 1.5.dp,
                                modifier = Modifier.size(10.dp),
                            )
                            Text(
                                text = pillText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = TheaterAmber,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (uiState.searchQuery.isNotBlank() || uiState.alphaJumpLetter != null) {
                        ObsidianTheaterHeaderPill(
                            label = if (uiState.searchQuery.isNotBlank()) "Clear" else "All A–Z",
                            icon = Icons.Rounded.Close,
                            modifier = Modifier
                                .focusRequester(clearSearchRequester)
                                .focusProperties {
                                    canFocus = backgroundCanFocus
                                    left = railFocusRequester
                                    right = groupsButtonRequester
                                    down = pipBoxRequester
                                },
                            onClick = {
                                if (uiState.searchQuery.isNotBlank()) viewModel.clearSearchQuery()
                                else viewModel.clearAlphaJump()
                            },
                        )
                    }
                    ObsidianTheaterHeaderPill(
                        label = "Groups",
                        icon = Icons.Rounded.FolderOpen,
                        hasIndicator = uiState.hiddenCategoryCount > 0,
                        modifier = Modifier
                            .focusRequester(groupsButtonRequester)
                            .focusProperties {
                                canFocus = backgroundCanFocus
                                left = if (uiState.searchQuery.isNotBlank() || uiState.alphaJumpLetter != null) clearSearchRequester else railFocusRequester
                                right = searchButtonRequester
                                down = pipBoxRequester
                            },
                        onClick = { isGroupsRailOpen = true },
                    )
                    ObsidianTheaterHeaderPill(
                        label = "Search",
                        icon = Icons.Rounded.Search,
                        hasIndicator = uiState.searchQuery.isNotBlank(),
                        modifier = Modifier
                            .focusRequester(searchButtonRequester)
                            .focusProperties {
                                canFocus = backgroundCanFocus
                                left = groupsButtonRequester
                                right = if (showAlphaRail) alphaRailTopJumpRequester else FocusRequester.Cancel
                                down = pipBoxRequester
                            },
                        onClick = { isSearchOverlayOpen = true },
                    )
                }
            }

            // 2. Compact Top Theater Stage (16:9 Live Mini PiP + Focused Show Details)
            TheaterPreviewStage(
                pipState = livePiPState,
                pipPlayer = livePiPPlayer,
                isPlayerOverlayActive = isPlayerOverlayActive,
                canFocus = backgroundCanFocus,
                stageRow = activeStageRow,
                focusedCell = focusedCell,
                pipRequester = pipBoxRequester,
                leftRequester = railFocusRequester,
                upRequester = groupsButtonRequester,
                downRequester = entryChannelId?.let { rowRequesters[it] }
                    ?: uiState.channels.firstOrNull()?.let { rowRequesters[it.channel.id] },
                onPipClick = {
                    if (isPlayerOverlayActive) return@TheaterPreviewStage
                    val activePipReq = livePiPState.activeRequest
                    if (livePiPState.isEpgPipActive && activePipReq != null) {
                        launchLiveFullscreen(activePipReq)
                    } else if (activeStageRow != null) {
                        viewModel.previewChannelInPip(activeStageRow.playbackRequest)
                    }
                },
            )

            // 3. Inline Time Ruler Header aligned with channel rows
            TheaterTimelineHeaderRow(
                timeline = uiState.timelineWindow,
                modifier = Modifier.padding(end = if (showAlphaRail) 30.dp else 0.dp),
            )

            // 4. Unified Full-Width Channel + Inline Timeline List
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                if (uiState.channels.isEmpty()) {
                    if (isSyncing) {
                        LiveTvSyncingState(
                            stage = syncProgress?.stage?.ifBlank { null }
                                ?: if (syncState is IptvSyncState.SyncingEpg) "Syncing TV Guide" else "Syncing Live Channels",
                            detail = syncProgress?.detail?.ifBlank { null } ?: "Large playlists can take a moment…",
                            profileName = syncProgress?.profileName.orEmpty(),
                            contentFocusRequester = contentFocusRequester,
                            railFocusRequester = railFocusRequester,
                            onOpenSettings = onOpenSettings,
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val errorMsg = (syncState as? IptvSyncState.Error)?.message
                                Text(
                                    text = when {
                                        uiState.searchQuery.isNotBlank() ->
                                            "No channels match \"${uiState.searchQuery.trim()}\""
                                        !errorMsg.isNullOrBlank() -> "Sync failed"
                                        else -> "No channels in this group"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TheaterTextPrimary,
                                )
                                Text(
                                    text = when {
                                        uiState.searchQuery.isBlank() && !errorMsg.isNullOrBlank() -> errorMsg
                                        else -> "Try choosing another group or clearing search."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TheaterTextMuted,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                ObsidianTheaterHeaderPill(
                                    label = if (uiState.searchQuery.isNotBlank()) "Clear Search" else "Open Groups",
                                    icon = if (uiState.searchQuery.isNotBlank()) Icons.Rounded.Close else Icons.Rounded.FolderOpen,
                                    modifier = Modifier
                                        .focusRequester(contentFocusRequester)
                                        .focusProperties { canFocus = backgroundCanFocus },
                                    onClick = {
                                        if (uiState.searchQuery.isNotBlank()) viewModel.clearSearchQuery()
                                        else isGroupsRailOpen = true
                                    },
                                )
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = channelListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(end = if (showAlphaRail) 30.dp else 0.dp),
                        contentPadding = PaddingValues(bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        itemsIndexed(
                            items = uiState.channels,
                            key = { idx, row ->
                                if (row.channel.id > 0L) "ch_${row.channel.id}" else "ch_idx_${idx}_${row.channel.externalId}"
                            },
                        ) { index, row ->
                            val rowReq = rowRequesters.getOrPut(row.channel.id) { FocusRequester() }
                            val isEntryTarget = row.channel.id == entryChannelId
                            val isPreviewing = livePiPState.isEpgPipActive &&
                                livePiPState.channelId == row.channel.id

                            LiveTheaterChannelRow(
                                row = row,
                                timeline = uiState.timelineWindow,
                                isPreviewing = isPreviewing,
                                canFocus = backgroundCanFocus,
                                entryRequester = if (isEntryTarget) contentFocusRequester else null,
                                channelRequester = rowReq,
                                upRequester = if (index == 0) pipBoxRequester else null,
                                rightEdgeRequester = if (showAlphaRail) alphaRailEntryRequester else null,
                                onOpenGroupsRail = { isGroupsRailOpen = true },
                                onRowOrCellFocused = { cell ->
                                    stageFocus = StageFocusInfo(row = row, focusedCell = cell)
                                    viewModel.rememberFocusedChannel(
                                        categoryId = uiState.selectedCategoryId,
                                        channelId = row.channel.id,
                                        firstVisibleItemIndex = channelListState.firstVisibleItemIndex,
                                        firstVisibleItemScrollOffset = channelListState.firstVisibleItemScrollOffset,
                                    )
                                },
                                onLivePrimaryAction = {
                                    if (isPlayerOverlayActive) return@LiveTheaterChannelRow
                                    when (LiveTvOkActionPolicy.resolve(livePiPState, row.channel.id)) {
                                        LiveTvOkAction.EXPAND_FULLSCREEN -> launchLiveFullscreen(row.playbackRequest)
                                        LiveTvOkAction.PREVIEW_IN_PIP -> {
                                            viewModel.previewChannelInPip(row.playbackRequest)
                                        }
                                    }
                                },
                                onFutureCellSelected = { cell ->
                                    val timeRange = EpgQueryHelper.formatClockRange(cell.startEpoch, cell.endEpoch)
                                    toastMessage = "${cell.title} · $timeRange"
                                },
                                onLongPress = {
                                    channelQuickActionTarget = ChannelQuickActionTarget(
                                        channel = row.channel,
                                        playbackRequest = row.playbackRequest,
                                    )
                                },
                            )
                        }
                        if (uiState.isChannelListTruncated) {
                            item(key = "truncated_footer") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Showing first ${uiState.channels.size} of ${uiState.totalChannelCount} channels · Pick a Group or Search to narrow down",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                        color = TheaterTextMuted,
                                    )
                                }
                            }
                        }
                    }

                    if (showAlphaRail) {
                        ChannelFastJumpRail(
                            alphaIndex = alphaIndex,
                            activeBucket = activeBucketLabel,
                            entryRequester = alphaRailEntryRequester,
                            topJumpRequester = alphaRailTopJumpRequester,
                            upFocusRequester = searchButtonRequester,
                            onJumpToTopAndFilter = {
                                coroutineScope.launch {
                                    runCatching { channelListState.scrollToItem(0) }
                                    withFrameNanos { }
                                    runCatching { groupsButtonRequester.requestFocus() }
                                }
                            },
                            onJumpToBucket = { targetIndex ->
                                if (isSqlAlphaJumpMode && uiState.sqlAlphaBuckets.isNotEmpty()) {
                                    val letter = ChannelAlphaIndexer.ALL_BUCKETS.getOrNull(targetIndex)
                                    if (letter != null) {
                                        viewModel.selectAlphaJump(letter)
                                        coroutineScope.launch {
                                            runCatching { channelListState.scrollToItem(0) }
                                            withFrameNanos { }
                                            withFrameNanos { }
                                            val firstId = latestRows.firstOrNull()?.channel?.id
                                            if (firstId != null) {
                                                runCatching { rowRequesters[firstId]?.requestFocus() }
                                            }
                                        }
                                    }
                                } else {
                                    coroutineScope.launch {
                                        runCatching { channelListState.scrollToItem(targetIndex) }
                                        val targetId = uiState.channels.getOrNull(targetIndex)?.channel?.id
                                        withFrameNanos { }
                                        if (targetId != null) {
                                            runCatching { rowRequesters[targetId]?.requestFocus() }
                                        }
                                    }
                                }
                            },
                            onExitToChannelList = { jumpIndex ->
                                val idx = jumpIndex ?: channelListState.firstVisibleItemIndex
                                val targetId = uiState.channels.getOrNull(idx)?.channel?.id
                                if (targetId != null) {
                                    runCatching { rowRequesters[targetId]?.requestFocus() }
                                }
                            },
                            canFocus = backgroundCanFocus,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(vertical = 4.dp),
                        )
                    }
                }
            }
        }

        // 5. Slide-Over Minimal Groups Rail (opened by LEFT from slot 0 or `Groups` pill)
        if (isGroupsRailOpen) {
            GroupsSlideOverRail(
                categories = uiState.categories,
                selectedCategoryId = uiState.selectedCategoryId,
                hiddenCategoryCount = uiState.hiddenCategoryCount,
                entryRequester = groupsRailEntryRequester,
                manageButtonRequester = manageGroupsBtnRequester,
                leftExitRequester = railFocusRequester,
                onSelectCategory = { catId ->
                    viewModel.selectCategory(catId)
                    isGroupsRailOpen = false
                    coroutineScope.launch {
                        runCatching { channelListState.scrollToItem(0) }
                        withFrameNanos { }
                        withFrameNanos { }
                        val firstId = latestRows.firstOrNull()?.channel?.id
                        runCatching {
                            if (firstId != null) rowRequesters[firstId]?.requestFocus()
                            else contentFocusRequester.requestFocus()
                        }
                    }
                },
                onLongPressCategory = { cat ->
                    if (cat.id > 0L) {
                        groupActionTarget = cat
                    }
                },
                onOpenManageGroups = {
                    isManageGroupsOpen = true
                },
                onExitToNavigationRail = {
                    isGroupsRailOpen = false
                    coroutineScope.launch {
                        withFrameNanos { }
                        runCatching { railFocusRequester.requestFocus() }
                    }
                },
                onDismiss = {
                    isGroupsRailOpen = false
                    val restoreId = stageFocus?.row?.channel?.id ?: uiState.channels.firstOrNull()?.channel?.id
                    coroutineScope.launch {
                        withFrameNanos { }
                        withFrameNanos { }
                        runCatching {
                            if (restoreId != null) rowRequesters[restoreId]?.requestFocus()
                            else groupsButtonRequester.requestFocus()
                        }
                    }
                },
            )
        }

        // 6. Quiet Obsidian Toast
        if (!toastMessage.isNullOrBlank()) {
            ObsidianCenterToast(
                message = toastMessage.orEmpty(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 26.dp),
            )
        }
    }

    // Search overlay (SQL-scoped across all 50k channels)
    ObsidianInlineSearchOverlay(
        isOpen = isSearchOverlayOpen,
        query = uiState.searchQuery,
        placeholder = "Search channels or numbers...",
        onQueryChange = { viewModel.updateSearchQuery(it) },
        onClear = { viewModel.clearSearchQuery() },
        onDismiss = { isSearchOverlayOpen = false },
    )

    // Manage Groups Dialog
    ManageGroupsDialog(
        isOpen = isManageGroupsOpen,
        categories = uiState.manageableCategories,
        onToggleCategoryHidden = { id, hidden -> viewModel.setCategoryHidden(id, hidden) },
        onShowAll = { viewModel.setAllCategoriesHidden(false) },
        onHideAll = { viewModel.setAllCategoriesHidden(true) },
        onKeepOnlyFiltered = { ids -> viewModel.keepOnlyCategories(ids) },
        onDismiss = { isManageGroupsOpen = false },
    )

    // Long-Press OK Group Sheet (3 minimal items)
    groupActionTarget?.let { target ->
        ObsidianActionSheetDialog(
            title = target.name,
            subtitle = "${target.channelCount} channels",
            options = listOf(
                ObsidianActionSheetOption(
                    label = if (target.isPinned) "Unpin Group" else "Pin Group to Top",
                    onClick = {
                        viewModel.togglePinCategory(target.name)
                        groupActionTarget = null
                    },
                ),
                ObsidianActionSheetOption(
                    label = "Hide Group",
                    onClick = {
                        viewModel.setCategoryHidden(target.id, true)
                        toastMessage = "Hidden \"${target.name}\""
                        groupActionTarget = null
                    },
                ),
                ObsidianActionSheetOption(
                    label = "Manage Groups...",
                    onClick = {
                        groupActionTarget = null
                        isManageGroupsOpen = true
                    },
                ),
            ),
            onDismiss = { groupActionTarget = null },
        )
    }

    // Channel Quick Actions Sheet (Long-Press OK / Menu)
    channelQuickActionTarget?.let { target ->
        ChannelQuickActionsSheet(
            target = target,
            onPlay = {
                channelQuickActionTarget = null
                launchLiveFullscreen(target.playbackRequest)
            },
            onToggleFavorite = {
                viewModel.toggleFavorite(target.channel.id, target.channel.isFavorite)
                channelQuickActionTarget = null
            },
            onFindBackup = {
                val failedChannel = target.channel
                channelQuickActionTarget = null
                backupPickerTarget = failedChannel
                backupPickerLoading = true
                backupCandidates = emptyList()
                coroutineScope.launch {
                    val found = viewModel.findBackupChannels(failedChannel)
                    if (backupPickerTarget?.id == failedChannel.id) {
                        backupCandidates = found
                        backupPickerLoading = false
                    }
                }
            },
            onAssignEpg = {
                channelQuickActionTarget = null
                assignEpgTarget = target.channel
                coroutineScope.launch {
                    assignEpgEntries = viewModel.loadAssignableEpgChannels(target.channel.effectiveName)
                }
            },
            onRemoveFromPlaylist = {
                val idx = uiState.channels.indexOfFirst { it.channel.id == target.channel.id }
                val nextId = uiState.channels.getOrNull(idx + 1)?.channel?.id
                    ?: uiState.channels.getOrNull(idx - 1)?.channel?.id
                viewModel.hideChannel(target.channel.id, nextId)
                val cleanName = ChannelDisplayFormatter.format(target.channel.effectiveName).displayName
                toastMessage = "Removed \"$cleanName\""
                channelQuickActionTarget = null
            },
            onDismiss = { channelQuickActionTarget = null },
        )
    }

    // Backup Feed Picker Dialog
    backupPickerTarget?.let { target ->
        ChannelBackupPickerDialog(
            targetChannelName = target.effectiveName,
            isLoading = backupPickerLoading,
            candidates = backupCandidates,
            onSelectBackup = { mirror ->
                backupPickerTarget = null
                launchLiveFullscreen(
                    PlaybackRequest.LiveChannel(
                        channelId = mirror.id,
                        streamUrl = mirror.streamUrl,
                        channelName = mirror.effectiveName,
                        logoUrl = mirror.logoUrl,
                        categoryId = mirror.categoryId,
                    ),
                )
            },
            onDismiss = { backupPickerTarget = null },
        )
    }

    // Assign EPG Guide Dialog
    assignEpgTarget?.let { channel ->
        AssignEpgGuideDialog(
            channel = channel,
            entries = assignEpgEntries,
            onAssign = { xmltvId ->
                viewModel.assignCustomEpgChannelId(channel.id, xmltvId)
                assignEpgTarget = null
                toastMessage = "Guide assigned"
            },
            onClearOverride = {
                viewModel.assignCustomEpgChannelId(channel.id, null)
                assignEpgTarget = null
                toastMessage = "Guide reset"
            },
            onDismiss = { assignEpgTarget = null },
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ObsidianTheaterHeaderPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    hasIndicator: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(34.dp),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = TheaterPillBg,
            contentColor = TheaterTextPrimary,
            focusedContainerColor = Color.White,
            focusedContentColor = TheaterObsidianGround,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, TheaterBorder), shape = shape),
            focusedBorder = Border(border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White), shape = shape),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                softWrap = false,
            )
            if (hasIndicator) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(TheaterAmber),
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TheaterPreviewStage(
    pipState: LivePiPState,
    pipPlayer: ExoPlayer?,
    isPlayerOverlayActive: Boolean,
    canFocus: Boolean,
    stageRow: LiveTvChannelRowUi?,
    focusedCell: EpgProgramCell?,
    pipRequester: FocusRequester,
    leftRequester: FocusRequester,
    upRequester: FocusRequester,
    downRequester: FocusRequester?,
    onPipClick: () -> Unit,
) {
    val stageShape = RoundedCornerShape(12.dp)
    val videoShape = RoundedCornerShape(10.dp)
    var isPipFocused by remember { mutableStateOf(false) }

    val isPipLive = pipState.isEpgPipActive
    val isFocusedSameAsPip = isPipLive && stageRow != null && pipState.channelId == stageRow.channel.id

    val stageBackdropUrl = stageRow?.currentProgramIconUrl?.takeIf { it.isNotBlank() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(148.dp)
            .clip(stageShape)
            .background(Color(0xFF0B0D12))
            .border(1.dp, TheaterBorder, stageShape),
    ) {
        if (stageBackdropUrl != null) {
            NexTVAsyncImage(
                url = stageBackdropUrl,
                contentDescription = null,
                fallbackLabel = "",
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Low,
                containerColor = Color.Transparent,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.14f },
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to Color(0xF50B0D12),
                        0.38f to Color(0xDE101216),
                        0.72f to Color(0xCC0E1117),
                        1.0f to Color(0xE808090C),
                    ),
                )
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0x4008090C),
                        1.0f to Color(0xB808090C),
                    ),
                ),
        )
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        // Left 16:9 Live Mini PiP / Calm Artwork Slot
        Surface(
            onClick = onPipClick,
            modifier = Modifier
                .width(238.dp)
                .height(134.dp)
                .focusRequester(pipRequester)
                .appleTvFocusBloom(
                    isFocused = isPipFocused,
                    cornerRadius = 10.dp,
                    focusedScale = 1.02f,
                    maxAlpha = 0.22f,
                    spread = 6.dp,
                )
                .focusProperties {
                    this.canFocus = canFocus
                    left = leftRequester
                    right = FocusRequester.Cancel
                    up = upRequester
                    if (downRequester != null) down = downRequester
                }
                .onFocusChanged { isPipFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = videoShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Black,
                contentColor = Color.White,
                focusedContainerColor = Color.Black,
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(border = BorderStroke(1.dp, Color(0x28FFFFFF)), shape = videoShape),
                focusedBorder = Border(border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White), shape = videoShape),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0A0C10)),
                contentAlignment = Alignment.Center,
            ) {
                if (isPipLive && pipPlayer != null && !isPlayerOverlayActive) {
                    ContentFrame(
                        player = pipPlayer,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (pipState.isBuffering) {
                        CircularProgressIndicator(
                            color = TheaterAmber,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    // Subtle top-left LIVE pill inside PiP
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xB808090C))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(TheaterAmber),
                        )
                        Text(
                            text = "LIVE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                            ),
                            color = TheaterTextPrimary,
                            maxLines = 1,
                        )
                    }
                } else if (stageRow != null) {
                    val stageDisplay = remember(stageRow.channel.effectiveName) {
                        ChannelDisplayFormatter.format(stageRow.channel.effectiveName)
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        NexTVAsyncImage(
                            url = stageRow.channel.logoUrl,
                            contentDescription = stageDisplay.displayName,
                            fallbackLabel = stageDisplay.displayName,
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.Medium,
                            containerColor = Color(0xFF141820),
                            modifier = Modifier
                                .width(84.dp)
                                .height(48.dp)
                                .clip(RoundedCornerShape(8.dp)),
                        )
                        Text(
                            text = "Press OK to preview",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = TheaterTextMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Right Focused Show & Channel Details
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (stageRow != null) {
                val displayTitle = focusedCell?.takeIf { !it.isPlaceholder }?.title
                    ?: if (stageRow.hasGuideData) stageRow.currentProgramTitle else "Live Broadcast"
                val displayTime = focusedCell?.takeIf { !it.isPlaceholder }?.let {
                    EpgQueryHelper.formatClockRange(it.startEpoch, it.endEpoch)
                } ?: stageRow.currentProgramTimeRange
                val displayDesc = focusedCell?.takeIf { !it.isPlaceholder }?.description
                    ?: stageRow.currentProgramDescription
                val isCellFuture = focusedCell?.isFuture == true

                val stageDisplay = remember(stageRow.channel.effectiveName) {
                    ChannelDisplayFormatter.format(stageRow.channel.effectiveName)
                }
                val liveTelemetryBadge = if (isFocusedSameAsPip) {
                    pipState.decodedStreamBadge?.takeIf { it.isNotBlank() }
                } else {
                    null
                }
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Text(
                            text = "${stageRow.displayNumber}",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = TheaterAmber,
                            maxLines = 1,
                        )
                        Text(
                            text = stageDisplay.displayName,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = TheaterTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        stageDisplay.qualityBadges.forEach { badge ->
                            TheaterMutedBadgePill(label = badge)
                        }
                        if (liveTelemetryBadge != null) {
                            TheaterMutedBadgePill(label = liveTelemetryBadge, isAccent = true)
                        }
                        if (isFocusedSameAsPip) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color(0x26E5A93C))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "PREVIEWING",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.6.sp,
                                    ),
                                    color = TheaterAmber,
                                    maxLines = 1,
                                )
                            }
                        } else if (isCellFuture) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color(0x1FFFFFFF))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "UPCOMING",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.6.sp,
                                    ),
                                    color = TheaterTextSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = TheaterTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (displayTime != null || (stageRow.hasGuideData && !isCellFuture)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (displayTime != null) {
                                Text(
                                    text = displayTime,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                    color = TheaterTextMuted,
                                    maxLines = 1,
                                )
                            }
                            if (stageRow.hasGuideData && !isCellFuture && stageRow.progressFraction > 0f) {
                                Box(
                                    modifier = Modifier
                                        .width(120.dp)
                                        .height(3.dp)
                                        .clip(CircleShape)
                                        .background(Color(0x28FFFFFF)),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(stageRow.progressFraction.coerceIn(0.02f, 1f))
                                            .fillMaxHeight()
                                            .background(TheaterAmber),
                                    )
                                }
                            }
                        }
                    }

                    if (!displayDesc.isNullOrBlank()) {
                        Text(
                            text = displayDesc,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                            ),
                            color = TheaterTextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val upNextText = stageRow.nextProgramTitle?.let { nextTitle ->
                        val t = stageRow.nextProgramTimeRange?.let { " · $it" }.orEmpty()
                        "Up Next: $nextTitle$t"
                    }.orEmpty()
                    Text(
                        text = upNextText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = TheaterTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (isFocusedSameAsPip) "OK fullscreen · Hold OK options" else "OK preview · Hold OK options",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = TheaterTextMuted.copy(alpha = 0.72f),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TheaterTimelineHeaderRow(
    timeline: EpgTimelineWindow,
    modifier: Modifier = Modifier,
) {
    val zoneId = remember { ZoneId.systemDefault() }
    val ticks = remember(timeline.windowStartMs, timeline.windowEndMs) {
        val list = ArrayList<String>(5)
        for (i in 0 until 4) {
            val ms = timeline.windowStartMs + (i * 45L * 60L * 1_000L)
            if (i == 0) {
                list.add("Now")
            } else {
                list.add(Instant.ofEpochMilli(ms).atZone(zoneId).toLocalTime().format(TIME_LABEL_FORMATTER))
            }
        }
        list
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(22.dp)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "CHANNEL",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.9.sp,
            ),
            color = TheaterTextMuted,
            modifier = Modifier
                .width(232.dp)
                .padding(start = 10.dp),
        )
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ticks.forEachIndexed { idx, label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = if (idx == 0) FontWeight.SemiBold else FontWeight.Medium,
                        letterSpacing = 0.6.sp,
                    ),
                    color = if (idx == 0) TheaterAmber else TheaterTextMuted,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LiveTheaterChannelRow(
    row: LiveTvChannelRowUi,
    timeline: EpgTimelineWindow,
    isPreviewing: Boolean,
    canFocus: Boolean,
    entryRequester: FocusRequester?,
    channelRequester: FocusRequester,
    upRequester: FocusRequester?,
    rightEdgeRequester: FocusRequester?,
    onOpenGroupsRail: () -> Unit,
    onRowOrCellFocused: (EpgProgramCell?) -> Unit,
    onLivePrimaryAction: () -> Unit,
    onFutureCellSelected: (EpgProgramCell) -> Unit,
    onLongPress: () -> Unit,
) {
    val cellShape = RoundedCornerShape(9.dp)
    val rowHeight = 58.dp
    val cells = remember(row.timelineCells, row.hasGuideData) {
        if (!row.hasGuideData && row.timelineCells.all { it.isPlaceholder }) {
            emptyList()
        } else {
            row.timelineCells.take(4)
        }
    }
    val cellRequesters = remember(cells.size) { List(cells.size) { FocusRequester() } }
    val firstTimelineRequester = cellRequesters.firstOrNull()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowHeight),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Pinned Left Channel Cell
        Surface(
            onClick = onLivePrimaryAction,
            modifier = Modifier
                .width(232.dp)
                .fillMaxHeight()
                .focusRequester(channelRequester)
                .then(if (entryRequester != null) Modifier.focusRequester(entryRequester) else Modifier)
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.DirectionLeft) {
                        onOpenGroupsRail()
                        true
                    } else {
                        false
                    }
                }
                .focusProperties {
                    this.canFocus = canFocus
                    left = FocusRequester.Cancel
                    if (upRequester != null) up = upRequester
                    if (firstTimelineRequester != null) right = firstTimelineRequester
                    else if (rightEdgeRequester != null) right = rightEdgeRequester
                }
                .tvLongPressAndMenu(onTrigger = onLongPress)
                .onFocusChanged { if (it.isFocused) onRowOrCellFocused(cells.firstOrNull()) },
            shape = ClickableSurfaceDefaults.shape(shape = cellShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (isPreviewing) Color(0xFF171B24) else TheaterCellBg,
                contentColor = TheaterTextPrimary,
                focusedContainerColor = TheaterCellFocusedBg,
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(
                        1.dp,
                        if (isPreviewing) TheaterAmber.copy(alpha = 0.55f) else TheaterHairline,
                    ),
                    shape = cellShape,
                ),
                focusedBorder = Border(border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White), shape = cellShape),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            val rowDisplay = remember(row.channel.effectiveName) {
                ChannelDisplayFormatter.format(row.channel.effectiveName)
            }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "${row.displayNumber}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = if (isPreviewing) TheaterAmber else TheaterTextMuted,
                    maxLines = 1,
                    modifier = Modifier.width(30.dp),
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF15181F))
                        .border(1.dp, Color(0x1EFFFFFF), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    NexTVAsyncImage(
                        url = row.channel.logoUrl,
                        contentDescription = null,
                        fallbackLabel = rowDisplay.displayName,
                        contentScale = ContentScale.Fit,
                        filterQuality = FilterQuality.Medium,
                        containerColor = Color.Transparent,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(3.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = rowDisplay.displayName,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isPreviewing || rowDisplay.qualityBadges.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (isPreviewing) {
                                Box(
                                    modifier = Modifier
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(TheaterAmber),
                                )
                                Text(
                                    text = "Previewing",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = TheaterAmber,
                                    maxLines = 1,
                                )
                            }
                            rowDisplay.qualityBadges.forEach { badge ->
                                TheaterMutedBadgePill(label = badge, compact = true)
                            }
                        }
                    }
                }
                if (row.channel.isFavorite) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = "Favorite",
                        tint = TheaterAmber,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }

        // Right Inline Horizontal Now & Upcoming Timeline Cells
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (cells.isEmpty()) {
                // Single calm full-width bar for channels without EPG so D-pad never snags
                Surface(
                    onClick = onLivePrimaryAction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .focusProperties {
                            this.canFocus = canFocus
                            left = channelRequester
                            if (upRequester != null) up = upRequester
                            if (rightEdgeRequester != null) right = rightEdgeRequester
                        }
                        .tvLongPressAndMenu(onTrigger = onLongPress)
                        .onFocusChanged { if (it.isFocused) onRowOrCellFocused(null) },
                    shape = ClickableSurfaceDefaults.shape(shape = cellShape),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color(0xFF0C0F14),
                        contentColor = TheaterTextMuted,
                        focusedContainerColor = TheaterCellFocusedBg,
                        focusedContentColor = TheaterTextPrimary,
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(border = BorderStroke(1.dp, TheaterHairline), shape = cellShape),
                        focusedBorder = Border(border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White), shape = cellShape),
                    ),
                    glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(if (isPreviewing) TheaterAmber else TheaterTextMuted.copy(alpha = 0.5f)),
                        )
                        Text(
                            text = "Live Broadcast",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Normal,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            } else {
                cells.forEachIndexed { cellIdx, cell ->
                    val durationMinutes = ((cell.visibleEndMs - cell.visibleStartMs) / 60_000L).coerceAtLeast(25L)
                    val cellWeight = durationMinutes.toFloat().coerceIn(25f, 120f)
                    val isLiveCell = cell.isLiveNow
                    val handleCellClick: () -> Unit = {
                        if (isLiveCell || cell.isPlaceholder) {
                            onLivePrimaryAction()
                        } else {
                            onFutureCellSelected(cell)
                        }
                    }

                    Surface(
                        onClick = handleCellClick,
                        modifier = Modifier
                            .weight(cellWeight)
                            .fillMaxHeight()
                            .focusRequester(cellRequesters[cellIdx])
                            .focusProperties {
                                this.canFocus = canFocus
                                left = if (cellIdx == 0) channelRequester else cellRequesters[cellIdx - 1]
                                right = when {
                                    cellIdx < cellRequesters.lastIndex -> cellRequesters[cellIdx + 1]
                                    rightEdgeRequester != null -> rightEdgeRequester
                                    else -> FocusRequester.Cancel
                                }
                                if (upRequester != null) up = upRequester
                            }
                            .tvLongPressAndMenu(onTrigger = onLongPress)
                            .onFocusChanged { if (it.isFocused) onRowOrCellFocused(cell) },
                        shape = ClickableSurfaceDefaults.shape(shape = cellShape),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isLiveCell) TheaterCellLiveBg else TheaterCellBg,
                            contentColor = if (cell.isPlaceholder) TheaterTextMuted else TheaterTextPrimary,
                            focusedContainerColor = TheaterCellFocusedBg,
                            focusedContentColor = Color.White,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(
                                border = BorderStroke(
                                    1.dp,
                                    if (isLiveCell && isPreviewing) TheaterAmber.copy(alpha = 0.5f) else TheaterHairline,
                                ),
                                shape = cellShape,
                            ),
                            focusedBorder = Border(border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White), shape = cellShape),
                        ),
                        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 11.dp, vertical = 7.dp),
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = if (cell.isPlaceholder) "Live Broadcast" else cell.title,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 12.5.sp,
                                        fontWeight = if (isLiveCell && !cell.isPlaceholder) FontWeight.Medium else FontWeight.Normal,
                                    ),
                                    color = if (cell.isPlaceholder) TheaterTextMuted else TheaterTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!cell.isPlaceholder) {
                                    Text(
                                        text = EpgQueryHelper.formatClockRange(cell.startEpoch, cell.endEpoch),
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = TheaterTextMuted,
                                        maxLines = 1,
                                    )
                                }
                            }
                            // Subtle amber progress line strictly on active live program cell
                            if (isLiveCell && !cell.isPlaceholder && row.progressFraction > 0f) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .height(2.5.dp)
                                        .background(Color(0x22FFFFFF)),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(row.progressFraction.coerceIn(0.02f, 1f))
                                            .fillMaxHeight()
                                            .background(TheaterAmber),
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

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GroupsSlideOverRail(
    categories: List<LiveTvCategoryItem>,
    selectedCategoryId: Long,
    hiddenCategoryCount: Int,
    entryRequester: FocusRequester,
    manageButtonRequester: FocusRequester,
    leftExitRequester: FocusRequester,
    onSelectCategory: (Long) -> Unit,
    onLongPressCategory: (LiveTvCategoryItem) -> Unit,
    onOpenManageGroups: () -> Unit,
    onExitToNavigationRail: () -> Unit,
    onDismiss: () -> Unit,
) {
    var entered by remember { mutableStateOf(false) }
    var railHasFocus by remember { mutableStateOf(false) }
    val groupListState = rememberLazyListState()
    val targetGroupIndex = remember(categories, selectedCategoryId) {
        LiveTvGroupsRailFocusPolicy.resolveTargetGroupIndex(
            categories = categories,
            selectedCategoryId = selectedCategoryId,
        )
    }
    val offsetX by animateDpAsState(
        targetValue = if (entered) 0.dp else (-260).dp,
        animationSpec = tween(durationMillis = 160),
        label = "groupsRailSlide",
    )

    LaunchedEffect(Unit) {
        entered = true
        if (targetGroupIndex >= 0) {
            runCatching { groupListState.scrollToItem(targetGroupIndex) }
        }
        val primaryTarget = if (targetGroupIndex >= 0) entryRequester else manageButtonRequester
        for (attempt in 0 until 6) {
            withFrameNanos { }
            if (attempt == 0) withFrameNanos { }
            val landed = runCatching { primaryTarget.requestFocus() }.getOrElse { false }
            if (landed && (railHasFocus || attempt >= 2)) break
            delay(24L)
        }
        if (!railHasFocus) {
            runCatching { manageButtonRequester.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
    ) {
        val drawerShape = RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp)
        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = offsetX)
                .width(248.dp)
                .fillMaxHeight()
                .clip(drawerShape)
                .background(Color(0xF5101216))
                .border(1.dp, TheaterBorder, drawerShape)
                .onFocusChanged { railHasFocus = it.hasFocus }
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Groups",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = TheaterTextPrimary,
                )
                Text(
                    text = "Hold OK to edit",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = TheaterTextMuted,
                )
            }

            LazyColumn(
                state = groupListState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(
                    items = categories,
                    key = { idx, cat ->
                        if (cat.id != 0L) "grp_rail_${cat.id}" else "grp_rail_idx_$idx"
                    },
                ) { index, cat ->
                    val isSelected = cat.id == selectedCategoryId
                    val isFocusTarget = index == targetGroupIndex
                    val isLastItem = index == categories.lastIndex
                    val shape = RoundedCornerShape(9.dp)

                    Surface(
                        onClick = { onSelectCategory(cat.id) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .then(if (isFocusTarget) Modifier.focusRequester(entryRequester) else Modifier)
                            .onPreviewKeyEvent { keyEvent ->
                                if (keyEvent.type == KeyEventType.KeyDown) {
                                    when (keyEvent.key) {
                                        Key.DirectionLeft -> {
                                            onExitToNavigationRail()
                                            true
                                        }
                                        Key.DirectionRight -> {
                                            onDismiss()
                                            true
                                        }
                                        Key.DirectionDown -> if (isLastItem) {
                                            runCatching { manageButtonRequester.requestFocus() }
                                            true
                                        } else {
                                            false
                                        }
                                        else -> false
                                    }
                                } else {
                                    false
                                }
                            }
                            .focusProperties {
                                left = leftExitRequester
                                right = FocusRequester.Cancel
                                if (isLastItem) down = manageButtonRequester
                            }
                            .tvLongPressAndMenu(onTrigger = { onLongPressCategory(cat) }),
                        shape = ClickableSurfaceDefaults.shape(shape = shape),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isSelected) Color(0x1EE5A93C) else Color.Transparent,
                            contentColor = if (isSelected) TheaterTextPrimary else TheaterTextSecondary,
                            focusedContainerColor = Color(0xFF1F2430),
                            focusedContentColor = Color.White,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) TheaterAmber.copy(alpha = 0.45f) else Color.Transparent,
                                ),
                                shape = shape,
                            ),
                            focusedBorder = Border(border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White), shape = shape),
                        ),
                        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(16.dp)
                                        .clip(CircleShape)
                                        .background(TheaterAmber),
                                )
                            } else if (cat.isCustomGroup) {
                                Icon(
                                    imageVector = Icons.Rounded.Bookmarks,
                                    contentDescription = "Custom Group",
                                    tint = TheaterAmber.copy(alpha = 0.85f),
                                    modifier = Modifier.size(13.dp),
                                )
                            } else if (cat.id == LiveTvUiState.RECENT_CATEGORY_ID) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = "Recent",
                                    tint = TheaterTextMuted,
                                    modifier = Modifier.size(13.dp),
                                )
                            } else if (cat.isPinned) {
                                Icon(
                                    imageVector = Icons.Rounded.PushPin,
                                    contentDescription = "Pinned",
                                    tint = TheaterAmber.copy(alpha = 0.85f),
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                            Text(
                                text = cat.name,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${cat.channelCount}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = TheaterTextMuted,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Clean bottom Manage Groups action
            val manageShape = RoundedCornerShape(9.dp)
            Surface(
                onClick = onOpenManageGroups,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .focusRequester(manageButtonRequester)
                    .onPreviewKeyEvent { keyEvent ->
                        if (keyEvent.type == KeyEventType.KeyDown) {
                            when (keyEvent.key) {
                                Key.DirectionLeft -> {
                                    onExitToNavigationRail()
                                    true
                                }
                                Key.DirectionRight -> {
                                    onDismiss()
                                    true
                                }
                                else -> false
                            }
                        } else {
                            false
                        }
                    }
                    .focusProperties {
                        left = leftExitRequester
                        right = FocusRequester.Cancel
                        down = FocusRequester.Cancel
                    },
                shape = ClickableSurfaceDefaults.shape(shape = manageShape),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = TheaterPillBg,
                    contentColor = TheaterTextPrimary,
                    focusedContainerColor = Color.White,
                    focusedContentColor = TheaterObsidianGround,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(border = BorderStroke(1.dp, TheaterBorder), shape = manageShape),
                    focusedBorder = Border(border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White), shape = manageShape),
                ),
                glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = if (hiddenCategoryCount > 0) "Manage Groups ($hiddenCategoryCount hidden)" else "Manage Groups...",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun TheaterMutedBadgePill(
    label: String,
    compact: Boolean = false,
    isAccent: Boolean = false,
) {
    val shape = RoundedCornerShape(4.dp)
    val bgColor = if (isAccent) Color(0x1EE5A93C) else Color(0x18FFFFFF)
    val borderColor = if (isAccent) TheaterAmber.copy(alpha = 0.35f) else Color(0x1FFFFFFF)
    val textColor = if (isAccent) TheaterAmber else TheaterTextSecondary
    Box(
        modifier = Modifier
            .clip(shape)
            .background(bgColor)
            .border(0.75.dp, borderColor, shape)
            .padding(
                horizontal = if (compact) 4.dp else 6.dp,
                vertical = if (compact) 1.dp else 2.dp,
            ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = if (compact) 8.5.sp else 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.3.sp,
                fontFeatureSettings = "tnum",
            ),
            color = textColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LiveTvSyncingState(
    stage: String,
    detail: String,
    profileName: String,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
) {
    val cardShape = RoundedCornerShape(14.dp)
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            onClick = onOpenSettings,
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
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(
                        color = TheaterAmber,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stage,
                            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 20.sp),
                            color = NexTVTextPrimary,
                            maxLines = 1,
                        )
                        if (profileName.isNotBlank()) {
                            Text(
                                text = profileName,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                color = TheaterAmber,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodyLarge,
                    color = NexTVTextSecondary,
                    maxLines = 2,
                )
                Text(
                    text = "View details in Settings",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = TheaterAmber,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LiveTvEmptyState(
    title: String,
    message: String,
    actionLabel: String,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onAction: () -> Unit,
) {
    val cardShape = RoundedCornerShape(14.dp)
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            onClick = onAction,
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
                        imageVector = Icons.Rounded.AddCircleOutline,
                        contentDescription = null,
                        tint = NexTVLiveRed,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = NexTVTextPrimary,
                    )
                }
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = NexTVTextSecondary,
                )
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = NexTVLiveRed,
                )
            }
        }
    }
}

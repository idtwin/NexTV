package com.nextv.feature.livetv

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.wrapContentWidth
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
import androidx.compose.material.icons.rounded.KeyboardArrowDown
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.nextv.core.crypto.LiveGuideLayout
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
import com.nextv.ui.components.LocalIsRailFocused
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

private val AmbientObsidianCanvas = Color(0xFF090A0D)
private val AmbientGlassSurface = Color(0xCC14161B)
private val AmbientGlassElevated = Color(0xB817191F)
private val AmbientGlassFocused = Color(0xE622252E)
private val AmbientGlassPreview = Color(0xD81B1D24)
private val AmbientGlassLiveCell = Color(0xD61A1C22)
private val AmbientLogoTileBg = Color(0xFF1A1B20)
private val AmbientBadgeBg = Color(0xCC1E2027)
private val AmbientTrackBg = Color(0xFF2B2D35)
private val AmbientBorder = Color.White.copy(alpha = 0.09f)
private val AmbientHairline = Color.White.copy(alpha = 0.07f)
private val AmbientAmber = Color(0xFFE5A93C)
private val AmbientPlayheadAmber = Color(0xBFE5A93C)
private val AmbientObsidianDark = Color(0xFF090A0D)
private val AmbientTextPrimary = Color(0xFFF4F5F7)
private val AmbientTextSecondary = Color(0xFFB4B9C4)
private val AmbientTextMuted = Color(0xFF9BA1AE)

private val TimelineRulerFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

data class PositionedTimelineCell(
    val cell: EpgProgramCell,
    val startOffsetDp: Float,
    val widthDp: Float,
)

data class TimelineRulerTick(
    val epochMs: Long,
    val label: String,
    val offsetDp: Float,
    val isNow: Boolean,
)

/**
 * Pure geometry helper for the restored scrollable Live TV Timeline Guide.
 * Computes non-overlapping duration-proportional cells, 30-minute ruler ticks,
 * and clamped horizontal scroll targets so D-pad stepping always stays visible.
 */
object LiveTimelineLayout {
    val TIMELINE_CHANNEL_COL_WIDTH: Dp = 228.dp
    val TIMELINE_COL_GAP: Dp = 10.dp
    const val TIMELINE_DP_PER_MINUTE: Float = 4.6f
    const val MIN_TIMELINE_CELL_WIDTH_DP: Float = 112f
    const val TIMELINE_CELL_GAP_DP: Float = 6f
    const val MIN_FIRST_TICK_OFFSET_MS: Long = 12L * 60_000L
    private const val HALF_HOUR_MS: Long = 30L * 60_000L

    fun buildPositionedCells(
        cells: List<EpgProgramCell>,
        nowMs: Long,
        dpPerMinute: Float = TIMELINE_DP_PER_MINUTE,
    ): List<PositionedTimelineCell> {
        if (cells.isEmpty() || dpPerMinute <= 0f) return emptyList()
        val result = ArrayList<PositionedTimelineCell>(cells.size)
        var cursorDp = 0f
        for (cell in cells) {
            if (cell.visibleEndMs <= nowMs) continue
            val effectiveStartMs = maxOf(cell.visibleStartMs, nowMs)
            val durationMinutes = ((cell.visibleEndMs - effectiveStartMs).coerceAtLeast(60_000L)) / 60_000f
            val widthDp = maxOf(MIN_TIMELINE_CELL_WIDTH_DP, durationMinutes * dpPerMinute)
            result.add(
                PositionedTimelineCell(
                    cell = cell,
                    startOffsetDp = cursorDp,
                    widthDp = widthDp,
                ),
            )
            cursorDp += widthDp + TIMELINE_CELL_GAP_DP
        }
        return result
    }

    fun buildRulerTicks(
        nowMs: Long,
        windowEndMs: Long,
        dpPerMinute: Float = TIMELINE_DP_PER_MINUTE,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<TimelineRulerTick> {
        if (dpPerMinute <= 0f) return emptyList()
        val ticks = mutableListOf(
            TimelineRulerTick(
                epochMs = nowMs,
                label = "Now",
                offsetDp = 0f,
                isNow = true,
            ),
        )
        val firstHalfHour = ((nowMs / HALF_HOUR_MS) + 1L) * HALF_HOUR_MS
        var tickMs = if (firstHalfHour - nowMs < MIN_FIRST_TICK_OFFSET_MS) {
            firstHalfHour + HALF_HOUR_MS
        } else {
            firstHalfHour
        }
        while (tickMs <= windowEndMs) {
            val offsetDp = ((tickMs - nowMs).toFloat() / 60_000f) * dpPerMinute
            val label = Instant.ofEpochMilli(tickMs).atZone(zoneId).format(TimelineRulerFormatter)
            ticks.add(
                TimelineRulerTick(
                    epochMs = tickMs,
                    label = label,
                    offsetDp = offsetDp,
                    isNow = false,
                ),
            )
            tickMs += HALF_HOUR_MS
        }
        return ticks
    }

    fun computeNextScrollDp(
        currentScrollDp: Float,
        cellStartDp: Float,
        cellEndDp: Float,
        viewportWidthDp: Float,
        edgePaddingDp: Float = 16f,
    ): Float {
        if (viewportWidthDp <= 0f) return 0f
        val safeCurrent = currentScrollDp.coerceAtLeast(0f)
        val cellWidth = (cellEndDp - cellStartDp).coerceAtLeast(0f)
        if (cellWidth >= viewportWidthDp) {
            return cellStartDp.coerceAtLeast(0f)
        }
        return when {
            cellStartDp < safeCurrent + edgePaddingDp ->
                (cellStartDp - edgePaddingDp).coerceAtLeast(0f)
            cellEndDp > safeCurrent + viewportWidthDp - edgePaddingDp ->
                (cellEndDp - viewportWidthDp + edgePaddingDp).coerceAtLeast(0f)
            else -> safeCurrent
        }
    }
}

sealed interface LiveTvBackAction {
    data class ExpandPipToFullscreen(val request: PlaybackRequest.LiveChannel) : LiveTvBackAction
    data object SuppressBounce : LiveTvBackAction
    data object Fallthrough : LiveTvBackAction
}

object LiveTvBackToPipPolicy {
    const val MINIMIZE_COOLDOWN_MS: Long = 350L

    fun resolveBackAction(
        pipState: LivePiPState,
        hasOpenOverlayOrDialog: Boolean,
        nowMs: Long,
        cooldownMs: Long = MINIMIZE_COOLDOWN_MS,
    ): LiveTvBackAction {
        if (hasOpenOverlayOrDialog) return LiveTvBackAction.Fallthrough
        val activeReq = pipState.activeRequest
        val hasActivePipStream = pipState.isEpgPipActive &&
            activeReq != null &&
            pipState.errorMessage == null &&
            (pipState.isPlaying || pipState.isBuffering || pipState.streamUrl.isNotBlank())
        if (!hasActivePipStream) return LiveTvBackAction.Fallthrough
        val enteredAt = pipState.enteredEpgPipAtMs
        if (enteredAt > 0L) {
            val elapsed = nowMs - enteredAt
            if (elapsed in 0L until cooldownMs) {
                return LiveTvBackAction.SuppressBounce
            }
        }
        return LiveTvBackAction.ExpandPipToFullscreen(activeReq)
    }
}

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
 * - Ultra-clean header with clickable active group title (`<Group> ▾`) + direct `Manage` and `Search` pills.
 * - Top compact 16:9 Live Mini PiP + focused show details stage.
 * - Full-width channel list with inline horizontal Now & Upcoming timeline cells (single calm bar when no EPG).
 * - TiviMate-style `OK`: 1st `OK` previews in Mini PiP; 2nd `OK` on same healthy channel expands fullscreen
 *   with zero re-buffering via [LiveTvViewModel.prepareFullscreenExpansion].
 * - `LEFT` from slot 0 or clicking `<Group> ▾` opens the minimal slide-over Groups Rail (with Long-Press `OK` Pin/Hide & `Manage Groups...`).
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
    val isRailFocused = LocalIsRailFocused.current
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

    val groupTitleRequester = remember { FocusRequester() }
    val manageButtonRequester = remember { FocusRequester() }
    val searchButtonRequester = remember { FocusRequester() }
    val clearSearchRequester = remember { FocusRequester() }
    val pipBoxRequester = remember { FocusRequester() }
    val groupsRailEntryRequester = remember { FocusRequester() }
    val manageGroupsBtnRequester = remember { FocusRequester() }
    val alphaRailEntryRequester = remember { FocusRequester() }
    val alphaRailTopJumpRequester = remember { FocusRequester() }
    val rowRequesters = remember { HashMap<Long, FocusRequester>() }
    val channelListState = rememberLazyListState()
    var targetTimelineScrollDp by remember { mutableStateOf(0f) }
    var timelineViewportWidthDp by remember { mutableStateOf(0f) }
    val animatedTimelineScrollDp by animateDpAsState(
        targetValue = targetTimelineScrollDp.dp,
        animationSpec = tween(durationMillis = 150),
        label = "liveTimelineScroll",
    )

    LaunchedEffect(uiState.selectedCategoryId, uiState.searchQuery, uiState.guideLayout) {
        targetTimelineScrollDp = 0f
    }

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
                val restoredManage = runCatching { manageButtonRequester.requestFocus() }.getOrElse { false }
                if (!restoredManage) {
                    val targetRowId = stageFocus?.row?.channel?.id ?: latestRows.firstOrNull()?.channel?.id
                    val focused = targetRowId?.let { id -> runCatching { rowRequesters[id]?.requestFocus() }.getOrElse { false } } == true
                    if (!focused) {
                        runCatching { groupTitleRequester.requestFocus() }
                    }
                }
            }
        }
        wasManageGroupsOpen = isManageGroupsOpen
    }

    // Restore focus to active PiP / synced session channel row on return from fullscreen playback
    // Only fires when playbackReturnTick > 0 so hovering NavigationRail tabs never steals focus.
    LaunchedEffect(playbackReturnTick, isTabActive) {
        if (!isTabActive || playbackReturnTick <= 0) return@LaunchedEffect
        val desiredChannelId = latestPipState.channelId ?: viewModel.activeSessionChannelId()
        if (desiredChannelId != null && latestRows.none { it.channel.id == desiredChannelId }) {
            withTimeoutOrNull(400L) {
                snapshotFlow { latestRows }.first { rows ->
                    rows.any { it.channel.id == desiredChannelId }
                }
            }
        }
        val rowsNow = latestRows
        val targetId = viewModel.resolveReturnChannelId(
            visibleChannels = rowsNow,
            activePipChannelId = desiredChannelId,
        ) ?: run {
            withFrameNanos { }
            runCatching { pipBoxRequester.requestFocus() }
            return@LaunchedEffect
        }
        val targetIndex = rowsNow.indexOfFirst { it.channel.id == targetId }
        if (targetIndex >= 0) {
            val targetRow = rowsNow[targetIndex]
            stageFocus = StageFocusInfo(
                row = targetRow,
                focusedCell = targetRow.timelineCells.firstOrNull { it.isLiveNow && !it.isPlaceholder }
                    ?: targetRow.timelineCells.firstOrNull(),
            )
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

    // Back handling hierarchy: modal dialogs -> groups rail -> instant expand active Mini PiP -> shell NavigationRail
    val hasAnyLiveOverlayOpen = isGroupsRailOpen ||
        isManageGroupsOpen ||
        isSearchOverlayOpen ||
        groupActionTarget != null ||
        channelQuickActionTarget != null ||
        backupPickerTarget != null ||
        assignEpgTarget != null
    val canBackReturnToPip = isTabActive &&
        !isPlayerOverlayActive &&
        !isRailFocused &&
        !hasAnyLiveOverlayOpen &&
        livePiPState.isEpgPipActive &&
        livePiPState.activeRequest != null &&
        livePiPState.errorMessage == null

    if (canBackReturnToPip) {
        BackHandler(enabled = true) {
            when (
                val action = LiveTvBackToPipPolicy.resolveBackAction(
                    pipState = latestPipState,
                    hasOpenOverlayOrDialog = false,
                    nowMs = SystemClock.elapsedRealtime(),
                )
            ) {
                is LiveTvBackAction.ExpandPipToFullscreen -> launchLiveFullscreen(action.request)
                LiveTvBackAction.SuppressBounce -> Unit
                LiveTvBackAction.Fallthrough -> Unit
            }
        }
    }

    BackHandler(enabled = isGroupsRailOpen && !isManageGroupsOpen && groupActionTarget == null) {
        isGroupsRailOpen = false
        val restoreId = stageFocus?.row?.channel?.id ?: uiState.channels.firstOrNull()?.channel?.id
        coroutineScope.launch {
            withFrameNanos { }
            withFrameNanos { }
            runCatching {
                if (restoreId != null) rowRequesters[restoreId]?.requestFocus()
                else groupTitleRequester.requestFocus()
            }
        }
    }

    val backgroundCanFocus = LiveTvGroupsRailFocusPolicy.isBackgroundFocusable(
        isGroupsRailOpen = isGroupsRailOpen,
        isPlayerOverlayActive = isPlayerOverlayActive,
    )
    val activeStageRow = stageFocus?.row ?: uiState.channels.firstOrNull()
    val focusedCell = stageFocus?.focusedCell
    val isTimelineLayout = uiState.guideLayout == LiveGuideLayout.TIMELINE

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AmbientObsidianCanvas),
    ) {
        // Ambient Cinema upper wash: cheap radial/linear Brush glow + ultra-faint program artwork vignette (zero blur, zero Offscreen)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .align(Alignment.TopCenter)
                .clipToBounds()
                .drawBehind {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                AmbientAmber.copy(alpha = 0.14f),
                                Color(0xFF3A2B18).copy(alpha = 0.14f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.84f, size.height * 0.14f),
                            radius = size.width * 0.62f,
                        ),
                    )
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF3A2B18).copy(alpha = 0.10f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.22f, size.height * 0.34f),
                            radius = size.width * 0.50f,
                        ),
                    )
                },
        ) {
            val ambientArtUrl = activeStageRow?.currentProgramIconUrl?.takeIf { it.isNotBlank() }
            if (ambientArtUrl != null) {
                NexTVAsyncImage(
                    url = ambientArtUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Low,
                    containerColor = Color.Transparent,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 0.10f },
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.55f to AmbientObsidianCanvas.copy(alpha = 0.45f),
                            1.0f to AmbientObsidianCanvas,
                        ),
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = backgroundCanFocus }
                .padding(end = headerEndPadding.coerceAtMost(20.dp)),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 1. Ultra-minimal Header Bar (Clickable Group Title + direct Manage & Search pills)
            val hasClearPill = uiState.searchQuery.isNotBlank() || uiState.alphaJumpLetter != null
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
                    val titleShape = RoundedCornerShape(10.dp)
                    Surface(
                        onClick = { isGroupsRailOpen = true },
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .height(36.dp)
                            .focusRequester(groupTitleRequester)
                            .focusProperties {
                                canFocus = backgroundCanFocus
                                left = railFocusRequester
                                right = if (hasClearPill) clearSearchRequester else manageButtonRequester
                                up = FocusRequester.Cancel
                                down = pipBoxRequester
                            },
                        shape = ClickableSurfaceDefaults.shape(shape = titleShape),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color.Transparent,
                            contentColor = Color.White,
                            focusedContainerColor = AmbientGlassElevated,
                            focusedContentColor = Color.White,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(border = BorderStroke(1.dp, Color.Transparent), shape = titleShape),
                            focusedBorder = Border(border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White), shape = titleShape),
                        ),
                        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = activeGroupTitle,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = (-0.2).sp,
                                ),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Open Groups",
                                tint = AmbientTextSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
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
                        color = AmbientTextMuted,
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
                                .background(AmbientGlassElevated)
                                .border(1.dp, AmbientAmber.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            CircularProgressIndicator(
                                color = AmbientAmber,
                                strokeWidth = 1.5.dp,
                                modifier = Modifier.size(10.dp),
                            )
                            Text(
                                text = pillText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = AmbientAmber,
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
                    if (hasClearPill) {
                        ObsidianTheaterHeaderPill(
                            label = if (uiState.searchQuery.isNotBlank()) "Clear" else "All A–Z",
                            icon = Icons.Rounded.Close,
                            modifier = Modifier
                                .focusRequester(clearSearchRequester)
                                .focusProperties {
                                    canFocus = backgroundCanFocus
                                    left = groupTitleRequester
                                    right = manageButtonRequester
                                    down = pipBoxRequester
                                },
                            onClick = {
                                if (uiState.searchQuery.isNotBlank()) viewModel.clearSearchQuery()
                                else viewModel.clearAlphaJump()
                            },
                        )
                    }
                    ObsidianTheaterHeaderPill(
                        label = "Manage",
                        icon = Icons.Rounded.Tune,
                        hasIndicator = uiState.hiddenCategoryCount > 0,
                        badgeText = uiState.hiddenCategoryCount.takeIf { it > 0 }?.toString(),
                        modifier = Modifier
                            .focusRequester(manageButtonRequester)
                            .focusProperties {
                                canFocus = backgroundCanFocus
                                left = if (hasClearPill) clearSearchRequester else groupTitleRequester
                                right = searchButtonRequester
                                down = pipBoxRequester
                            },
                        onClick = { isManageGroupsOpen = true },
                    )
                    ObsidianTheaterHeaderPill(
                        label = "Search",
                        icon = Icons.Rounded.Search,
                        hasIndicator = uiState.searchQuery.isNotBlank(),
                        modifier = Modifier
                            .focusRequester(searchButtonRequester)
                            .focusProperties {
                                canFocus = backgroundCanFocus
                                left = manageButtonRequester
                                right = if (showAlphaRail) alphaRailTopJumpRequester else FocusRequester.Cancel
                                down = pipBoxRequester
                            },
                        onClick = { isSearchOverlayOpen = true },
                    )
                }
            }

            // 2. Crisp Neutral Obsidian Top Theater Stage (16:9 Live Mini PiP + Focused Show Details)
            TheaterPreviewStage(
                pipState = livePiPState,
                pipPlayer = livePiPPlayer,
                isPlayerOverlayActive = isPlayerOverlayActive,
                canFocus = backgroundCanFocus,
                stageRow = activeStageRow,
                focusedCell = focusedCell,
                pipRequester = pipBoxRequester,
                leftRequester = railFocusRequester,
                upRequester = groupTitleRequester,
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

            // 3. Guide Area: Restored Scrollable Timeline (default) OR Compact Unified Now & Next Rows
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                if (isTimelineLayout && uiState.channels.isNotEmpty()) {
                    val rulerTicks = remember(uiState.timelineWindow.nowMs, uiState.timelineWindow.windowEndMs) {
                        LiveTimelineLayout.buildRulerTicks(
                            nowMs = uiState.timelineWindow.nowMs,
                            windowEndMs = uiState.timelineWindow.windowEndMs,
                            dpPerMinute = LiveTimelineLayout.TIMELINE_DP_PER_MINUTE,
                        )
                    }
                    LiveTimelineRulerHeader(
                        ticks = rulerTicks,
                        scrollOffsetDp = animatedTimelineScrollDp,
                        rightRailPadding = if (showAlphaRail) 30.dp else 0.dp,
                        onViewportMeasuredDp = { measured ->
                            if (measured > 0f) timelineViewportWidthDp = measured
                        },
                    )
                }

                // Strictly clipped container below Time Ruler Header so scrolled rows NEVER bleed above
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds(),
                ) {
                    if (uiState.channels.isEmpty()) {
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
                                    color = AmbientTextPrimary,
                                )
                                Text(
                                    text = when {
                                        uiState.searchQuery.isBlank() && !errorMsg.isNullOrBlank() -> errorMsg
                                        else -> "Try choosing another group or clearing search."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AmbientTextMuted,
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
                    } else {
                        // Razor-sharp vertical amber "Now" playhead aligned cleanly to the ruler caret
                        if (isTimelineLayout && animatedTimelineScrollDp <= LiveTimelineLayout.TIMELINE_COL_GAP / 2f) {
                            val playheadX = LiveTimelineLayout.TIMELINE_CHANNEL_COL_WIDTH +
                                (LiveTimelineLayout.TIMELINE_COL_GAP / 2f) - animatedTimelineScrollDp
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .offset(x = playheadX)
                                    .width(1.5.dp)
                                    .fillMaxHeight()
                                    .background(AmbientPlayheadAmber),
                            )
                        }

                        LazyColumn(
                            state = channelListState,
                            modifier = Modifier
                                .fillMaxSize()
                                .clipToBounds()
                                .padding(end = if (showAlphaRail) 30.dp else 0.dp),
                            contentPadding = PaddingValues(
                                top = if (isTimelineLayout) 6.dp else 4.dp,
                                bottom = 20.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(if (isTimelineLayout) 8.dp else 10.dp),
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

                                if (isTimelineLayout) {
                                    LiveTimelineChannelRow(
                                        row = row,
                                        nowMs = uiState.timelineWindow.nowMs,
                                        isPreviewing = isPreviewing,
                                        canFocus = backgroundCanFocus,
                                        scrollOffsetDp = animatedTimelineScrollDp,
                                        entryRequester = if (isEntryTarget) contentFocusRequester else null,
                                        channelRequester = rowReq,
                                        upRequester = if (index == 0) pipBoxRequester else null,
                                        rightEdgeRequester = if (showAlphaRail) alphaRailEntryRequester else null,
                                        onOpenGroupsRail = { isGroupsRailOpen = true },
                                        onChannelFocused = { cell ->
                                            targetTimelineScrollDp = 0f
                                            stageFocus = StageFocusInfo(row = row, focusedCell = cell)
                                            viewModel.rememberFocusedChannel(
                                                categoryId = uiState.selectedCategoryId,
                                                channelId = row.channel.id,
                                                firstVisibleItemIndex = channelListState.firstVisibleItemIndex,
                                                firstVisibleItemScrollOffset = channelListState.firstVisibleItemScrollOffset,
                                            )
                                        },
                                        onCellFocused = { positioned ->
                                            stageFocus = StageFocusInfo(row = row, focusedCell = positioned.cell)
                                            targetTimelineScrollDp = LiveTimelineLayout.computeNextScrollDp(
                                                currentScrollDp = targetTimelineScrollDp,
                                                cellStartDp = positioned.startOffsetDp,
                                                cellEndDp = positioned.startOffsetDp + positioned.widthDp,
                                                viewportWidthDp = timelineViewportWidthDp,
                                            )
                                            viewModel.rememberFocusedChannel(
                                                categoryId = uiState.selectedCategoryId,
                                                channelId = row.channel.id,
                                                firstVisibleItemIndex = channelListState.firstVisibleItemIndex,
                                                firstVisibleItemScrollOffset = channelListState.firstVisibleItemScrollOffset,
                                            )
                                        },
                                        onLivePrimaryAction = {
                                            if (isPlayerOverlayActive) return@LiveTimelineChannelRow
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
                                } else {
                                    LiveCompactChannelRow(
                                        row = row,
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
                                            if (isPlayerOverlayActive) return@LiveCompactChannelRow
                                            when (LiveTvOkActionPolicy.resolve(livePiPState, row.channel.id)) {
                                                LiveTvOkAction.EXPAND_FULLSCREEN -> launchLiveFullscreen(row.playbackRequest)
                                                LiveTvOkAction.PREVIEW_IN_PIP -> {
                                                    viewModel.previewChannelInPip(row.playbackRequest)
                                                }
                                            }
                                        },
                                        onLongPress = {
                                            channelQuickActionTarget = ChannelQuickActionTarget(
                                                channel = row.channel,
                                                playbackRequest = row.playbackRequest,
                                            )
                                        },
                                    )
                                }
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
                                            color = AmbientTextMuted,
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
                                        runCatching { groupTitleRequester.requestFocus() }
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
                            else groupTitleRequester.requestFocus()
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

    // Split-Pane Manage Groups Dialog with Live Channel Preview Sidebar
    ManageGroupsDialog(
        isOpen = isManageGroupsOpen,
        categories = uiState.manageableCategories,
        onLoadPreviewChannels = { categoryId -> viewModel.loadGroupPreviewChannels(categoryId) },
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
    badgeText: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = modifier
            .height(34.dp)
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = AmbientGlassElevated,
            contentColor = AmbientTextPrimary,
            focusedContainerColor = Color.White,
            focusedContentColor = AmbientObsidianCanvas,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, AmbientBorder), shape = shape),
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
            if (!badgeText.isNullOrBlank()) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (isFocused) AmbientObsidianCanvas.copy(alpha = 0.72f) else AmbientTextMuted,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            if (hasIndicator) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(AmbientAmber),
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
    val stageShape = RoundedCornerShape(14.dp)
    val videoShape = RoundedCornerShape(10.dp)
    var isPipFocused by remember { mutableStateOf(false) }

    val isPipLive = pipState.isEpgPipActive
    val isFocusedSameAsPip = isPipLive && stageRow != null && pipState.channelId == stageRow.channel.id

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(152.dp)
            .clip(stageShape)
            .background(
                Brush.horizontalGradient(
                    0.0f to Color(0xD617191F),
                    0.55f to AmbientGlassSurface,
                    1.0f to Color(0xC0121419),
                ),
            )
            .border(1.dp, AmbientBorder, stageShape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        // Left 16:9 Live Mini PiP / Calm Artwork Slot
        Surface(
            onClick = onPipClick,
            modifier = Modifier
                .width(240.dp)
                .height(135.dp)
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
                border = Border(border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)), shape = videoShape),
                focusedBorder = Border(border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White), shape = videoShape),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(AmbientObsidianCanvas),
                contentAlignment = Alignment.Center,
            ) {
                if (isPipLive && pipPlayer != null && !isPlayerOverlayActive) {
                    ContentFrame(
                        player = pipPlayer,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (pipState.isBuffering) {
                        CircularProgressIndicator(
                            color = AmbientAmber,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    // Compact warm amber LIVE pill inside PiP
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(AmbientAmber)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "LIVE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                            ),
                            color = AmbientObsidianDark,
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
                        Box(
                            modifier = Modifier
                                .width(84.dp)
                                .height(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(AmbientLogoTileBg)
                                .border(1.dp, AmbientBorder, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            NexTVAsyncImage(
                                url = stageRow.channel.logoUrl,
                                contentDescription = stageDisplay.displayName,
                                fallbackLabel = stageDisplay.displayName,
                                contentScale = ContentScale.Fit,
                                filterQuality = FilterQuality.Medium,
                                containerColor = Color.Transparent,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(6.dp),
                            )
                        }
                        Text(
                            text = "Press OK to preview",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = AmbientTextMuted,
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
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(AmbientLogoTileBg)
                                .border(0.75.dp, AmbientBorder, RoundedCornerShape(5.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            NexTVAsyncImage(
                                url = stageRow.channel.logoUrl,
                                contentDescription = null,
                                fallbackLabel = stageDisplay.displayName,
                                contentScale = ContentScale.Fit,
                                filterQuality = FilterQuality.Medium,
                                containerColor = Color.Transparent,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(2.dp),
                            )
                        }
                        Text(
                            text = "${stageRow.displayNumber}",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = AmbientAmber,
                            maxLines = 1,
                        )
                        Text(
                            text = stageDisplay.displayName,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = AmbientTextSecondary,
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
                                    color = AmbientAmber,
                                    maxLines = 1,
                                )
                            }
                        } else if (isCellFuture) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(AmbientBadgeBg)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "UPCOMING",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.6.sp,
                                    ),
                                    color = AmbientTextMuted,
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
                        color = Color.White,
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
                                    color = AmbientTextMuted,
                                    maxLines = 1,
                                )
                            }
                            if (stageRow.hasGuideData && !isCellFuture && stageRow.progressFraction > 0f) {
                                Box(
                                    modifier = Modifier
                                        .width(140.dp)
                                        .height(3.dp)
                                        .clip(CircleShape)
                                        .background(AmbientTrackBg),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(stageRow.progressFraction.coerceIn(0.02f, 1f))
                                            .fillMaxHeight()
                                            .background(AmbientAmber),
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
                            color = AmbientTextSecondary,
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
                        val startOnly = stageRow.nextProgramTimeRange
                            ?.substringBefore('–')
                            ?.substringBefore('-')
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() }
                        if (startOnly != null) "Up Next · $nextTitle ($startOnly)" else "Up Next · $nextTitle"
                    }.orEmpty()
                    Text(
                        text = upNextText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = AmbientTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (isFocusedSameAsPip) "OK for fullscreen · Hold OK for options" else "OK to preview · Hold OK for options",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = AmbientTextMuted.copy(alpha = 0.72f),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun LiveTimelineRulerHeader(
    ticks: List<TimelineRulerTick>,
    scrollOffsetDp: Dp,
    rightRailPadding: Dp,
    onViewportMeasuredDp: (Float) -> Unit,
) {
    val density = LocalDensity.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = rightRailPadding),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            // Left pinned column label matching channel cell width
            Box(
                modifier = Modifier
                    .width(LiveTimelineLayout.TIMELINE_CHANNEL_COL_WIDTH)
                    .fillMaxHeight()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                contentAlignment = Alignment.BottomStart,
            ) {
                Text(
                    text = "CHANNELS",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.0.sp,
                    ),
                    color = AmbientTextMuted.copy(alpha = 0.72f),
                    maxLines = 1,
                )
            }

            Spacer(modifier = Modifier.width(LiveTimelineLayout.TIMELINE_COL_GAP))

            // Right clipped time ruler shifted in sync with timeline program rows
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .onSizeChanged { size ->
                        val widthDp = with(density) { size.width.toDp().value }
                        onViewportMeasuredDp(widthDp)
                    }
                    .clipToBounds(),
            ) {
                ticks.forEach { tick ->
                    val xPos = tick.offsetDp.dp - scrollOffsetDp
                    if (tick.isNow) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .offset(x = xPos - 10.dp),
                            horizontalAlignment = Alignment.Start,
                        ) {
                            Text(
                                text = tick.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = AmbientAmber,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(start = 2.dp),
                            )
                            Canvas(
                                modifier = Modifier
                                    .offset(x = 5.dp)
                                    .size(width = 8.dp, height = 5.dp),
                            ) {
                                val path = Path().apply {
                                    moveTo(0f, 0f)
                                    lineTo(size.width, 0f)
                                    lineTo(size.width / 2f, size.height)
                                    close()
                                }
                                drawPath(path = path, color = AmbientAmber)
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .offset(x = xPos),
                            horizontalAlignment = Alignment.Start,
                        ) {
                            Text(
                                text = tick.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = AmbientTextMuted,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(bottom = 2.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(5.dp)
                                    .background(Color.White.copy(alpha = 0.16f)),
                            )
                        }
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.75.dp)
                .background(AmbientHairline),
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LiveTimelineChannelRow(
    row: LiveTvChannelRowUi,
    nowMs: Long,
    isPreviewing: Boolean,
    canFocus: Boolean,
    scrollOffsetDp: Dp,
    entryRequester: FocusRequester?,
    channelRequester: FocusRequester,
    upRequester: FocusRequester?,
    rightEdgeRequester: FocusRequester?,
    onOpenGroupsRail: () -> Unit,
    onChannelFocused: (EpgProgramCell?) -> Unit,
    onCellFocused: (PositionedTimelineCell) -> Unit,
    onLivePrimaryAction: () -> Unit,
    onFutureCellSelected: (EpgProgramCell) -> Unit,
    onLongPress: () -> Unit,
) {
    val cellShape = RoundedCornerShape(11.dp)
    var isChannelFocused by remember { mutableStateOf(false) }
    val rowDisplay = remember(row.channel.effectiveName) {
        ChannelDisplayFormatter.format(row.channel.effectiveName)
    }
    val positionedCells = remember(row.timelineCells, row.hasGuideData, nowMs) {
        if (!row.hasGuideData) emptyList()
        else LiveTimelineLayout.buildPositionedCells(
            cells = row.timelineCells,
            nowMs = nowMs,
            dpPerMinute = LiveTimelineLayout.TIMELINE_DP_PER_MINUTE,
        )
    }
    val liveCell = remember(positionedCells) {
        positionedCells.firstOrNull { it.cell.isLiveNow && !it.cell.isPlaceholder }?.cell
            ?: positionedCells.firstOrNull { !it.cell.isPlaceholder }?.cell
    }
    val cellRequesters = remember(positionedCells.size, row.channel.id) {
        List(positionedCells.size) { FocusRequester() }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left pinned smoked-glass channel cell
        Surface(
            onClick = onLivePrimaryAction,
            modifier = Modifier
                .width(LiveTimelineLayout.TIMELINE_CHANNEL_COL_WIDTH)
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
                    right = cellRequesters.firstOrNull() ?: rightEdgeRequester ?: FocusRequester.Cancel
                }
                .tvLongPressAndMenu(onTrigger = onLongPress)
                .onFocusChanged { state ->
                    isChannelFocused = state.isFocused
                    if (state.isFocused) onChannelFocused(liveCell)
                },
            shape = ClickableSurfaceDefaults.shape(shape = cellShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (isPreviewing) AmbientGlassPreview else AmbientGlassElevated,
                contentColor = AmbientTextPrimary,
                focusedContainerColor = AmbientGlassFocused,
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(
                        1.dp,
                        if (isPreviewing) AmbientAmber.copy(alpha = 0.50f) else AmbientBorder,
                    ),
                    shape = cellShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = cellShape,
                ),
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
                Text(
                    text = "${row.displayNumber}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (isPreviewing) AmbientAmber else AmbientTextMuted,
                    maxLines = 1,
                    modifier = Modifier.width(24.dp),
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(AmbientLogoTileBg)
                        .border(1.dp, AmbientBorder, RoundedCornerShape(8.dp)),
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
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = if (isChannelFocused) Color.White else AmbientTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isPreviewing || rowDisplay.qualityBadges.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (isPreviewing) {
                                Box(
                                    modifier = Modifier
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(AmbientAmber),
                                )
                            }
                            rowDisplay.qualityBadges.take(2).forEach { badge ->
                                TheaterMutedBadgePill(label = badge, compact = true)
                            }
                        }
                    }
                }
                if (row.channel.isFavorite) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = "Favorite",
                        tint = AmbientAmber,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(LiveTimelineLayout.TIMELINE_COL_GAP))

        // Right clipped timeline lane
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clipToBounds(),
        ) {
            if (positionedCells.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(cellShape)
                        .background(AmbientGlassSurface)
                        .border(1.dp, AmbientBorder, cellShape)
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = "Live Broadcast",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Normal,
                        ),
                        color = AmbientTextMuted,
                        maxLines = 1,
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .wrapContentWidth(align = Alignment.Start, unbounded = true)
                        .offset(x = -scrollOffsetDp),
                ) {
                    positionedCells.forEachIndexed { cellIndex, positioned ->
                        val cell = positioned.cell
                        val isLive = cell.isLiveNow && !cell.isPlaceholder
                        val isFuture = cell.isFuture
                        var isCellFocused by remember { mutableStateOf(false) }

                        Surface(
                            onClick = {
                                if (isFuture && !cell.isPlaceholder) {
                                    onFutureCellSelected(cell)
                                } else {
                                    onLivePrimaryAction()
                                }
                            },
                            modifier = Modifier
                                .offset(x = positioned.startOffsetDp.dp)
                                .width(positioned.widthDp.dp)
                                .fillMaxHeight()
                                .focusRequester(cellRequesters[cellIndex])
                                .focusProperties {
                                    this.canFocus = canFocus
                                    if (upRequester != null) up = upRequester
                                    left = if (cellIndex == 0) channelRequester else cellRequesters[cellIndex - 1]
                                    right = if (cellIndex < cellRequesters.lastIndex) {
                                        cellRequesters[cellIndex + 1]
                                    } else {
                                        rightEdgeRequester ?: FocusRequester.Cancel
                                    }
                                }
                                .tvLongPressAndMenu(onTrigger = onLongPress)
                                .onFocusChanged { state ->
                                    isCellFocused = state.isFocused
                                    if (state.isFocused) onCellFocused(positioned)
                                },
                            shape = ClickableSurfaceDefaults.shape(shape = cellShape),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = when {
                                    isLive -> AmbientGlassLiveCell
                                    else -> AmbientGlassSurface
                                },
                                contentColor = if (cell.isPlaceholder) AmbientTextMuted else AmbientTextPrimary,
                                focusedContainerColor = AmbientGlassFocused,
                                focusedContentColor = Color.White,
                            ),
                            border = ClickableSurfaceDefaults.border(
                                border = Border(
                                    border = BorderStroke(
                                        1.dp,
                                        if (isLive && isPreviewing) AmbientAmber.copy(alpha = 0.45f) else AmbientBorder,
                                    ),
                                    shape = cellShape,
                                ),
                                focusedBorder = Border(
                                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                                    shape = cellShape,
                                ),
                            ),
                            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp),
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = if (cell.isPlaceholder) "Live Broadcast" else cell.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 12.5.sp,
                                        fontWeight = when {
                                            isCellFocused || isLive -> FontWeight.SemiBold
                                            else -> FontWeight.Medium
                                        },
                                    ),
                                    color = when {
                                        isCellFocused -> Color.White
                                        cell.isPlaceholder -> AmbientTextMuted
                                        isLive -> AmbientTextPrimary
                                        else -> AmbientTextSecondary
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (isLive && row.progressFraction > 0f) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(3.dp)
                                            .clip(CircleShape)
                                            .background(AmbientTrackBg),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(row.progressFraction.coerceIn(0.02f, 1f))
                                                .fillMaxHeight()
                                                .background(AmbientAmber),
                                        )
                                    }
                                } else if (isFuture && !cell.isPlaceholder && positioned.widthDp >= 140f) {
                                    val startTime = remember(cell.startEpoch) {
                                        Instant.ofEpochMilli(cell.startEpoch)
                                            .atZone(ZoneId.systemDefault())
                                            .format(TimelineRulerFormatter)
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = startTime,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = AmbientTextMuted,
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

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LiveCompactChannelRow(
    row: LiveTvChannelRowUi,
    isPreviewing: Boolean,
    canFocus: Boolean,
    entryRequester: FocusRequester?,
    channelRequester: FocusRequester,
    upRequester: FocusRequester?,
    rightEdgeRequester: FocusRequester?,
    onOpenGroupsRail: () -> Unit,
    onRowOrCellFocused: (EpgProgramCell?) -> Unit,
    onLivePrimaryAction: () -> Unit,
    onLongPress: () -> Unit,
) {
    val rowShape = RoundedCornerShape(12.dp)
    var isFocused by remember { mutableStateOf(false) }
    val rowDisplay = remember(row.channel.effectiveName) {
        ChannelDisplayFormatter.format(row.channel.effectiveName)
    }
    val liveCell = remember(row.timelineCells, row.hasGuideData) {
        if (!row.hasGuideData) null
        else row.timelineCells.firstOrNull { it.isLiveNow && !it.isPlaceholder }
            ?: row.timelineCells.firstOrNull { !it.isPlaceholder }
    }

    // Single unified focusable dark glass bar wrapping ALL 3 zones in one crisp #FFFFFF focus rim
    Surface(
        onClick = onLivePrimaryAction,
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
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
                right = rightEdgeRequester ?: FocusRequester.Cancel
            }
            .tvLongPressAndMenu(onTrigger = onLongPress)
            .onFocusChanged { state ->
                isFocused = state.isFocused
                if (state.isFocused) onRowOrCellFocused(liveCell)
            },
        shape = ClickableSurfaceDefaults.shape(shape = rowShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isPreviewing) AmbientGlassPreview else AmbientGlassSurface,
            contentColor = AmbientTextPrimary,
            focusedContainerColor = AmbientGlassFocused,
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    1.dp,
                    if (isPreviewing) AmbientAmber.copy(alpha = 0.48f) else AmbientBorder,
                ),
                shape = rowShape,
            ),
            focusedBorder = Border(
                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                shape = rowShape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Zone 1 (Left ~29%): Logo tile + Channel Name + subtle quality pills
            Row(
                modifier = Modifier
                    .weight(0.29f)
                    .fillMaxHeight()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "${row.displayNumber}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = if (isPreviewing) AmbientAmber else AmbientTextMuted,
                    maxLines = 1,
                    modifier = Modifier.width(28.dp),
                )
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(AmbientLogoTileBg)
                        .border(1.dp, AmbientBorder, RoundedCornerShape(8.dp)),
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
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = rowDisplay.displayName,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = if (isFocused) Color.White else AmbientTextPrimary,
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
                                        .background(AmbientAmber),
                                )
                                Text(
                                    text = "LIVE",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.5.sp,
                                    ),
                                    color = AmbientAmber,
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
                        tint = AmbientAmber,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }

            // Hairline vertical divider
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight(0.60f)
                    .background(AmbientHairline),
            )

            if (!row.hasGuideData) {
                // No EPG: merged middle + right zone with calm muted label
                Box(
                    modifier = Modifier
                        .weight(0.71f)
                        .fillMaxHeight()
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = "Live Broadcast",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Normal,
                        ),
                        color = AmbientTextMuted,
                        maxLines = 1,
                    )
                }
            } else {
                // Zone 2 (Middle ~45%): Now Playing title + slim amber progress bar
                Column(
                    modifier = Modifier
                        .weight(0.45f)
                        .fillMaxHeight()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = row.currentProgramTitle,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.5.sp,
                            fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (row.progressFraction > 0f) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.78f)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(AmbientTrackBg),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(row.progressFraction.coerceIn(0.02f, 1f))
                                    .fillMaxHeight()
                                    .background(
                                        if (isFocused || isPreviewing) AmbientAmber
                                        else AmbientAmber.copy(alpha = 0.72f),
                                    ),
                            )
                        }
                    }
                }

                // Hairline vertical divider
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight(0.60f)
                        .background(AmbientHairline),
                )

                // Zone 3 (Right ~26%): Up Next title only (clean, muted)
                Box(
                    modifier = Modifier
                        .weight(0.26f)
                        .fillMaxHeight()
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    val upNext = row.nextProgramTitle?.takeIf { it.isNotBlank() }
                    if (upNext != null) {
                        Text(
                            text = upNext,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Normal,
                            ),
                            color = AmbientTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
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
                .background(Color(0xF0111216))
                .border(1.dp, AmbientBorder, drawerShape)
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
                    color = AmbientTextPrimary,
                )
                Text(
                    text = "Hold OK to edit",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = AmbientTextMuted,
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
                            contentColor = if (isSelected) AmbientTextPrimary else AmbientTextSecondary,
                            focusedContainerColor = AmbientGlassFocused,
                            focusedContentColor = Color.White,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) AmbientAmber.copy(alpha = 0.45f) else Color.Transparent,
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
                                        .background(AmbientAmber),
                                )
                            } else if (cat.isCustomGroup) {
                                Icon(
                                    imageVector = Icons.Rounded.Bookmarks,
                                    contentDescription = "Custom Group",
                                    tint = AmbientAmber.copy(alpha = 0.85f),
                                    modifier = Modifier.size(13.dp),
                                )
                            } else if (cat.id == LiveTvUiState.RECENT_CATEGORY_ID) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = "Recent",
                                    tint = AmbientTextMuted,
                                    modifier = Modifier.size(13.dp),
                                )
                            } else if (cat.isPinned) {
                                Icon(
                                    imageVector = Icons.Rounded.PushPin,
                                    contentDescription = "Pinned",
                                    tint = AmbientAmber.copy(alpha = 0.85f),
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
                                color = AmbientTextMuted,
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
                    containerColor = AmbientGlassElevated,
                    contentColor = AmbientTextPrimary,
                    focusedContainerColor = Color.White,
                    focusedContentColor = AmbientObsidianCanvas,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(border = BorderStroke(1.dp, AmbientBorder), shape = manageShape),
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
    val bgColor = if (isAccent) Color(0x1EE5A93C) else AmbientBadgeBg
    val borderColor = if (isAccent) AmbientAmber.copy(alpha = 0.35f) else AmbientBorder
    val textColor = if (isAccent) AmbientAmber else AmbientTextMuted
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
                        color = AmbientAmber,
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
                                color = AmbientAmber,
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
                    color = AmbientAmber,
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

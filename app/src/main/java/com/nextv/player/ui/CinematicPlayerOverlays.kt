package com.nextv.player.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.text.Cue
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.core.crypto.SubtitleColorPreset
import com.nextv.core.crypto.SubtitleEdgeStyle
import com.nextv.core.crypto.SubtitleScale
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.iptv.ChannelDisplayFormatter
import com.nextv.data.iptv.LiveErrorPrimaryAction
import com.nextv.data.iptv.buildLiveErrorOverlayModel
import com.nextv.data.metadata.SkipSegmentType
import com.nextv.player.AudioDelayProcessor
import com.nextv.player.AudioTrackUi
import com.nextv.player.FastGuideNowPlaying
import com.nextv.player.LiveDrawerGroupItem
import com.nextv.player.LiveDrawerGroupKind
import com.nextv.player.NextEpisodeHint
import com.nextv.player.NextEpisodePreloadState
import com.nextv.player.NextEpisodeStreamPickerState
import com.nextv.player.SubtitleDelayBuffer
import com.nextv.player.SubtitleTrackOption
import com.nextv.player.SubtitleTrackUi
import com.nextv.player.TrackPickerTab
import com.nextv.player.formatDurationMs
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVLiveRed

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun CinematicChannelDrawer(
    groups: List<LiveDrawerGroupItem>,
    selectedGroupKey: String,
    channels: List<ChannelEntity>,
    activeChannelId: Long?,
    nowPlayingByChannelId: Map<Long, FastGuideNowPlaying> = emptyMap(),
    drawerActiveRequester: FocusRequester,
    onSelectGroup: (String) -> Unit,
    onSelectChannel: (ChannelEntity) -> Unit,
    onClose: () -> Unit,
) {
    val groupListState = rememberLazyListState()
    val channelListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val activeGroupRequester = remember { FocusRequester() }
    val firstChannelRequester = remember { FocusRequester() }

    val selectedGroupIdx = remember(groups, selectedGroupKey) {
        groups.indexOfFirst { it.key == selectedGroupKey }.coerceAtLeast(0)
    }
    val selectedGroupItem = groups.getOrNull(selectedGroupIdx)
    val activeChannelIdx = remember(channels, activeChannelId) {
        channels.indexOfFirst { it.id == activeChannelId }.coerceAtLeast(0)
    }
    val rawPositive = remember(channels) {
        channels.mapNotNull { it.channelNumber?.takeIf { n -> n > 0 } }
    }
    val rawCollapsed = remember(channels.size, rawPositive) {
        channels.size > 1 && rawPositive.isNotEmpty() && rawPositive.distinct().size == 1
    }

    val focusGroupRail: () -> Unit = {
        coroutineScope.launch {
            if (groups.isNotEmpty()) {
                val visible = groupListState.layoutInfo.visibleItemsInfo.any { it.index == selectedGroupIdx }
                if (!visible) {
                    runCatching { groupListState.scrollToItem(selectedGroupIdx) }
                }
            }
            withFrameNanos { }
            runCatching { activeGroupRequester.requestFocus() }
        }
    }

    val focusChannelList: () -> Unit = {
        if (channels.isNotEmpty()) {
            coroutineScope.launch {
                val targetIdx = channels.indexOfFirst { it.id == activeChannelId }.takeIf { it >= 0 } ?: 0
                val visible = channelListState.layoutInfo.visibleItemsInfo.any { it.index == targetIdx }
                if (!visible) {
                    runCatching { channelListState.scrollToItem(targetIdx) }
                }
                withFrameNanos { }
                val landed = runCatching {
                    if (targetIdx == activeChannelIdx) drawerActiveRequester.requestFocus()
                    else firstChannelRequester.requestFocus()
                }.getOrElse { false }
                if (!landed) {
                    runCatching { firstChannelRequester.requestFocus() }
                        .onFailure { runCatching { drawerActiveRequester.requestFocus() } }
                }
            }
        }
    }

    var entered by remember { mutableStateOf(false) }
    val slideOffsetX by animateDpAsState(
        targetValue = if (entered) 0.dp else (-520).dp,
        animationSpec = tween(durationMillis = 170),
        label = "fullscreenChannelDrawerSlide",
    )

    LaunchedEffect(Unit) {
        entered = true
        if (groups.isNotEmpty()) {
            runCatching { groupListState.scrollToItem(selectedGroupIdx) }
        }
        if (channels.isNotEmpty()) {
            runCatching { channelListState.scrollToItem(activeChannelIdx) }
        }
        withFrameNanos { }
        withFrameNanos { }
        val primaryTarget = if (channels.isNotEmpty()) drawerActiveRequester else activeGroupRequester
        runCatching { primaryTarget.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { onClose() } },
    ) {
        val drawerShape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp)
        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = slideOffsetX)
                .width(508.dp)
                .fillMaxHeight()
                .clip(drawerShape)
                .background(Color(0xE60A0C10))
                .border(1.dp, Color(0x1FFFFFFF), drawerShape)
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            // Left Column: Slim Group Rail (~172.dp)
            Column(
                modifier = Modifier
                    .width(172.dp)
                    .fillMaxHeight()
                    .background(Color(0x6608090C))
                    .padding(horizontal = 10.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Groups",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color(0xFFF2F4F7),
                    modifier = Modifier.padding(horizontal = 6.dp),
                )

                LazyColumn(
                    state = groupListState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(
                        items = groups,
                        key = { _, g -> "drawer_grp_${g.key}" },
                    ) { index, group ->
                        val isSelected = group.key == selectedGroupKey
                        val isFocusAnchor = index == selectedGroupIdx
                        val rowShape = RoundedCornerShape(9.dp)
                        Surface(
                            onClick = {
                                if (!isSelected) {
                                    onSelectGroup(group.key)
                                } else {
                                    focusChannelList()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(38.dp)
                                .then(
                                    if (isFocusAnchor) Modifier.focusRequester(activeGroupRequester)
                                    else Modifier,
                                )
                                .focusProperties {
                                    left = FocusRequester.Cancel
                                    right = FocusRequester.Cancel
                                }
                                .onFocusChanged { state ->
                                    if (state.isFocused && group.key != selectedGroupKey) {
                                        onSelectGroup(group.key)
                                    }
                                }
                                .onPreviewKeyEvent { keyEvent ->
                                    if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.DirectionRight) {
                                        if (channels.isNotEmpty()) {
                                            focusChannelList()
                                        }
                                        true
                                    } else {
                                        false
                                    }
                                },
                            shape = ClickableSurfaceDefaults.shape(shape = rowShape),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = if (isSelected) Color(0x20E5A93C) else Color.Transparent,
                                contentColor = if (isSelected) Color(0xFFF2F4F7) else Color(0xB8F2F4F7),
                                focusedContainerColor = Color(0xFF1F2430),
                                focusedContentColor = Color.White,
                            ),
                            border = ClickableSurfaceDefaults.border(
                                border = Border(
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) NexTVAmber.copy(alpha = 0.50f) else Color.Transparent,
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
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(16.dp)
                                            .clip(CircleShape)
                                            .background(NexTVAmber),
                                    )
                                } else when (group.kind) {
                                    LiveDrawerGroupKind.FAVORITES -> Icon(
                                        imageVector = Icons.Rounded.Star,
                                        contentDescription = null,
                                        tint = NexTVAmber.copy(alpha = 0.85f),
                                        modifier = Modifier.size(12.dp),
                                    )
                                    LiveDrawerGroupKind.RECENT -> Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = Color(0x88F2F4F7),
                                        modifier = Modifier.size(12.dp),
                                    )
                                    LiveDrawerGroupKind.CUSTOM -> Icon(
                                        imageVector = Icons.Rounded.Bookmarks,
                                        contentDescription = null,
                                        tint = NexTVAmber.copy(alpha = 0.85f),
                                        modifier = Modifier.size(12.dp),
                                    )
                                    else -> Unit
                                }
                                Text(
                                    text = group.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "${group.count}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = Color(0x78F2F4F7),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            // Hairline vertical divider
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(Color(0x16FFFFFF)),
            )

            // Right Column: SQL-windowed Channel List (~335.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 14.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = selectedGroupItem?.label ?: "Channels",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color(0xFFF2F4F7),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    Text(
                        text = "${channels.size} ch",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = Color(0x88F2F4F7),
                        maxLines = 1,
                    )
                }

                if (channels.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = when (selectedGroupItem?.kind) {
                                LiveDrawerGroupKind.FAVORITES -> "No favorite channels pinned yet."
                                LiveDrawerGroupKind.RECENT -> "No recently watched channels yet."
                                LiveDrawerGroupKind.CUSTOM -> "No channels in this group yet."
                                else -> "No channels available."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0x99F2F4F7),
                        )
                    }
                } else {
                    LazyColumn(
                        state = channelListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        itemsIndexed(
                            items = channels,
                            key = { _, ch -> "${selectedGroupKey}_${ch.id}" },
                        ) { index, ch ->
                            val resolvedNum = ch.customNumber?.takeIf { it > 0 }
                                ?: (if (rawCollapsed) null else ch.channelNumber?.takeIf { it > 0 })
                                ?: (index + 1)
                            ChannelGlassRow(
                                channel = ch,
                                displayNumber = resolvedNum,
                                nowPlaying = nowPlayingByChannelId[ch.id],
                                isActive = ch.id == activeChannelId,
                                firstRowRequester = if (index == 0) firstChannelRequester else null,
                                modifier = if (index == activeChannelIdx) {
                                    Modifier.focusRequester(drawerActiveRequester)
                                } else {
                                    Modifier
                                },
                                onJumpLeftToGroups = focusGroupRail,
                                onCloseRight = onClose,
                                onClick = { onSelectChannel(ch) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ChannelGlassRow(
    channel: ChannelEntity,
    displayNumber: Int,
    nowPlaying: FastGuideNowPlaying? = null,
    isActive: Boolean,
    firstRowRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
    onJumpLeftToGroups: () -> Unit = {},
    onCloseRight: () -> Unit = {},
    onClick: () -> Unit,
) {
    val formatted = remember(channel.effectiveName) {
        ChannelDisplayFormatter.format(channel.effectiveName)
    }
    val programLabel = nowPlaying?.programTitle?.takeIf { it.isNotBlank() } ?: "Live Broadcast"
    val rowShape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .then(if (firstRowRequester != null) Modifier.focusRequester(firstRowRequester) else Modifier)
            .focusProperties {
                left = FocusRequester.Cancel
            }
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    when (keyEvent.key) {
                        Key.DirectionLeft -> {
                            onJumpLeftToGroups()
                            true
                        }
                        Key.DirectionRight -> {
                            onCloseRight()
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            },
        shape = ClickableSurfaceDefaults.shape(shape = rowShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isActive) Color(0x1EE5A93C) else Color(0x99101216),
            contentColor = Color(0xFFF2F4F7),
            focusedContainerColor = Color(0xFF1F2430),
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isActive) NexTVAmber.copy(alpha = 0.50f) else Color(0x16FFFFFF),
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
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            if (isActive) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(22.dp)
                        .clip(CircleShape)
                        .background(NexTVAmber),
                )
            }
            Text(
                text = displayNumber.toString().padStart(3, '0'),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = if (isActive) NexTVAmber else Color(0x88F2F4F7),
                maxLines = 1,
            )
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color(0xFF13171F))
                    .border(0.75.dp, Color(0x1AFFFFFF), RoundedCornerShape(7.dp)),
                contentAlignment = Alignment.Center,
            ) {
                NexTVAsyncImage(
                    url = channel.logoUrl,
                    contentDescription = formatted.displayName,
                    fallbackIcon = Icons.Rounded.LiveTv,
                    fallbackLabel = formatted.displayName,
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = formatted.displayName,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 13.sp,
                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    formatted.qualityBadges.forEach { badge ->
                        GlassMutedQualityPill(label = badge)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = programLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = Color(0x99F2F4F7),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    val timeRange = nowPlaying?.timeRange
                    if (!timeRange.isNullOrBlank()) {
                        Text(
                            text = timeRange,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = Color(0x70F2F4F7),
                            maxLines = 1,
                        )
                    }
                }
                if (nowPlaying != null && nowPlaying.progressFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(Color(0x1FFFFFFF)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(nowPlaying.progressFraction.coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .background(NexTVAmber),
                        )
                    }
                }
            }
            if (channel.isFavorite) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = NexTVAmber,
                    modifier = Modifier.size(14.dp),
                )
            }
            if (isActive) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Active channel",
                    tint = NexTVAmber,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
internal fun CinematicTrackSheet(
    selectedTab: TrackPickerTab,
    isLive: Boolean,
    audioTracks: List<AudioTrackUi>,
    subtitleTracks: List<SubtitleTrackUi>,
    subtitleScale: SubtitleScale,
    subtitleColor: SubtitleColorPreset,
    subtitleEdgeStyle: SubtitleEdgeStyle,
    subtitleBackgroundOpacity: Int,
    subtitleBottomPaddingFraction: Float,
    subtitleDelayMs: Long,
    audioDelayMs: Int,
    onlineSubtitles: List<SubtitleTrackOption>,
    isLoadingOnlineSubtitles: Boolean,
    onlineSubtitlesError: String?,
    activeExternalSubtitleUrl: String?,
    liveCues: List<Cue>,
    tabFocusRequester: FocusRequester,
    onSelectTab: (TrackPickerTab) -> Unit,
    onSelectAudio: (AudioTrackUi) -> Unit,
    onSelectSubtitle: (SubtitleTrackUi) -> Unit,
    onSelectSubtitleScale: (SubtitleScale) -> Unit,
    onSelectSubtitleColor: (SubtitleColorPreset) -> Unit,
    onSelectSubtitleEdgeStyle: (SubtitleEdgeStyle) -> Unit,
    onSelectSubtitleBackgroundOpacity: (Int) -> Unit,
    onSelectSubtitleBottomPadding: (Float) -> Unit,
    onAdjustSubtitleDelay: (Long) -> Unit,
    onResetSubtitleDelay: () -> Unit,
    onAdjustAudioDelay: (Int) -> Unit,
    onResetAudioDelay: () -> Unit,
    onFetchOnlineSubtitles: () -> Unit,
    onSelectExternalSubtitle: (SubtitleTrackOption) -> Unit,
    onClose: () -> Unit,
) {
    val firstContentRequester = remember { FocusRequester() }
    var sheetHasFocus by remember { mutableStateOf(false) }

    LaunchedEffect(sheetHasFocus) {
        if (!sheetHasFocus) {
            withFrameNanos { }
            if (!sheetHasFocus) {
                runCatching { tabFocusRequester.requestFocus() }
            }
        }
    }

    val livePreviewSample = remember(liveCues) {
        liveCues.mapNotNull { it.text?.toString()?.trim()?.takeIf(String::isNotEmpty) }
            .joinToString("\n")
            .ifEmpty { "Sample subtitle preview — Vigil Obsidian" }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinematicGlassTokens.GlassScrimOverlay),
        contentAlignment = Alignment.Center,
    ) {
        GlassModalSurface(
            modifier = Modifier
                .width(680.dp)
                .heightIn(min = 360.dp, max = 590.dp)
                .onFocusChanged { sheetHasFocus = it.hasFocus },
            shape = RoundedCornerShape(16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Subtitles,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Audio & Subtitles",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = CinematicGlassTokens.GlassTextPrimary,
                        )
                    }

                    GlassPillButton(
                        label = "Close",
                        icon = Icons.Rounded.Close,
                        height = 36.dp,
                        onClick = onClose,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TrackPickerTab.entries.forEach { tab ->
                        val active = selectedTab == tab
                        val tabModifier = Modifier
                            .then(if (active) Modifier.focusRequester(tabFocusRequester) else Modifier)
                            .focusProperties { down = firstContentRequester }
                        GlassPillButton(
                            label = tab.label,
                            icon = null,
                            isSelected = active,
                            height = 38.dp,
                            modifier = tabModifier,
                            onClick = { onSelectTab(tab) },
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                ) {
                    if (selectedTab == TrackPickerTab.AUDIO) {
                        if (audioTracks.isEmpty()) {
                            item(key = "no_audio") {
                                EmptyGlassTracksRow(
                                    message = "No selectable audio tracks detected for this stream.",
                                )
                            }
                        } else {
                            itemsIndexed(audioTracks, key = { _, t -> t.id }) { idx, track ->
                                TrackGlassOptionRow(
                                    label = track.label,
                                    trailingBadge = if (track.isSupported) null else "Unsupported",
                                    isSelected = track.isSelected,
                                    modifier = if (idx == 0) {
                                        Modifier.focusRequester(firstContentRequester)
                                    } else {
                                        Modifier
                                    },
                                    onClick = { onSelectAudio(track) },
                                )
                            }
                        }

                        item(key = "audio_sync_header") {
                            SheetSectionLabel(
                                title = "AUDIO SYNC DELAY",
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        item(key = "audio_sync_controls") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF101216))
                                    .border(1.dp, CinematicGlassTokens.GlassBorder, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = if (audioDelayMs == 0) "0 ms (Bypass)" else "+${audioDelayMs} ms",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (audioDelayMs > 0) NexTVAmber else Color.White,
                                    )
                                    Text(
                                        text = "Delays PCM audio relative to video (0–500 ms)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CinematicGlassTokens.GlassTextSecondary,
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    GlassPillButton(
                                        label = "-50ms",
                                        icon = null,
                                        height = 34.dp,
                                        modifier = if (audioTracks.isEmpty()) {
                                            Modifier.focusRequester(firstContentRequester)
                                        } else {
                                            Modifier
                                        },
                                        onClick = { onAdjustAudioDelay(-AudioDelayProcessor.STEP_MS) },
                                    )
                                    GlassPillButton(
                                        label = "0ms",
                                        icon = null,
                                        isSelected = audioDelayMs == 0,
                                        height = 34.dp,
                                        onClick = onResetAudioDelay,
                                    )
                                    GlassPillButton(
                                        label = "+50ms",
                                        icon = null,
                                        height = 34.dp,
                                        onClick = { onAdjustAudioDelay(AudioDelayProcessor.STEP_MS) },
                                    )
                                }
                            }
                        }
                    } else {
                        item(key = "subtitle_preview") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF0A0B0E))
                                    .border(1.dp, CinematicGlassTokens.GlassBorder, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CinematicStyledSubtitleBlock(
                                    text = livePreviewSample,
                                    scale = subtitleScale,
                                    colorPreset = subtitleColor,
                                    edgeStyle = subtitleEdgeStyle,
                                    backgroundOpacity = subtitleBackgroundOpacity,
                                    maxLines = 2,
                                )
                            }
                        }

                        item(key = "subtitle_delay_row") {
                            SheetControlRow(label = "Sync: ${SubtitleDelayBuffer.formatDelayLabel(subtitleDelayMs)}") {
                                GlassPillButton(
                                    label = "-0.5s",
                                    icon = null,
                                    height = 32.dp,
                                    modifier = Modifier.focusRequester(firstContentRequester),
                                    onClick = { onAdjustSubtitleDelay(-SubtitleDelayBuffer.LARGE_STEP_MS) },
                                )
                                GlassPillButton(
                                    label = "-0.25s",
                                    icon = null,
                                    height = 32.dp,
                                    onClick = { onAdjustSubtitleDelay(-SubtitleDelayBuffer.STEP_MS) },
                                )
                                GlassPillButton(
                                    label = "0.0s",
                                    icon = null,
                                    isSelected = subtitleDelayMs == 0L,
                                    height = 32.dp,
                                    onClick = onResetSubtitleDelay,
                                )
                                GlassPillButton(
                                    label = "+0.25s",
                                    icon = null,
                                    height = 32.dp,
                                    onClick = { onAdjustSubtitleDelay(SubtitleDelayBuffer.STEP_MS) },
                                )
                                GlassPillButton(
                                    label = "+0.5s",
                                    icon = null,
                                    height = 32.dp,
                                    onClick = { onAdjustSubtitleDelay(SubtitleDelayBuffer.LARGE_STEP_MS) },
                                )
                            }
                        }

                        item(key = "subtitle_size_row") {
                            SheetControlRow(label = "Size") {
                                listOf(
                                    SubtitleScale.SMALL to "Small",
                                    SubtitleScale.MEDIUM to "Medium",
                                    SubtitleScale.LARGE to "Large",
                                    SubtitleScale.EXTRA_LARGE to "XL",
                                ).forEach { (scale, label) ->
                                    GlassPillButton(
                                        label = label,
                                        icon = null,
                                        isSelected = subtitleScale == scale,
                                        height = 32.dp,
                                        onClick = { onSelectSubtitleScale(scale) },
                                    )
                                }
                            }
                        }

                        item(key = "subtitle_color_row") {
                            SheetControlRow(label = "Color") {
                                listOf(
                                    SubtitleColorPreset.WHITE to "White",
                                    SubtitleColorPreset.SOFT_YELLOW to "Soft Yellow",
                                ).forEach { (preset, label) ->
                                    GlassPillButton(
                                        label = label,
                                        icon = null,
                                        isSelected = subtitleColor == preset,
                                        height = 32.dp,
                                        onClick = { onSelectSubtitleColor(preset) },
                                    )
                                }
                            }
                        }

                        item(key = "subtitle_edge_row") {
                            SheetControlRow(label = "Edge") {
                                listOf(
                                    SubtitleEdgeStyle.DROP_SHADOW to "Shadow",
                                    SubtitleEdgeStyle.OUTLINE to "Outline",
                                    SubtitleEdgeStyle.NONE to "None",
                                ).forEach { (style, label) ->
                                    GlassPillButton(
                                        label = label,
                                        icon = null,
                                        isSelected = subtitleEdgeStyle == style,
                                        height = 32.dp,
                                        onClick = { onSelectSubtitleEdgeStyle(style) },
                                    )
                                }
                            }
                        }

                        item(key = "subtitle_bg_row") {
                            SheetControlRow(label = "Background") {
                                listOf(0, 35, 70).forEach { opacity ->
                                    GlassPillButton(
                                        label = "$opacity%",
                                        icon = null,
                                        isSelected = subtitleBackgroundOpacity == opacity,
                                        height = 32.dp,
                                        onClick = { onSelectSubtitleBackgroundOpacity(opacity) },
                                    )
                                }
                            }
                        }

                        item(key = "subtitle_pos_row") {
                            val posPresets = listOf(0.05f to "Low", 0.08f to "Standard", 0.14f to "High")
                            val activePos = posPresets.minByOrNull { kotlin.math.abs(it.first - subtitleBottomPaddingFraction) }?.first
                            SheetControlRow(label = "Position") {
                                posPresets.forEach { (fraction, label) ->
                                    GlassPillButton(
                                        label = label,
                                        icon = null,
                                        isSelected = activePos == fraction,
                                        height = 32.dp,
                                        onClick = { onSelectSubtitleBottomPadding(fraction) },
                                    )
                                }
                            }
                        }

                        item(key = "embedded_subs_header") {
                            SheetSectionLabel(
                                title = "TRACKS",
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }

                        itemsIndexed(subtitleTracks, key = { _, t -> t.id }) { _, track ->
                            TrackGlassOptionRow(
                                label = track.label,
                                trailingBadge = track.formatLabel,
                                isSelected = track.isSelected,
                                onClick = { onSelectSubtitle(track) },
                            )
                        }

                        if (!isLive) {
                            item(key = "external_subs_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    SheetSectionLabel(title = "EXTERNAL SUBTITLES")
                                    GlassPillButton(
                                        label = if (isLoadingOnlineSubtitles) "Searching..." else "Fetch Online Subtitles",
                                        icon = Icons.Rounded.Refresh,
                                        height = 32.dp,
                                        onClick = onFetchOnlineSubtitles,
                                    )
                                }
                            }

                            when {
                                isLoadingOnlineSubtitles -> {
                                    item(key = "external_subs_loading") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(CinematicGlassTokens.GlassFill)
                                                .border(1.dp, CinematicGlassTokens.GlassBorder, RoundedCornerShape(10.dp))
                                                .padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = Color.White,
                                            )
                                            Text(
                                                text = "Querying enabled Stremio subtitle add-ons...",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = CinematicGlassTokens.GlassTextSecondary,
                                            )
                                        }
                                    }
                                }

                                onlineSubtitles.isEmpty() -> {
                                    item(key = "external_subs_empty") {
                                        EmptyGlassTracksRow(
                                            message = onlineSubtitlesError
                                                ?: "No online subtitles loaded yet. Select Fetch Online Subtitles to query Stremio add-ons.",
                                        )
                                    }
                                }

                                else -> {
                                    itemsIndexed(
                                        items = onlineSubtitles,
                                        key = { idx, sub -> "ext:${sub.url}:$idx" },
                                    ) { _, sub ->
                                        val isActiveExternal = activeExternalSubtitleUrl == sub.url
                                        val subtitleSourceLabel = sub.addonName?.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
                                        TrackGlassOptionRow(
                                            label = "${sub.label}$subtitleSourceLabel",
                                            trailingBadge = inferSubtitleExtensionBadge(sub.url),
                                            isSelected = isActiveExternal,
                                            onClick = { onSelectExternalSubtitle(sub) },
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

@Composable
private fun SheetSectionLabel(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = CinematicGlassTokens.GlassTextMuted,
        modifier = modifier,
    )
}

@Composable
private fun SheetControlRow(
    label: String,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = CinematicGlassTokens.GlassTextSecondary,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

private fun inferSubtitleExtensionBadge(url: String): String {
    val clean = url.substringBefore('?').substringBefore('#').lowercase()
    return when {
        clean.endsWith(".vtt") -> "VTT"
        clean.endsWith(".ass") || clean.endsWith(".ssa") -> "ASS"
        else -> "SRT"
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TrackGlassOptionRow(
    label: String,
    trailingBadge: String?,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp),
        shape = ClickableSurfaceDefaults.shape(shape = CinematicGlassTokens.RowShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) {
                CinematicGlassTokens.GlassFillSelected
            } else {
                CinematicGlassTokens.GlassFill
            },
            contentColor = CinematicGlassTokens.GlassTextPrimary,
            focusedContainerColor = CinematicGlassTokens.GlassFillFocused,
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) {
                        CinematicGlassTokens.GlassBorderSelected
                    } else {
                        CinematicGlassTokens.GlassBorder
                    },
                ),
                shape = CinematicGlassTokens.RowShape,
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, CinematicGlassTokens.GlassBorderFocused),
                shape = CinematicGlassTokens.RowShape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(
                elevationColor = CinematicGlassTokens.GlassGlowColor,
                elevation = 12.dp,
            ),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            trailingBadge?.takeIf { it.isNotBlank() }?.let { badge ->
                GlassBadgePill(text = badge)
            }
            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyGlassTracksRow(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CinematicGlassTokens.RowShape)
            .background(CinematicGlassTokens.GlassFill)
            .border(1.dp, CinematicGlassTokens.GlassBorder, CinematicGlassTokens.RowShape)
            .padding(16.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = CinematicGlassTokens.GlassTextSecondary,
        )
    }
}

@Composable
internal fun CinematicResumeDialog(
    title: String,
    subtitle: String?,
    savedPositionMs: Long,
    durationMs: Long,
    resumeRequester: FocusRequester,
    onResume: () -> Unit,
    onStartOver: () -> Unit,
    onCancel: () -> Unit,
) {
    val resumeLabel = "Resume from ${formatDurationMs(savedPositionMs)}"
    val progressNote = if (durationMs > 0L) {
        "Previous position: ${formatDurationMs(savedPositionMs)} of ${formatDurationMs(durationMs)}"
    } else {
        "Previous position: ${formatDurationMs(savedPositionMs)}"
    }
    val fraction = if (durationMs > 0L) {
        (savedPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinematicGlassTokens.GlassScrimOverlay),
        contentAlignment = Alignment.Center,
    ) {
        GlassModalSurface(
            modifier = Modifier.width(560.dp),
            shape = CinematicGlassTokens.CardShape,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(26.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "Continue Watching?",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = CinematicGlassTokens.GlassTextPrimary,
                )

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CinematicGlassTokens.GlassTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CinematicGlassTokens.PillShape)
                            .background(Color.White.copy(alpha = 0.22f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction)
                                .fillMaxHeight()
                                .background(Color.White),
                        )
                    }
                }

                Text(
                    text = progressNote,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = CinematicGlassTokens.GlassTextSecondary,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    GlassPillButton(
                        label = "Back",
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentColor = CinematicGlassTokens.GlassTextSecondary,
                        onClick = onCancel,
                    )
                    GlassPillButton(
                        label = "Start Over",
                        icon = Icons.Rounded.Refresh,
                        onClick = onStartOver,
                    )
                    GlassPillButton(
                        label = resumeLabel,
                        icon = Icons.Rounded.PlayArrow,
                        isPrimary = true,
                        modifier = Modifier.focusRequester(resumeRequester),
                        onClick = onResume,
                    )
                }
            }
        }
    }
}

@Composable
internal fun CinematicErrorOverlay(
    title: String,
    errorMessage: String,
    canRetry: Boolean,
    failoverRemainingCount: Int,
    isResolvingFailover: Boolean,
    primaryRequester: FocusRequester,
    onRetry: () -> Unit,
    onTryNextSource: () -> Unit,
    onExit: () -> Unit,
    isLive: Boolean = false,
    canHideChannel: Boolean = false,
    consecutiveFailureCount: Int = 0,
    onFindBackup: (() -> Unit)? = null,
    onHideChannel: (() -> Unit)? = null,
) {
    val hasFailover = failoverRemainingCount > 0 && !isResolvingFailover
    val showFindBackupButton = isLive && onFindBackup != null
    val showHideButton = isLive && canHideChannel && onHideChannel != null
    val errorModel = buildLiveErrorOverlayModel(
        isLive = isLive,
        canHideChannel = showHideButton,
        canRetry = canRetry,
        rawErrorMessage = errorMessage,
        consecutiveFailures = consecutiveFailureCount,
    )
    val displayTitle = if (isLive) ChannelDisplayFormatter.format(title).displayName else title
    val primaryIsHide = !hasFailover && errorModel.primaryAction == LiveErrorPrimaryAction.HIDE_CHANNEL
    val primaryIsRetry = !hasFailover && !primaryIsHide && canRetry
    val primaryIsBack = !hasFailover && !primaryIsHide && !canRetry

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinematicGlassTokens.GlassScrimOverlay),
        contentAlignment = Alignment.Center,
    ) {
        GlassModalSurface(
            modifier = Modifier.width(if (showFindBackupButton) 680.dp else 600.dp),
            shape = CinematicGlassTokens.CardShape,
            borderColor = Color(0x38FFFFFF),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(26.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = if (primaryIsHide) NexTVAmber else NexTVLiveRed,
                        modifier = Modifier.size(26.dp),
                    )
                    Text(
                        text = errorModel.headline,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = CinematicGlassTokens.GlassTextPrimary,
                    )
                }

                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = CinematicGlassTokens.GlassTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Text(
                    text = errorModel.message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = CinematicGlassTokens.GlassTextSecondary,
                )

                errorModel.secondaryDetail?.let { detail ->
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = CinematicGlassTokens.GlassTextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    ErrorObsidianPillButton(
                        label = "Back",
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        isPrimary = primaryIsBack,
                        modifier = if (primaryIsBack) Modifier.focusRequester(primaryRequester) else Modifier,
                        onClick = onExit,
                    )
                    if (canRetry) {
                        ErrorObsidianPillButton(
                            label = "Retry",
                            icon = Icons.Rounded.Refresh,
                            isPrimary = primaryIsRetry,
                            modifier = if (primaryIsRetry) Modifier.focusRequester(primaryRequester) else Modifier,
                            onClick = onRetry,
                        )
                    }
                    if (isLive) {
                        onFindBackup?.let { findBackup ->
                            ErrorObsidianPillButton(
                                label = "Find Backup",
                                icon = Icons.Rounded.SwapHoriz,
                                isPrimary = false,
                                onClick = findBackup,
                            )
                        }
                    }
                    if (isLive && canHideChannel) {
                        onHideChannel?.let { hideChannel ->
                            ErrorObsidianPillButton(
                                label = "Hide Channel",
                                icon = Icons.Rounded.VisibilityOff,
                                isPrimary = primaryIsHide,
                                modifier = if (primaryIsHide) Modifier.focusRequester(primaryRequester) else Modifier,
                                onClick = hideChannel,
                            )
                        }
                    }
                    if (hasFailover) {
                        ErrorObsidianPillButton(
                            label = "Try Next Source ($failoverRemainingCount)",
                            icon = Icons.Rounded.SkipNext,
                            isPrimary = true,
                            modifier = Modifier.focusRequester(primaryRequester),
                            onClick = onTryNextSource,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ErrorObsidianPillButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isPrimary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(40.dp),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isPrimary) Color.White else Color(0xCC0D1015),
            contentColor = if (isPrimary) Color(0xFF08090C) else Color(0xFFF2F4F7),
            focusedContainerColor = if (isPrimary) Color.White else Color(0x36FFFFFF),
            focusedContentColor = if (isPrimary) Color(0xFF08090C) else Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    width = CinematicGlass.PillBorderWidth,
                    color = if (isPrimary) Color.White else Color(0x2EFFFFFF),
                ),
                shape = shape,
            ),
            focusedBorder = Border(
                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                shape = shape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.sp,
                    letterSpacing = 0.1.sp,
                ),
                fontWeight = if (isPrimary) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun CinematicSkipIntroButton(
    segmentType: SkipSegmentType,
    focusRequester: FocusRequester,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = if (segmentType == SkipSegmentType.RECAP) "Skip Recap" else "Skip Intro"
    GlassPillButton(
        label = label,
        icon = Icons.Rounded.SkipNext,
        isPrimary = true,
        height = 46.dp,
        modifier = modifier.focusRequester(focusRequester),
        onClick = onSkip,
    )
}

@Composable
internal fun CinematicSkipToast(
    message: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(CinematicGlassTokens.PillShape)
            .background(CinematicGlassTokens.GlassPanelBackdropSoft)
            .border(1.dp, CinematicGlassTokens.GlassBorderSelected, CinematicGlassTokens.PillShape)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.SkipNext,
            contentDescription = null,
            tint = NexTVAmber,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = message,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = CinematicGlassTokens.GlassTextPrimary,
        )
    }
}

@Composable
internal fun CinematicUpNextCard(
    hint: NextEpisodeHint,
    playNowRequester: FocusRequester,
    onPlayNow: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    countdownSecondsRemaining: Int? = null,
    countdownProgress: Float = 0f,
    preloadState: NextEpisodePreloadState = NextEpisodePreloadState.Idle,
    onChooseSource: (() -> Unit)? = null,
) {
    val episodeTag = "S%02d E%02d".format(hint.seasonNumber, hint.episodeNumber)
    val episodeLabel = if (hint.episodeTitle.isNotBlank()) {
        "$episodeTag • ${hint.episodeTitle}"
    } else {
        episodeTag
    }
    val statusBadge = when (preloadState) {
        is NextEpisodePreloadState.Ready -> "Stream Ready"
        NextEpisodePreloadState.Resolving -> "Preparing..."
        is NextEpisodePreloadState.NeedsManualSelection -> "Pick Source"
        is NextEpisodePreloadState.Failed -> "Unavailable"
        NextEpisodePreloadState.Idle -> null
    }
    val needsFallbackAction = preloadState is NextEpisodePreloadState.NeedsManualSelection ||
        preloadState is NextEpisodePreloadState.Failed
    val primaryLabel = when {
        needsFallbackAction -> "Choose Source"
        countdownSecondsRemaining != null && countdownSecondsRemaining > 0 -> "Play Now (${countdownSecondsRemaining}s)"
        else -> "Play Now"
    }

    GlassModalSurface(
        modifier = modifier.width(440.dp),
        shape = CinematicGlassTokens.CardShape,
        borderColor = CinematicGlassTokens.GlassBorderSelected,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                hint.backdropUrl?.takeIf { it.isNotBlank() }?.let { artUrl ->
                    NexTVAsyncImage(
                        url = artUrl,
                        contentDescription = episodeLabel,
                        fallbackIcon = Icons.Rounded.SkipNext,
                        containerColor = CinematicGlassTokens.GlassFill,
                        modifier = Modifier
                            .width(104.dp)
                            .height(60.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, CinematicGlassTokens.GlassBorder, RoundedCornerShape(10.dp)),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Up Next",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = CinematicGlassTokens.GlassTextSecondary,
                        )
                        statusBadge?.let { badge ->
                            GlassBadgePill(
                                text = badge,
                                textColor = if (preloadState is NextEpisodePreloadState.Ready) {
                                    NexTVAmber
                                } else {
                                    CinematicGlassTokens.GlassTextSecondary
                                },
                            )
                        }
                    }
                    Text(
                        text = episodeLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = CinematicGlassTokens.GlassTextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (preloadState is NextEpisodePreloadState.Failed) {
                        Text(
                            text = preloadState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = NexTVAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (countdownSecondsRemaining != null && !needsFallbackAction) {
                    Box(
                        modifier = Modifier.size(34.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            progress = { countdownProgress.coerceIn(0f, 1f) },
                            modifier = Modifier.size(34.dp),
                            strokeWidth = 2.5.dp,
                            color = NexTVAmber,
                            trackColor = Color.White.copy(alpha = 0.20f),
                        )
                        Text(
                            text = countdownSecondsRemaining.coerceAtLeast(0).toString(),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                    }
                }
                GlassPillButton(
                    label = "Stay",
                    icon = Icons.Rounded.Close,
                    height = 38.dp,
                    contentColor = CinematicGlassTokens.GlassTextSecondary,
                    onClick = onDismiss,
                )
                GlassPillButton(
                    label = primaryLabel,
                    icon = Icons.Rounded.SkipNext,
                    isPrimary = true,
                    height = 38.dp,
                    modifier = Modifier.focusRequester(playNowRequester),
                    onClick = {
                        if (needsFallbackAction && onChooseSource != null) {
                            onChooseSource()
                        } else {
                            onPlayNow()
                        }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun CinematicNextEpisodePickerSheet(
    pickerState: NextEpisodeStreamPickerState,
    firstOptionRequester: FocusRequester,
    onSelectOption: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val hint = pickerState.hint
    val episodeTag = hint?.let { "S%02d E%02d".format(it.seasonNumber, it.episodeNumber) }.orEmpty()
    val heading = if (episodeTag.isNotEmpty()) "Next Episode • $episodeTag" else "Next Episode"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinematicGlassTokens.GlassScrimOverlay),
        contentAlignment = Alignment.Center,
    ) {
        GlassModalSurface(
            modifier = Modifier
                .width(660.dp)
                .heightIn(min = 280.dp, max = 560.dp),
            shape = CinematicGlassTokens.CardShape,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = heading,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = CinematicGlassTokens.GlassTextPrimary,
                        )
                        hint?.episodeTitle?.takeIf { it.isNotBlank() }?.let { epName ->
                            Text(
                                text = epName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = CinematicGlassTokens.GlassTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    GlassPillButton(
                        label = "Close",
                        icon = Icons.Rounded.Close,
                        height = 38.dp,
                        modifier = if (pickerState.options.isEmpty()) {
                            Modifier.focusRequester(firstOptionRequester)
                        } else {
                            Modifier
                        },
                        onClick = onClose,
                    )
                }

                pickerState.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CinematicGlassTokens.RowShape)
                            .background(NexTVAmber.copy(alpha = 0.14f))
                            .border(1.dp, NexTVAmber.copy(alpha = 0.55f), CinematicGlassTokens.RowShape)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CinematicGlassTokens.GlassTextPrimary,
                        )
                    }
                }

                if (pickerState.options.isEmpty()) {
                    EmptyGlassTracksRow(
                        message = "Close this sheet to keep watching, or return to series details to choose a source.",
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(
                            items = pickerState.options,
                            key = { _, item -> item.id },
                        ) { index, option ->
                            val isResolving = pickerState.resolvingOptionId == option.id
                            Surface(
                                onClick = { onSelectOption(index) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (index == 0) {
                                            Modifier.focusRequester(firstOptionRequester)
                                        } else {
                                            Modifier
                                        },
                                    ),
                                shape = ClickableSurfaceDefaults.shape(shape = CinematicGlassTokens.RowShape),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = CinematicGlassTokens.GlassFill,
                                    contentColor = CinematicGlassTokens.GlassTextPrimary,
                                    focusedContainerColor = CinematicGlassTokens.GlassFillFocused,
                                    focusedContentColor = Color.White,
                                ),
                                border = ClickableSurfaceDefaults.border(
                                    border = Border(
                                        border = BorderStroke(1.dp, CinematicGlassTokens.GlassBorder),
                                        shape = CinematicGlassTokens.RowShape,
                                    ),
                                    focusedBorder = Border(
                                        border = BorderStroke(2.dp, CinematicGlassTokens.GlassBorderFocused),
                                        shape = CinematicGlassTokens.RowShape,
                                    ),
                                ),
                                glow = ClickableSurfaceDefaults.glow(
                                    focusedGlow = Glow(
                                        elevationColor = CinematicGlassTokens.GlassGlowColor,
                                        elevation = 12.dp,
                                    ),
                                ),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = option.displayTitle,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (option.displaySubtitle.isNotBlank()) {
                                            Text(
                                                text = option.displaySubtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = CinematicGlassTokens.GlassTextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            GlassBadgePill(
                                                text = if (option.isDirectHttps) "Direct" else "Real-Debrid",
                                            )
                                            option.sizeLabel?.let { size ->
                                                GlassBadgePill(text = size)
                                            }
                                            option.badges.take(3).forEach { badge ->
                                                GlassBadgePill(text = badge)
                                            }
                                        }
                                    }

                                    if (isResolving) {
                                        androidx.compose.material3.CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = Color.White,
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

package com.nextv.player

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVBackground
import com.nextv.ui.theme.NexTVBorder
import com.nextv.ui.theme.NexTVConnectedGreen
import com.nextv.ui.theme.NexTVFocusRing
import com.nextv.ui.theme.NexTVLiveRed
import com.nextv.ui.theme.NexTVSurface
import com.nextv.ui.theme.NexTVSurfaceElevated
import com.nextv.ui.theme.NexTVTextMuted
import com.nextv.ui.theme.NexTVTextPrimary
import com.nextv.ui.theme.NexTVTextSecondary

@Composable
internal fun LiveInfoBanner(
    info: LiveChannelProgramSummary,
    videoAudioBadge: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(NexTVBackground.copy(alpha = 0.88f))
            .border(1.dp, NexTVBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            NexTVAsyncImage(
                url = info.channel.logoUrl,
                contentDescription = info.channel.name,
                fallbackIcon = Icons.Rounded.LiveTv,
                fallbackLabel = info.channel.name,
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(10.dp)),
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
                            .background(NexTVLiveRed.copy(alpha = 0.22f))
                            .border(1.dp, NexTVLiveRed, RoundedCornerShape(5.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "LIVE",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = NexTVLiveRed,
                        )
                    }
                    Text(
                        text = info.displayNumber.toString().padStart(3, '0'),
                        style = MaterialTheme.typography.labelMedium,
                        color = NexTVAmber,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = info.channel.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = NexTVTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = info.currentTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = NexTVTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    info.currentTimeRange?.let { range ->
                        Text(
                            text = range,
                            style = MaterialTheme.typography.labelMedium,
                            color = NexTVAmber,
                        )
                    }
                }

                info.nextTitle?.let { upcoming ->
                    val nextTime = info.nextTimeRange?.let { " • $it" }.orEmpty()
                    Text(
                        text = "Up Next: $upcoming$nextTime",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NexTVTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            videoAudioBadge?.takeIf { it.isNotBlank() }?.let { badge ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(NexTVSurfaceElevated)
                        .border(1.dp, NexTVBorder, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelMedium,
                        color = NexTVAmber,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(NexTVBorder),
        ) {
            if (info.elapsedFraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(info.elapsedFraction.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(NexTVLiveRed),
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun LiveChannelDrawer(
    channels: List<ChannelEntity>,
    activeChannelId: Long?,
    favoritesOnly: Boolean,
    drawerActiveRequester: FocusRequester,
    onToggleFavoritesOnly: () -> Unit,
    onSelectChannel: (ChannelEntity) -> Unit,
    onClose: () -> Unit,
) {
    val displayed = remember(channels, favoritesOnly) {
        if (favoritesOnly) channels.filter { it.isFavorite } else channels
    }
    val listState = rememberLazyListState()
    val activeIdx = remember(displayed, activeChannelId) {
        displayed.indexOfFirst { it.id == activeChannelId }.coerceAtLeast(0)
    }

    LaunchedEffect(displayed.size, activeIdx) {
        if (displayed.isNotEmpty()) {
            listState.scrollToItem(activeIdx)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .width(380.dp)
                .fillMaxHeight()
                .background(NexTVBackground.copy(alpha = 0.94f))
                .border(1.dp, NexTVBorder)
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Channels",
                        style = MaterialTheme.typography.titleLarge,
                        color = NexTVTextPrimary,
                    )
                    Text(
                        text = "${displayed.size} channel(s)",
                        style = MaterialTheme.typography.labelMedium,
                        color = NexTVTextSecondary,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlayerActionButton(
                        label = if (favoritesOnly) "Favorites" else "All",
                        icon = Icons.Rounded.Star,
                        accentColor = NexTVAmber,
                        onClick = onToggleFavoritesOnly,
                    )
                    PlayerActionButton(
                        label = "Close",
                        icon = Icons.Rounded.Close,
                        accentColor = NexTVTextPrimary,
                        onClick = onClose,
                    )
                }
            }

            if (displayed.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (favoritesOnly) "No favorite channels pinned yet." else "No channels available.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NexTVTextSecondary,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(
                        items = displayed,
                        key = { _, ch -> ch.id },
                    ) { index, ch ->
                        val isActive = ch.id == activeChannelId
                        val rowShape = RoundedCornerShape(10.dp)
                        val rowModifier = if (index == activeIdx) {
                            Modifier.focusRequester(drawerActiveRequester)
                        } else {
                            Modifier
                        }
                        Surface(
                            onClick = { onSelectChannel(ch) },
                            modifier = rowModifier
                                .fillMaxWidth()
                                .height(56.dp),
                            shape = ClickableSurfaceDefaults.shape(shape = rowShape),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = if (isActive) NexTVSurfaceElevated else NexTVSurface,
                                contentColor = NexTVTextPrimary,
                                focusedContainerColor = NexTVAmber,
                                focusedContentColor = NexTVBackground,
                            ),
                            border = ClickableSurfaceDefaults.border(
                                border = Border(
                                    border = BorderStroke(1.dp, if (isActive) NexTVAmber else NexTVBorder),
                                    shape = rowShape,
                                ),
                                focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = rowShape),
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                NexTVAsyncImage(
                                    url = ch.logoUrl,
                                    contentDescription = ch.name,
                                    fallbackIcon = Icons.Rounded.LiveTv,
                                    fallbackLabel = ch.name,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(6.dp)),
                                )
                                Text(
                                    text = ch.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (ch.isFavorite) {
                                    Icon(
                                        imageVector = Icons.Rounded.Star,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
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
internal fun TrackPickerSheet(
    selectedTab: TrackPickerTab,
    audioTracks: List<AudioTrackUi>,
    subtitleTracks: List<SubtitleTrackUi>,
    tabFocusRequester: FocusRequester,
    onSelectTab: (TrackPickerTab) -> Unit,
    onSelectAudio: (AudioTrackUi) -> Unit,
    onSelectSubtitle: (SubtitleTrackUi) -> Unit,
    onClose: () -> Unit,
) {
    val firstRowRequester = remember { FocusRequester() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(560.dp)
                .heightIn(min = 320.dp, max = 500.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(NexTVSurface)
                .border(1.5.dp, NexTVBorder, RoundedCornerShape(16.dp))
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
                        tint = NexTVAmber,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = "Audio & Subtitles",
                        style = MaterialTheme.typography.titleLarge,
                        color = NexTVTextPrimary,
                    )
                }

                PlayerActionButton(
                    label = "Close",
                    icon = Icons.Rounded.Close,
                    accentColor = NexTVTextPrimary,
                    onClick = onClose,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TrackPickerTab.entries.forEachIndexed { index, tab ->
                    val active = selectedTab == tab
                    val chipShape = RoundedCornerShape(10.dp)
                    Surface(
                        onClick = { onSelectTab(tab) },
                        modifier = Modifier
                            .height(38.dp)
                            .then(if (index == 0) Modifier.focusRequester(tabFocusRequester) else Modifier)
                            .focusProperties { down = firstRowRequester },
                        shape = ClickableSurfaceDefaults.shape(shape = chipShape),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (active) NexTVAmber.copy(alpha = 0.22f) else NexTVBackground,
                            contentColor = if (active) NexTVAmber else NexTVTextSecondary,
                            focusedContainerColor = NexTVAmber,
                            focusedContentColor = NexTVBackground,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(
                                border = BorderStroke(1.dp, if (active) NexTVAmber else NexTVBorder),
                                shape = chipShape,
                            ),
                            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = chipShape),
                        ),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(horizontal = 18.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (selectedTab == TrackPickerTab.AUDIO) {
                    if (audioTracks.isEmpty()) {
                        item(key = "no_audio") {
                            EmptyTracksRow(message = "No selectable audio tracks detected for this stream.")
                        }
                    } else {
                        itemsIndexed(audioTracks, key = { _, t -> t.id }) { idx, track ->
                            TrackOptionRow(
                                label = track.label,
                                trailingBadge = if (track.isSupported) null else "Unsupported",
                                isSelected = track.isSelected,
                                modifier = if (idx == 0) Modifier.focusRequester(firstRowRequester) else Modifier,
                                onClick = { onSelectAudio(track) },
                            )
                        }
                    }
                } else {
                    itemsIndexed(subtitleTracks, key = { _, t -> t.id }) { idx, track ->
                        TrackOptionRow(
                            label = track.label,
                            trailingBadge = track.formatLabel,
                            isSelected = track.isSelected,
                            modifier = if (idx == 0) Modifier.focusRequester(firstRowRequester) else Modifier,
                            onClick = { onSelectSubtitle(track) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TrackOptionRow(
    label: String,
    trailingBadge: String?,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val rowShape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp),
        shape = ClickableSurfaceDefaults.shape(shape = rowShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) NexTVAmber.copy(alpha = 0.16f) else NexTVBackground,
            contentColor = if (isSelected) NexTVAmber else NexTVTextPrimary,
            focusedContainerColor = NexTVAmber,
            focusedContentColor = NexTVBackground,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, if (isSelected) NexTVAmber else NexTVBorder),
                shape = rowShape,
            ),
            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = rowShape),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            trailingBadge?.takeIf { it.isNotBlank() }?.let { badge ->
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = NexTVTextSecondary,
                )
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
private fun EmptyTracksRow(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(NexTVBackground)
            .border(1.dp, NexTVBorder, RoundedCornerShape(10.dp))
            .padding(16.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = NexTVTextMuted,
        )
    }
}

@Composable
internal fun ResumePromptDialog(
    title: String,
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(540.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(NexTVSurface)
                .border(1.5.dp, NexTVBorder, RoundedCornerShape(16.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Continue Watching?",
                style = MaterialTheme.typography.headlineSmall,
                color = NexTVTextPrimary,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = NexTVAmber,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = progressNote,
                style = MaterialTheme.typography.bodyMedium,
                color = NexTVTextSecondary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                PlayerActionButton(
                    label = "Back",
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    accentColor = NexTVTextSecondary,
                    onClick = onCancel,
                )
                PlayerActionButton(
                    label = "Start Over",
                    icon = Icons.Rounded.Refresh,
                    accentColor = NexTVTextPrimary,
                    onClick = onStartOver,
                )
                PlayerActionButton(
                    label = resumeLabel,
                    icon = Icons.Rounded.PlayArrow,
                    accentColor = NexTVAmber,
                    modifier = Modifier.focusRequester(resumeRequester),
                    onClick = onResume,
                )
            }
        }
    }
}

@Composable
internal fun PlayerErrorOverlay(
    title: String,
    errorMessage: String,
    canRetry: Boolean,
    failoverRemainingCount: Int,
    isResolvingFailover: Boolean,
    primaryRequester: FocusRequester,
    onRetry: () -> Unit,
    onTryNextSource: () -> Unit,
    onExit: () -> Unit,
) {
    val hasFailover = failoverRemainingCount > 0 && !isResolvingFailover

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.82f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(580.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(NexTVSurface)
                .border(1.5.dp, NexTVLiveRed.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = NexTVLiveRed,
                    modifier = Modifier.size(28.dp),
                )
                Text(
                    text = "Playback Error",
                    style = MaterialTheme.typography.headlineSmall,
                    color = NexTVTextPrimary,
                )
            }

            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = NexTVTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodyLarge,
                color = NexTVTextSecondary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                PlayerActionButton(
                    label = "Back",
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    accentColor = NexTVTextSecondary,
                    modifier = if (!hasFailover && !canRetry) Modifier.focusRequester(primaryRequester) else Modifier,
                    onClick = onExit,
                )
                if (canRetry) {
                    PlayerActionButton(
                        label = "Retry",
                        icon = Icons.Rounded.Refresh,
                        accentColor = NexTVAmber,
                        modifier = if (!hasFailover) Modifier.focusRequester(primaryRequester) else Modifier,
                        onClick = onRetry,
                    )
                }
                if (hasFailover) {
                    PlayerActionButton(
                        label = "Try Next Source ($failoverRemainingCount)",
                        icon = Icons.Rounded.SkipNext,
                        accentColor = NexTVConnectedGreen,
                        modifier = Modifier.focusRequester(primaryRequester),
                        onClick = onTryNextSource,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun PlayerActionButton(
    label: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(40.dp),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NexTVSurfaceElevated,
            contentColor = accentColor,
            focusedContainerColor = accentColor,
            focusedContentColor = NexTVBackground,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, NexTVBorder), shape = shape),
            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

package com.nextv.player.ui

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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.text.Cue
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.core.crypto.SubtitleScale
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.metadata.SkipSegmentType
import com.nextv.player.AudioTrackUi
import com.nextv.player.NextEpisodeHint
import com.nextv.player.NextEpisodePreloadState
import com.nextv.player.NextEpisodeStreamPickerState
import com.nextv.player.SubtitleTrackUi
import com.nextv.player.TrackPickerTab
import com.nextv.player.formatDurationMs
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVLiveRed

@Composable
internal fun CinematicChannelDrawer(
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
        modifier = Modifier.fillMaxSize(),
    ) {
        GlassModalSurface(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 24.dp, top = 24.dp, bottom = 24.dp)
                .width(360.dp)
                .fillMaxHeight(),
            shape = CinematicGlassTokens.CardShape,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Channels",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = CinematicGlassTokens.GlassTextPrimary,
                        )
                        Text(
                            text = "${displayed.size} channel(s)",
                            style = MaterialTheme.typography.labelMedium,
                            color = CinematicGlassTokens.GlassTextSecondary,
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassPillButton(
                            label = if (favoritesOnly) "Favorites" else "All",
                            icon = Icons.Rounded.Star,
                            isSelected = favoritesOnly,
                            height = 38.dp,
                            contentColor = if (favoritesOnly) NexTVAmber else CinematicGlassTokens.GlassTextPrimary,
                            modifier = if (displayed.isEmpty()) Modifier.focusRequester(drawerActiveRequester) else Modifier,
                            onClick = onToggleFavoritesOnly,
                        )
                        GlassPillButton(
                            label = "Close",
                            icon = Icons.Rounded.Close,
                            height = 38.dp,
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
                            text = if (favoritesOnly) {
                                "No favorite channels pinned yet."
                            } else {
                                "No channels available."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = CinematicGlassTokens.GlassTextSecondary,
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(
                            items = displayed,
                            key = { _, ch -> ch.id },
                        ) { index, ch ->
                            val rawPositive = displayed.mapNotNull { it.channelNumber?.takeIf { n -> n > 0 } }
                            val rawCollapsed = displayed.size > 1 && rawPositive.isNotEmpty() && rawPositive.distinct().size == 1
                            val resolvedNum = ch.customNumber?.takeIf { it > 0 }
                                ?: (if (rawCollapsed) null else ch.channelNumber?.takeIf { it > 0 })
                                ?: (index + 1)
                            ChannelGlassRow(
                                channel = ch,
                                displayNumber = resolvedNum,
                                isActive = ch.id == activeChannelId,
                                modifier = if (index == activeIdx) {
                                    Modifier.focusRequester(drawerActiveRequester)
                                } else {
                                    Modifier
                                },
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
    isActive: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp),
        shape = ClickableSurfaceDefaults.shape(shape = CinematicGlassTokens.RowShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isActive) {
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
                    color = if (isActive) {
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
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            NexTVAsyncImage(
                url = channel.logoUrl,
                contentDescription = channel.effectiveName,
                fallbackIcon = Icons.Rounded.LiveTv,
                fallbackLabel = channel.effectiveName,
                containerColor = CinematicGlassTokens.GlassFill,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
            Text(
                text = displayNumber.toString().padStart(3, '0'),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = CinematicGlassTokens.GlassTextSecondary,
            )
            Text(
                text = channel.effectiveName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (channel.isFavorite) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = NexTVAmber,
                    modifier = Modifier.size(16.dp),
                )
            }
            if (isActive) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Active channel",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
internal fun CinematicTrackSheet(
    selectedTab: TrackPickerTab,
    audioTracks: List<AudioTrackUi>,
    subtitleTracks: List<SubtitleTrackUi>,
    subtitleScale: SubtitleScale,
    liveCues: List<Cue>,
    tabFocusRequester: FocusRequester,
    onSelectTab: (TrackPickerTab) -> Unit,
    onSelectAudio: (AudioTrackUi) -> Unit,
    onSelectSubtitle: (SubtitleTrackUi) -> Unit,
    onSelectSubtitleScale: (SubtitleScale) -> Unit,
    onClose: () -> Unit,
) {
    val firstRowRequester = remember { FocusRequester() }
    val smallScaleRequester = remember { FocusRequester() }
    val hasTrackRows = if (selectedTab == TrackPickerTab.AUDIO) {
        audioTracks.isNotEmpty()
    } else {
        subtitleTracks.isNotEmpty()
    }
    val tabDownTarget = when {
        selectedTab == TrackPickerTab.SUBTITLES -> smallScaleRequester
        hasTrackRows -> firstRowRequester
        else -> null
    }

    val livePreviewSample = remember(liveCues) {
        liveCues.mapNotNull { it.text?.toString()?.trim()?.takeIf(String::isNotEmpty) }
            .joinToString("\n")
            .ifEmpty { "Sample subtitle preview — Cinematic Glass" }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinematicGlassTokens.GlassScrimOverlay),
        contentAlignment = Alignment.Center,
    ) {
        GlassModalSurface(
            modifier = Modifier
                .width(610.dp)
                .heightIn(min = 340.dp, max = 560.dp),
            shape = CinematicGlassTokens.CardShape,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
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
                            modifier = Modifier.size(22.dp),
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
                        height = 38.dp,
                        onClick = onClose,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TrackPickerTab.entries.forEach { tab ->
                        val active = selectedTab == tab
                        val tabModifier = Modifier
                            .then(if (active) Modifier.focusRequester(tabFocusRequester) else Modifier)
                            .then(
                                if (tabDownTarget != null) {
                                    Modifier.focusProperties { down = tabDownTarget }
                                } else {
                                    Modifier
                                },
                            )
                        GlassPillButton(
                            label = tab.label,
                            icon = null,
                            isSelected = active,
                            height = 40.dp,
                            modifier = tabModifier,
                            onClick = { onSelectTab(tab) },
                        )
                    }
                }

                if (selectedTab == TrackPickerTab.SUBTITLES) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Subtitle Size",
                                style = MaterialTheme.typography.labelLarge,
                                color = CinematicGlassTokens.GlassTextSecondary,
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SubtitleScale.entries.forEach { scale ->
                                    val label = when (scale) {
                                        SubtitleScale.SMALL -> "Small"
                                        SubtitleScale.MEDIUM -> "Medium"
                                        SubtitleScale.LARGE -> "Large"
                                    }
                                    val scaleModifier = Modifier
                                        .then(
                                            if (scale == SubtitleScale.SMALL) {
                                                Modifier.focusRequester(smallScaleRequester)
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .then(
                                            if (hasTrackRows) {
                                                Modifier.focusProperties { down = firstRowRequester }
                                            } else {
                                                Modifier
                                            },
                                        )
                                    GlassPillButton(
                                        label = label,
                                        icon = null,
                                        isSelected = subtitleScale == scale,
                                        height = 36.dp,
                                        modifier = scaleModifier,
                                        onClick = { onSelectSubtitleScale(scale) },
                                    )
                                }
                            }
                        }

                        // Instant live subtitle size preview
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CinematicGlassTokens.RowShape)
                                .background(Color.Black.copy(alpha = 0.45f))
                                .border(1.dp, CinematicGlassTokens.GlassBorder, CinematicGlassTokens.RowShape)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            val previewSize = subtitleFontSize(subtitleScale)
                            Text(
                                text = livePreviewSample,
                                color = Color.White,
                                fontSize = previewSize,
                                lineHeight = previewSize * 1.25f,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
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
                                        Modifier.focusRequester(firstRowRequester)
                                    } else {
                                        Modifier
                                    },
                                    onClick = { onSelectAudio(track) },
                                )
                            }
                        }
                    } else {
                        itemsIndexed(subtitleTracks, key = { _, t -> t.id }) { idx, track ->
                            TrackGlassOptionRow(
                                label = track.label,
                                trailingBadge = track.formatLabel,
                                isSelected = track.isSelected,
                                modifier = if (idx == 0) {
                                    Modifier.focusRequester(firstRowRequester)
                                } else {
                                    Modifier
                                },
                                onClick = { onSelectSubtitle(track) },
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
) {
    val hasFailover = failoverRemainingCount > 0 && !isResolvingFailover

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinematicGlassTokens.GlassScrimOverlay),
        contentAlignment = Alignment.Center,
    ) {
        GlassModalSurface(
            modifier = Modifier.width(580.dp),
            shape = CinematicGlassTokens.CardShape,
            borderColor = NexTVLiveRed.copy(alpha = 0.65f),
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
                        tint = NexTVLiveRed,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = "Playback Error",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = CinematicGlassTokens.GlassTextPrimary,
                    )
                }

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = CinematicGlassTokens.GlassTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodyLarge,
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
                        modifier = if (!hasFailover && !canRetry) Modifier.focusRequester(primaryRequester) else Modifier,
                        onClick = onExit,
                    )
                    if (canRetry) {
                        GlassPillButton(
                            label = "Retry",
                            icon = Icons.Rounded.Refresh,
                            isPrimary = !hasFailover,
                            modifier = if (!hasFailover) Modifier.focusRequester(primaryRequester) else Modifier,
                            onClick = onRetry,
                        )
                    }
                    if (hasFailover) {
                        GlassPillButton(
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

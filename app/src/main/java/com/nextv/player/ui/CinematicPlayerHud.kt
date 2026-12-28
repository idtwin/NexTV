package com.nextv.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.text.Cue
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nextv.core.crypto.SubtitleColorPreset
import com.nextv.core.crypto.SubtitleEdgeStyle
import com.nextv.core.crypto.SubtitleScale
import com.nextv.core.crypto.VideoAspectRatioMode
import com.nextv.player.HudFocusTarget
import com.nextv.player.LiveChannelProgramSummary
import com.nextv.player.PlayerUiState
import com.nextv.player.ProgressiveSeekPolicy
import com.nextv.player.formatDurationMs
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVLiveRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun CinematicPlayerHud(
    uiState: PlayerUiState,
    hudInteractable: Boolean,
    scrubberFocusRequester: FocusRequester,
    playPauseFocusRequester: FocusRequester,
    seekPreviewPositionMs: Long? = null,
    seekDirection: Int = 0,
    onFocusTargetChanged: (HudFocusTarget) -> Unit,
    onInteract: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onOpenChannels: () -> Unit,
    onFlipPreviousChannel: () -> Unit,
    onOpenTvGuide: () -> Unit,
    onCycleAspectRatio: () -> Unit,
    onOpenAudioSheet: () -> Unit,
    onOpenSubtitleSheet: () -> Unit,
    onPlayNextEpisode: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clockFormatter = remember { DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()) }
    var currentTime by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (isActive) {
            currentTime = LocalTime.now()
            delay(CLOCK_REFRESH_MS)
        }
    }

    val aspectLabel = when (uiState.aspectRatioMode) {
        VideoAspectRatioMode.FIT -> "Fit"
        VideoAspectRatioMode.ZOOM -> "Zoom"
        VideoAspectRatioMode.FILL -> "Fill"
    }
    val specsLine = remember(uiState.streamSpecsLine, uiState.videoAudioBadge) {
        uiState.streamSpecsLine?.takeIf { it.isNotBlank() }
            ?: uiState.videoAudioBadge?.takeIf { it.isNotBlank() }
    }

    val remainingMs = (uiState.durationMs - uiState.currentPositionMs).coerceAtLeast(0L)
    val endsAtLabel = remember(uiState.isLive, uiState.durationMs, currentTime, remainingMs / 60_000L) {
        if (!uiState.isLive && uiState.durationMs > 0L) {
            val finish = currentTime.plusSeconds(remainingMs / 1_000L)
            "Ends at ${finish.format(clockFormatter)}"
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .focusProperties { canFocus = hudInteractable },
    ) {
        // Top obsidian vignette bar
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(CinematicGlassTokens.GlassTopScrim)
                .padding(start = 42.dp, end = 42.dp, top = 26.dp, bottom = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (uiState.isLive) {
                    NexTVAsyncImage(
                        url = uiState.logoOrArtworkUrl,
                        contentDescription = uiState.title,
                        fallbackIcon = Icons.Rounded.LiveTv,
                        fallbackLabel = uiState.title,
                        containerColor = CinematicGlassTokens.GlassFill,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, CinematicGlassTokens.GlassBorder, RoundedCornerShape(12.dp)),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (uiState.isLive) {
                            LivePulsePill()
                        }
                        Text(
                            text = uiState.title,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = CinematicGlassTokens.GlassTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    uiState.subtitleText?.takeIf { it.isNotBlank() }?.let { subtitle ->
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = CinematicGlassTokens.GlassTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    specsLine?.let { specs ->
                        Text(
                            text = specs,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.sp,
                                letterSpacing = 0.4.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = Color.White.copy(alpha = 0.62f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = currentTime.format(clockFormatter),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.88f),
                )
                endsAtLabel?.let { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = CinematicGlassTokens.GlassTextSecondary,
                    )
                }
            }
        }

        // Bottom obsidian vignette control deck
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(CinematicGlassTokens.GlassBottomScrim)
                .padding(start = 42.dp, end = 42.dp, top = 56.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (uiState.isLive) {
                uiState.currentLiveInfo?.let { info ->
                    CinematicLiveInfoBanner(
                        info = info,
                        streamBadges = emptyList(),
                    )
                }
            } else {
                CinematicTimelineScrubber(
                    currentPositionMs = uiState.currentPositionMs,
                    bufferedPositionMs = uiState.bufferedPositionMs,
                    durationMs = uiState.durationMs,
                    seekPreviewPositionMs = seekPreviewPositionMs,
                    seekDirection = seekDirection,
                    scrubberFocusRequester = scrubberFocusRequester,
                    downFocusRequester = playPauseFocusRequester,
                    onFocused = {
                        onFocusTargetChanged(HudFocusTarget.TIMELINE_SCRUBBER)
                        onInteract()
                    },
                )
            }

            val rowModifier = if (!uiState.isLive) {
                Modifier
                    .fillMaxWidth()
                    .focusProperties { up = scrubberFocusRequester }
            } else {
                Modifier.fillMaxWidth()
            }

            Row(
                modifier = rowModifier,
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassPillButton(
                        label = if (uiState.isPaused) "Play" else "Pause",
                        icon = if (uiState.isPaused) {
                            Icons.Rounded.PlayArrow
                        } else {
                            Icons.Rounded.Pause
                        },
                        isPrimary = true,
                        height = 38.dp,
                        modifier = Modifier
                            .focusRequester(playPauseFocusRequester)
                            .onFocusChanged {
                                if (it.isFocused) {
                                    onFocusTargetChanged(HudFocusTarget.PLAY_PAUSE)
                                    onInteract()
                                }
                            },
                        onClick = onTogglePlayPause,
                    )

                    if (!uiState.isLive) {
                        GlassPillButton(
                            label = "-10s",
                            icon = Icons.Rounded.Replay10,
                            height = 38.dp,
                            modifier = Modifier.onFocusChanged {
                                if (it.isFocused) {
                                    onFocusTargetChanged(HudFocusTarget.ACTION_ROW)
                                    onInteract()
                                }
                            },
                            onClick = onSeekBack,
                        )

                        GlassPillButton(
                            label = "+10s",
                            icon = Icons.Rounded.Forward10,
                            height = 38.dp,
                            modifier = Modifier.onFocusChanged {
                                if (it.isFocused) {
                                    onFocusTargetChanged(HudFocusTarget.ACTION_ROW)
                                    onInteract()
                                }
                            },
                            onClick = onSeekForward,
                        )
                    } else {
                        GlassPillButton(
                            label = "Channels",
                            icon = Icons.AutoMirrored.Rounded.List,
                            height = 38.dp,
                            modifier = Modifier.onFocusChanged {
                                if (it.isFocused) {
                                    onFocusTargetChanged(HudFocusTarget.ACTION_ROW)
                                    onInteract()
                                }
                            },
                            onClick = onOpenChannels,
                        )
                        uiState.previousLiveChannel?.let { prev ->
                            val prevNum = prev.effectiveChannelNumber?.let { "$it " }.orEmpty()
                            GlassPillButton(
                                label = "Prev $prevNum${prev.effectiveName}",
                                icon = Icons.Rounded.History,
                                height = 38.dp,
                                modifier = Modifier
                                    .widthIn(max = 138.dp)
                                    .onFocusChanged {
                                        if (it.isFocused) {
                                            onFocusTargetChanged(HudFocusTarget.ACTION_ROW)
                                            onInteract()
                                        }
                                    },
                                onClick = onFlipPreviousChannel,
                            )
                        }
                        GlassPillButton(
                            label = "Guide",
                            icon = Icons.Rounded.CalendarViewWeek,
                            height = 38.dp,
                            modifier = Modifier.onFocusChanged {
                                if (it.isFocused) {
                                    onFocusTargetChanged(HudFocusTarget.ACTION_ROW)
                                    onInteract()
                                }
                            },
                            onClick = onOpenTvGuide,
                        )
                    }

                    GlassPillButton(
                        label = aspectLabel,
                        icon = Icons.Rounded.AspectRatio,
                        height = 38.dp,
                        modifier = Modifier.onFocusChanged {
                            if (it.isFocused) {
                                onFocusTargetChanged(HudFocusTarget.ACTION_ROW)
                                onInteract()
                            }
                        },
                        onClick = onCycleAspectRatio,
                    )

                    GlassPillButton(
                        label = "Audio",
                        icon = Icons.Rounded.GraphicEq,
                        height = 38.dp,
                        modifier = Modifier.onFocusChanged {
                            if (it.isFocused) {
                                onFocusTargetChanged(HudFocusTarget.ACTION_ROW)
                                onInteract()
                            }
                        },
                        onClick = onOpenAudioSheet,
                    )

                    GlassPillButton(
                        label = "Subtitles",
                        icon = Icons.Rounded.Subtitles,
                        height = 38.dp,
                        modifier = Modifier.onFocusChanged {
                            if (it.isFocused) {
                                onFocusTargetChanged(HudFocusTarget.ACTION_ROW)
                                onInteract()
                            }
                        },
                        onClick = onOpenSubtitleSheet,
                    )

                    if (!uiState.isLive && uiState.nextEpisodeHint != null) {
                        GlassPillButton(
                            label = "Next",
                            icon = Icons.Rounded.SkipNext,
                            height = 38.dp,
                            modifier = Modifier.onFocusChanged {
                                if (it.isFocused) {
                                    onFocusTargetChanged(HudFocusTarget.ACTION_ROW)
                                    onInteract()
                                }
                            },
                            onClick = onPlayNextEpisode,
                        )
                    }
                }

                GlassPillButton(
                    label = "Exit",
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    height = 38.dp,
                    contentColor = CinematicGlassTokens.GlassTextSecondary,
                    modifier = Modifier.onFocusChanged {
                        if (it.isFocused) {
                            onFocusTargetChanged(HudFocusTarget.ACTION_ROW)
                            onInteract()
                        }
                    },
                    onClick = onExit,
                )
            }
        }
    }
}

@Composable
internal fun CinematicTimelineScrubber(
    currentPositionMs: Long,
    bufferedPositionMs: Long,
    durationMs: Long,
    seekPreviewPositionMs: Long? = null,
    seekDirection: Int = 0,
    scrubberFocusRequester: FocusRequester,
    downFocusRequester: FocusRequester,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }

    val safeDuration = durationMs.coerceAtLeast(0L)
    val isPreviewing = seekPreviewPositionMs != null
    val displayedPositionMs = (seekPreviewPositionMs ?: currentPositionMs).let { pos ->
        if (safeDuration > 0L) pos.coerceIn(0L, safeDuration) else pos.coerceAtLeast(0L)
    }
    val playedFraction = if (safeDuration > 0L) {
        (displayedPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val bufferedFraction = if (safeDuration > 0L) {
        (bufferedPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(playedFraction, 1f)
    } else {
        playedFraction
    }
    val remainingMs = (safeDuration - displayedPositionMs).coerceAtLeast(0L)

    val trackHeight by animateDpAsState(
        targetValue = if (isFocused || isPreviewing) 7.dp else 4.dp,
        label = "scrubberTrackHeight",
    )
    val thumbSize by animateDpAsState(
        targetValue = if (isFocused || isPreviewing) 18.dp else 10.dp,
        label = "scrubberThumbSize",
    )
    val focusFrameBorder by animateColorAsState(
        targetValue = when {
            isPreviewing -> NexTVAmber.copy(alpha = 0.85f)
            isFocused -> Color.White.copy(alpha = 0.72f)
            else -> Color.Transparent
        },
        label = "scrubberFocusFrame",
    )
    val focusFrameFill by animateColorAsState(
        targetValue = if (isFocused || isPreviewing) Color.White.copy(alpha = 0.12f) else Color.Transparent,
        label = "scrubberFocusFill",
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (isPreviewing) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
            ) {
                val trackWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val chipWidthPx = with(androidx.compose.ui.platform.LocalDensity.current) { 96.dp.toPx() }
                val rawLeft = (trackWidthPx * playedFraction - chipWidthPx / 2f)
                    .coerceIn(0f, (trackWidthPx - chipWidthPx).coerceAtLeast(0f))
                Box(
                    modifier = Modifier
                        .offset { IntOffset(x = rawLeft.roundToInt(), y = 0) }
                        .widthIn(min = 78.dp)
                        .clip(CinematicGlassTokens.PillShape)
                        .background(CinematicGlassTokens.GlassPanelBackdrop)
                        .border(1.dp, NexTVAmber.copy(alpha = 0.85f), CinematicGlassTokens.PillShape)
                        .padding(horizontal = 11.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = ProgressiveSeekPolicy.formatMinimalSeekLabel(
                            targetFormatted = formatDurationMs(displayedPositionMs),
                            direction = seekDirection,
                        ),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = NexTVAmber,
                        maxLines = 1,
                    )
                }
            }
        }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(CinematicGlassTokens.PillShape)
                .background(focusFrameFill)
                .border(1.5.dp, focusFrameBorder, CinematicGlassTokens.PillShape)
                .padding(horizontal = 14.dp)
                .focusRequester(scrubberFocusRequester)
                .focusProperties { down = downFocusRequester }
                .onFocusChanged { focusState ->
                    isFocused = focusState.isFocused
                    if (focusState.isFocused) {
                        onFocused()
                    }
                }
                .focusable(),
            contentAlignment = Alignment.CenterStart,
        ) {
            val trackWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val thumbCenterPx = trackWidthPx * playedFraction

            // Track background
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(CinematicGlassTokens.PillShape)
                    .background(Color.White.copy(alpha = 0.22f)),
            ) {
                if (bufferedFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(bufferedFraction)
                            .fillMaxHeight()
                            .background(Color.White.copy(alpha = 0.42f)),
                    )
                }
                if (playedFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(playedFraction)
                            .fillMaxHeight()
                            .background(if (isPreviewing) NexTVAmber else Color.White),
                    )
                }
            }

            if (isFocused || isPreviewing) {
                Box(
                    modifier = Modifier
                        .offset {
                            val haloHalfPx = 15.dp.toPx()
                            IntOffset(
                                x = (thumbCenterPx - haloHalfPx).roundToInt(),
                                y = 0,
                            )
                        }
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    (if (isPreviewing) NexTVAmber else Color.White).copy(alpha = 0.45f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
            }

            Box(
                modifier = Modifier
                    .offset {
                        val thumbHalfPx = (thumbSize / 2).toPx()
                        IntOffset(
                            x = (thumbCenterPx - thumbHalfPx).roundToInt(),
                            y = 0,
                        )
                    }
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(if (isPreviewing) NexTVAmber else Color.White),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatDurationMs(displayedPositionMs),
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = if (isPreviewing) Color.Transparent else CinematicGlassTokens.GlassTextPrimary,
            )
            Text(
                text = if (safeDuration > 0L) "-${formatDurationMs(remainingMs)}" else "--:--",
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = if (isPreviewing) Color.Transparent else CinematicGlassTokens.GlassTextSecondary,
            )
        }
    }
}

@Composable
internal fun CinematicQuickSeekFeedback(
    visible: Boolean,
    centerPillText: String?,
    isPausedPill: Boolean,
    showMiniProgress: Boolean,
    currentPositionMs: Long,
    bufferedPositionMs: Long,
    durationMs: Long,
    isPreviewing: Boolean = false,
    seekDirection: Int = 0,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible && isPausedPill && !centerPillText.isNullOrBlank(),
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
            exit = fadeOut() + scaleOut(targetScale = 0.92f),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Row(
                modifier = Modifier
                    .clip(CinematicGlassTokens.PillShape)
                    .background(CinematicGlassTokens.GlassPanelBackdrop)
                    .background(CinematicGlassTokens.GlassPanelHighlight)
                    .border(1.dp, CinematicGlassTokens.GlassBorderSelected, CinematicGlassTokens.PillShape)
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Pause,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = centerPillText.orEmpty(),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }

        AnimatedVisibility(
            visible = visible && showMiniProgress && durationMs > 0L,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            val safeDuration = durationMs.coerceAtLeast(1L)
            val played = (currentPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
            val buffered = (bufferedPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(played, 1f)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CinematicGlassTokens.GlassBottomScrim)
                    .padding(horizontal = 42.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Single minimal floating target timestamp above the advancing scrubber thumb
                BoxWithConstraints(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val trackWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                    val chipWidthPx = with(androidx.compose.ui.platform.LocalDensity.current) { 96.dp.toPx() }
                    val rawLeft = (trackWidthPx * played - chipWidthPx / 2f)
                        .coerceIn(0f, (trackWidthPx - chipWidthPx).coerceAtLeast(0f))
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(x = rawLeft.roundToInt(), y = 0) }
                            .widthIn(min = 78.dp)
                            .clip(CinematicGlassTokens.PillShape)
                            .background(CinematicGlassTokens.GlassPanelBackdrop)
                            .border(
                                1.dp,
                                if (isPreviewing) NexTVAmber.copy(alpha = 0.85f) else CinematicGlassTokens.GlassBorderSelected,
                                CinematicGlassTokens.PillShape,
                            )
                            .padding(horizontal = 11.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = ProgressiveSeekPolicy.formatMinimalSeekLabel(
                                targetFormatted = formatDurationMs(currentPositionMs),
                                direction = seekDirection,
                            ),
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                            color = if (isPreviewing) NexTVAmber else Color.White,
                            maxLines = 1,
                        )
                    }
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    val trackWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                    val thumbCenterPx = trackWidthPx * played

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CinematicGlassTokens.PillShape)
                            .background(Color.White.copy(alpha = 0.22f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(buffered)
                                .fillMaxHeight()
                                .background(Color.White.copy(alpha = 0.40f)),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(played)
                                .fillMaxHeight()
                                .background(if (isPreviewing) NexTVAmber else Color.White),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .offset {
                                val thumbHalfPx = 6.dp.toPx()
                                IntOffset(
                                    x = (thumbCenterPx - thumbHalfPx).roundToInt(),
                                    y = 0,
                                )
                            }
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(if (isPreviewing) NexTVAmber else Color.White),
                    )
                }
            }
        }
    }
}

@Composable
internal fun CinematicLiveInfoBanner(
    info: LiveChannelProgramSummary,
    streamBadges: List<String>,
    modifier: Modifier = Modifier,
) {
    GlassModalSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                NexTVAsyncImage(
                    url = info.channel.logoUrl,
                    contentDescription = info.channel.effectiveName,
                    fallbackIcon = Icons.Rounded.LiveTv,
                    fallbackLabel = info.channel.effectiveName,
                    containerColor = CinematicGlassTokens.GlassFill,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, CinematicGlassTokens.GlassBorder, RoundedCornerShape(12.dp)),
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        LivePulsePill()
                        GlassBadgePill(
                            text = info.displayNumber.toString().padStart(3, '0'),
                            fillColor = CinematicGlassTokens.GlassFill,
                        )
                        Text(
                            text = info.channel.effectiveName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = CinematicGlassTokens.GlassTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = info.currentTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = CinematicGlassTokens.GlassTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        info.currentTimeRange?.let { range ->
                            Text(
                                text = range,
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = CinematicGlassTokens.GlassTextSecondary,
                            )
                        }
                    }

                    info.nextTitle?.let { upcoming ->
                        val nextTime = info.nextTimeRange?.let { " • $it" }.orEmpty()
                        Text(
                            text = "Up Next: $upcoming$nextTime",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CinematicGlassTokens.GlassTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (streamBadges.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        streamBadges.forEach { badge ->
                            GlassBadgePill(text = badge)
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CinematicGlassTokens.PillShape)
                    .background(Color.White.copy(alpha = 0.20f)),
            ) {
                if (info.elapsedFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(info.elapsedFraction.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(Color.White),
                    )
                }
            }
        }
    }
}

@Composable
internal fun CinematicSubtitlesOverlay(
    cues: List<Cue>,
    scale: SubtitleScale,
    colorPreset: SubtitleColorPreset = SubtitleColorPreset.WHITE,
    edgeStyle: SubtitleEdgeStyle = SubtitleEdgeStyle.DROP_SHADOW,
    backgroundOpacity: Int = 70,
    modifier: Modifier = Modifier,
) {
    val lineText = remember(cues) {
        cues.mapNotNull { it.text?.toString()?.trim()?.takeIf(String::isNotEmpty) }
            .joinToString("\n")
    }
    if (lineText.isEmpty()) return

    CinematicStyledSubtitleBlock(
        text = lineText,
        scale = scale,
        colorPreset = colorPreset,
        edgeStyle = edgeStyle,
        backgroundOpacity = backgroundOpacity,
        modifier = modifier,
    )
}

@Composable
internal fun CinematicStyledSubtitleBlock(
    text: String,
    scale: SubtitleScale,
    colorPreset: SubtitleColorPreset,
    edgeStyle: SubtitleEdgeStyle,
    backgroundOpacity: Int,
    maxLines: Int = Int.MAX_VALUE,
    modifier: Modifier = Modifier,
) {
    val fontSize = subtitleFontSize(scale)
    val textColor = when (colorPreset) {
        SubtitleColorPreset.WHITE -> Color.White
        SubtitleColorPreset.SOFT_YELLOW -> Color(0xFFF6E27A)
    }
    val bgAlpha = (backgroundOpacity.coerceIn(0, 100) / 100f)
    val bgColor = if (bgAlpha > 0f) Color(0xFF08090C).copy(alpha = bgAlpha) else Color.Transparent
    val baseStyle = MaterialTheme.typography.bodyLarge.copy(
        fontSize = fontSize,
        lineHeight = fontSize * 1.25f,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        shadow = if (edgeStyle == SubtitleEdgeStyle.DROP_SHADOW) {
            Shadow(
                color = Color.Black.copy(alpha = 0.92f),
                offset = Offset(0f, 2f),
                blurRadius = 6f,
            )
        } else {
            null
        },
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .padding(
                horizontal = if (bgAlpha > 0f) 14.dp else 4.dp,
                vertical = if (bgAlpha > 0f) 7.dp else 2.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (edgeStyle == SubtitleEdgeStyle.OUTLINE) {
            Text(
                text = text,
                style = baseStyle.copy(
                    color = Color.Black,
                    drawStyle = Stroke(width = 5f, join = StrokeJoin.Round),
                ),
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = text,
            style = baseStyle.copy(color = textColor),
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LivePulsePill() {
    Row(
        modifier = Modifier
            .clip(CinematicGlassTokens.PillShape)
            .background(NexTVLiveRed.copy(alpha = 0.26f))
            .border(1.dp, NexTVLiveRed.copy(alpha = 0.80f), CinematicGlassTokens.PillShape)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(NexTVLiveRed),
        )
        Text(
            text = "LIVE",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}

internal fun subtitleFontSize(scale: SubtitleScale) = when (scale) {
    SubtitleScale.SMALL -> 18.sp
    SubtitleScale.MEDIUM -> 24.sp
    SubtitleScale.LARGE -> 30.sp
    SubtitleScale.EXTRA_LARGE -> 36.sp
}

private const val CLOCK_REFRESH_MS = 15_000L

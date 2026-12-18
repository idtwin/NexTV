package com.nextv.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.material3.indicator.ProgressSlider
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nextv.core.crypto.SubtitleScale
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVBackground
import com.nextv.ui.theme.NexTVBorder
import com.nextv.ui.theme.NexTVLiveRed
import com.nextv.ui.theme.NexTVTextPrimary
import com.nextv.ui.theme.NexTVTextSecondary
import kotlinx.coroutines.delay

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    request: PlaybackRequest,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val activePlayer by viewModel.player.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val rootFocusRequester = remember { FocusRequester() }
    val hudPlayPauseRequester = remember { FocusRequester() }
    val drawerActiveRequester = remember { FocusRequester() }
    val trackTabRequester = remember { FocusRequester() }
    val resumeButtonRequester = remember { FocusRequester() }
    val errorPrimaryRequester = remember { FocusRequester() }

    var hudVisible by remember(request) { mutableStateOf(request is PlaybackRequest.VodStream) }
    var hudInteractionTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(request) {
        viewModel.startPlayback(request)
    }

    LaunchedEffect(uiState.shouldExit) {
        if (uiState.shouldExit) {
            viewModel.exitPlayback()
            onExit()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> viewModel.onStopLifecycle()
                Lifecycle.Event.ON_START -> viewModel.onStartLifecycle()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.exitPlayback()
        }
    }

    val context = LocalContext.current
    DisposableEffect(uiState.isPlaying) {
        val window = context.findActivity()?.window
        if (uiState.isPlaying) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val modalOpen = uiState.pendingResumePositionMs != null ||
        uiState.errorMessage != null ||
        uiState.showTrackPicker ||
        uiState.showChannelDrawer

    LaunchedEffect(
        hudVisible,
        hudInteractionTick,
        uiState.isPlaying,
        modalOpen,
    ) {
        if (hudVisible && !modalOpen && uiState.isPlaying) {
            delay(HUD_AUTO_HIDE_MS)
            hudVisible = false
        }
    }

    LaunchedEffect(
        uiState.pendingResumePositionMs,
        uiState.errorMessage,
        uiState.showTrackPicker,
        uiState.showChannelDrawer,
        hudVisible,
    ) {
        withFrameNanos { }
        when {
            uiState.pendingResumePositionMs != null -> runCatching { resumeButtonRequester.requestFocus() }
            uiState.errorMessage != null -> runCatching { errorPrimaryRequester.requestFocus() }
            uiState.showTrackPicker -> runCatching { trackTabRequester.requestFocus() }
            uiState.showChannelDrawer -> runCatching { drawerActiveRequester.requestFocus() }
            hudVisible -> runCatching { hudPlayPauseRequester.requestFocus() }
            else -> runCatching { rootFocusRequester.requestFocus() }
        }
    }

    BackHandler(enabled = true) {
        when {
            uiState.pendingResumePositionMs != null -> {
                viewModel.exitPlayback()
                onExit()
            }
            uiState.showTrackPicker -> viewModel.toggleTrackPicker(false)
            uiState.showChannelDrawer -> viewModel.toggleChannelDrawer(false)
            hudVisible -> hudVisible = false
            else -> {
                viewModel.exitPlayback()
                onExit()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }
                if (modalOpen) {
                    return@onPreviewKeyEvent false
                }
                if (hudVisible) {
                    hudInteractionTick += 1
                    return@onPreviewKeyEvent false
                }

                if (uiState.isLive) {
                    when (keyEvent.key) {
                        Key.DirectionUp -> {
                            viewModel.zapRelative(-1)
                            true
                        }
                        Key.DirectionDown -> {
                            viewModel.zapRelative(+1)
                            true
                        }
                        Key.ChannelUp -> {
                            viewModel.zapRelative(+1)
                            true
                        }
                        Key.ChannelDown -> {
                            viewModel.zapRelative(-1)
                            true
                        }
                        Key.DirectionLeft, Key.Menu -> {
                            viewModel.toggleChannelDrawer(true)
                            true
                        }
                        Key.DirectionRight, Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            hudVisible = true
                            hudInteractionTick += 1
                            true
                        }
                        Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
                            viewModel.togglePlayPause()
                            hudVisible = true
                            hudInteractionTick += 1
                            true
                        }
                        else -> false
                    }
                } else {
                    when (keyEvent.key) {
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter,
                        Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
                            viewModel.togglePlayPause()
                            hudVisible = true
                            hudInteractionTick += 1
                            true
                        }
                        Key.DirectionLeft, Key.MediaRewind -> {
                            viewModel.seekBy(-SEEK_BACK_MS)
                            hudVisible = true
                            hudInteractionTick += 1
                            true
                        }
                        Key.DirectionRight, Key.MediaFastForward -> {
                            viewModel.seekBy(SEEK_FORWARD_MS)
                            hudVisible = true
                            hudInteractionTick += 1
                            true
                        }
                        Key.DirectionUp, Key.DirectionDown, Key.Menu -> {
                            hudVisible = true
                            hudInteractionTick += 1
                            true
                        }
                        else -> false
                    }
                }
            }
            .focusable(),
    ) {
        ContentFrame(
            player = activePlayer,
            modifier = Modifier.fillMaxSize(),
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

        if (uiState.cues.isNotEmpty()) {
            val bottomOffset = if (hudVisible || (uiState.isLive && uiState.showLiveInfoBanner)) {
                168.dp
            } else {
                44.dp
            }
            PlayerSubtitlesOverlay(
                cues = uiState.cues,
                scale = uiState.subtitleScale,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 72.dp, end = 72.dp, bottom = bottomOffset),
            )
        }

        if ((uiState.isBuffering || uiState.isResolvingFailover) && uiState.errorMessage == null) {
            val statusLabel = when {
                uiState.isResolvingFailover -> "Switching to next Debrid source..."
                uiState.reconnectingAttempt != null ->
                    "Reconnecting (${uiState.reconnectingAttempt}/${uiState.reconnectingMaxAttempts})..."
                else -> "Buffering..."
            }
            BufferingStatusPill(
                label = statusLabel,
                isWarning = uiState.reconnectingAttempt != null || uiState.isResolvingFailover,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(24.dp),
            )
        }

        AnimatedVisibility(
            visible = uiState.isLive && uiState.showLiveInfoBanner && !hudVisible && !modalOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 36.dp, vertical = 28.dp),
        ) {
            uiState.currentLiveInfo?.let { info ->
                LiveInfoBanner(
                    info = info,
                    videoAudioBadge = uiState.videoAudioBadge,
                )
            }
        }

        AnimatedVisibility(
            visible = hudVisible && !modalOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            PlayerHudOverlay(
                uiState = uiState,
                player = activePlayer,
                playPauseFocusRequester = hudPlayPauseRequester,
                onInteract = { hudInteractionTick += 1 },
                onTogglePlayPause = {
                    viewModel.togglePlayPause()
                    hudInteractionTick += 1
                },
                onSeekBack = {
                    viewModel.seekBy(-SEEK_BACK_MS)
                    hudInteractionTick += 1
                },
                onSeekForward = {
                    viewModel.seekBy(SEEK_FORWARD_MS)
                    hudInteractionTick += 1
                },
                onOpenChannels = { viewModel.toggleChannelDrawer(true) },
                onOpenTrackPicker = { viewModel.toggleTrackPicker(true) },
                onExit = {
                    viewModel.exitPlayback()
                    onExit()
                },
            )
        }

        if (uiState.showChannelDrawer) {
            LiveChannelDrawer(
                channels = uiState.liveChannels,
                activeChannelId = uiState.currentLiveChannel?.id,
                favoritesOnly = uiState.liveDrawerFavoritesOnly,
                drawerActiveRequester = drawerActiveRequester,
                onToggleFavoritesOnly = viewModel::toggleLiveDrawerFavoritesOnly,
                onSelectChannel = viewModel::selectChannel,
                onClose = { viewModel.toggleChannelDrawer(false) },
            )
        }

        if (uiState.showTrackPicker) {
            TrackPickerSheet(
                selectedTab = uiState.selectedTrackTab,
                audioTracks = uiState.audioTracks,
                subtitleTracks = uiState.subtitleTracks,
                tabFocusRequester = trackTabRequester,
                onSelectTab = viewModel::selectTrackTab,
                onSelectAudio = viewModel::selectAudioTrack,
                onSelectSubtitle = viewModel::selectSubtitleTrack,
                onClose = { viewModel.toggleTrackPicker(false) },
            )
        }

        uiState.pendingResumePositionMs?.let { savedPos ->
            ResumePromptDialog(
                title = uiState.title,
                savedPositionMs = savedPos,
                durationMs = uiState.durationMs,
                resumeRequester = resumeButtonRequester,
                onResume = viewModel::confirmResume,
                onStartOver = viewModel::startOver,
                onCancel = {
                    viewModel.exitPlayback()
                    onExit()
                },
            )
        }

        uiState.errorMessage?.let { msg ->
            PlayerErrorOverlay(
                title = uiState.title,
                errorMessage = msg,
                canRetry = uiState.streamUrl.isNotBlank(),
                failoverRemainingCount = uiState.failoverRemainingCount,
                isResolvingFailover = uiState.isResolvingFailover,
                primaryRequester = errorPrimaryRequester,
                onRetry = viewModel::retryPlayback,
                onTryNextSource = viewModel::tryNextSource,
                onExit = {
                    viewModel.exitPlayback()
                    onExit()
                },
            )
        }
    }
}

@Composable
private fun PlayerHudOverlay(
    uiState: PlayerUiState,
    player: androidx.media3.common.Player?,
    playPauseFocusRequester: FocusRequester,
    onInteract: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onOpenChannels: () -> Unit,
    onOpenTrackPicker: () -> Unit,
    onExit: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.82f),
                            Color.Transparent,
                        ),
                    ),
                )
                .padding(horizontal = 36.dp, vertical = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (uiState.isLive) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(NexTVLiveRed.copy(alpha = 0.24f))
                                .border(1.dp, NexTVLiveRed, RoundedCornerShape(5.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "LIVE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = NexTVLiveRed,
                            )
                        }
                    }
                    Text(
                        text = uiState.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = NexTVTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                uiState.subtitleText?.takeIf { it.isNotBlank() }?.let { sub ->
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NexTVTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            uiState.videoAudioBadge?.takeIf { it.isNotBlank() }?.let { badge ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(NexTVBackground.copy(alpha = 0.85f))
                        .border(1.dp, NexTVBorder, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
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

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.88f),
                        ),
                    ),
                )
                .padding(horizontal = 36.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (uiState.isLive) {
                uiState.currentLiveInfo?.let { info ->
                    LiveInfoBanner(
                        info = info,
                        videoAudioBadge = null,
                    )
                }
            } else if (player != null) {
                androidx.compose.material3.MaterialTheme(
                    colorScheme = androidx.compose.material3.darkColorScheme(
                        primary = NexTVAmber,
                        surfaceVariant = NexTVBorder,
                        onSurface = NexTVTextPrimary,
                    ),
                ) {
                    ProgressSlider(
                        player = player,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onPreviewKeyEvent {
                                onInteract()
                                false
                            },
                    )
                }

                val remaining = (uiState.durationMs - uiState.currentPositionMs).coerceAtLeast(0L)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatDurationMs(uiState.currentPositionMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = NexTVTextPrimary,
                    )
                    Text(
                        text = if (uiState.durationMs > 0L) "-${formatDurationMs(remaining)}" else "--:--",
                        style = MaterialTheme.typography.labelMedium,
                        color = NexTVTextSecondary,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!uiState.isLive) {
                        PlayerActionButton(
                            label = "-10s",
                            icon = Icons.Rounded.FastRewind,
                            accentColor = NexTVTextPrimary,
                            onClick = onSeekBack,
                        )
                    }

                    PlayerActionButton(
                        label = if (uiState.isPlaying) "Pause" else "Play",
                        icon = if (uiState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        accentColor = NexTVAmber,
                        modifier = Modifier.focusRequester(playPauseFocusRequester),
                        onClick = onTogglePlayPause,
                    )

                    if (!uiState.isLive) {
                        PlayerActionButton(
                            label = "+30s",
                            icon = Icons.Rounded.FastForward,
                            accentColor = NexTVTextPrimary,
                            onClick = onSeekForward,
                        )
                    }

                    if (uiState.isLive) {
                        PlayerActionButton(
                            label = "Channels",
                            icon = Icons.AutoMirrored.Rounded.List,
                            accentColor = NexTVTextPrimary,
                            onClick = onOpenChannels,
                        )
                    }

                    PlayerActionButton(
                        label = "Audio & Subtitles",
                        icon = Icons.Rounded.Subtitles,
                        accentColor = NexTVTextPrimary,
                        onClick = onOpenTrackPicker,
                    )
                }

                PlayerActionButton(
                    label = "Exit",
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    accentColor = NexTVTextSecondary,
                    onClick = onExit,
                )
            }
        }
    }
}

@Composable
private fun PlayerSubtitlesOverlay(
    cues: List<Cue>,
    scale: SubtitleScale,
    modifier: Modifier = Modifier,
) {
    val fontSize = when (scale) {
        SubtitleScale.SMALL -> 18.sp
        SubtitleScale.MEDIUM -> 24.sp
        SubtitleScale.LARGE -> 32.sp
    }
    val lineText = remember(cues) {
        cues.mapNotNull { it.text?.toString()?.trim()?.takeIf(String::isNotEmpty) }
            .joinToString("\n")
    }
    if (lineText.isEmpty()) return

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.72f))
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = lineText,
            color = Color.White,
            fontSize = fontSize,
            lineHeight = fontSize * 1.25f,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BufferingStatusPill(
    label: String,
    isWarning: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(NexTVBackground.copy(alpha = 0.88f))
            .border(
                width = 1.dp,
                color = if (isWarning) NexTVAmber else NexTVBorder,
                shape = RoundedCornerShape(999.dp),
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        androidx.compose.material3.CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 2.dp,
            color = NexTVAmber,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (isWarning) NexTVAmber else NexTVTextPrimary,
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val HUD_AUTO_HIDE_MS = 5_000L
private const val SEEK_BACK_MS = 10_000L
private const val SEEK_FORWARD_MS = 30_000L

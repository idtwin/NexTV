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
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import com.nextv.player.ui.CinematicChannelDrawer
import com.nextv.player.ui.CinematicErrorOverlay
import com.nextv.player.ui.CinematicLiveInfoBanner
import com.nextv.player.ui.CinematicNextEpisodePickerSheet
import com.nextv.player.ui.CinematicPlayerHud
import com.nextv.player.ui.CinematicQuickSeekFeedback
import com.nextv.player.ui.CinematicResumeDialog
import com.nextv.player.ui.CinematicSubtitlesOverlay
import com.nextv.player.ui.CinematicTrackSheet
import com.nextv.player.ui.CinematicUpNextCard
import com.nextv.player.ui.GlassStatusPill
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

    val hiddenSurfaceFocusRequester = remember { FocusRequester() }
    val scrubberFocusRequester = remember { FocusRequester() }
    val hudPlayPauseRequester = remember { FocusRequester() }
    val drawerActiveRequester = remember { FocusRequester() }
    val trackTabRequester = remember { FocusRequester() }
    val resumeButtonRequester = remember { FocusRequester() }
    val errorPrimaryRequester = remember { FocusRequester() }
    val upNextPlayNowRequester = remember { FocusRequester() }
    val nextEpisodeOptionRequester = remember { FocusRequester() }

    val handledKeyDowns = remember { mutableSetOf<Key>() }

    var hudVisible by remember(request) { mutableStateOf(request is PlaybackRequest.VodStream) }
    var hudInteractionTick by remember { mutableIntStateOf(0) }
    var hudFocusRequestSerial by remember { mutableIntStateOf(0) }
    var pendingHudFocusTarget by remember { mutableStateOf(HudFocusTarget.PLAY_PAUSE) }
    var focusedHudTarget by remember { mutableStateOf(HudFocusTarget.PLAY_PAUSE) }

    var quickSeekDeltaMs by remember { mutableLongStateOf(0L) }
    var quickSeekShowMiniProgress by remember { mutableStateOf(false) }
    var quickSeekTick by remember { mutableIntStateOf(0) }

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
            handledKeyDowns.clear()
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

    val isBlockingModalOpen = uiState.pendingResumePositionMs != null || uiState.errorMessage != null
    val isOverlayOpen = uiState.showTrackPicker || uiState.showChannelDrawer || uiState.nextEpisodePicker.isOpen
    val uiMode = when {
        isBlockingModalOpen -> PlayerUiMode.MODAL_BLOCKING
        isOverlayOpen -> PlayerUiMode.OVERLAY_OPEN
        hudVisible -> PlayerUiMode.HUD_VISIBLE
        else -> PlayerUiMode.HUD_HIDDEN
    }

    LaunchedEffect(quickSeekTick) {
        if (quickSeekTick > 0) {
            delay(QUICK_SEEK_FEEDBACK_MS)
            quickSeekDeltaMs = 0L
            quickSeekShowMiniProgress = false
        }
    }

    LaunchedEffect(uiState.streamUrl) {
        quickSeekDeltaMs = 0L
        quickSeekShowMiniProgress = false
    }

    // 5-second HUD auto-hide timer; resets on every D-pad event and pauses while paused or overlay/modal open.
    LaunchedEffect(
        uiMode,
        hudInteractionTick,
        uiState.isPaused,
        uiState.isBuffering,
    ) {
        if (uiMode == PlayerUiMode.HUD_VISIBLE && !uiState.isPaused) {
            delay(HUD_AUTO_HIDE_MS)
            hudVisible = false
        }
    }

    // Manage focus deterministically across states without stealing focus back from already-focused HUD rows.
    LaunchedEffect(uiMode, hudFocusRequestSerial) {
        withFrameNanos { }
        withFrameNanos { }
        when (uiMode) {
            PlayerUiMode.MODAL_BLOCKING -> {
                if (uiState.pendingResumePositionMs != null) {
                    runCatching { resumeButtonRequester.requestFocus() }
                } else if (uiState.errorMessage != null) {
                    runCatching { errorPrimaryRequester.requestFocus() }
                }
            }
            PlayerUiMode.OVERLAY_OPEN -> {
                when {
                    uiState.nextEpisodePicker.isOpen -> runCatching { nextEpisodeOptionRequester.requestFocus() }
                    uiState.showTrackPicker -> runCatching { trackTabRequester.requestFocus() }
                    uiState.showChannelDrawer -> runCatching { drawerActiveRequester.requestFocus() }
                }
            }
            PlayerUiMode.HUD_VISIBLE -> {
                val targetRequester = if (!uiState.isLive && pendingHudFocusTarget == HudFocusTarget.TIMELINE_SCRUBBER) {
                    focusedHudTarget = HudFocusTarget.TIMELINE_SCRUBBER
                    scrubberFocusRequester
                } else {
                    focusedHudTarget = HudFocusTarget.PLAY_PAUSE
                    hudPlayPauseRequester
                }
                runCatching { targetRequester.requestFocus() }
            }
            PlayerUiMode.HUD_HIDDEN -> {
                if (!uiState.isLive && uiState.showUpNextCard) {
                    runCatching { upNextPlayNowRequester.requestFocus() }
                } else {
                    runCatching { hiddenSurfaceFocusRequester.requestFocus() }
                }
            }
        }
    }

    LaunchedEffect(uiMode, uiState.showUpNextCard) {
        if (uiMode == PlayerUiMode.HUD_HIDDEN) {
            withFrameNanos { }
            if (!uiState.isLive && uiState.showUpNextCard) {
                runCatching { upNextPlayNowRequester.requestFocus() }
            } else {
                runCatching { hiddenSurfaceFocusRequester.requestFocus() }
            }
        }
    }

    LaunchedEffect(uiState.selectedTrackTab, uiState.showTrackPicker) {
        if (uiState.showTrackPicker) {
            withFrameNanos { }
            runCatching { trackTabRequester.requestFocus() }
        }
    }

    val performAction: (PlayerKeyAction) -> Boolean = { action ->
        when (action) {
            is PlayerKeyAction.PassThrough -> {
                if (action.resetHudTimer) {
                    hudInteractionTick += 1
                }
                false
            }
            is PlayerKeyAction.ConsumeNoOp -> {
                if (action.resetHudTimer) {
                    hudInteractionTick += 1
                }
                true
            }
            is PlayerKeyAction.WakeHud -> {
                pendingHudFocusTarget = action.focusTarget
                hudVisible = true
                hudInteractionTick += 1
                hudFocusRequestSerial += 1
                true
            }
            PlayerKeyAction.HideHud -> {
                hudVisible = false
                true
            }
            is PlayerKeyAction.QuickSeek -> {
                viewModel.seekBy(action.deltaMs)
                quickSeekDeltaMs = accumulateSeekDelta(quickSeekDeltaMs, action.deltaMs)
                quickSeekShowMiniProgress = action.showMiniPreview && !hudVisible
                quickSeekTick += 1
                if (action.resetHudTimer) {
                    hudInteractionTick += 1
                }
                true
            }
            PlayerKeyAction.FocusActionRow -> {
                focusedHudTarget = HudFocusTarget.PLAY_PAUSE
                pendingHudFocusTarget = HudFocusTarget.PLAY_PAUSE
                hudInteractionTick += 1
                runCatching { hudPlayPauseRequester.requestFocus() }
                true
            }
            is PlayerKeyAction.TogglePlayPause -> {
                viewModel.togglePlayPause()
                if (action.wakeHud && !hudVisible) {
                    pendingHudFocusTarget = HudFocusTarget.PLAY_PAUSE
                    hudVisible = true
                    hudFocusRequestSerial += 1
                }
                hudInteractionTick += 1
                true
            }
            is PlayerKeyAction.SetPlaying -> {
                viewModel.setPlaying(action.play)
                if (action.wakeHud && !hudVisible) {
                    pendingHudFocusTarget = HudFocusTarget.PLAY_PAUSE
                    hudVisible = true
                    hudFocusRequestSerial += 1
                }
                hudInteractionTick += 1
                true
            }
            is PlayerKeyAction.ZapChannel -> {
                viewModel.zapRelative(action.delta)
                true
            }
            PlayerKeyAction.OpenChannelSwitcher -> {
                viewModel.toggleChannelDrawer(true)
                true
            }
            PlayerKeyAction.CloseOverlay -> {
                when {
                    uiState.nextEpisodePicker.isOpen -> viewModel.closeNextEpisodePicker()
                    uiState.showTrackPicker -> viewModel.toggleTrackPicker(false)
                    uiState.showChannelDrawer -> viewModel.toggleChannelDrawer(false)
                }
                if (hudVisible) {
                    hudInteractionTick += 1
                    hudFocusRequestSerial += 1
                }
                true
            }
            PlayerKeyAction.DismissUpNext -> {
                viewModel.dismissUpNextCard()
                true
            }
            PlayerKeyAction.ExitPlayer -> {
                viewModel.exitPlayback()
                onExit()
                true
            }
        }
    }

    BackHandler(enabled = true) {
        val action = PlayerKeyRouter.route(
            context = PlayerKeyContext(
                mode = uiMode,
                isLive = uiState.isLive,
                focusedHudTarget = focusedHudTarget,
                upNextCardVisible = uiState.showUpNextCard,
            ),
            key = PlayerKey.BACK,
        )
        performAction(action)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { keyEvent ->
                val playerKey = keyEvent.key.toPlayerKey()
                if (playerKey == PlayerKey.BACK) {
                    return@onPreviewKeyEvent false
                }
                if (keyEvent.type == KeyEventType.KeyUp) {
                    return@onPreviewKeyEvent handledKeyDowns.remove(keyEvent.key)
                }
                if (keyEvent.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }

                val action = PlayerKeyRouter.route(
                    context = PlayerKeyContext(
                        mode = uiMode,
                        isLive = uiState.isLive,
                        focusedHudTarget = focusedHudTarget,
                        upNextCardVisible = uiState.showUpNextCard,
                    ),
                    key = playerKey,
                )
                val consumed = performAction(action)
                if (consumed) {
                    handledKeyDowns.add(keyEvent.key)
                }
                consumed
            },
    ) {
        // Non-focusable anchor active only while HUD & overlays are hidden so D-pad events never fight HUD buttons.
        Box(
            modifier = Modifier
                .size(1.dp)
                .focusRequester(hiddenSurfaceFocusRequester)
                .focusProperties {
                    canFocus = uiMode == PlayerUiMode.HUD_HIDDEN && !uiState.showUpNextCard
                }
                .focusable(),
        )

        ContentFrame(
            player = activePlayer,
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

        if (uiState.cues.isNotEmpty()) {
            val bottomOffset = when {
                uiMode == PlayerUiMode.HUD_VISIBLE -> 176.dp
                quickSeekShowMiniProgress && quickSeekDeltaMs != 0L -> 108.dp
                uiState.isLive && uiState.showLiveInfoBanner -> 172.dp
                else -> 46.dp
            }
            CinematicSubtitlesOverlay(
                cues = uiState.cues,
                scale = uiState.subtitleScale,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 72.dp, end = 72.dp, bottom = bottomOffset),
            )
        }

        if ((uiState.isBuffering || uiState.isResolvingFailover || uiState.isLoadingNextEpisode) &&
            uiState.errorMessage == null &&
            uiState.pendingResumePositionMs == null
        ) {
            val statusLabel = when {
                uiState.isLoadingNextEpisode -> "Loading next episode..."
                uiState.isResolvingFailover -> "Switching to next Debrid source..."
                uiState.reconnectingAttempt != null ->
                    "Reconnecting (${uiState.reconnectingAttempt}/${uiState.reconnectingMaxAttempts})..."
                else -> "Buffering..."
            }
            GlassStatusPill(
                label = statusLabel,
                isWarning = uiState.reconnectingAttempt != null || uiState.isResolvingFailover,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 26.dp),
            )
        }

        val showSeekPill = quickSeekDeltaMs != 0L
        val showPausedPill = uiState.isPaused && uiMode == PlayerUiMode.HUD_HIDDEN && !showSeekPill
        val centerPillText = when {
            showSeekPill -> {
                val seconds = (quickSeekDeltaMs / 1_000L).toInt()
                if (seconds > 0) "+${seconds}s" else "${seconds}s"
            }
            showPausedPill -> "Paused"
            else -> null
        }

        CinematicQuickSeekFeedback(
            visible = showSeekPill || showPausedPill,
            centerPillText = centerPillText,
            isPausedPill = showPausedPill,
            showMiniProgress = quickSeekShowMiniProgress && showSeekPill,
            currentPositionMs = uiState.currentPositionMs,
            bufferedPositionMs = uiState.bufferedPositionMs,
            durationMs = uiState.durationMs,
        )

        AnimatedVisibility(
            visible = uiState.isLive &&
                uiState.showLiveInfoBanner &&
                uiMode == PlayerUiMode.HUD_HIDDEN,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 40.dp, vertical = 28.dp),
        ) {
            uiState.currentLiveInfo?.let { info ->
                val liveBadges = uiState.streamBadges.ifEmpty {
                    uiState.videoAudioBadge?.split("•")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
                }
                CinematicLiveInfoBanner(
                    info = info,
                    streamBadges = liveBadges,
                )
            }
        }

        AnimatedVisibility(
            visible = uiMode == PlayerUiMode.HUD_VISIBLE,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            CinematicPlayerHud(
                uiState = uiState,
                hudInteractable = uiMode == PlayerUiMode.HUD_VISIBLE,
                scrubberFocusRequester = scrubberFocusRequester,
                playPauseFocusRequester = hudPlayPauseRequester,
                onFocusTargetChanged = { target -> focusedHudTarget = target },
                onInteract = { hudInteractionTick += 1 },
                onTogglePlayPause = {
                    viewModel.togglePlayPause()
                    hudInteractionTick += 1
                },
                onSeekBack = {
                    val delta = -PlayerKeyRouter.QUICK_SEEK_STEP_MS
                    viewModel.seekBy(delta)
                    quickSeekDeltaMs = accumulateSeekDelta(quickSeekDeltaMs, delta)
                    quickSeekShowMiniProgress = false
                    quickSeekTick += 1
                    hudInteractionTick += 1
                },
                onSeekForward = {
                    val delta = PlayerKeyRouter.QUICK_SEEK_STEP_MS
                    viewModel.seekBy(delta)
                    quickSeekDeltaMs = accumulateSeekDelta(quickSeekDeltaMs, delta)
                    quickSeekShowMiniProgress = false
                    quickSeekTick += 1
                    hudInteractionTick += 1
                },
                onOpenChannels = { viewModel.toggleChannelDrawer(true) },
                onOpenAudioSheet = { viewModel.openTrackPicker(TrackPickerTab.AUDIO) },
                onOpenSubtitleSheet = { viewModel.openTrackPicker(TrackPickerTab.SUBTITLES) },
                onPlayNextEpisode = { viewModel.playNextEpisode() },
                onExit = {
                    viewModel.exitPlayback()
                    onExit()
                },
            )
        }

        AnimatedVisibility(
            visible = !uiState.isLive &&
                uiState.showUpNextCard &&
                uiMode == PlayerUiMode.HUD_HIDDEN,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 40.dp, bottom = 32.dp),
        ) {
            uiState.nextEpisodeHint?.let { hint ->
                CinematicUpNextCard(
                    hint = hint,
                    playNowRequester = upNextPlayNowRequester,
                    onPlayNow = viewModel::playNextEpisode,
                    onDismiss = viewModel::dismissUpNextCard,
                )
            }
        }

        if (uiState.showChannelDrawer) {
            CinematicChannelDrawer(
                channels = uiState.liveChannels,
                activeChannelId = uiState.currentLiveChannel?.id,
                favoritesOnly = uiState.liveDrawerFavoritesOnly,
                drawerActiveRequester = drawerActiveRequester,
                onToggleFavoritesOnly = viewModel::toggleLiveDrawerFavoritesOnly,
                onSelectChannel = viewModel::selectChannel,
                onClose = {
                    viewModel.toggleChannelDrawer(false)
                    if (hudVisible) {
                        hudInteractionTick += 1
                        hudFocusRequestSerial += 1
                    }
                },
            )
        }

        if (uiState.showTrackPicker) {
            CinematicTrackSheet(
                selectedTab = uiState.selectedTrackTab,
                audioTracks = uiState.audioTracks,
                subtitleTracks = uiState.subtitleTracks,
                subtitleScale = uiState.subtitleScale,
                liveCues = uiState.cues,
                tabFocusRequester = trackTabRequester,
                onSelectTab = viewModel::selectTrackTab,
                onSelectAudio = viewModel::selectAudioTrack,
                onSelectSubtitle = viewModel::selectSubtitleTrack,
                onSelectSubtitleScale = viewModel::updateSubtitleScale,
                onClose = {
                    viewModel.toggleTrackPicker(false)
                    if (hudVisible) {
                        hudInteractionTick += 1
                        hudFocusRequestSerial += 1
                    }
                },
            )
        }

        if (uiState.nextEpisodePicker.isOpen) {
            CinematicNextEpisodePickerSheet(
                pickerState = uiState.nextEpisodePicker,
                firstOptionRequester = nextEpisodeOptionRequester,
                onSelectOption = viewModel::selectNextEpisodeStream,
                onClose = {
                    viewModel.closeNextEpisodePicker()
                    if (hudVisible) {
                        hudInteractionTick += 1
                        hudFocusRequestSerial += 1
                    }
                },
            )
        }

        uiState.pendingResumePositionMs?.let { savedPos ->
            CinematicResumeDialog(
                title = uiState.title,
                subtitle = uiState.subtitleText,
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
            CinematicErrorOverlay(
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

private fun accumulateSeekDelta(
    currentDeltaMs: Long,
    nextStepMs: Long,
): Long = if (
    (currentDeltaMs > 0L && nextStepMs < 0L) ||
    (currentDeltaMs < 0L && nextStepMs > 0L)
) {
    nextStepMs
} else {
    currentDeltaMs + nextStepMs
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val HUD_AUTO_HIDE_MS = 5_000L
private const val QUICK_SEEK_FEEDBACK_MS = 1_600L

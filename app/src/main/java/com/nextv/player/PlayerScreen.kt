package com.nextv.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nextv.core.crypto.VideoAspectRatioMode
import com.nextv.player.ui.CinematicChannelDrawer
import com.nextv.player.ui.CinematicErrorOverlay
import com.nextv.player.ui.CinematicGlassTokens
import com.nextv.player.ui.CinematicLiveInfoBanner
import com.nextv.player.ui.CinematicNextEpisodePickerSheet
import com.nextv.player.ui.CinematicPlayerHud
import com.nextv.player.ui.CinematicQuickSeekFeedback
import com.nextv.player.ui.CinematicResumeDialog
import com.nextv.player.ui.CinematicSkipIntroButton
import com.nextv.player.ui.CinematicSkipToast
import com.nextv.player.ui.CinematicSubtitlesOverlay
import com.nextv.player.ui.CinematicTrackSheet
import com.nextv.player.ui.CinematicUpNextCard
import com.nextv.player.ui.CompactRebufferIndicator
import com.nextv.player.ui.GlassStatusPill
import com.nextv.player.ui.NexTVCinemaCurtain
import com.nextv.ui.theme.NexTVLiveRed
import kotlinx.coroutines.delay

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    request: PlaybackRequest,
    onExit: () -> Unit,
    onChannelHiddenExit: () -> Unit = onExit,
    onOpenTvGuide: () -> Unit = {},
    retainLiveAsMiniPipOnExit: Boolean = false,
    onRegisterBackHandler: ((() -> Unit)?) -> Unit = {},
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
    val skipIntroFocusRequester = remember { FocusRequester() }
    val nextEpisodeOptionRequester = remember { FocusRequester() }

    val handledKeyDowns = remember { mutableSetOf<Key>() }
    val backDispatchGuard = remember { PlayerBackDispatchGuard() }

    var hudVisible by remember(request) { mutableStateOf(false) }
    var hudInteractionTick by remember { mutableIntStateOf(0) }
    var hudFocusRequestSerial by remember { mutableIntStateOf(0) }
    var pendingHudFocusTarget by remember { mutableStateOf(HudFocusTarget.PLAY_PAUSE) }
    var focusedHudTarget by remember { mutableStateOf(HudFocusTarget.PLAY_PAUSE) }

    var quickSeekDeltaMs by remember { mutableLongStateOf(0L) }
    var quickSeekShowMiniProgress by remember { mutableStateOf(false) }
    var quickSeekTick by remember { mutableIntStateOf(0) }

    var seekPreviewPositionMs by remember { mutableStateOf<Long?>(null) }
    var seekOriginPositionMs by remember { mutableStateOf<Long?>(null) }
    var seekHoldStartMs by remember { mutableLongStateOf(0L) }
    var seekLastStepAtMs by remember { mutableLongStateOf(0L) }
    var seekHoldTickCount by remember { mutableIntStateOf(0) }
    var seekDirection by remember { mutableIntStateOf(0) }
    var lastSeekDirection by remember { mutableIntStateOf(0) }
    var activeSeekKey by remember { mutableStateOf<Key?>(null) }
    var seekCommitSerial by remember { mutableIntStateOf(0) }

    val resetSeekPreview: () -> Unit = {
        seekPreviewPositionMs = null
        seekOriginPositionMs = null
        seekHoldStartMs = 0L
        seekLastStepAtMs = 0L
        seekHoldTickCount = 0
        seekDirection = 0
        activeSeekKey = null
    }

    val commitPendingSeek: () -> Unit = {
        val target = seekPreviewPositionMs
        resetSeekPreview()
        if (target != null) {
            viewModel.seekTo(target)
        }
    }

    val queueSeekStep: (
        deltaMs: Long,
        showMiniPreview: Boolean,
        resetHudTimer: Boolean,
        key: Key?,
        isRepeat: Boolean,
    ) -> Unit = { deltaMs, showMiniPreview, resetHudTimer, key, isRepeat ->
        if (!uiState.isLive && deltaMs != 0L) {
            val nowMs = SystemClock.elapsedRealtime()
            val dir = if (deltaMs > 0L) 1 else -1
            if (isRepeat && seekDirection == dir && (nowMs - seekLastStepAtMs) < ProgressiveSeekPolicy.REPEAT_STEP_INTERVAL_MS) {
                if (resetHudTimer) {
                    hudInteractionTick += 1
                }
            } else {
                val reversing = seekDirection != 0 && seekDirection != dir
                val origin = if (seekOriginPositionMs == null || reversing) {
                    seekPreviewPositionMs ?: uiState.currentPositionMs
                } else {
                    seekOriginPositionMs!!
                }
                if (!isRepeat || seekHoldStartMs == 0L || reversing) {
                    seekHoldStartMs = nowMs
                    seekHoldTickCount = 1
                } else {
                    seekHoldTickCount += 1
                }
                val heldMs = (nowMs - seekHoldStartMs).coerceAtLeast(0L)
                val stepMs = if (isRepeat && !reversing) {
                    ProgressiveSeekPolicy.stepForHoldDurationMs(heldMs)
                } else {
                    kotlin.math.abs(deltaMs)
                }
                val basePos = seekPreviewPositionMs ?: uiState.currentPositionMs
                val nextPreview = ProgressiveSeekPolicy.clampSeekTargetMs(
                    targetMs = basePos + (dir * stepMs),
                    durationMs = uiState.durationMs,
                )
                seekDirection = dir
                lastSeekDirection = dir
                seekOriginPositionMs = origin
                seekPreviewPositionMs = nextPreview
                seekLastStepAtMs = nowMs
                if (key != null) {
                    activeSeekKey = key
                }
                quickSeekDeltaMs = nextPreview - origin
                quickSeekShowMiniProgress = showMiniPreview && !hudVisible
                quickSeekTick += 1
                seekCommitSerial += 1
                if (resetHudTimer) {
                    hudInteractionTick += 1
                }
            }
        }
    }

    LaunchedEffect(request) {
        viewModel.startPlayback(request)
    }

    LaunchedEffect(uiState.shouldExit, uiState.didHideCurrentChannel) {
        if (uiState.shouldExit) {
            if (uiState.didHideCurrentChannel) {
                onChannelHiddenExit()
            } else {
                viewModel.exitPlayback()
                onExit()
            }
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
            backDispatchGuard.reset()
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

    val isReadyToRender = uiState.hasRenderedFirstFrame && !uiState.isLoadingNextEpisode
    val showCinemaCurtain = !isReadyToRender &&
        uiState.errorMessage == null &&
        uiState.pendingResumePositionMs == null &&
        !uiState.nextEpisodePicker.isOpen
    val isChromeAllowed = isReadyToRender && !showCinemaCurtain

    val isBlockingModalOpen = uiState.pendingResumePositionMs != null || uiState.errorMessage != null
    val isOverlayOpen = uiState.showTrackPicker || uiState.showChannelDrawer || uiState.nextEpisodePicker.isOpen
    val uiMode = when {
        isBlockingModalOpen -> PlayerUiMode.MODAL_BLOCKING
        isOverlayOpen -> PlayerUiMode.OVERLAY_OPEN
        hudVisible && isChromeAllowed -> PlayerUiMode.HUD_VISIBLE
        else -> PlayerUiMode.HUD_HIDDEN
    }

    LaunchedEffect(quickSeekTick, seekPreviewPositionMs) {
        if (quickSeekTick > 0 && seekPreviewPositionMs == null) {
            delay(QUICK_SEEK_FEEDBACK_MS)
            quickSeekDeltaMs = 0L
            quickSeekShowMiniProgress = false
            lastSeekDirection = 0
        }
    }

    LaunchedEffect(seekCommitSerial, activeSeekKey) {
        if (seekCommitSerial > 0 && seekPreviewPositionMs != null) {
            val waitMs = if (activeSeekKey != null) {
                ProgressiveSeekPolicy.HELD_SAFETY_COMMIT_MS
            } else {
                ProgressiveSeekPolicy.SINGLE_TAP_DEBOUNCE_MS
            }
            delay(waitMs)
            commitPendingSeek()
        }
    }

    LaunchedEffect(uiMode) {
        if (uiMode == PlayerUiMode.MODAL_BLOCKING || uiMode == PlayerUiMode.OVERLAY_OPEN) {
            resetSeekPreview()
            quickSeekDeltaMs = 0L
            quickSeekShowMiniProgress = false
            lastSeekDirection = 0
        }
    }

    LaunchedEffect(uiState.streamUrl) {
        resetSeekPreview()
        quickSeekDeltaMs = 0L
        quickSeekShowMiniProgress = false
        lastSeekDirection = 0
    }

    // 5-second HUD auto-hide timer; resets on every D-pad event and pauses while paused, seeking, or overlay/modal open.
    LaunchedEffect(
        uiMode,
        hudInteractionTick,
        uiState.isPaused,
        uiState.isBuffering,
        seekPreviewPositionMs != null,
    ) {
        if (uiMode == PlayerUiMode.HUD_VISIBLE && !uiState.isPaused && seekPreviewPositionMs == null) {
            delay(HUD_AUTO_HIDE_MS)
            hudVisible = false
        }
    }

    var playerHasFocus by remember { mutableStateOf(false) }

    val requestFocusForCurrentMode: suspend () -> Unit = {
        val target = when (uiMode) {
            PlayerUiMode.MODAL_BLOCKING -> when {
                uiState.pendingResumePositionMs != null -> resumeButtonRequester
                uiState.errorMessage != null -> errorPrimaryRequester
                else -> null
            }
            PlayerUiMode.OVERLAY_OPEN -> when {
                uiState.nextEpisodePicker.isOpen -> nextEpisodeOptionRequester
                uiState.showTrackPicker -> trackTabRequester
                uiState.showChannelDrawer -> drawerActiveRequester
                else -> null
            }
            PlayerUiMode.HUD_VISIBLE -> {
                if (!uiState.isLive && pendingHudFocusTarget == HudFocusTarget.TIMELINE_SCRUBBER) {
                    focusedHudTarget = HudFocusTarget.TIMELINE_SCRUBBER
                    scrubberFocusRequester
                } else {
                    focusedHudTarget = HudFocusTarget.PLAY_PAUSE
                    hudPlayPauseRequester
                }
            }
            PlayerUiMode.HUD_HIDDEN -> when {
                !uiState.isLive && uiState.showUpNextCard -> upNextPlayNowRequester
                !uiState.isLive && uiState.activeSkipSegment != null -> skipIntroFocusRequester
                else -> hiddenSurfaceFocusRequester
            }
        }
        if (target != null) {
            for (attempt in 0 until 6) {
                withFrameNanos { }
                val landed = runCatching { target.requestFocus() }.getOrElse { false }
                if (landed && (playerHasFocus || attempt >= 2)) break
            }
        }
    }

    // Manage focus deterministically across states and recover automatically if focus drops during
    // Mini PiP -> Fullscreen surface attachment or curtain handoff.
    LaunchedEffect(request, uiMode, hudFocusRequestSerial, activePlayer != null, showCinemaCurtain, playerHasFocus) {
        withFrameNanos { }
        if (!playerHasFocus || uiMode != PlayerUiMode.HUD_HIDDEN || hudFocusRequestSerial > 0) {
            requestFocusForCurrentMode()
        }
    }

    // Unconditionally re-anchor Compose focus after ContentFrame attaches an ExoPlayer instance
    // (critical after the 48ms Mini PiP -> Fullscreen SurfaceView handoff).
    LaunchedEffect(activePlayer) {
        if (activePlayer != null) {
            withFrameNanos { }
            requestFocusForCurrentMode()
        }
    }

    LaunchedEffect(uiMode, uiState.showUpNextCard, uiState.activeSkipSegment) {
        if (uiMode == PlayerUiMode.HUD_HIDDEN) {
            withFrameNanos { }
            when {
                !uiState.isLive && uiState.showUpNextCard ->
                    runCatching { upNextPlayNowRequester.requestFocus() }
                !uiState.isLive && uiState.activeSkipSegment != null ->
                    runCatching { skipIntroFocusRequester.requestFocus() }
                else ->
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

    val performAction: (PlayerKeyAction, Key?, Boolean) -> Boolean = { action, sourceKey, isRepeat ->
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
                queueSeekStep(
                    action.deltaMs,
                    action.showMiniPreview,
                    action.resetHudTimer,
                    sourceKey,
                    isRepeat,
                )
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
            PlayerKeyAction.FlipPreviousChannel -> {
                viewModel.flipToPreviousChannel()
                true
            }
            PlayerKeyAction.OpenChannelSwitcher -> {
                viewModel.toggleChannelDrawer(true)
                true
            }
            PlayerKeyAction.OpenTvGuide -> {
                if (viewModel.minimizeToEpgPiP()) {
                    onOpenTvGuide()
                }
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
            PlayerKeyAction.DismissSkipIntro -> {
                viewModel.dismissActiveSkipSegment()
                true
            }
            PlayerKeyAction.ExitPlayer -> {
                resetSeekPreview()
                val retainedAsPip = retainLiveAsMiniPipOnExit &&
                    uiState.isLive &&
                    !showCinemaCurtain &&
                    uiState.errorMessage == null &&
                    viewModel.minimizeToEpgPiP()
                if (!retainedAsPip) {
                    viewModel.exitPlayback()
                }
                onExit()
                true
            }
        }
    }

    val showSkipIntroButton = isChromeAllowed &&
        !uiState.isLive &&
        uiState.activeSkipSegment != null &&
        !uiState.showUpNextCard &&
        uiMode == PlayerUiMode.HUD_HIDDEN

    val handleBackPress: () -> Unit = {
        val action = PlayerBackDispatchGuard.resolveBackAction(
            showCinemaCurtain = showCinemaCurtain,
            mode = uiMode,
            isLive = uiState.isLive,
            focusedHudTarget = focusedHudTarget,
            upNextCardVisible = uiState.showUpNextCard,
            skipIntroButtonVisible = showSkipIntroButton,
        )
        if (showCinemaCurtain) {
            resetSeekPreview()
            viewModel.exitPlayback()
            onExit()
        } else {
            performAction(action, null, false)
        }
    }

    val latestHandleBackPress = androidx.compose.runtime.rememberUpdatedState(handleBackPress)
    DisposableEffect(Unit) {
        onRegisterBackHandler { latestHandleBackPress.value.invoke() }
        onDispose { onRegisterBackHandler(null) }
    }

    BackHandler(enabled = true) {
        if (backDispatchGuard.shouldHandleSystemBack(SystemClock.elapsedRealtime())) {
            handleBackPress()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onFocusChanged { playerHasFocus = it.hasFocus }
            .onPreviewKeyEvent { keyEvent ->
                val playerKey = keyEvent.key.toPlayerKey()
                if (playerKey == PlayerKey.BACK) {
                    if (keyEvent.type == KeyEventType.KeyDown) {
                        if (keyEvent.nativeKeyEvent.repeatCount == 0) {
                            handledKeyDowns.add(keyEvent.key)
                            backDispatchGuard.markPreviewKeyBackHandled(SystemClock.elapsedRealtime())
                            handleBackPress()
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (keyEvent.type == KeyEventType.KeyUp) {
                        handledKeyDowns.remove(keyEvent.key)
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }
                if (showCinemaCurtain) {
                    return@onPreviewKeyEvent keyEvent.type == KeyEventType.KeyDown ||
                        keyEvent.type == KeyEventType.KeyUp
                }
                if (keyEvent.type == KeyEventType.KeyUp) {
                    if (activeSeekKey == keyEvent.key) {
                        val wasHeld = seekHoldTickCount > 1
                        activeSeekKey = null
                        if (wasHeld && seekPreviewPositionMs != null) {
                            commitPendingSeek()
                        }
                    }
                    return@onPreviewKeyEvent handledKeyDowns.remove(keyEvent.key)
                }
                if (keyEvent.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }

                val isRepeat = keyEvent.nativeKeyEvent.repeatCount > 0
                val action = PlayerKeyRouter.route(
                    context = PlayerKeyContext(
                        mode = uiMode,
                        isLive = uiState.isLive,
                        focusedHudTarget = focusedHudTarget,
                        upNextCardVisible = uiState.showUpNextCard,
                        skipIntroButtonVisible = showSkipIntroButton,
                    ),
                    key = playerKey,
                )
                val consumed = performAction(action, keyEvent.key, isRepeat)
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
                    canFocus = uiMode == PlayerUiMode.HUD_HIDDEN &&
                        !uiState.showUpNextCard &&
                        uiState.activeSkipSegment == null
                }
                .focusable(),
        )

        val isSidePip = uiState.isLive && uiState.showChannelDrawer
        val pipStartPadding by animateDpAsState(
            targetValue = if (isSidePip) 424.dp else 0.dp,
            animationSpec = tween(durationMillis = 260),
            label = "pipStartPadding",
        )
        val pipEndPadding by animateDpAsState(
            targetValue = if (isSidePip) 28.dp else 0.dp,
            animationSpec = tween(durationMillis = 260),
            label = "pipEndPadding",
        )
        val pipCornerRadius by animateDpAsState(
            targetValue = if (isSidePip) 16.dp else 0.dp,
            animationSpec = tween(durationMillis = 260),
            label = "pipCornerRadius",
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isSidePip) Color(0xFF08090C) else Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            val pipVerticalPadding by animateDpAsState(
                targetValue = if (isSidePip) {
                    val availableWidth = (maxWidth - 452.dp).coerceAtLeast(240.dp)
                    val targetHeight = availableWidth * 9f / 16f
                    ((maxHeight - targetHeight) / 2f).coerceAtLeast(28.dp)
                } else {
                    0.dp
                },
                animationSpec = tween(durationMillis = 260),
                label = "pipVerticalPadding",
            )
            val pipShape = RoundedCornerShape(pipCornerRadius)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = pipStartPadding,
                        end = pipEndPadding,
                        top = pipVerticalPadding,
                        bottom = pipVerticalPadding,
                    )
                    .clip(pipShape)
                    .then(
                        if (isSidePip) {
                            Modifier.border(1.5.dp, CinematicGlassTokens.GlassBorderSelected, pipShape)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                if (activePlayer != null) {
                    ContentFrame(
                        player = activePlayer,
                        modifier = Modifier
                            .fillMaxSize()
                            .focusProperties { canFocus = false },
                        contentScale = if (isSidePip) {
                            ContentScale.Fit
                        } else {
                            uiState.aspectRatioMode.toContentScale()
                        },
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

                // Unique NexTV Cinema Curtain scoped strictly inside the video/PiP viewport.
                // Seed metadata from request so frame 0 renders exact artwork with zero flash.
                val seedTitle = when (request) {
                    is PlaybackRequest.VodStream -> request.title
                    is PlaybackRequest.LiveChannel -> request.channelName
                }
                val seedSubtitle = when (request) {
                    is PlaybackRequest.LiveChannel -> request.currentProgramTitle
                    is PlaybackRequest.VodStream -> null
                }
                val seedBackdrop = when (request) {
                    is PlaybackRequest.VodStream -> request.backdropUrl ?: request.posterUrl
                    is PlaybackRequest.LiveChannel -> request.logoUrl
                }
                val seedClearLogo = (request as? PlaybackRequest.VodStream)?.clearLogoUrl
                NexTVCinemaCurtain(
                    visible = showCinemaCurtain,
                    title = uiState.title.ifBlank { seedTitle },
                    subtitle = uiState.subtitleText ?: seedSubtitle,
                    backdropUrl = uiState.backdropUrl ?: uiState.logoOrArtworkUrl ?: seedBackdrop,
                    clearLogoUrl = uiState.clearLogoUrl ?: seedClearLogo,
                    stage = uiState.curtainStage,
                )

                if (isSidePip) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(14.dp)
                            .clip(CinematicGlassTokens.PillShape)
                            .background(CinematicGlassTokens.GlassPanelBackdropSoft)
                            .border(1.dp, CinematicGlassTokens.GlassBorder, CinematicGlassTokens.PillShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(NexTVLiveRed),
                        )
                        Text(
                            text = "LIVE • ${uiState.title}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        if (uiState.cues.isNotEmpty()) {
            val baseUserPadding = (540f * uiState.subtitleBottomPaddingFraction.coerceIn(0.03f, 0.25f)).dp
            val bottomOffset = when {
                uiMode == PlayerUiMode.HUD_VISIBLE -> maxOf(176.dp, baseUserPadding)
                quickSeekShowMiniProgress && quickSeekDeltaMs != 0L -> maxOf(108.dp, baseUserPadding)
                uiState.isLive && uiState.showLiveInfoBanner -> maxOf(172.dp, baseUserPadding)
                else -> baseUserPadding
            }
            CinematicSubtitlesOverlay(
                cues = uiState.cues,
                scale = uiState.subtitleScale,
                colorPreset = uiState.subtitleColor,
                edgeStyle = uiState.subtitleEdgeStyle,
                backgroundOpacity = uiState.subtitleBackgroundOpacity,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 72.dp, end = 72.dp, bottom = bottomOffset),
            )
        }

        // Mid-playback status: compact frosted top-right ring for transient rebuffering,
        // pill only for reconnect / failover.
        if (uiState.hasRenderedFirstFrame &&
            uiState.errorMessage == null &&
            uiState.pendingResumePositionMs == null
        ) {
            when {
                uiState.isResolvingFailover || uiState.reconnectingAttempt != null -> {
                    val statusLabel = if (uiState.isResolvingFailover) {
                        "Switching to next Debrid source..."
                    } else {
                        "Reconnecting (${uiState.reconnectingAttempt}/${uiState.reconnectingMaxAttempts})..."
                    }
                    GlassStatusPill(
                        label = statusLabel,
                        isWarning = true,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 26.dp),
                    )
                }
                uiState.isBuffering -> {
                    CompactRebufferIndicator(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 28.dp, end = 34.dp),
                    )
                }
            }
        }

        val displayedPositionMs = seekPreviewPositionMs ?: uiState.currentPositionMs
        val isSeekPreviewing = seekPreviewPositionMs != null
        val showSeekBar = isChromeAllowed &&
            uiMode == PlayerUiMode.HUD_HIDDEN &&
            (isSeekPreviewing || quickSeekDeltaMs != 0L)
        val showPausedPill = isChromeAllowed && uiState.isPaused && uiMode == PlayerUiMode.HUD_HIDDEN && !showSeekBar
        val centerPillText = if (showPausedPill) "Paused" else null

        CinematicQuickSeekFeedback(
            visible = showSeekBar || showPausedPill,
            centerPillText = centerPillText,
            isPausedPill = showPausedPill,
            showMiniProgress = showSeekBar && quickSeekShowMiniProgress,
            currentPositionMs = displayedPositionMs,
            bufferedPositionMs = uiState.bufferedPositionMs,
            durationMs = uiState.durationMs,
            isPreviewing = isSeekPreviewing,
            seekDirection = if (isSeekPreviewing) seekDirection else lastSeekDirection,
        )

        AnimatedVisibility(
            visible = isChromeAllowed &&
                uiState.isLive &&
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
            visible = isChromeAllowed && uiMode == PlayerUiMode.HUD_VISIBLE,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            CinematicPlayerHud(
                uiState = uiState,
                hudInteractable = isChromeAllowed && uiMode == PlayerUiMode.HUD_VISIBLE,
                scrubberFocusRequester = scrubberFocusRequester,
                playPauseFocusRequester = hudPlayPauseRequester,
                seekPreviewPositionMs = seekPreviewPositionMs,
                seekDirection = if (isSeekPreviewing) seekDirection else 0,
                onFocusTargetChanged = { target -> focusedHudTarget = target },
                onInteract = { hudInteractionTick += 1 },
                onTogglePlayPause = {
                    viewModel.togglePlayPause()
                    hudInteractionTick += 1
                },
                onSeekBack = {
                    queueSeekStep(
                        -PlayerKeyRouter.QUICK_SEEK_STEP_MS,
                        false,
                        true,
                        null,
                        false,
                    )
                },
                onSeekForward = {
                    queueSeekStep(
                        PlayerKeyRouter.QUICK_SEEK_STEP_MS,
                        false,
                        true,
                        null,
                        false,
                    )
                },
                onOpenChannels = { viewModel.toggleChannelDrawer(true) },
                onFlipPreviousChannel = {
                    viewModel.flipToPreviousChannel()
                    hudInteractionTick += 1
                },
                onOpenTvGuide = {
                    if (viewModel.minimizeToEpgPiP()) {
                        onOpenTvGuide()
                    }
                },
                onCycleAspectRatio = {
                    viewModel.cycleAspectRatio()
                    hudInteractionTick += 1
                },
                onOpenAudioSheet = { viewModel.openTrackPicker(TrackPickerTab.AUDIO) },
                onOpenSubtitleSheet = { viewModel.openTrackPicker(TrackPickerTab.SUBTITLES) },
                onPlayNextEpisode = { viewModel.playNextEpisode() },
                onExit = {
                    val retainedAsPip = retainLiveAsMiniPipOnExit &&
                        uiState.isLive &&
                        !showCinemaCurtain &&
                        uiState.errorMessage == null &&
                        viewModel.minimizeToEpgPiP()
                    if (!retainedAsPip) {
                        viewModel.exitPlayback()
                    }
                    onExit()
                },
            )
        }

        AnimatedVisibility(
            visible = showSkipIntroButton,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 40.dp, bottom = 36.dp),
        ) {
            uiState.activeSkipSegment?.let { seg ->
                CinematicSkipIntroButton(
                    segmentType = seg.type,
                    focusRequester = skipIntroFocusRequester,
                    onSkip = viewModel::skipActiveSegment,
                )
            }
        }

        AnimatedVisibility(
            visible = uiState.skipToastMessage != null &&
                !uiState.showTrackPicker &&
                !uiState.showChannelDrawer &&
                !uiState.nextEpisodePicker.isOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 26.dp),
        ) {
            uiState.skipToastMessage?.let { msg ->
                CinematicSkipToast(message = msg)
            }
        }

        AnimatedVisibility(
            visible = isChromeAllowed &&
                !uiState.isLive &&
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
                    countdownSecondsRemaining = uiState.nextEpisodeCountdownSeconds,
                    countdownProgress = uiState.nextEpisodeCountdownProgress,
                    preloadState = uiState.nextEpisodePreloadState,
                    onChooseSource = viewModel::openNextEpisodeManualPicker,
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
                nowPlayingByChannelId = uiState.liveDrawerNowPlaying,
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
                isLive = uiState.isLive,
                audioTracks = uiState.audioTracks,
                subtitleTracks = uiState.subtitleTracks,
                subtitleScale = uiState.subtitleScale,
                subtitleColor = uiState.subtitleColor,
                subtitleEdgeStyle = uiState.subtitleEdgeStyle,
                subtitleBackgroundOpacity = uiState.subtitleBackgroundOpacity,
                subtitleBottomPaddingFraction = uiState.subtitleBottomPaddingFraction,
                subtitleDelayMs = uiState.subtitleDelayMs,
                audioDelayMs = uiState.audioDelayMs,
                onlineSubtitles = uiState.onlineSubtitles,
                isLoadingOnlineSubtitles = uiState.isLoadingOnlineSubtitles,
                onlineSubtitlesError = uiState.onlineSubtitlesError,
                activeExternalSubtitleUrl = uiState.activeExternalSubtitleUrl,
                liveCues = uiState.cues,
                tabFocusRequester = trackTabRequester,
                onSelectTab = viewModel::selectTrackTab,
                onSelectAudio = viewModel::selectAudioTrack,
                onSelectSubtitle = viewModel::selectSubtitleTrack,
                onSelectSubtitleScale = viewModel::updateSubtitleScale,
                onSelectSubtitleColor = viewModel::updateSubtitleColor,
                onSelectSubtitleEdgeStyle = viewModel::updateSubtitleEdgeStyle,
                onSelectSubtitleBackgroundOpacity = viewModel::updateSubtitleBackgroundOpacity,
                onSelectSubtitleBottomPadding = viewModel::updateSubtitleBottomPaddingFraction,
                onAdjustSubtitleDelay = viewModel::adjustSubtitleDelay,
                onResetSubtitleDelay = viewModel::resetSubtitleDelay,
                onAdjustAudioDelay = viewModel::adjustAudioDelay,
                onResetAudioDelay = viewModel::resetAudioDelay,
                onFetchOnlineSubtitles = { viewModel.fetchOnlineSubtitles(force = true) },
                onSelectExternalSubtitle = viewModel::selectExternalSubtitle,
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
                isLive = uiState.isLive,
                canHideChannel = uiState.isLive && uiState.currentLiveChannel != null,
                consecutiveFailureCount = uiState.liveConsecutiveFailureCount,
                failoverRemainingCount = uiState.failoverRemainingCount,
                isResolvingFailover = uiState.isResolvingFailover,
                primaryRequester = errorPrimaryRequester,
                onRetry = viewModel::retryPlayback,
                onHideChannel = viewModel::hideCurrentLiveChannel,
                onTryNextSource = viewModel::tryNextSource,
                onExit = {
                    val retainedAsPip = retainLiveAsMiniPipOnExit &&
                        uiState.isLive &&
                        !showCinemaCurtain &&
                        uiState.errorMessage == null &&
                        viewModel.minimizeToEpgPiP()
                    if (!retainedAsPip) {
                        viewModel.exitPlayback()
                    }
                    onExit()
                },
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun VideoAspectRatioMode.toContentScale(): ContentScale = when (this) {
    VideoAspectRatioMode.FIT -> ContentScale.Fit
    VideoAspectRatioMode.ZOOM -> ContentScale.Crop
    VideoAspectRatioMode.FILL -> ContentScale.FillBounds
}

private const val HUD_AUTO_HIDE_MS = 5_000L
private const val QUICK_SEEK_FEEDBACK_MS = 1_600L

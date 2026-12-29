package com.nextv.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nextv.core.model.SystemStatus
import com.nextv.core.update.AppUpdateRelease
import com.nextv.core.update.AppUpdateState
import com.nextv.data.db.entity.normalizeVodMediaType
import com.nextv.player.LivePiPMode
import com.nextv.player.LivePiPState
import com.nextv.player.PlaybackRequest
import com.nextv.player.PlayerScreen
import com.nextv.ui.navigation.NexTVNavHost
import com.nextv.ui.navigation.NexTVNavItems
import com.nextv.ui.navigation.NexTVRoute
import com.nextv.ui.navigation.RetainedTabHostState
import com.nextv.ui.navigation.SecondaryIdleRoute
import com.nextv.ui.theme.CinematicGlass
import kotlinx.coroutines.delay

/**
 * Monotonically incremented each time [PlayerScreen] exits back to the underlying route.
 * Allows overlay-covered screens (whose Lifecycle ON_RESUME does not fire) to restore focus deterministically.
 */
val LocalPlaybackReturnTick = compositionLocalOf { 0 }

/**
 * True while D-pad focus resides inside the floating [NavigationRail].
 * Browse screens read this so automatic focus recovery never yanks focus back off the rail.
 */
val LocalIsRailFocused = compositionLocalOf { false }

/**
 * True while the fullscreen [PlayerScreen] overlay is mounted above [NexTVNavHost].
 * Underlying screens gate their `BackHandler`s on this so they never intercept Back during playback.
 */
val LocalIsPlayerOverlayActive = compositionLocalOf { false }

/**
 * True only for the single currently visible top-level tab inside the retained tab host.
 * Inactive retained tabs receive `false` so they never steal focus, handle Back, or re-trigger effects.
 */
val LocalIsTabActive = compositionLocalOf { true }

/**
 * Pure-Kotlin startup route policy guaranteeing cold launch always lands directly on `Home`
 * and rail focus stepping uses a smooth `160ms` settle debounce before auto-switching tabs.
 */
object ShellStartupRoutePolicy {
    val DEFAULT_START_ROUTE: NexTVRoute = NexTVRoute.Home
    const val RAIL_AUTO_SWITCH_DEBOUNCE_MS: Long = 160L

    fun resolveInitialTopLevelRoute(matchedTopLevel: NexTVRoute?): NexTVRoute =
        matchedTopLevel ?: DEFAULT_START_ROUTE

    fun shouldAutoSwitchOnRailFocus(): Boolean = true

    fun shouldCommitRouteOnRailFocus(): Boolean = false
}

enum class BackExitDecision {
    SHOW_PROMPT,
    EXIT_APP,
}

/**
 * Pure-Kotlin double-back exit policy used at root (`Home` or `NavigationRail`).
 */
object DoubleBackExitPolicy {
    const val EXIT_WINDOW_MS = 2_000L

    fun evaluate(
        lastBackAtMs: Long?,
        nowMs: Long,
        windowMs: Long = EXIT_WINDOW_MS,
    ): BackExitDecision = if (lastBackAtMs != null && (nowMs - lastBackAtMs) in 0L..windowMs) {
        BackExitDecision.EXIT_APP
    } else {
        BackExitDecision.SHOW_PROMPT
    }
}

internal fun shouldRetainLivePiPForRoute(
    isDetailRoute: Boolean,
    activeRoute: NexTVRoute,
    isEpgGridRoute: Boolean = false,
): Boolean = !isDetailRoute && (
    activeRoute == NexTVRoute.LiveTv ||
        activeRoute == NexTVRoute.Epg ||
        isEpgGridRoute
    )

@Composable
fun NexTVShell(
    status: SystemStatus,
    modifier: Modifier = Modifier,
    livePiPState: LivePiPState = LivePiPState(),
    onStopLivePiP: () -> Unit = {},
    onVodPlaybackStarting: () -> Unit = {},
    onLiveFullscreenStarting: (PlaybackRequest.LiveChannel) -> PlaybackRequest.LiveChannel = { it },
    updateState: AppUpdateState = AppUpdateState.Idle,
    showUpdatePrompt: Boolean = false,
    currentVersionName: String = "0.1.0",
    onStartUpdateDownload: (AppUpdateRelease) -> Unit = {},
    onCancelUpdateDownload: () -> Unit = {},
    onDismissUpdatePrompt: (Boolean) -> Unit = {},
    onRefreshInstallPermission: () -> Unit = {},
) {
    val tabHostState = remember { RetainedTabHostState(ShellStartupRoutePolicy.DEFAULT_START_ROUTE) }
    val secondaryNavController = rememberNavController()
    val secondaryBackStackEntry by secondaryNavController.currentBackStackEntryAsState()
    val isDetailRoute = secondaryBackStackEntry?.destination?.hasRoute(NexTVRoute.VodDetail::class) == true
    val isEpgGridRoute = secondaryBackStackEntry?.destination?.hasRoute(NexTVRoute.Epg::class) == true
    val hasSecondaryOverlay = isDetailRoute || isEpgGridRoute
    val activeRoute = tabHostState.activeTopLevelRoute

    val railFocusRequesters = remember {
        NexTVNavItems.associate { item -> item.route to FocusRequester() }
    }
    val contentFocusRequesters = remember {
        NexTVNavItems.associate { item -> item.route to FocusRequester() }
    }
    val detailContentFocusRequester = remember { FocusRequester() }
    val epgContentFocusRequester = remember { FocusRequester() }
    val activeRailFocusRequester = railFocusRequesters.getValue(activeRoute)
    val activeContentFocusRequester = when {
        isDetailRoute -> detailContentFocusRequester
        isEpgGridRoute -> epgContentFocusRequester
        else -> contentFocusRequesters.getValue(activeRoute)
    }

    val context = LocalContext.current
    var isContentFocused by remember { mutableStateOf(false) }
    var isRailFocused by remember { mutableStateOf(false) }
    var focusContentTrigger by remember { mutableIntStateOf(0) }
    var activePlaybackRequest by remember { mutableStateOf<PlaybackRequest?>(null) }
    var activePlayerBackHandler by remember { mutableStateOf<(() -> Unit)?>(null) }
    var isRestoringFromPlayback by remember { mutableStateOf(false) }
    var playbackReturnTick by remember { mutableIntStateOf(0) }
    var showExitHint by remember { mutableStateOf(false) }
    var lastExitBackAtMs by remember { mutableStateOf<Long?>(null) }
    var exitHintSerial by remember { mutableIntStateOf(0) }

    val resetExitHint: () -> Unit = {
        showExitHint = false
        lastExitBackAtMs = null
    }

    LaunchedEffect(exitHintSerial) {
        if (exitHintSerial > 0 && showExitHint) {
            delay(DoubleBackExitPolicy.EXIT_WINDOW_MS)
            showExitHint = false
            lastExitBackAtMs = null
        }
    }

    LaunchedEffect(activeRoute, isDetailRoute, activePlaybackRequest) {
        resetExitHint()
        if (activePlaybackRequest == null) {
            activePlayerBackHandler = null
        }
    }

    LaunchedEffect(isContentFocused, activeRoute) {
        if (isContentFocused && activeRoute != NexTVRoute.Home && showExitHint) {
            resetExitHint()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, activePlaybackRequest, livePiPState.isEpgPipActive) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP &&
                activePlaybackRequest == null &&
                livePiPState.isEpgPipActive
            ) {
                onStopLivePiP()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(activeRoute, isDetailRoute, isEpgGridRoute, livePiPState.isEpgPipActive, activePlaybackRequest) {
        if (activePlaybackRequest == null &&
            livePiPState.isEpgPipActive &&
            !shouldRetainLivePiPForRoute(
                isDetailRoute = isDetailRoute,
                activeRoute = activeRoute,
                isEpgGridRoute = isEpgGridRoute,
            )
        ) {
            onStopLivePiP()
        }
    }

    val clearSecondaryRoutes: () -> Unit = remember(secondaryNavController) {
        {
            secondaryNavController.popBackStack(SecondaryIdleRoute, inclusive = false)
            Unit
        }
    }
    val navigateToRoute: (NexTVRoute) -> Unit = remember(tabHostState, clearSecondaryRoutes) {
        { targetRoute ->
            clearSecondaryRoutes()
            if (targetRoute == NexTVRoute.Epg) {
                tabHostState.selectTopLevel(NexTVRoute.LiveTv)
                secondaryNavController.navigate(NexTVRoute.Epg) {
                    launchSingleTop = true
                }
            } else {
                tabHostState.selectTopLevel(targetRoute)
            }
        }
    }
    val navigateToEpgGrid: () -> Unit = remember(tabHostState, secondaryNavController) {
        {
            tabHostState.selectTopLevel(NexTVRoute.LiveTv)
            if (secondaryNavController.currentDestination?.hasRoute(NexTVRoute.Epg::class) == true) {
                focusContentTrigger++
            } else {
                secondaryNavController.navigate(NexTVRoute.Epg) {
                    launchSingleTop = true
                }
                focusContentTrigger++
            }
        }
    }
    val navigateBackFromEpgGrid: () -> Unit = remember(tabHostState, secondaryNavController) {
        {
            val popped = secondaryNavController.popBackStack()
            if (!popped) {
                secondaryNavController.popBackStack(SecondaryIdleRoute, inclusive = false)
            }
            tabHostState.selectTopLevel(NexTVRoute.LiveTv)
            focusContentTrigger++
        }
    }
    val navigateToVodDetail: (Long, String, Boolean) -> Unit = remember(secondaryNavController) {
        { tmdbId, mediaType, autoOpenStreamPicker ->
            val normalizedType = normalizeVodMediaType(mediaType)
            val currentRoute = secondaryNavController.currentBackStackEntry?.let { entry ->
                if (entry.destination.hasRoute(NexTVRoute.VodDetail::class)) {
                    runCatching {
                        NexTVRoute.VodDetail(
                            tmdbId = entry.arguments?.getLong("tmdbId") ?: -1L,
                            mediaType = entry.arguments?.getString("mediaType").orEmpty(),
                            stremioId = entry.arguments?.getString("stremioId"),
                            autoOpenStreamPicker = entry.arguments?.getBoolean("autoOpenStreamPicker") ?: false,
                        )
                    }.getOrNull()
                } else {
                    null
                }
            }
            val isExactDuplicateTop = currentRoute != null &&
                currentRoute.tmdbId == tmdbId &&
                normalizeVodMediaType(currentRoute.mediaType) == normalizedType &&
                currentRoute.stremioId == null &&
                !autoOpenStreamPicker
            if (!isExactDuplicateTop) {
                secondaryNavController.navigate(
                    NexTVRoute.VodDetail(
                        tmdbId = tmdbId,
                        mediaType = normalizedType,
                        autoOpenStreamPicker = autoOpenStreamPicker,
                    ),
                )
                focusContentTrigger++
            }
        }
    }
    val navigateToStremioVodDetail: (String, String, String?, Boolean) -> Unit = remember(secondaryNavController) {
        { stremioId, mediaType, addonId, autoOpenStreamPicker ->
            secondaryNavController.navigate(
                NexTVRoute.VodDetail(
                    tmdbId = 0L,
                    mediaType = normalizeVodMediaType(mediaType),
                    stremioId = stremioId,
                    stremioAddonId = addonId,
                    autoOpenStreamPicker = autoOpenStreamPicker,
                ),
            )
            focusContentTrigger++
        }
    }
    val navigateBackFromDetail: () -> Unit = remember(secondaryNavController) {
        {
            val popped = secondaryNavController.popBackStack()
            if (!popped) {
                secondaryNavController.popBackStack(SecondaryIdleRoute, inclusive = false)
            }
            focusContentTrigger++
        }
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        val homeContent = contentFocusRequesters.getValue(ShellStartupRoutePolicy.DEFAULT_START_ROUTE)
        val focused = runCatching { homeContent.requestFocus() }.getOrElse { false }
        if (!focused) {
            runCatching {
                railFocusRequesters.getValue(ShellStartupRoutePolicy.DEFAULT_START_ROUTE).requestFocus()
            }
        }
    }

    LaunchedEffect(focusContentTrigger) {
        if (focusContentTrigger > 0) {
            try {
                for (attempt in 0 until 10) {
                    withFrameNanos { }
                    if (isDetailRoute && isContentFocused && !isRestoringFromPlayback) break
                    val target = when {
                        isDetailRoute -> detailContentFocusRequester
                        isEpgGridRoute -> epgContentFocusRequester
                        else -> contentFocusRequesters.getValue(activeRoute)
                    }
                    val focused = runCatching { target.requestFocus() }.getOrElse { false }
                    if (focused && !isRestoringFromPlayback) break
                }
            } finally {
                isRestoringFromPlayback = false
            }
        }
    }

    val updateVersionLabel = when (updateState) {
        is AppUpdateState.Available -> updateState.release.versionName
        is AppUpdateState.ReadyToInstall -> updateState.release.versionName
        else -> null
    }
    val topStatusBarEndClearance = TopStatusBarLayout.endClearanceDp(
        status = status,
        updateVersionLabel = updateVersionLabel,
    )

    CompositionLocalProvider(
        LocalPlaybackReturnTick provides playbackReturnTick,
        LocalIsRailFocused provides isRailFocused,
        LocalIsPlayerOverlayActive provides (activePlaybackRequest != null),
        LocalTopStatusBarEndClearance provides topStatusBarEndClearance,
    ) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CinematicGlass.ObsidianGround),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = activePlaybackRequest == null }
                .onFocusChanged { focusState ->
                    isContentFocused = focusState.hasFocus
                },
        ) {
            NexTVNavHost(
                tabHostState = tabHostState,
                secondaryNavController = secondaryNavController,
                hasSecondaryOverlay = hasSecondaryOverlay,
                contentFocusRequesters = contentFocusRequesters,
                railFocusRequesters = railFocusRequesters,
                detailContentFocusRequester = detailContentFocusRequester,
                epgContentFocusRequester = epgContentFocusRequester,
                onNavigateToRoute = { target ->
                    navigateToRoute(target)
                    focusContentTrigger++
                },
                onOpenEpgGrid = navigateToEpgGrid,
                onNavigateBackFromEpgGrid = navigateBackFromEpgGrid,
                onOpenVodDetail = { tmdbId, mediaType ->
                    navigateToVodDetail(tmdbId, mediaType, false)
                },
                onOpenVodDetailWithPicker = { tmdbId, mediaType ->
                    navigateToVodDetail(tmdbId, mediaType, true)
                },
                onOpenStremioVodDetail = { stremioId, mediaType, addonId ->
                    navigateToStremioVodDetail(stremioId, mediaType, addonId, false)
                },
                onOpenStremioVodDetailWithPicker = { stremioId, mediaType, addonId ->
                    navigateToStremioVodDetail(stremioId, mediaType, addonId, true)
                },
                onNavigateBack = navigateBackFromDetail,
                onLaunchPlayback = { request ->
                    if (request is PlaybackRequest.VodStream) {
                        onVodPlaybackStarting()
                    }
                    if (request is PlaybackRequest.LiveChannel) {
                        val alreadyPrepared = livePiPState.mode == LivePiPMode.FULLSCREEN &&
                            livePiPState.activeRequest == request
                        activePlaybackRequest = if (alreadyPrepared) request else onLiveFullscreenStarting(request)
                    } else if (request is PlaybackRequest.VodStream && request.streamUrl.isBlank()) {
                        val target = parseTmdbTargetFromMediaKey(request.mediaKey)
                        if (target != null) {
                            navigateToVodDetail(target.first, target.second, false)
                        } else {
                            activePlaybackRequest = request
                        }
                    } else {
                        activePlaybackRequest = request
                    }
                },
            )
            BackHandler(enabled = activePlaybackRequest == null && !isDetailRoute && !showUpdatePrompt) {
                if (isEpgGridRoute) {
                    resetExitHint()
                    navigateBackFromEpgGrid()
                } else if (activeRoute != NexTVRoute.Home && !isRailFocused) {
                    resetExitHint()
                    runCatching { activeRailFocusRequester.requestFocus() }
                } else {
                    val nowMs = SystemClock.elapsedRealtime()
                    when (DoubleBackExitPolicy.evaluate(lastExitBackAtMs, nowMs)) {
                        BackExitDecision.SHOW_PROMPT -> {
                            lastExitBackAtMs = nowMs
                            showExitHint = true
                            exitHintSerial++
                        }
                        BackExitDecision.EXIT_APP -> {
                            resetExitHint()
                            context.findActivity()?.finish()
                        }
                    }
                }
            }
        }

        if (activePlaybackRequest == null && !isDetailRoute) {
            AnimatedVisibility(
                visible = isRailFocused,
                enter = fadeIn(animationSpec = tween(180)),
                exit = fadeOut(animationSpec = tween(160)),
            ) {
                Box(
                    modifier = Modifier
                        .width(300.dp)
                        .fillMaxHeight()
                        .background(
                            Brush.horizontalGradient(
                                0.0f to Color(0xD908090C),
                                0.65f to Color(0x8808090C),
                                1.0f to Color.Transparent,
                            ),
                        ),
                )
            }

            TopStatusBar(
                status = status,
                updateVersionLabel = updateVersionLabel,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 14.dp),
            )

            NavigationRail(
                activeRoute = activeRoute,
                railFocusRequesters = railFocusRequesters,
                focusEnabled = !isRestoringFromPlayback,
                commitOnFocus = ShellStartupRoutePolicy.shouldCommitRouteOnRailFocus(),
                autoSwitchDebounceMs = ShellStartupRoutePolicy.RAIL_AUTO_SWITCH_DEBOUNCE_MS,
                hasSecondaryOverlay = hasSecondaryOverlay,
                onSelectRoute = { route ->
                    if (route != activeRoute || isDetailRoute || isEpgGridRoute) {
                        navigateToRoute(route)
                    }
                },
                onActivateRoute = { route ->
                    if (isDetailRoute && route == activeRoute) {
                        navigateBackFromDetail()
                    } else if (isEpgGridRoute && route == activeRoute) {
                        navigateBackFromEpgGrid()
                    } else {
                        if (route != activeRoute || isDetailRoute || isEpgGridRoute) {
                            navigateToRoute(route)
                        }
                        focusContentTrigger++
                    }
                },
                onCommitAndMoveRight = { route ->
                    if (route != activeRoute || isDetailRoute || isEpgGridRoute) {
                        navigateToRoute(route)
                    }
                    focusContentTrigger++
                },
                onMoveFocusToContent = {
                    focusContentTrigger++
                },
                onRailFocusChanged = { focused ->
                    isRailFocused = focused
                },
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }

        BackHandler(enabled = !isContentFocused && activePlaybackRequest == null && isDetailRoute) {
            navigateBackFromDetail()
        }

        activePlaybackRequest?.let { request ->
            val retainLivePipOnExit = shouldRetainLivePiPForRoute(
                isDetailRoute = isDetailRoute,
                activeRoute = activeRoute,
                isEpgGridRoute = isEpgGridRoute,
            )
            PlayerScreen(
                request = request,
                retainLiveAsMiniPipOnExit = retainLivePipOnExit,
                onRegisterBackHandler = { handler ->
                    activePlayerBackHandler = handler
                },
                onExit = {
                    isRestoringFromPlayback = true
                    activePlayerBackHandler = null
                    activePlaybackRequest = null
                    playbackReturnTick++
                    focusContentTrigger++
                },
                onChannelHiddenExit = {
                    isRestoringFromPlayback = true
                    activePlayerBackHandler = null
                    activePlaybackRequest = null
                    clearSecondaryRoutes()
                    tabHostState.selectTopLevel(NexTVRoute.LiveTv)
                    playbackReturnTick++
                    focusContentTrigger++
                },
                onOpenTvGuide = {
                    isRestoringFromPlayback = true
                    activePlayerBackHandler = null
                    activePlaybackRequest = null
                    playbackReturnTick++
                    navigateToEpgGrid()
                },
            )
            BackHandler(enabled = activePlaybackRequest != null) {
                val handler = activePlayerBackHandler
                if (handler != null) {
                    handler()
                } else {
                    isRestoringFromPlayback = true
                    onStopLivePiP()
                    activePlaybackRequest = null
                    playbackReturnTick++
                    focusContentTrigger++
                }
            }
        }

        if (showUpdatePrompt && activePlaybackRequest == null) {
            AppUpdateDialog(
                state = updateState,
                currentVersion = currentVersionName,
                onStartDownload = onStartUpdateDownload,
                onCancelDownload = onCancelUpdateDownload,
                onDismiss = onDismissUpdatePrompt,
                onRefreshInstallPermission = onRefreshInstallPermission,
            )
        }
        AnimatedVisibility(
            visible = showExitHint && activePlaybackRequest == null && !isDetailRoute,
            enter = fadeIn(animationSpec = tween(150)),
            exit = fadeOut(animationSpec = tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 28.dp)
                .focusProperties { canFocus = false },
        ) {
            val pillShape = RoundedCornerShape(999.dp)
            Box(
                modifier = Modifier
                    .focusProperties { canFocus = false }
                    .clip(pillShape)
                    .background(Color(0xEB101216))
                    .border(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderStrongBrush,
                        pillShape,
                    )
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            ) {
                Text(
                    text = "Press Back again to exit",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = Color(0xFFF2F4F7),
                    maxLines = 1,
                )
            }
        }
    }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

internal fun parseTmdbTargetFromMediaKey(mediaKey: String): Pair<Long, String>? {
    val parts = mediaKey.trim().split(':').filter { it.isNotEmpty() }
    val (rawType, rawId) = when {
        parts.size >= 3 && parts[0].equals("tmdb", ignoreCase = true) -> parts[1] to parts[2]
        parts.size >= 2 -> parts[0] to parts[1]
        else -> return null
    }
    if (!rawType.equals("movie", ignoreCase = true) &&
        !rawType.equals("tv", ignoreCase = true) &&
        !rawType.equals("series", ignoreCase = true)
    ) {
        return null
    }
    val id = rawId.toLongOrNull() ?: return null
    return id to normalizeVodMediaType(rawType)
}

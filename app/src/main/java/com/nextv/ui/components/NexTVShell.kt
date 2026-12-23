package com.nextv.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nextv.core.model.SystemStatus
import com.nextv.data.db.entity.normalizeVodMediaType
import com.nextv.player.LivePiPState
import com.nextv.player.PlaybackRequest
import com.nextv.player.PlayerScreen
import com.nextv.ui.navigation.NexTVNavHost
import com.nextv.ui.navigation.NexTVNavItems
import com.nextv.ui.navigation.NexTVRoute
import com.nextv.ui.theme.CinematicGlass

@Composable
fun NexTVShell(
    status: SystemStatus,
    modifier: Modifier = Modifier,
    livePiPState: LivePiPState = LivePiPState(),
    onStopLivePiP: () -> Unit = {},
    onVodPlaybackStarting: () -> Unit = {},
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val isDetailRoute = backStackEntry?.destination?.hasRoute(NexTVRoute.VodDetail::class) == true
    val matchedTopLevel = remember(backStackEntry) {
        NexTVNavItems.firstOrNull { item ->
            backStackEntry?.destination?.hasRoute(item.route::class) == true
        }?.route
    }
    var lastTopLevelRoute by remember { mutableStateOf<NexTVRoute>(NexTVRoute.Home) }
    if (matchedTopLevel != null && matchedTopLevel != lastTopLevelRoute) {
        lastTopLevelRoute = matchedTopLevel
    }
    val activeRoute = matchedTopLevel ?: lastTopLevelRoute
    val isFullBleedRoute = !isDetailRoute && (
        activeRoute == NexTVRoute.Home ||
            activeRoute == NexTVRoute.VodMovies ||
            activeRoute == NexTVRoute.VodSeries
        )

    val railFocusRequesters = remember {
        NexTVNavItems.associate { item -> item.route to FocusRequester() }
    }
    val contentFocusRequesters = remember {
        NexTVNavItems.associate { item -> item.route to FocusRequester() }
    }
    val detailContentFocusRequester = remember { FocusRequester() }
    val activeRailFocusRequester = railFocusRequesters.getValue(activeRoute)
    val activeContentFocusRequester = if (isDetailRoute) {
        detailContentFocusRequester
    } else {
        contentFocusRequesters.getValue(activeRoute)
    }

    var isContentFocused by remember { mutableStateOf(false) }
    var isRailFocused by remember { mutableStateOf(false) }
    var focusContentTrigger by remember { mutableIntStateOf(0) }
    var activePlaybackRequest by remember { mutableStateOf<PlaybackRequest?>(null) }
    var isRestoringFromPlayback by remember { mutableStateOf(false) }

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

    LaunchedEffect(activeRoute, isDetailRoute, livePiPState.isEpgPipActive, activePlaybackRequest) {
        if (activePlaybackRequest == null &&
            livePiPState.isEpgPipActive &&
            (isDetailRoute || (activeRoute != NexTVRoute.Epg && activeRoute != NexTVRoute.LiveTv))
        ) {
            onStopLivePiP()
        }
    }

    val navigateToRoute: (NexTVRoute) -> Unit = remember(navController) {
        { targetRoute ->
            while (navController.currentDestination?.hasRoute(NexTVRoute.VodDetail::class) == true) {
                if (!navController.popBackStack()) break
            }
            val alreadyOnTarget = navController.currentDestination?.hasRoute(targetRoute::class) == true
            if (!alreadyOnTarget) {
                navController.navigate(targetRoute) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
    }
    val navigateToVodDetail: (Long, String) -> Unit = remember(navController) {
        { tmdbId, mediaType ->
            navController.navigate(
                NexTVRoute.VodDetail(
                    tmdbId = tmdbId,
                    mediaType = normalizeVodMediaType(mediaType),
                ),
            ) {
                launchSingleTop = true
            }
            focusContentTrigger++
        }
    }
    val navigateToStremioVodDetail: (String, String, String?) -> Unit = remember(navController) {
        { stremioId, mediaType, addonId ->
            navController.navigate(
                NexTVRoute.VodDetail(
                    tmdbId = 0L,
                    mediaType = normalizeVodMediaType(mediaType),
                    stremioId = stremioId,
                    stremioAddonId = addonId,
                ),
            ) {
                launchSingleTop = true
            }
            focusContentTrigger++
        }
    }
    val navigateBackFromDetail: () -> Unit = remember(navController) {
        {
            val popped = navController.popBackStack()
            if (!popped) {
                navigateToRoute(lastTopLevelRoute)
            }
            focusContentTrigger++
        }
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        val focused = runCatching { activeContentFocusRequester.requestFocus() }.getOrElse { false }
        if (!focused) {
            runCatching { railFocusRequesters.getValue(NexTVRoute.Home).requestFocus() }
        }
    }

    LaunchedEffect(focusContentTrigger) {
        if (focusContentTrigger > 0) {
            try {
                for (attempt in 0 until 4) {
                    withFrameNanos { }
                    val target = if (isDetailRoute) {
                        detailContentFocusRequester
                    } else {
                        contentFocusRequesters.getValue(activeRoute)
                    }
                    val focused = runCatching { target.requestFocus() }.getOrElse { false }
                    if (focused && !isRestoringFromPlayback) break
                }
            } finally {
                isRestoringFromPlayback = false
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CinematicGlass.ObsidianGround),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isFullBleedRoute) {
                        Modifier
                    } else {
                        Modifier.padding(start = 78.dp, top = 58.dp)
                    },
                )
                .focusProperties { canFocus = activePlaybackRequest == null }
                .onFocusChanged { focusState ->
                    isContentFocused = focusState.hasFocus
                },
        ) {
            NexTVNavHost(
                navController = navController,
                contentFocusRequesters = contentFocusRequesters,
                detailContentFocusRequester = detailContentFocusRequester,
                activeRailFocusRequester = activeRailFocusRequester,
                onNavigateToRoute = { target ->
                    navigateToRoute(target)
                    focusContentTrigger++
                },
                onOpenVodDetail = navigateToVodDetail,
                onOpenStremioVodDetail = navigateToStremioVodDetail,
                onNavigateBack = navigateBackFromDetail,
                onLaunchPlayback = { request ->
                    if (request is PlaybackRequest.VodStream) {
                        onVodPlaybackStarting()
                    }
                    if (request is PlaybackRequest.VodStream && request.streamUrl.isBlank()) {
                        val target = parseTmdbTargetFromMediaKey(request.mediaKey)
                        if (target != null) {
                            navigateToVodDetail(target.first, target.second)
                        } else {
                            activePlaybackRequest = request
                        }
                    } else {
                        activePlaybackRequest = request
                    }
                },
            )
            BackHandler(enabled = isContentFocused && activePlaybackRequest == null && !isDetailRoute) {
                runCatching { activeRailFocusRequester.requestFocus() }
            }
        }

        if (activePlaybackRequest == null) {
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
                                0.0f to Color(0xD9090C12),
                                0.65f to Color(0x88090C12),
                                1.0f to Color.Transparent,
                            ),
                        ),
                )
            }

            TopStatusBar(
                status = status,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 16.dp),
            )

            NavigationRail(
                activeRoute = activeRoute,
                railFocusRequesters = railFocusRequesters,
                focusEnabled = !isRestoringFromPlayback,
                onSelectRoute = { route ->
                    if (route != activeRoute) {
                        navigateToRoute(route)
                    }
                },
                onActivateRoute = { route ->
                    if (isDetailRoute && route == activeRoute) {
                        navigateBackFromDetail()
                    } else {
                        if (route != activeRoute || isDetailRoute) {
                            navigateToRoute(route)
                        }
                        focusContentTrigger++
                    }
                },
                onMoveFocusToContent = {
                    focusContentTrigger++
                },
                onRailFocusChanged = { focused ->
                    isRailFocused = focused
                },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 16.dp, top = 16.dp, bottom = 16.dp),
            )
            BackHandler(enabled = !isContentFocused && activePlaybackRequest == null && isDetailRoute) {
                navigateBackFromDetail()
            }
        }

        activePlaybackRequest?.let { request ->
            PlayerScreen(
                request = request,
                onExit = {
                    isRestoringFromPlayback = true
                    activePlaybackRequest = null
                    focusContentTrigger++
                },
                onOpenTvGuide = {
                    isRestoringFromPlayback = true
                    activePlaybackRequest = null
                    navigateToRoute(NexTVRoute.Epg)
                    focusContentTrigger++
                },
            )
        }
    }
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

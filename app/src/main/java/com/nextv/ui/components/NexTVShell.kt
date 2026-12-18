package com.nextv.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nextv.core.model.SystemStatus
import com.nextv.data.db.entity.normalizeVodMediaType
import com.nextv.player.PlaybackRequest
import com.nextv.player.PlayerScreen
import com.nextv.ui.navigation.NexTVNavHost
import com.nextv.ui.navigation.NexTVNavItems
import com.nextv.ui.navigation.NexTVRoute
import com.nextv.ui.theme.NexTVBackground

@Composable
fun NexTVShell(
    status: SystemStatus,
    modifier: Modifier = Modifier,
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

    val railFocusRequesters = remember {
        NexTVNavItems.associate { item -> item.route to FocusRequester() }
    }
    val contentFocusRequester = remember { FocusRequester() }
    val activeRailFocusRequester = railFocusRequesters.getValue(activeRoute)

    var isContentFocused by remember { mutableStateOf(false) }
    var focusContentTrigger by remember { mutableIntStateOf(0) }
    var activePlaybackRequest by remember { mutableStateOf<PlaybackRequest?>(null) }
    var isRestoringFromPlayback by remember { mutableStateOf(false) }

    val navigateToRoute: (NexTVRoute) -> Unit = remember(navController) {
        { targetRoute ->
            navController.navigate(targetRoute) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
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
    val navigateBackFromDetail: () -> Unit = remember(navController) {
        {
            if (navController.popBackStack()) {
                focusContentTrigger++
            }
        }
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { railFocusRequesters.getValue(NexTVRoute.Home).requestFocus() }
    }

    LaunchedEffect(focusContentTrigger) {
        if (focusContentTrigger > 0) {
            try {
                withFrameNanos { }
                runCatching { contentFocusRequester.requestFocus() }
                if (isRestoringFromPlayback) {
                    withFrameNanos { }
                }
            } finally {
                isRestoringFromPlayback = false
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NexTVBackground),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = activePlaybackRequest == null },
        ) {
            TopStatusBar(status = status)

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize(),
            ) {
                NavigationRail(
                    activeRoute = activeRoute,
                    railFocusRequesters = railFocusRequesters,
                    focusEnabled = activePlaybackRequest == null && !isRestoringFromPlayback,
                    onSelectRoute = { route ->
                        if (route != activeRoute || isDetailRoute) {
                            navigateToRoute(route)
                        }
                    },
                    onMoveFocusToContent = {
                        focusContentTrigger++
                    },
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .onFocusChanged { focusState ->
                            isContentFocused = focusState.hasFocus
                        },
                ) {
                    NexTVNavHost(
                        navController = navController,
                        contentFocusRequester = contentFocusRequester,
                        activeRailFocusRequester = activeRailFocusRequester,
                        onNavigateToRoute = { target ->
                            navigateToRoute(target)
                            focusContentTrigger++
                        },
                        onOpenVodDetail = navigateToVodDetail,
                        onNavigateBack = navigateBackFromDetail,
                        onLaunchPlayback = { request ->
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
            )
        }
    }
}

private fun parseTmdbTargetFromMediaKey(mediaKey: String): Pair<Long, String>? {
    val parts = mediaKey.trim().split(':')
    if (parts.size < 2) return null
    val type = parts[0].lowercase()
    if (type != "movie" && type != "tv") return null
    val id = parts[1].toLongOrNull() ?: return null
    return id to type
}

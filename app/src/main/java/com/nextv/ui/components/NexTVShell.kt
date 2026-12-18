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
import androidx.compose.ui.focus.onFocusChanged
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nextv.core.model.SystemStatus
import com.nextv.player.PlaybackPreviewDialog
import com.nextv.player.PlaybackRequest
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
    val activeRoute = remember(backStackEntry) {
        NexTVNavItems.firstOrNull { item ->
            backStackEntry?.destination?.hasRoute(item.route::class) == true
        }?.route ?: NexTVRoute.Home
    }

    val railFocusRequesters = remember {
        NexTVNavItems.associate { item -> item.route to FocusRequester() }
    }
    val contentFocusRequester = remember { FocusRequester() }
    val activeRailFocusRequester = railFocusRequesters.getValue(activeRoute)

    var isContentFocused by remember { mutableStateOf(false) }
    var focusContentTrigger by remember { mutableIntStateOf(0) }
    var activePlaybackRequest by remember { mutableStateOf<PlaybackRequest?>(null) }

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

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { railFocusRequesters.getValue(NexTVRoute.Home).requestFocus() }
    }

    LaunchedEffect(focusContentTrigger) {
        if (focusContentTrigger > 0) {
            withFrameNanos { }
            runCatching { contentFocusRequester.requestFocus() }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NexTVBackground),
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
                onSelectRoute = { route ->
                    if (route != activeRoute) {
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
                    onLaunchPlayback = { request ->
                        activePlaybackRequest = request
                    },
                )
                BackHandler(enabled = isContentFocused && activePlaybackRequest == null) {
                    runCatching { activeRailFocusRequester.requestFocus() }
                }
            }
        }
    }

    activePlaybackRequest?.let { request ->
        PlaybackPreviewDialog(
            request = request,
            onDismiss = { activePlaybackRequest = null },
        )
    }
}

package com.nextv.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.nextv.feature.epg.EpgScreen
import com.nextv.feature.favorites.FavoritesScreen
import com.nextv.feature.home.HomeScreen
import com.nextv.feature.livetv.LiveTvScreen
import com.nextv.feature.search.SearchTorrentsScreen
import com.nextv.feature.settings.SettingsScreen
import com.nextv.feature.vod.MoviesScreen
import com.nextv.feature.vod.SeriesScreen
import com.nextv.feature.vod.VodDetailScreen
import com.nextv.player.PlaybackRequest
import com.nextv.ui.components.NAVIGATION_RAIL_COLLAPSED_WIDTH
import com.nextv.ui.components.ShellStartupRoutePolicy

val ROUTE_RAIL_CONTENT_INSET_START = NAVIGATION_RAIL_COLLAPSED_WIDTH + 8.dp

/**
 * Pure per-route content inset applied strictly *inside* each [NavHost] destination
 * so outgoing and incoming screens keep their own X/Y anchor during transitions.
 */
fun contentInsetForRoute(route: NexTVRoute): PaddingValues = when (route) {
    NexTVRoute.Home,
    NexTVRoute.VodMovies,
    NexTVRoute.VodSeries,
    is NexTVRoute.VodDetail,
    -> PaddingValues(0.dp)
    NexTVRoute.LiveTv,
    NexTVRoute.Epg,
    -> PaddingValues(start = ROUTE_RAIL_CONTENT_INSET_START, top = 12.dp)
    NexTVRoute.SearchTorrents,
    NexTVRoute.Favorites,
    NexTVRoute.Settings,
    -> PaddingValues(start = ROUTE_RAIL_CONTENT_INSET_START, top = 46.dp)
}

@Composable
private fun RouteInsetContainer(
    route: NexTVRoute,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentInsetForRoute(route)),
    ) {
        content()
    }
}

@Composable
fun NexTVNavHost(
    navController: NavHostController,
    contentFocusRequesters: Map<NexTVRoute, FocusRequester>,
    detailContentFocusRequester: FocusRequester,
    epgContentFocusRequester: FocusRequester = remember { FocusRequester() },
    activeRailFocusRequester: FocusRequester,
    onNavigateToRoute: (NexTVRoute) -> Unit,
    onOpenEpgGrid: () -> Unit = {},
    onNavigateBackFromEpgGrid: () -> Unit = {},
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit,
    onOpenVodDetailWithPicker: (tmdbId: Long, mediaType: String) -> Unit = onOpenVodDetail,
    onOpenStremioVodDetail: (stremioId: String, mediaType: String, addonId: String?) -> Unit = { _, _, _ -> },
    onOpenStremioVodDetailWithPicker: (stremioId: String, mediaType: String, addonId: String?) -> Unit = onOpenStremioVodDetail,
    onNavigateBack: () -> Unit,
    onLaunchPlayback: (PlaybackRequest) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = ShellStartupRoutePolicy.DEFAULT_START_ROUTE,
        enterTransition = { fadeIn(animationSpec = tween(durationMillis = 120, delayMillis = 60)) },
        exitTransition = { fadeOut(animationSpec = tween(durationMillis = 80)) },
        popEnterTransition = { fadeIn(animationSpec = tween(durationMillis = 120, delayMillis = 60)) },
        popExitTransition = { fadeOut(animationSpec = tween(durationMillis = 80)) },
        modifier = modifier,
    ) {
        composable<NexTVRoute.Home> {
            RouteInsetContainer(route = NexTVRoute.Home) {
                HomeScreen(
                    contentFocusRequester = contentFocusRequesters.getValue(NexTVRoute.Home),
                    railFocusRequester = activeRailFocusRequester,
                    onNavigateToRoute = onNavigateToRoute,
                    onOpenVodDetail = onOpenVodDetail,
                    onOpenVodDetailWithPicker = onOpenVodDetailWithPicker,
                    onLaunchPlayback = onLaunchPlayback,
                )
            }
        }
        composable<NexTVRoute.LiveTv> {
            RouteInsetContainer(route = NexTVRoute.LiveTv) {
                LiveTvScreen(
                    contentFocusRequester = contentFocusRequesters.getValue(NexTVRoute.LiveTv),
                    railFocusRequester = activeRailFocusRequester,
                    onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                    onOpenEpgGrid = onOpenEpgGrid,
                    onLaunchPlayback = onLaunchPlayback,
                )
            }
        }
        composable<NexTVRoute.Epg> {
            RouteInsetContainer(route = NexTVRoute.Epg) {
                EpgScreen(
                    contentFocusRequester = epgContentFocusRequester,
                    railFocusRequester = activeRailFocusRequester,
                    onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                    onNavigateBack = onNavigateBackFromEpgGrid,
                    onLaunchPlayback = onLaunchPlayback,
                )
            }
        }
        composable<NexTVRoute.VodMovies> {
            RouteInsetContainer(route = NexTVRoute.VodMovies) {
                MoviesScreen(
                    contentFocusRequester = contentFocusRequesters.getValue(NexTVRoute.VodMovies),
                    railFocusRequester = activeRailFocusRequester,
                    onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                    onOpenVodDetail = onOpenVodDetail,
                    onOpenVodDetailWithPicker = onOpenVodDetailWithPicker,
                    onOpenStremioVodDetail = onOpenStremioVodDetail,
                    onOpenStremioVodDetailWithPicker = onOpenStremioVodDetailWithPicker,
                    onLaunchPlayback = onLaunchPlayback,
                )
            }
        }
        composable<NexTVRoute.VodSeries> {
            RouteInsetContainer(route = NexTVRoute.VodSeries) {
                SeriesScreen(
                    contentFocusRequester = contentFocusRequesters.getValue(NexTVRoute.VodSeries),
                    railFocusRequester = activeRailFocusRequester,
                    onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                    onOpenVodDetail = onOpenVodDetail,
                    onOpenVodDetailWithPicker = onOpenVodDetailWithPicker,
                    onOpenStremioVodDetail = onOpenStremioVodDetail,
                    onOpenStremioVodDetailWithPicker = onOpenStremioVodDetailWithPicker,
                    onLaunchPlayback = onLaunchPlayback,
                )
            }
        }
        composable<NexTVRoute.VodDetail> {
            RouteInsetContainer(route = NexTVRoute.VodDetail(tmdbId = 0L, mediaType = "movie")) {
                VodDetailScreen(
                    contentFocusRequester = detailContentFocusRequester,
                    railFocusRequester = activeRailFocusRequester,
                    onNavigateBack = onNavigateBack,
                    onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                    onOpenVodDetail = onOpenVodDetail,
                    onLaunchPlayback = onLaunchPlayback,
                )
            }
        }
        composable<NexTVRoute.SearchTorrents> {
            RouteInsetContainer(route = NexTVRoute.SearchTorrents) {
                SearchTorrentsScreen(
                    contentFocusRequester = contentFocusRequesters.getValue(NexTVRoute.SearchTorrents),
                    railFocusRequester = activeRailFocusRequester,
                    onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                    onOpenVodDetail = onOpenVodDetail,
                    onLaunchPlayback = onLaunchPlayback,
                )
            }
        }
        composable<NexTVRoute.Favorites> {
            RouteInsetContainer(route = NexTVRoute.Favorites) {
                FavoritesScreen(
                    contentFocusRequester = contentFocusRequesters.getValue(NexTVRoute.Favorites),
                    railFocusRequester = activeRailFocusRequester,
                    onOpenLiveTv = { onNavigateToRoute(NexTVRoute.LiveTv) },
                    onOpenMovies = { onNavigateToRoute(NexTVRoute.VodMovies) },
                    onOpenVodDetail = onOpenVodDetail,
                    onOpenVodDetailWithPicker = onOpenVodDetailWithPicker,
                    onLaunchPlayback = onLaunchPlayback,
                )
            }
        }
        composable<NexTVRoute.Settings> {
            RouteInsetContainer(route = NexTVRoute.Settings) {
                SettingsScreen(
                    contentFocusRequester = contentFocusRequesters.getValue(NexTVRoute.Settings),
                    railFocusRequester = activeRailFocusRequester,
                )
            }
        }
    }
}

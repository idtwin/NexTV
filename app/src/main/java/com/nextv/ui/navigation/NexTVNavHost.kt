package com.nextv.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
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
import com.nextv.player.PlaybackRequest

@Composable
fun NexTVNavHost(
    navController: NavHostController,
    contentFocusRequester: FocusRequester,
    activeRailFocusRequester: FocusRequester,
    onNavigateToRoute: (NexTVRoute) -> Unit,
    onLaunchPlayback: (PlaybackRequest) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = NexTVRoute.Home,
        modifier = modifier,
    ) {
        composable<NexTVRoute.Home> {
            HomeScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = activeRailFocusRequester,
                onNavigateToRoute = onNavigateToRoute,
                onLaunchPlayback = onLaunchPlayback,
            )
        }
        composable<NexTVRoute.LiveTv> {
            LiveTvScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = activeRailFocusRequester,
                onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                onLaunchPlayback = onLaunchPlayback,
            )
        }
        composable<NexTVRoute.Epg> {
            EpgScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = activeRailFocusRequester,
                onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                onLaunchPlayback = onLaunchPlayback,
            )
        }
        composable<NexTVRoute.VodMovies> {
            MoviesScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = activeRailFocusRequester,
                onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
            )
        }
        composable<NexTVRoute.VodSeries> {
            SeriesScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = activeRailFocusRequester,
                onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
            )
        }
        composable<NexTVRoute.SearchTorrents> {
            SearchTorrentsScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = activeRailFocusRequester,
                onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
            )
        }
        composable<NexTVRoute.Favorites> {
            FavoritesScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = activeRailFocusRequester,
                onOpenLiveTv = { onNavigateToRoute(NexTVRoute.LiveTv) },
            )
        }
        composable<NexTVRoute.Settings> {
            SettingsScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = activeRailFocusRequester,
            )
        }
    }
}

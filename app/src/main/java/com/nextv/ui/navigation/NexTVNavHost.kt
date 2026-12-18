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
import com.nextv.feature.vod.VodDetailScreen
import com.nextv.player.PlaybackRequest

@Composable
fun NexTVNavHost(
    navController: NavHostController,
    contentFocusRequester: FocusRequester,
    activeRailFocusRequester: FocusRequester,
    onNavigateToRoute: (NexTVRoute) -> Unit,
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit,
    onNavigateBack: () -> Unit,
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
                onOpenVodDetail = onOpenVodDetail,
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
                onOpenVodDetail = onOpenVodDetail,
            )
        }
        composable<NexTVRoute.VodSeries> {
            SeriesScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = activeRailFocusRequester,
                onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                onOpenVodDetail = onOpenVodDetail,
            )
        }
        composable<NexTVRoute.VodDetail> {
            VodDetailScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = activeRailFocusRequester,
                onNavigateBack = onNavigateBack,
                onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                onLaunchPlayback = onLaunchPlayback,
            )
        }
        composable<NexTVRoute.SearchTorrents> {
            SearchTorrentsScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = activeRailFocusRequester,
                onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                onOpenVodDetail = onOpenVodDetail,
                onLaunchPlayback = onLaunchPlayback,
            )
        }
        composable<NexTVRoute.Favorites> {
            FavoritesScreen(
                contentFocusRequester = contentFocusRequester,
                railFocusRequester = activeRailFocusRequester,
                onOpenLiveTv = { onNavigateToRoute(NexTVRoute.LiveTv) },
                onOpenMovies = { onNavigateToRoute(NexTVRoute.VodMovies) },
                onOpenVodDetail = onOpenVodDetail,
                onLaunchPlayback = onLaunchPlayback,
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

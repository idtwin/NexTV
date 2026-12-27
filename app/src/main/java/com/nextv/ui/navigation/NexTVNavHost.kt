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
    contentFocusRequesters: Map<NexTVRoute, FocusRequester>,
    detailContentFocusRequester: FocusRequester,
    activeRailFocusRequester: FocusRequester,
    onNavigateToRoute: (NexTVRoute) -> Unit,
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
        startDestination = NexTVRoute.Home,
        modifier = modifier,
    ) {
        composable<NexTVRoute.Home> {
            HomeScreen(
                contentFocusRequester = contentFocusRequesters.getValue(NexTVRoute.Home),
                railFocusRequester = activeRailFocusRequester,
                onNavigateToRoute = onNavigateToRoute,
                onOpenVodDetail = onOpenVodDetail,
                onOpenVodDetailWithPicker = onOpenVodDetailWithPicker,
                onLaunchPlayback = onLaunchPlayback,
            )
        }
        composable<NexTVRoute.LiveTv> {
            LiveTvScreen(
                contentFocusRequester = contentFocusRequesters.getValue(NexTVRoute.LiveTv),
                railFocusRequester = activeRailFocusRequester,
                onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                onLaunchPlayback = onLaunchPlayback,
            )
        }
        composable<NexTVRoute.Epg> {
            EpgScreen(
                contentFocusRequester = contentFocusRequesters.getValue(NexTVRoute.Epg),
                railFocusRequester = activeRailFocusRequester,
                onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                onLaunchPlayback = onLaunchPlayback,
            )
        }
        composable<NexTVRoute.VodMovies> {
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
        composable<NexTVRoute.VodSeries> {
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
        composable<NexTVRoute.VodDetail> {
            VodDetailScreen(
                contentFocusRequester = detailContentFocusRequester,
                railFocusRequester = activeRailFocusRequester,
                onNavigateBack = onNavigateBack,
                onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                onOpenVodDetail = onOpenVodDetail,
                onLaunchPlayback = onLaunchPlayback,
            )
        }
        composable<NexTVRoute.SearchTorrents> {
            SearchTorrentsScreen(
                contentFocusRequester = contentFocusRequesters.getValue(NexTVRoute.SearchTorrents),
                railFocusRequester = activeRailFocusRequester,
                onOpenSettings = { onNavigateToRoute(NexTVRoute.Settings) },
                onOpenVodDetail = onOpenVodDetail,
                onLaunchPlayback = onLaunchPlayback,
            )
        }
        composable<NexTVRoute.Favorites> {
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
        composable<NexTVRoute.Settings> {
            SettingsScreen(
                contentFocusRequester = contentFocusRequesters.getValue(NexTVRoute.Settings),
                railFocusRequester = activeRailFocusRequester,
            )
        }
    }
}

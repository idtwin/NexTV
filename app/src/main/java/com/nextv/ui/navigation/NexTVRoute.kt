package com.nextv.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.serialization.Serializable

/**
 * Typed navigation destinations for the 8 top-level NexTV rail routes.
 */
@Serializable
sealed interface NexTVRoute {
    @Serializable
    data object Home : NexTVRoute

    @Serializable
    data object LiveTv : NexTVRoute

    @Serializable
    data object Epg : NexTVRoute

    @Serializable
    data object VodMovies : NexTVRoute

    @Serializable
    data object VodSeries : NexTVRoute

    @Serializable
    data object SearchTorrents : NexTVRoute

    @Serializable
    data object Favorites : NexTVRoute

    @Serializable
    data object Settings : NexTVRoute

    @Serializable
    data class VodDetail(
        val tmdbId: Long,
        val mediaType: String,
        val stremioId: String? = null,
        val stremioAddonId: String? = null,
        val autoOpenStreamPicker: Boolean = false,
    ) : NexTVRoute
}

data class NexTVNavItem(
    val route: NexTVRoute,
    val label: String,
    val shortLabel: String,
    val icon: ImageVector,
    val unselectedIcon: ImageVector = icon,
    val accentIsLiveRed: Boolean = false,
)

val NexTVNavItems: List<NexTVNavItem> = listOf(
    NexTVNavItem(
        route = NexTVRoute.Home,
        label = "Home",
        shortLabel = "Home",
        icon = Icons.Rounded.Home,
    ),
    NexTVNavItem(
        route = NexTVRoute.LiveTv,
        label = "Live TV (IPTV)",
        shortLabel = "Live TV",
        icon = Icons.Rounded.LiveTv,
        accentIsLiveRed = true,
    ),
    NexTVNavItem(
        route = NexTVRoute.Epg,
        label = "TV Guide (EPG)",
        shortLabel = "TV Guide",
        icon = Icons.Rounded.CalendarViewWeek,
    ),
    NexTVNavItem(
        route = NexTVRoute.VodMovies,
        label = "On-Demand Movies (Debrid)",
        shortLabel = "Movies",
        icon = Icons.Rounded.Movie,
    ),
    NexTVNavItem(
        route = NexTVRoute.VodSeries,
        label = "TV Series",
        shortLabel = "TV Series",
        icon = Icons.Rounded.Tv,
    ),
    NexTVNavItem(
        route = NexTVRoute.SearchTorrents,
        label = "Debrid Search & Torrents",
        shortLabel = "Search",
        icon = Icons.Rounded.Search,
    ),
    NexTVNavItem(
        route = NexTVRoute.Favorites,
        label = "Watchlist",
        shortLabel = "Watchlist",
        icon = Icons.Rounded.Bookmark,
        unselectedIcon = Icons.Rounded.BookmarkBorder,
    ),
    NexTVNavItem(
        route = NexTVRoute.Settings,
        label = "Settings",
        shortLabel = "Settings",
        icon = Icons.Rounded.Settings,
    ),
)

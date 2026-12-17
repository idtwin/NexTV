package com.nextv.feature.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.FocusRequester
import com.nextv.ui.components.PlaceholderScreenScaffold
import com.nextv.ui.components.ScreenActionPanel
import com.nextv.ui.navigation.NexTVRoute
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVLiveRed

@Composable
fun HomeScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onNavigateToRoute: (NexTVRoute) -> Unit,
) {
    PlaceholderScreenScaffold(
        title = "Welcome to NexTV",
        subtitle = "Connect your own IPTV playlists, XMLTV program guide, Real-Debrid account, and Stremio-protocol add-ons to populate your home hub.",
        primaryPanel = ScreenActionPanel(
            title = "Configure Your Sources",
            description = "Add an Xtream Codes server or M3U/XMLTV playlist and link your personal Real-Debrid + TMDB credentials in Settings.",
            actionLabel = "Open Settings",
            icon = Icons.Rounded.LiveTv,
            accentColor = NexTVLiveRed,
            onClick = { onNavigateToRoute(NexTVRoute.Settings) },
        ),
        secondaryPanels = listOf(
            ScreenActionPanel(
                title = "TV Guide (EPG)",
                description = "Browse scheduled broadcast listings once an XMLTV guide is synced.",
                actionLabel = "View Guide",
                icon = Icons.Rounded.CalendarViewWeek,
                accentColor = NexTVAmber,
                onClick = { onNavigateToRoute(NexTVRoute.Epg) },
            ),
            ScreenActionPanel(
                title = "On-Demand Movies",
                description = "Explore movies resolved through your Real-Debrid account and enabled add-ons.",
                actionLabel = "Browse Movies",
                icon = Icons.Rounded.Movie,
                accentColor = NexTVAmber,
                onClick = { onNavigateToRoute(NexTVRoute.VodMovies) },
            ),
        ),
        contentFocusRequester = contentFocusRequester,
        railFocusRequester = railFocusRequester,
        statusSummary = "Press Back or D-pad Left from any card to return to the navigation rail.",
    )
}

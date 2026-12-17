package com.nextv.feature.vod

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.FocusRequester
import com.nextv.ui.components.PlaceholderScreenScaffold
import com.nextv.ui.components.ScreenActionPanel
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVLiveRed

@Composable
fun MoviesScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
) {
    PlaceholderScreenScaffold(
        title = "On-Demand Movies (Debrid)",
        subtitle = "Link your Real-Debrid account, TMDB API key, and BYO Stremio add-ons to browse and stream movies.",
        primaryPanel = ScreenActionPanel(
            title = "Link Real-Debrid & Metadata",
            description = "Pair Real-Debrid via device code and configure TMDB discovery in Settings.",
            actionLabel = "Open Settings",
            icon = Icons.Rounded.Movie,
            accentColor = NexTVAmber,
            onClick = onOpenSettings,
        ),
        secondaryPanels = listOf(
            ScreenActionPanel(
                title = "Stremio Add-ons",
                description = "Install your own Stremio-protocol manifest URLs for stream discovery.",
                actionLabel = "0 Installed",
                icon = Icons.Rounded.Extension,
                accentColor = NexTVAmber,
            ),
            ScreenActionPanel(
                title = "Real-Debrid Status",
                description = "Currently offline; no account token stored on this TV.",
                actionLabel = "Offline",
                icon = Icons.Rounded.Key,
                accentColor = NexTVLiveRed,
            ),
        ),
        contentFocusRequester = contentFocusRequester,
        railFocusRequester = railFocusRequester,
        statusSummary = "On-Demand Movies uses TMDB catalogs paired with user-linked Debrid streams.",
    )
}

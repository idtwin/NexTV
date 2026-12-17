package com.nextv.feature.search

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.FocusRequester
import com.nextv.ui.components.PlaceholderScreenScaffold
import com.nextv.ui.components.ScreenActionPanel
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVLiveRed

@Composable
fun SearchTorrentsScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
) {
    PlaceholderScreenScaffold(
        title = "Debrid Search & Torrents",
        subtitle = "Search across your channels, TMDB titles, BYO add-ons, and personal Real-Debrid torrent cloud.",
        primaryPanel = ScreenActionPanel(
            title = "Unified Search & Cloud Torrents",
            description = "Link Real-Debrid and install BYO add-on manifests in Settings to query cached streams and manage active transfers.",
            actionLabel = "Configure Debrid",
            icon = Icons.Rounded.Search,
            accentColor = NexTVAmber,
            onClick = onOpenSettings,
        ),
        secondaryPanels = listOf(
            ScreenActionPanel(
                title = "Debrid Cloud",
                description = "Inspect user-owned Real-Debrid downloads and torrent queue once paired.",
                actionLabel = "Offline",
                icon = Icons.Rounded.CloudQueue,
                accentColor = NexTVLiveRed,
            ),
            ScreenActionPanel(
                title = "BYO Add-on Queries",
                description = "Strictly bring-your-own manifests; no built-in scrapers or trackers.",
                actionLabel = "0 Manifests",
                icon = Icons.Rounded.Extension,
                accentColor = NexTVAmber,
            ),
        ),
        contentFocusRequester = contentFocusRequester,
        railFocusRequester = railFocusRequester,
        statusSummary = "Ready for unified search and Debrid torrent management once accounts are linked.",
    )
}

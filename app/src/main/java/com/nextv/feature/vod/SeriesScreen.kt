package com.nextv.feature.vod

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.FocusRequester
import com.nextv.ui.components.PlaceholderScreenScaffold
import com.nextv.ui.components.ScreenActionPanel
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVLiveRed

@Composable
fun SeriesScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
) {
    PlaceholderScreenScaffold(
        title = "TV Series",
        subtitle = "Season and episode browsing connects to your TMDB catalog, IPTV VOD series, and BYO add-ons.",
        primaryPanel = ScreenActionPanel(
            title = "Connect Series Catalogs",
            description = "Configure TMDB metadata and Real-Debrid or IPTV VOD sources in Settings to unlock episodes.",
            actionLabel = "Open Settings",
            icon = Icons.Rounded.Tv,
            accentColor = NexTVAmber,
            onClick = onOpenSettings,
        ),
        secondaryPanels = listOf(
            ScreenActionPanel(
                title = "Resume Tracking",
                description = "Episode progress persists locally in Room watch_progress.",
                actionLabel = "Schema Active",
                icon = Icons.Rounded.BookmarkAdded,
                accentColor = NexTVAmber,
            ),
            ScreenActionPanel(
                title = "Add-on Resolvers",
                description = "Enabled BYO Stremio add-ons rank streams by priority.",
                actionLabel = "0 Enabled",
                icon = Icons.Rounded.Extension,
                accentColor = NexTVLiveRed,
            ),
        ),
        contentFocusRequester = contentFocusRequester,
        railFocusRequester = railFocusRequester,
        statusSummary = "Series catalog and episode tracking will populate once sources are configured.",
    )
}

package com.nextv.feature.favorites

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.FocusRequester
import com.nextv.ui.components.PlaceholderScreenScaffold
import com.nextv.ui.components.ScreenActionPanel
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVLiveRed

@Composable
fun FavoritesScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenLiveTv: () -> Unit,
) {
    PlaceholderScreenScaffold(
        title = "Favorites",
        subtitle = "Pin your most-watched IPTV channels and on-demand titles here for one-click playback.",
        primaryPanel = ScreenActionPanel(
            title = "No Pinned Favorites Yet",
            description = "Browse Live TV or On-Demand titles after configuring sources and mark items as favorites to keep them here.",
            actionLabel = "Browse Live TV",
            icon = Icons.Rounded.Favorite,
            accentColor = NexTVLiveRed,
            onClick = onOpenLiveTv,
        ),
        secondaryPanels = listOf(
            ScreenActionPanel(
                title = "Pinned Channels",
                description = "Room channels.isFavorite flag tracks pinned live broadcasts.",
                actionLabel = "0 Pinned",
                icon = Icons.Rounded.LiveTv,
                accentColor = NexTVAmber,
            ),
            ScreenActionPanel(
                title = "Watchlist & Resume",
                description = "Playback progress and recent titles sync via Room watch_progress.",
                actionLabel = "0 Saved",
                icon = Icons.Rounded.Bookmark,
                accentColor = NexTVAmber,
            ),
        ),
        contentFocusRequester = contentFocusRequester,
        railFocusRequester = railFocusRequester,
        statusSummary = "Favorites list is empty. Pinned items will appear automatically from Room.",
    )
}

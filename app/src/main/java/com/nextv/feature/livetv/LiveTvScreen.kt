package com.nextv.feature.livetv

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.FocusRequester
import com.nextv.ui.components.PlaceholderScreenScaffold
import com.nextv.ui.components.ScreenActionPanel
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVLiveRed

@Composable
fun LiveTvScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
) {
    PlaceholderScreenScaffold(
        title = "Live TV (IPTV)",
        subtitle = "No IPTV sources configured yet. Import your own Xtream Codes portal or M3U playlist to browse live channels.",
        primaryPanel = ScreenActionPanel(
            title = "Add IPTV Source",
            description = "Store your Xtream Codes login or M3U playlist URL locally with encrypted credentials.",
            actionLabel = "Go to Settings",
            icon = Icons.Rounded.AddCircleOutline,
            accentColor = NexTVLiveRed,
            onClick = onOpenSettings,
        ),
        secondaryPanels = listOf(
            ScreenActionPanel(
                title = "Xtream Codes API",
                description = "Supports live categories, channel logos, and automatic XMLTV matching.",
                actionLabel = "Ready in Phase 2",
                icon = Icons.Rounded.SettingsInputAntenna,
                accentColor = NexTVAmber,
            ),
            ScreenActionPanel(
                title = "Streaming M3U Parser",
                description = "Low-memory Dispatchers.IO parser built for large channel lineups.",
                actionLabel = "Ready in Phase 2",
                icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                accentColor = NexTVAmber,
            ),
        ),
        contentFocusRequester = contentFocusRequester,
        railFocusRequester = railFocusRequester,
        statusSummary = "0 channels indexed in Room. Bring your own IPTV source in Settings.",
    )
}

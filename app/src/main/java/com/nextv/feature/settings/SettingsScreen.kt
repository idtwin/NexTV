package com.nextv.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.FocusRequester
import com.nextv.ui.components.PlaceholderScreenScaffold
import com.nextv.ui.components.ScreenActionPanel
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVLiveRed

@Composable
fun SettingsScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
) {
    PlaceholderScreenScaffold(
        title = "Settings",
        subtitle = "Manage your IPTV sources, encrypted Real-Debrid & TMDB tokens, and Stremio-protocol add-ons.",
        primaryPanel = ScreenActionPanel(
            title = "IPTV Sources (Xtream / M3U / XMLTV)",
            description = "Configure user-supplied IPTV portals and schedule guide feeds. Credentials will be stored with DataStore + Tink AEAD.",
            actionLabel = "Phase 2 Setup",
            icon = Icons.Rounded.SettingsInputAntenna,
            accentColor = NexTVLiveRed,
        ),
        secondaryPanels = listOf(
            ScreenActionPanel(
                title = "Real-Debrid & TMDB",
                description = "Device pairing and personal API token settings.",
                actionLabel = "Offline",
                icon = Icons.Rounded.Key,
                accentColor = NexTVAmber,
            ),
            ScreenActionPanel(
                title = "BYO Stremio Add-ons",
                description = "Add, toggle, and prioritize custom add-on manifest URLs.",
                actionLabel = "0 Installed",
                icon = Icons.Rounded.Extension,
                accentColor = NexTVAmber,
            ),
        ),
        contentFocusRequester = contentFocusRequester,
        railFocusRequester = railFocusRequester,
        statusSummary = "Phase 1 foundation active. Source forms and encrypted DataStore storage arrive in Phase 2.",
    )
}

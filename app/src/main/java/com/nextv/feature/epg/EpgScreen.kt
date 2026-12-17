package com.nextv.feature.epg

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.FocusRequester
import com.nextv.ui.components.PlaceholderScreenScaffold
import com.nextv.ui.components.ScreenActionPanel
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVLiveRed

@Composable
fun EpgScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
) {
    PlaceholderScreenScaffold(
        title = "TV Guide (EPG)",
        subtitle = "Program schedules appear here once an XMLTV guide feed is configured and synced.",
        primaryPanel = ScreenActionPanel(
            title = "Connect XMLTV Feed",
            description = "Attach an XMLTV URL alongside your IPTV source to display live and upcoming broadcasts across the grid.",
            actionLabel = "Configure EPG",
            icon = Icons.Rounded.CalendarViewWeek,
            accentColor = NexTVAmber,
            onClick = onOpenSettings,
        ),
        secondaryPanels = listOf(
            ScreenActionPanel(
                title = "Time-Window Index",
                description = "Room epg_programs table is indexed by channel, start time, and end time.",
                actionLabel = "Schema Active",
                icon = Icons.Rounded.Schedule,
                accentColor = NexTVLiveRed,
            ),
            ScreenActionPanel(
                title = "Streaming XMLTV",
                description = "XmlPullParser ingests schedules incrementally without holding full XML trees in RAM.",
                actionLabel = "Ready in Phase 2",
                icon = Icons.Rounded.Sync,
                accentColor = NexTVAmber,
            ),
        ),
        contentFocusRequester = contentFocusRequester,
        railFocusRequester = railFocusRequester,
        statusSummary = "EPG database table ready; awaiting user XMLTV source sync.",
    )
}

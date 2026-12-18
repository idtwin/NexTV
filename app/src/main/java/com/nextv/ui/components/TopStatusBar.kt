package com.nextv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nextv.core.model.DebridStatus
import com.nextv.core.model.IptvStatus
import com.nextv.core.model.NetworkTransport
import com.nextv.core.model.SystemStatus
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVBorder
import com.nextv.ui.theme.NexTVConnectedGreen
import com.nextv.ui.theme.NexTVLiveRed
import com.nextv.ui.theme.NexTVRailBackground
import com.nextv.ui.theme.NexTVSurface
import com.nextv.ui.theme.NexTVTextPrimary
import com.nextv.ui.theme.NexTVTextSecondary
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val ClockFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TopStatusBar(
    status: SystemStatus,
    modifier: Modifier = Modifier,
) {
    var formattedClock by remember { mutableStateOf(LocalTime.now().format(ClockFormatter)) }

    LaunchedEffect(Unit) {
        while (true) {
            formattedClock = LocalTime.now().format(ClockFormatter)
            delay(1_000L)
        }
    }

    val (iptvLabel, iptvDotColor) = when (status.iptvStatus) {
        IptvStatus.NOT_CONFIGURED -> "IPTV: 0 CHANNELS • NOT CONFIGURED" to NexTVLiveRed
        IptvStatus.READY_TO_SYNC -> "IPTV: READY TO SYNC" to NexTVAmber
        IptvStatus.SYNCING -> "IPTV: SYNCING..." to NexTVAmber
        IptvStatus.CONNECTED -> "IPTV: ${status.iptvChannelCount} CHANNELS • CONNECTED" to NexTVConnectedGreen
        IptvStatus.SYNC_ERROR -> "IPTV: SYNC ERROR" to NexTVLiveRed
    }

    val (debridLabel, debridDotColor) = when (status.debridStatus) {
        DebridStatus.OFFLINE -> "REAL-DEBRID: OFFLINE" to NexTVLiveRed
        DebridStatus.CHECKING -> "REAL-DEBRID: CHECKING..." to NexTVAmber
        DebridStatus.KEY_SAVED -> "REAL-DEBRID: KEY SAVED" to NexTVAmber
        DebridStatus.PREMIUM_ONLINE -> "REAL-DEBRID: PREMIUM • ONLINE" to NexTVConnectedGreen
        DebridStatus.FREE_ONLINE -> "REAL-DEBRID: FREE • ONLINE" to NexTVAmber
        DebridStatus.AUTH_ERROR -> "REAL-DEBRID: AUTH ERROR" to NexTVLiveRed
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(NexTVRailBackground),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            NexTVBadge()

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StatusPill(
                    text = iptvLabel,
                    dotColor = iptvDotColor,
                )
                StatusPill(
                    text = debridLabel,
                    dotColor = debridDotColor,
                )
                StatusPill(
                    text = formattedClock,
                    dotColor = null,
                )
                NetworkStatusPill(transport = status.networkTransport)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(NexTVBorder),
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun NexTVBadge() {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(NexTVSurface)
            .border(width = 1.dp, color = NexTVBorder, shape = RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(NexTVLiveRed),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "NexTV",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = NexTVTextPrimary,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun StatusPill(
    text: String,
    dotColor: Color?,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(NexTVSurface)
            .border(width = 1.dp, color = NexTVBorder, shape = RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(modifier = Modifier.width(7.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = NexTVTextSecondary,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun NetworkStatusPill(transport: NetworkTransport) {
    val (icon, tint, label) = when (transport) {
        NetworkTransport.WIFI -> Triple(Icons.Rounded.Wifi, NexTVConnectedGreen, "WI-FI")
        NetworkTransport.ETHERNET -> Triple(Icons.Rounded.SettingsEthernet, NexTVConnectedGreen, "ETHERNET")
        NetworkTransport.OFFLINE -> Triple(Icons.Rounded.WifiOff, NexTVLiveRed, "OFFLINE")
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(NexTVSurface)
            .border(width = 1.dp, color = NexTVBorder, shape = RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(14.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = NexTVTextSecondary,
            maxLines = 1,
        )
    }
}

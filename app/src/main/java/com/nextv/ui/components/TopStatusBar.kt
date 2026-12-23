package com.nextv.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nextv.core.model.DebridStatus
import com.nextv.core.model.IptvStatus
import com.nextv.core.model.NetworkTransport
import com.nextv.core.model.SystemStatus
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVConnectedGreen
import com.nextv.ui.theme.NexTVLiveRed
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ClockFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

/**
 * Refined hairline-separated uppercase status bar rendered directly above full-bleed artwork.
 */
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
            delay(5_000L)
        }
    }

    val (debridLabel, debridDotColor) = when (status.debridStatus) {
        DebridStatus.OFFLINE -> "REAL-DEBRID • OFFLINE" to NexTVLiveRed
        DebridStatus.CHECKING -> "REAL-DEBRID • CHECKING" to NexTVAmber
        DebridStatus.KEY_SAVED -> "REAL-DEBRID • SAVED" to NexTVAmber
        DebridStatus.PREMIUM_ONLINE -> "REAL-DEBRID • ACTIVE" to NexTVConnectedGreen
        DebridStatus.FREE_ONLINE -> "REAL-DEBRID • FREE" to NexTVAmber
        DebridStatus.AUTH_ERROR -> "REAL-DEBRID • ERROR" to NexTVLiveRed
    }

    val iptvReadout = when (status.iptvStatus) {
        IptvStatus.NOT_CONFIGURED -> null
        IptvStatus.READY_TO_SYNC -> "IPTV • READY" to NexTVAmber
        IptvStatus.SYNCING -> "IPTV • SYNCING" to NexTVAmber
        IptvStatus.CONNECTED -> "IPTV • ${status.iptvChannelCount} CH" to NexTVConnectedGreen
        IptvStatus.SYNC_ERROR -> "IPTV • ERROR" to NexTVLiveRed
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .padding(start = 84.dp, end = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        NexTVBrandEmblem()

        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (iptvReadout != null) {
                StatusTextItem(
                    text = iptvReadout.first,
                    dotColor = iptvReadout.second,
                )
                StatusHairlineDivider()
            }

            StatusTextItem(
                text = debridLabel,
                dotColor = debridDotColor,
            )

            if (status.activeAddonCount > 0) {
                StatusHairlineDivider()
                StatusTextItem(
                    text = "STREMIO • ${status.activeAddonCount} ACTIVE",
                    dotColor = Color.White.copy(alpha = 0.65f),
                )
            }

            StatusHairlineDivider()
            NetworkGlyph(transport = status.networkTransport)
            StatusHairlineDivider()

            Text(
                text = formattedClock,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 11.sp,
                    letterSpacing = 0.6.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = Color.White.copy(alpha = 0.88f),
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun NexTVBrandEmblem() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Canvas(modifier = Modifier.size(20.dp)) {
            val strokePx = 2.4.dp.toPx()
            drawArc(
                color = Color.White,
                startAngle = -55f,
                sweepAngle = 155f,
                useCenter = false,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            drawArc(
                color = Color.White.copy(alpha = 0.78f),
                startAngle = 125f,
                sweepAngle = 155f,
                useCenter = false,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }
        Text(
            text = "NexTV",
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.2.sp,
            ),
            color = Color.White,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun StatusTextItem(
    text: String,
    dotColor: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 10.sp,
                letterSpacing = 0.7.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = Color.White.copy(alpha = 0.78f),
            maxLines = 1,
        )
    }
}

@Composable
private fun StatusHairlineDivider() {
    Box(
        modifier = Modifier
            .padding(horizontal = 10.dp)
            .width(1.dp)
            .height(11.dp)
            .background(Color.White.copy(alpha = 0.18f)),
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun NetworkGlyph(transport: NetworkTransport) {
    val (icon, tint, label) = when (transport) {
        NetworkTransport.WIFI -> Triple(Icons.Rounded.Wifi, Color.White.copy(alpha = 0.80f), "Wi-Fi Connected")
        NetworkTransport.ETHERNET -> Triple(Icons.Rounded.SettingsEthernet, Color.White.copy(alpha = 0.80f), "Ethernet Connected")
        NetworkTransport.OFFLINE -> Triple(Icons.Rounded.WifiOff, NexTVLiveRed, "Offline")
    }

    Icon(
        imageVector = icon,
        contentDescription = label,
        tint = tint,
        modifier = Modifier.size(14.dp),
    )
}

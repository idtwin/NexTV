package com.nextv.ui.components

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nextv.core.model.DebridStatus
import com.nextv.core.model.IptvStatus
import com.nextv.core.model.NetworkTransport
import com.nextv.core.model.SystemStatus
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ClockFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

/**
 * Pure layout rules guaranteeing browse headers reserve enough trailing clearance
 * for the top-right clock and any active error / amber `Update vX.Y.Z` indicator.
 */
object TopStatusBarLayout {
    val DEFAULT_END_CLEARANCE_DP: Dp = 96.dp
    val EXTRA_BADGE_END_CLEARANCE_DP: Dp = 208.dp

    fun resolveErrorLabel(status: SystemStatus): String? = when {
        status.networkTransport == NetworkTransport.OFFLINE -> "Offline"
        status.iptvStatus == IptvStatus.SYNC_ERROR -> "IPTV Error"
        status.debridStatus == DebridStatus.AUTH_ERROR -> "Debrid Error"
        else -> null
    }

    fun endClearanceDp(
        status: SystemStatus,
        updateVersionLabel: String?,
    ): Dp {
        val hasBadge = resolveErrorLabel(status) != null || !updateVersionLabel.isNullOrBlank()
        return if (hasBadge) EXTRA_BADGE_END_CLEARANCE_DP else DEFAULT_END_CLEARANCE_DP
    }

    fun headerEndPaddingDp(
        clearanceDp: Dp,
        parentEndPaddingDp: Dp = 20.dp,
        minPaddingDp: Dp = 88.dp,
    ): Dp = (clearanceDp - parentEndPaddingDp).coerceAtLeast(minPaddingDp)
}

val LocalTopStatusBarEndClearance = compositionLocalOf { TopStatusBarLayout.DEFAULT_END_CLEARANCE_DP }

/**
 * Whisper-quiet top-right clock header matching Vigil's editorial Apple TV craft.
 * Only surfaces a subtle single warning dot/label when an active service enters a true error state.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TopStatusBar(
    status: SystemStatus,
    updateVersionLabel: String? = null,
    modifier: Modifier = Modifier,
) {
    var formattedClock by remember { mutableStateOf(LocalTime.now().format(ClockFormatter)) }

    LaunchedEffect(Unit) {
        while (true) {
            formattedClock = LocalTime.now().format(ClockFormatter)
            delay(5_000L)
        }
    }

    val errorLabel = TopStatusBarLayout.resolveErrorLabel(status)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(32.dp)
            .padding(end = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
    ) {
        if (errorLabel != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFEF6C66)),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = errorLabel,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 0.2.sp,
                    ),
                    color = Color(0xB3FFFFFF),
                    maxLines = 1,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
        } else if (!updateVersionLabel.isNullOrBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFE5A93C)),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Update v$updateVersionLabel",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 0.2.sp,
                    ),
                    color = Color(0xCCE5A93C),
                    maxLines = 1,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
        }

        Text(
            text = formattedClock,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.2.sp,
            ),
            color = Color(0x99FFFFFF),
            maxLines = 1,
        )
    }
}

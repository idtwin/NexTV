package com.nextv.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.R
import com.nextv.core.pairing.PairingServerState
import com.nextv.core.pairing.PairingSession
import com.nextv.ui.components.QrCodeCanvas
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVBackground
import com.nextv.ui.theme.NexTVConnectedGreen
import com.nextv.ui.theme.NexTVTextPrimary
import com.nextv.ui.theme.NexTVTextSecondary

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PairingDialog(
    pairingState: PairingServerState,
    title: String = "Pair via Phone",
    onDismiss: () -> Unit,
) {
    val closeFocusRequester = remember { FocusRequester() }

    DisposableEffect(Unit) {
        onDispose { onDismiss() }
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { closeFocusRequester.requestFocus() }
    }

    val session: PairingSession? = when (pairingState) {
        is PairingServerState.WaitingForPhone -> pairingState.session
        is PairingServerState.Received -> pairingState.session
        PairingServerState.Idle -> null
    }
    val waiting = pairingState as? PairingServerState.WaitingForPhone
    val received = pairingState as? PairingServerState.Received
    val isReceived = received != null

    val glassCardFill = Color(0xFF121418)
    val glassBorder = Color(0x1FFFFFFF)
    val glassWellFill = Color(0xFF08090C)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .width(740.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(glassCardFill)
                .border(1.25.dp, glassBorder, RoundedCornerShape(20.dp))
                .padding(24.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (session != null) {
                        QrCodeCanvas(
                            content = session.url,
                            modifier = Modifier.size(204.dp),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(204.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(glassWellFill)
                                .border(1.dp, glassBorder, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Starting...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = NexTVTextSecondary,
                            )
                        }
                    }
                    Text(
                        text = "Scan with Phone Camera",
                        style = MaterialTheme.typography.labelSmall,
                        color = NexTVTextSecondary,
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.vigil_emblem),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "VIGIL COMPANION",
                            style = MaterialTheme.typography.labelSmall.copy(
                                letterSpacing = 1.8.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = NexTVAmber,
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = NexTVTextPrimary,
                    )
                    Text(
                        text = "Open the address below in a laptop or desktop browser on the same Wi-Fi, or scan the QR code with your phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NexTVTextSecondary,
                    )

                    if (session != null) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(glassWellFill)
                                .border(1.dp, glassBorder, RoundedCornerShape(12.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "COMPUTER / LAPTOP ADDRESS",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = NexTVTextSecondary,
                                )
                                Text(
                                    text = session.baseUrl,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = NexTVTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(glassBorder),
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "6-CHAR PIN",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = NexTVTextSecondary,
                                )
                                Text(
                                    text = session.pin,
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 6.sp,
                                    ),
                                    color = NexTVAmber,
                                )
                            }
                        }
                    }

                    val hasLiveChanges = waiting != null && waiting.changeCount > 0
                    val statusColor = when {
                        isReceived || hasLiveChanges -> NexTVConnectedGreen
                        else -> NexTVAmber
                    }
                    val statusText = when {
                        received != null -> received.summary ?: "Settings received!"
                        hasLiveChanges -> {
                            val eventLabel = waiting.lastEvent?.takeIf { it.isNotBlank() } ?: "Update received"
                            "$eventLabel (${waiting.changeCount} synced)"
                        }
                        else -> "Waiting for computer or phone..."
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(statusColor.copy(alpha = 0.14f))
                            .border(1.dp, statusColor.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = statusColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    val btnShape = RoundedCornerShape(999.dp)
                    Surface(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .focusRequester(closeFocusRequester),
                        shape = ClickableSurfaceDefaults.shape(shape = btnShape),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color.White.copy(alpha = 0.14f),
                            contentColor = NexTVTextPrimary,
                            focusedContainerColor = Color.White,
                            focusedContentColor = NexTVBackground,
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(border = BorderStroke(1.dp, glassBorder), shape = btnShape),
                            focusedBorder = Border(border = BorderStroke(2.dp, Color.White), shape = btnShape),
                        ),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (isReceived || hasLiveChanges) "Done" else "Close",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }
                }
            }
        }
    }
}

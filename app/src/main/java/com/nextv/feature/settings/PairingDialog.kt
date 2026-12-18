package com.nextv.feature.settings

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.core.pairing.PairingServerState
import com.nextv.core.pairing.PairingSession
import com.nextv.ui.components.QrCodeCanvas
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVBackground
import com.nextv.ui.theme.NexTVBorder
import com.nextv.ui.theme.NexTVConnectedGreen
import com.nextv.ui.theme.NexTVFocusRing
import com.nextv.ui.theme.NexTVSurface
import com.nextv.ui.theme.NexTVSurfaceElevated
import com.nextv.ui.theme.NexTVTextPrimary
import com.nextv.ui.theme.NexTVTextSecondary

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PairingDialog(
    pairingState: PairingServerState,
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
    val isReceived = pairingState is PairingServerState.Received

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .width(680.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(NexTVSurface)
                .border(1.5.dp, NexTVBorder, RoundedCornerShape(16.dp))
                .padding(24.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                if (session != null) {
                    QrCodeCanvas(
                        content = session.url,
                        modifier = Modifier.size(216.dp),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(216.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(NexTVBackground)
                            .border(1.dp, NexTVBorder, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Starting...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = NexTVTextSecondary,
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Pair via Phone",
                        style = MaterialTheme.typography.headlineSmall,
                        color = NexTVTextPrimary,
                    )
                    Text(
                        text = "Scan the QR code with your phone camera or open the local URL below while connected to the same Wi-Fi/LAN.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NexTVTextSecondary,
                    )

                    if (session != null) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(NexTVBackground)
                                .border(1.dp, NexTVBorder, RoundedCornerShape(10.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = session.url,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                color = NexTVTextPrimary,
                            )
                            Text(
                                text = "One-Time PIN: ${session.pin}",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = NexTVAmber,
                            )
                        }
                    }

                    val statusColor = if (isReceived) NexTVConnectedGreen else NexTVAmber
                    val statusText = if (isReceived) "Settings received!" else "Waiting for phone..."

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(statusColor.copy(alpha = 0.14f))
                            .border(1.dp, statusColor.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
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
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    val btnShape = RoundedCornerShape(10.dp)
                    Surface(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .focusRequester(closeFocusRequester),
                        shape = ClickableSurfaceDefaults.shape(shape = btnShape),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = NexTVSurfaceElevated,
                            contentColor = NexTVTextPrimary,
                            focusedContainerColor = NexTVAmber,
                            focusedContentColor = NexTVBackground,
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(border = BorderStroke(1.dp, NexTVBorder), shape = btnShape),
                            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = btnShape),
                        ),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (isReceived) "Done" else "Close",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }
                }
            }
        }
    }
}

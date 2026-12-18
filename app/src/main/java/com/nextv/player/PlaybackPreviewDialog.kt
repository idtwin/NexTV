package com.nextv.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVBackground
import com.nextv.ui.theme.NexTVBorder
import com.nextv.ui.theme.NexTVFocusRing
import com.nextv.ui.theme.NexTVLiveRed
import com.nextv.ui.theme.NexTVSurface
import com.nextv.ui.theme.NexTVSurfaceElevated
import com.nextv.ui.theme.NexTVTextPrimary
import com.nextv.ui.theme.NexTVTextSecondary

/**
 * Lightweight Phase 5A playback handoff overlay replaced directly by Media3 in Phase 6.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PlaybackPreviewDialog(
    request: PlaybackRequest,
    onDismiss: () -> Unit,
) {
    val closeFocusRequester = remember { FocusRequester() }

    LaunchedEffect(request) {
        withFrameNanos { }
        runCatching { closeFocusRequester.requestFocus() }
    }

    val isLive = request is PlaybackRequest.LiveChannel
    val pillLabel = if (isLive) "LIVE TV PREVIEW" else "ON-DEMAND PREVIEW"
    val pillColor = if (isLive) NexTVLiveRed else NexTVAmber
    val title = when (request) {
        is PlaybackRequest.LiveChannel -> request.channelName
        is PlaybackRequest.VodStream -> request.title
    }
    val secondaryContext = when (request) {
        is PlaybackRequest.LiveChannel ->
            request.currentProgramTitle?.takeIf { it.isNotBlank() } ?: "Live IPTV channel ready for playback"
        is PlaybackRequest.VodStream -> if (request.resumePositionMs > 0L) {
            "Resume at ${formatDurationMs(request.resumePositionMs)}"
        } else {
            "On-demand title ready for Phase 5B/6 resolution"
        }
    }
    val artworkUrl = when (request) {
        is PlaybackRequest.LiveChannel -> request.logoUrl
        is PlaybackRequest.VodStream -> request.backdropUrl ?: request.posterUrl
    }
    val streamUrl = request.targetStreamUrl()
    val formatLabel = inferStreamFormat(streamUrl)
    val maskedTarget = request.maskedTargetSummary()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .width(620.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(NexTVSurface)
                .border(1.dp, NexTVBorder, RoundedCornerShape(16.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(pillColor.copy(alpha = 0.2f))
                        .border(1.dp, pillColor.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = pillLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = pillColor,
                    )
                }
                Text(
                    text = "Playback Preview",
                    style = MaterialTheme.typography.titleLarge,
                    color = NexTVTextPrimary,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(NexTVBackground)
                    .border(1.dp, NexTVBorder, RoundedCornerShape(12.dp))
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NexTVAsyncImage(
                    url = artworkUrl,
                    contentDescription = title,
                    fallbackIcon = if (isLive) Icons.Rounded.LiveTv else Icons.Rounded.Movie,
                    fallbackLabel = title,
                    modifier = Modifier
                        .size(width = if (isLive) 72.dp else 96.dp, height = 64.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = NexTVTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = secondaryContext,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NexTVTextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(NexTVBackground)
                    .border(1.dp, NexTVBorder, RoundedCornerShape(10.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Detected Format",
                        style = MaterialTheme.typography.labelMedium,
                        color = NexTVTextSecondary,
                    )
                    Text(
                        text = formatLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = NexTVAmber,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Target Stream",
                        style = MaterialTheme.typography.labelMedium,
                        color = NexTVTextSecondary,
                    )
                    Text(
                        text = maskedTarget,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NexTVTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Text(
                text = "Full-screen Media3 ExoPlayer (Compose Material3 controls + FFmpeg/HLS/TS playback) will replace this stub in Phase 6.",
                style = MaterialTheme.typography.bodyMedium,
                color = NexTVTextSecondary,
            )

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                val buttonShape = RoundedCornerShape(8.dp)
                Surface(
                    onClick = onDismiss,
                    modifier = Modifier
                        .height(40.dp)
                        .focusRequester(closeFocusRequester),
                    shape = ClickableSurfaceDefaults.shape(shape = buttonShape),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = NexTVSurfaceElevated,
                        contentColor = NexTVTextPrimary,
                        focusedContainerColor = NexTVAmber,
                        focusedContentColor = NexTVBackground,
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(border = BorderStroke(1.dp, NexTVBorder), shape = buttonShape),
                        focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = buttonShape),
                    ),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Close",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

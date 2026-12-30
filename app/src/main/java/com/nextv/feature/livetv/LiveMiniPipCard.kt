package com.nextv.feature.livetv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.ContentFrame
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.player.LivePiPState
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.appleTvFocusBloom

private val PipAmberAccent = Color(0xFFE5A93C)
private val PipObsidianDark = Color(0xFF090A0D)

/**
 * Compact button-free left-anchored mini PiP preview strip rendered cleanly below
 * [ObsidianBrowseHeaderBar] on `LiveTvScreen` when returning from fullscreen live playback.
 * Pressing OK on the 16:9 preview surface (or re-selecting the active channel row) re-expands
 * via the shared safe fullscreen expansion path without re-buffering.
 * Playback stops automatically when tuning a different channel, leaving Live TV / TV Guide,
 * starting VOD, or hiding the active channel.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LiveMiniPipStrip(
    pipState: LivePiPState,
    player: ExoPlayer?,
    previewRequester: FocusRequester,
    leftRequester: FocusRequester?,
    upRequester: FocusRequester,
    downRequester: FocusRequester?,
    onExpandFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
    channelNumber: Int? = null,
) {
    val containerShape = RoundedCornerShape(12.dp)
    val videoShape = RoundedCornerShape(10.dp)
    var isVideoFocused by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(149.dp)
            .clip(containerShape)
            .background(
                Brush.horizontalGradient(
                    0.0f to Color(0xD417191F),
                    0.55f to Color(0xCC14161B),
                    1.0f to Color(0xC4111217),
                ),
            )
            .border(
                1.dp,
                Color.White.copy(alpha = 0.09f),
                containerShape,
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            onClick = onExpandFullscreen,
            modifier = Modifier
                .width(240.dp)
                .height(135.dp)
                .focusRequester(previewRequester)
                .appleTvFocusBloom(
                    isFocused = isVideoFocused,
                    cornerRadius = 10.dp,
                    focusedScale = 1.025f,
                    maxAlpha = 0.24f,
                    spread = 7.dp,
                )
                .focusProperties {
                    if (leftRequester != null) left = leftRequester
                    right = FocusRequester.Cancel
                    up = upRequester
                    if (downRequester != null) down = downRequester
                }
                .onFocusChanged { isVideoFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = videoShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Black,
                contentColor = Color.White,
                focusedContainerColor = Color.Black,
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(1.dp, PipAmberAccent.copy(alpha = 0.65f)),
                    shape = videoShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = videoShape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (player != null) {
                    ContentFrame(
                        player = player,
                        modifier = Modifier
                            .fillMaxSize()
                            .focusProperties { canFocus = false },
                        contentScale = ContentScale.Fit,
                        keepContentOnReset = false,
                        shutter = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black),
                            )
                        },
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black),
                    )
                }

                if (pipState.isBuffering) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(22.dp),
                        strokeWidth = 2.dp,
                        color = PipAmberAccent,
                    )
                }

                // Compact amber LIVE pill in top-left of the video frame
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(PipAmberAccent)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "LIVE",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                        ),
                        color = PipObsidianDark,
                        maxLines = 1,
                    )
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(PipAmberAccent),
                )
                Text(
                    text = "LIVE PREVIEW",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        letterSpacing = 1.1.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color(0xBDF2F4F7),
                    maxLines = 1,
                )
                if (channelNumber != null && channelNumber > 0) {
                    Text(
                        text = "%03d".format(channelNumber),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = PipAmberAccent,
                        maxLines = 1,
                    )
                }
            }
            Text(
                text = pipState.channelName,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = Color(0xFFF2F4F7),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!pipState.currentProgramTitle.isNullOrBlank()) {
                Text(
                    text = pipState.currentProgramTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinematicGlass.MutedMeta,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "Press OK to return to fullscreen",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0x7AF2F4F7),
                maxLines = 1,
            )
        }
    }
}

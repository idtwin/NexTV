package com.nextv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.appleTvFocusBloom

private val LandscapeCardScrim = Brush.verticalGradient(
    0.0f to Color.Transparent,
    0.42f to Color(0x4D08090C),
    0.78f to Color(0xCC08090C),
    1.0f to Color(0xF008090C),
)

/**
 * Ashen Horizon–styled 16:9 landscape Continue Watching card (`280.dp × 158.dp`, `10.dp` radius)
 * with TMDB Clearlogo overlay, bottom warm-amber (`#E5A93C`) progress bar, 16.5 focus bloom,
 * and a muted caption directly below.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ContinueWatchingLandscapeCard(
    title: String,
    caption: String,
    backdropUrl: String?,
    clearLogoUrl: String?,
    progressFraction: Float,
    newEpisodeCount: Int = 0,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onQuickActions: (() -> Unit)? = null,
) {
    var isFocused by remember { mutableStateOf(false) }
    var logoFailed by remember(clearLogoUrl) { mutableStateOf(false) }
    val cleanBackdrop = backdropUrl?.trim()?.takeIf { it.isNotEmpty() }
    val clampedProgress = progressFraction.coerceIn(0.02f, 1f)

    Column(
        modifier = Modifier.width(280.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            onClick = onClick,
            modifier = modifier
                .size(width = 280.dp, height = 158.dp)
                .appleTvFocusBloom(
                    isFocused = isFocused,
                    cornerRadius = 10.dp,
                    focusedScale = 1.04f,
                    maxAlpha = 0.24f,
                    spread = 10.dp,
                )
                .tvLongPressAndMenu(
                    enabled = onQuickActions != null,
                    onTrigger = { onQuickActions?.invoke() },
                )
                .onFocusChanged { isFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = CinematicGlass.CardShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = CinematicGlass.GlassSurfaceCard,
                contentColor = Color.White,
                focusedContainerColor = CinematicGlass.GlassSurfaceCardFocused,
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                    ),
                    shape = CinematicGlass.CardShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = CinematicGlass.CardShape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CinematicGlass.AmbientObsidianBackdrop),
            ) {
                if (cleanBackdrop != null) {
                    AsyncImage(
                        model = cleanBackdrop,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.Medium,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Bottom obsidian scrim ensuring Clearlogo & typography stay crisp
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(LandscapeCardScrim),
                )

                if (newEpisodeCount > 0) {
                    NewEpisodesCornerBadge(
                        count = newEpisodeCount,
                        expanded = false,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                    )
                }

                // Bottom-left TMDB Clearlogo PNG or crisp uppercase title fallback
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    contentAlignment = Alignment.BottomStart,
                ) {
                    val logoRequest = rememberClearLogoImageRequest(clearLogoUrl)
                    if (logoRequest != null && !logoFailed) {
                        AsyncImage(
                            model = logoRequest,
                            contentDescription = title,
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.Medium,
                            alignment = Alignment.BottomStart,
                            onError = { logoFailed = true },
                            modifier = Modifier
                                .heightIn(max = 32.dp)
                                .widthIn(max = 190.dp),
                        )
                    } else {
                        Text(
                            text = title.uppercase(),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = 15.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp,
                            ),
                            color = Color(0xFFF2F4F7),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 220.dp),
                        )
                    }
                }

                // Slim 3.dp warm-amber progress bar pinned along the bottom edge
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color(0x33FFFFFF)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(clampedProgress)
                            .fillMaxHeight()
                            .background(ObsidianSettingsTokens.SwitchAmber),
                    )
                }
            }
        }

        // Unboxed muted caption directly beneath the 16:9 card
        Text(
            text = caption,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = if (isFocused) Color(0xFFD5DAE2) else CinematicGlass.MutedMeta,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

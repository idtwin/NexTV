package com.nextv.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nextv.ui.components.VigilEmblemImage
import com.nextv.ui.components.rememberHdBackdropImageRequest
import com.nextv.ui.theme.NexTVAmber

enum class CurtainLoadStage(val label: String) {
    FINDING_BEST_SOURCE("Finding streams…"),
    FETCHING_STREAM("Finding streams…"),
    CONNECTING_DEBRID("Resolving link…"),
    CONNECTING("Connecting…"),
    PREPARING_VIDEO("Connecting…"),
    BUFFERING_VIDEO("Buffering video…"),
    TUNING_CHANNEL("Tuning live channel…"),
}

/**
 * Unique NexTV "Cinema Curtain" loading screen shown during initial VOD/Live tune-in.
 * Uses a slow Ken Burns backdrop, obsidian radial vignette, centered TMDB Clearlogo PNG
 * (or wide-tracked editorial display typography fallback), diagonal projector light-sweep
 * shimmer, and a razor-thin translucent progress rail.
 */
@Composable
fun NexTVCinemaCurtain(
    visible: Boolean,
    title: String,
    subtitle: String?,
    backdropUrl: String?,
    clearLogoUrl: String?,
    stage: CurtainLoadStage,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = EnterTransition.None,
        exit = fadeOut(animationSpec = tween(420)),
        modifier = modifier.fillMaxSize(),
    ) {
        val infiniteTransition = rememberInfiniteTransition(label = "cinemaCurtain")

        val kenBurnsScale by infiniteTransition.animateFloat(
            initialValue = 1.0f,
            targetValue = 1.075f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 14_000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "kenBurnsScale",
        )
        val kenBurnsDriftX by infiniteTransition.animateFloat(
            initialValue = -18f,
            targetValue = 18f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 16_000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "kenBurnsDriftX",
        )
        val shimmerProgress by infiniteTransition.animateFloat(
            initialValue = -0.35f,
            targetValue = 1.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3_200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "projectorShimmer",
        )
        val railPulse by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1_650, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "railPulse",
        )
        val railSecondaryPulse by infiniteTransition.animateFloat(
            initialValue = -0.55f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2_250, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "railSecondaryPulse",
        )

        val context = LocalContext.current
        var logoLoadFailed by remember(clearLogoUrl) { mutableStateOf(false) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF08090C)),
        ) {
            val backdropRequest = rememberHdBackdropImageRequest(backdropUrl)
            if (backdropRequest != null) {
                AsyncImage(
                    model = backdropRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = kenBurnsScale
                            scaleY = kenBurnsScale
                            translationX = kenBurnsDriftX
                            alpha = 0.42f
                        },
                )
            }

            // Deep obsidian radial + vertical vignette
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF08090C).copy(alpha = 0.36f),
                                Color(0xFF08090C).copy(alpha = 0.78f),
                                Color(0xFF050608).copy(alpha = 0.96f),
                            ),
                            radius = 1_250f,
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color(0xCC050608),
                            0.45f to Color.Transparent,
                            1.0f to Color(0xEE050608),
                        ),
                    ),
            )

            // Centerpiece title / clearlogo with diagonal projector light sweep
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 84.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(min = 220.dp, max = 560.dp)
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            drawContent()
                            val width = size.width.coerceAtLeast(1f)
                            val height = size.height.coerceAtLeast(1f)
                            val bandStartX = width * shimmerProgress
                            val brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.30f),
                                    Color(0xFFFFE6B3).copy(alpha = 0.42f),
                                    Color.Transparent,
                                ),
                                start = Offset(bandStartX - width * 0.24f, 0f),
                                end = Offset(bandStartX + width * 0.24f, height),
                            )
                            drawRect(brush = brush, blendMode = BlendMode.SrcAtop)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (!clearLogoUrl.isNullOrBlank() && !logoLoadFailed) {
                        val logoRequest = remember(clearLogoUrl) {
                            ImageRequest.Builder(context)
                                .data(clearLogoUrl)
                                .crossfade(false)
                                .build()
                        }
                        AsyncImage(
                            model = logoRequest,
                            contentDescription = title,
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.High,
                            onError = { logoLoadFailed = true },
                            modifier = Modifier
                                .height(112.dp)
                                .widthIn(max = 520.dp),
                        )
                    } else {
                        Text(
                            text = title.uppercase(),
                            style = MaterialTheme.typography.displaySmall.copy(
                                letterSpacing = 4.5.sp,
                                fontWeight = FontWeight.Light,
                            ),
                            color = Color.White.copy(alpha = 0.94f),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                    Text(
                        text = sub.uppercase(),
                        style = MaterialTheme.typography.titleSmall.copy(
                            letterSpacing = 2.2.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = Color.White.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Indeterminate smooth obsidian shimmer rail (never pauses at a misleading percentage)
                Box(
                    modifier = Modifier
                        .width(280.dp)
                        .height(3.dp)
                        .clip(CinematicGlassTokens.PillShape)
                        .background(Color.White.copy(alpha = 0.14f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.28f)
                            .fillMaxHeight()
                            .graphicsLayer {
                                translationX = (railSecondaryPulse * 1.45f) * 280.dp.toPx()
                            }
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.White.copy(alpha = 0.34f),
                                        Color.Transparent,
                                    ),
                                ),
                            ),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.36f)
                            .fillMaxHeight()
                            .graphicsLayer {
                                translationX = (railPulse * 1.45f - 0.36f) * 280.dp.toPx()
                            }
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        NexTVAmber.copy(alpha = 0.88f),
                                        Color.White.copy(alpha = 0.96f),
                                        NexTVAmber.copy(alpha = 0.48f),
                                        Color.Transparent,
                                    ),
                                ),
                            ),
                    )
                }

                Text(
                    text = stage.label.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 2.0.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White.copy(alpha = 0.56f),
                    maxLines = 1,
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 26.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VigilEmblemImage(
                    alpha = 0.72f,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = "VIGIL",
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 2.6.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = Color.White.copy(alpha = 0.42f),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Compact, unobtrusive frosted circular ring shown in the top-right corner during
 * transient mid-playback rebuffering so the picture is never obscured.
 */
@Composable
internal fun CompactRebufferIndicator(
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(CinematicGlassTokens.GlassPanelBackdropSoft)
            .border(1.dp, CinematicGlassTokens.GlassBorder, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(20.dp),
            strokeWidth = 2.dp,
            color = Color.White,
        )
    }
}

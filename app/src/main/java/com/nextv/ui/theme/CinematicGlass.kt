package com.nextv.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.ui.components.NewEpisodesCornerBadge
import com.nextv.ui.components.WatchedCornerBadge
import com.nextv.ui.components.rememberPosterThumbnailImageRequest
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import kotlin.math.pow

/**
 * Shared Cinematic Glass design tokens and TV-focusable primitives for NexTV navigation,
 * hero spotlights, poster cards, and filter drawers.
 */
object CinematicGlass {
    val ObsidianGround = Color(0xFF08090C)
    val RailFillCollapsed = Color(0xD6101216)
    val RailFillExpanded = Color(0xEB101216)
    val TopPillFill = Color(0xCC121418)
    val PrimaryCtaFill = Color(0xFFEDF0F5)
    val PrimaryCtaFocusedFill = Color.White
    val GlassButtonFill = Color(0xCC0D1015)
    val GlassButtonSelectedFill = Color(0xCC222630)
    val GlassButtonFocusedFill = Color(0x36FFFFFF)
    val GlassPillFill = Color(0x18FFFFFF)
    val GlassPillSelected = Color(0x24FFFFFF)
    val GlassPillFocused = Color(0x2EFFFFFF)
    val GlassBorder = Color(0x1FFFFFFF)
    val GlassBorderButton = Color(0x26FFFFFF)
    val GlassBorderStrong = Color(0x38FFFFFF)
    val GlassDrawerFill = Color(0xF5101216)
    val GlassSurfaceCard = Color(0xB3101216)
    val GlassSurfaceCardFocused = Color(0xE01B1E24)
    val MutedMeta = Color(0xFF8E94A0)

    /** Strictly non-overshooting ease-out curve shared across all focus, rail, and shelf motion. */
    val SmoothDecelEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    val GlassGlowPrimary = Color.White.copy(alpha = 0.28f)
    val GlassGlowSecondary = Color.White.copy(alpha = 0.22f)

    val TopLitGlassBorderBrush: Brush = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.07f), Color.White.copy(alpha = 0.04f)),
    )
    val TopLitGlassBorderStrongBrush: Brush = Brush.verticalGradient(
        listOf(Color(0x52FFFFFF), Color(0x22FFFFFF), Color(0x12FFFFFF)),
    )
    val TopLitGlassStrokeWidth: Dp = 0.85.dp
    val PillBorderWidth: Dp = 1.dp
    val FocusRimWidth: Dp = 1.5.dp

    val PillShape: Shape = CircleShape
    val ButtonShape: Shape = RoundedCornerShape(10.dp)
    val DialogShape: Shape = RoundedCornerShape(14.dp)
    val CardShape: Shape = RoundedCornerShape(10.dp)
    val PosterShape: Shape = RoundedCornerShape(10.dp)
    val DrawerShape: Shape = RoundedCornerShape(22.dp)
    val BadgeShape: Shape = RoundedCornerShape(5.dp)

    val HeroScrimHorizontal: Brush = Brush.horizontalGradient(
        0.0f to Color(0xF208090C),
        0.36f to Color(0xCC08090C),
        0.65f to Color(0x5208090C),
        1.0f to Color.Transparent,
    )

    val HeroScrimVertical: Brush = Brush.verticalGradient(
        0.0f to Color(0x9908090C),
        0.16f to Color.Transparent,
        0.56f to Color(0x6608090C),
        0.78f to Color(0xF208090C),
        1.0f to Color(0xFF08090C),
    )

    val AmbientObsidianBackdrop: Brush = Brush.verticalGradient(
        0.0f to Color(0xFF14161B),
        0.42f to Color(0xFF0D0F13),
        1.0f to Color(0xFF08090C),
    )

    val RailSheen: Brush = Brush.verticalGradient(
        0.0f to Color.White.copy(alpha = 0.08f),
        0.24f to Color.White.copy(alpha = 0.02f),
        1.0f to Color.Transparent,
    )

    val PosterBottomScrim: Brush = Brush.verticalGradient(
        0.0f to Color.Transparent,
        0.5f to Color.Black.copy(alpha = 0.45f),
        1.0f to Color.Black.copy(alpha = 0.88f),
    )
}

/**
 * Reusable Apple TV focus physics and diffused ambient outer bloom.
 * Uses multi-pass expanded rounded rects in drawBehind to remain artifact-free
 * across all Android TV GPUs and emulator software renderers.
 */
fun Modifier.appleTvFocusBloom(
    isFocused: Boolean,
    cornerRadius: Dp = 10.dp,
    focusedScale: Float = 1.03f,
    glowColor: Color = Color.White,
    maxAlpha: Float = 0.22f,
    spread: Dp = 9.dp,
    ambientUnfocusedAlpha: Float = 0f,
    durationMillis: Int = 150,
): Modifier = composed {
    val animSpec = remember(durationMillis) {
        tween<Float>(durationMillis = durationMillis, easing = CinematicGlass.SmoothDecelEasing)
    }
    val useScale = focusedScale != 1.0f
    val scaleState = animateFloatAsState(
        targetValue = if (isFocused && useScale) focusedScale else 1f,
        animationSpec = animSpec,
        label = "appleTvFocusScale",
    )
    val glowFactorState = animateFloatAsState(
        targetValue = if (isFocused) 1f else 0f,
        animationSpec = animSpec,
        label = "appleTvFocusGlow",
    )

    val scaledModifier = if (useScale) {
        this.graphicsLayer {
            val s = scaleState.value
            scaleX = s
            scaleY = s
            clip = false
        }
    } else {
        this
    }
    scaledModifier
        .drawBehind {
            val effectiveAlpha = ambientUnfocusedAlpha + (maxAlpha - ambientUnfocusedAlpha) * glowFactorState.value
            if (effectiveAlpha <= 0.004f) return@drawBehind
            val baseCornerPx = cornerRadius.toPx()
            val spreadPx = spread.toPx()
            val passes = 5
            for (step in passes downTo 1) {
                val t = step.toFloat() / passes.toFloat()
                val expansion = spreadPx * t
                val layerAlpha = (effectiveAlpha * (1f - t).coerceAtLeast(0.05f).pow(1.8f) * 0.42f)
                    .coerceIn(0f, 1f)
                drawRoundRect(
                    color = glowColor.copy(alpha = layerAlpha),
                    topLeft = Offset(-expansion, -expansion),
                    size = Size(size.width + expansion * 2f, size.height + expansion * 2f),
                    cornerRadius = CornerRadius(baseCornerPx + expansion, baseCornerPx + expansion),
                )
            }
        }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun CinematicPrimaryPillButton(
    label: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 39.dp,
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = modifier
            .appleTvFocusBloom(
                isFocused = isFocused,
                cornerRadius = 10.dp,
                focusedScale = 1.0f,
                maxAlpha = 0.28f,
                spread = 10.dp,
            )
            .height(height)
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = CinematicGlass.ButtonShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = CinematicGlass.PrimaryCtaFill,
            contentColor = CinematicGlass.ObsidianGround,
            focusedContainerColor = CinematicGlass.PrimaryCtaFocusedFill,
            focusedContentColor = CinematicGlass.ObsidianGround,
            pressedContainerColor = Color(0xE6F5F7FA),
            pressedContentColor = CinematicGlass.ObsidianGround,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    CinematicGlass.PillBorderWidth,
                    Color.White.copy(alpha = 0.65f),
                ),
                shape = CinematicGlass.ButtonShape,
            ),
            focusedBorder = Border(
                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                shape = CinematicGlass.ButtonShape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = if (icon != null) 16.dp else 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.5.sp,
                    letterSpacing = 0.1.sp,
                ),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun CinematicGlassPillButton(
    label: String,
    leadingIcon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingIcon: ImageVector? = null,
    badgeText: String? = null,
    isSelected: Boolean = false,
    height: Dp = 39.dp,
) {
    var isFocused by remember { mutableStateOf(false) }
    val containerColor = if (isSelected) {
        CinematicGlass.GlassButtonSelectedFill
    } else {
        CinematicGlass.GlassButtonFill
    }
    val unfocusedBorderBrush = if (isSelected) {
        CinematicGlass.TopLitGlassBorderStrongBrush
    } else {
        CinematicGlass.TopLitGlassBorderBrush
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .appleTvFocusBloom(
                isFocused = isFocused,
                cornerRadius = 10.dp,
                focusedScale = 1.0f,
                maxAlpha = 0.24f,
                spread = 9.dp,
            )
            .height(height)
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = CinematicGlass.ButtonShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = containerColor,
            contentColor = Color(0xFFF2F4F7),
            focusedContainerColor = CinematicGlass.GlassButtonFocusedFill,
            focusedContentColor = Color.White,
            pressedContainerColor = CinematicGlass.GlassButtonFocusedFill,
            pressedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(CinematicGlass.PillBorderWidth, unfocusedBorderBrush),
                shape = CinematicGlass.ButtonShape,
            ),
            focusedBorder = Border(
                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                shape = CinematicGlass.ButtonShape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = if (leadingIcon != null) 14.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.5.sp,
                    letterSpacing = 0.1.sp,
                ),
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!badgeText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = CinematicGlass.ObsidianGround,
                        maxLines = 1,
                    )
                }
            }
            if (trailingIcon != null) {
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun CinematicMicroBadge(
    text: String,
    modifier: Modifier = Modifier,
    fillColor: Color = Color.White.copy(alpha = 0.14f),
    borderColor: Color = Color.White.copy(alpha = 0.24f),
    textColor: Color = Color.White,
) {
    Box(
        modifier = modifier
            .clip(CinematicGlass.BadgeShape)
            .background(fillColor)
            .border(CinematicGlass.TopLitGlassStrokeWidth, borderColor, CinematicGlass.BadgeShape)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                letterSpacing = 0.6.sp,
            ),
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun CinematicPosterCard(
    title: String,
    posterUrl: String?,
    fallbackIcon: ImageVector = Icons.Rounded.Movie,
    typeBadge: String? = null,
    showDebridBadge: Boolean = false,
    isWatched: Boolean = false,
    newEpisodeCount: Int = 0,
    progressFraction: Float = 0f,
    unfocusedVeilAlpha: Float = 0f,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val cleanUrl = posterUrl?.trim().takeIf { !it.isNullOrEmpty() }
    var imageLoaded by remember(cleanUrl) { mutableStateOf(false) }
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = modifier
            .appleTvFocusBloom(
                isFocused = isFocused,
                cornerRadius = 10.dp,
                focusedScale = 1.04f,
                maxAlpha = 0.24f,
                spread = 10.dp,
                durationMillis = 100,
            )
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = CinematicGlass.PosterShape),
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
                shape = CinematicGlass.PosterShape,
            ),
            focusedBorder = Border(
                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                shape = CinematicGlass.PosterShape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CinematicGlass.AmbientObsidianBackdrop),
                contentAlignment = Alignment.Center,
            ) {
                val posterRequest = rememberPosterThumbnailImageRequest(cleanUrl)
                if (posterRequest != null) {
                    AsyncImage(
                        model = posterRequest,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.Medium,
                        modifier = Modifier.fillMaxSize(),
                        onState = { state ->
                            imageLoaded = state is AsyncImagePainter.State.Success
                        },
                    )
                }

                if (!imageLoaded) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 10.dp),
                    ) {
                        Icon(
                            imageVector = fallbackIcon,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.55f),
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Lightweight obsidian veil for calm unfocused hierarchy (zero offscreen saveLayer)
            val clampedVeil = unfocusedVeilAlpha.coerceIn(0f, 0.7f)
            if (!isFocused && clampedVeil > 0.004f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(CinematicGlass.ObsidianGround.copy(alpha = clampedVeil)),
                )
            }

            // Top corner status badges only (redundant MOVIE / SERIES / RD badges removed)
            if (newEpisodeCount > 0) {
                NewEpisodesCornerBadge(
                    count = newEpisodeCount,
                    expanded = false,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp),
                )
            } else if (isWatched) {
                WatchedCornerBadge(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp),
                )
            }

            // Bottom subtle progress track when partially watched, matching mockup
            val clampedProgress = progressFraction.coerceIn(0f, 1f)
            if (clampedProgress > 0.01f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(32.dp)
                        .background(CinematicGlass.PosterBottomScrim),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 7.dp)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.28f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(clampedProgress)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(Color.White),
                    )
                }
            }
        }
    }
}

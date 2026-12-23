package com.nextv.ui.theme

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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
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
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter

/**
 * Shared Cinematic Glass design tokens and TV-focusable primitives for NexTV navigation,
 * hero spotlights, poster cards, and filter drawers.
 */
object CinematicGlass {
    val ObsidianGround = Color(0xFF08090C)
    val RailFillCollapsed = Color(0xD90E1014)
    val RailFillExpanded = Color(0xEB0E1014)
    val TopPillFill = Color(0xCC121418)
    val GlassPillFill = Color(0x14FFFFFF)
    val GlassPillSelected = Color(0x24FFFFFF)
    val GlassPillFocused = Color(0x26FFFFFF)
    val GlassBorder = Color(0x1FFFFFFF)
    val GlassBorderButton = Color(0x26FFFFFF)
    val GlassBorderStrong = Color(0x38FFFFFF)
    val GlassDrawerFill = Color(0xF5101216)
    val GlassSurfaceCard = Color(0xCC121418)
    val GlassSurfaceCardFocused = Color(0xE61B1E24)

    val GlassGlowPrimary = Color.White.copy(alpha = 0.42f)
    val GlassGlowSecondary = Color.White.copy(alpha = 0.30f)

    val PillShape: Shape = CircleShape
    val CardShape: Shape = RoundedCornerShape(14.dp)
    val PosterShape: Shape = RoundedCornerShape(12.dp)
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

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun CinematicPrimaryPillButton(
    label: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 38.dp,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(height),
        shape = ClickableSurfaceDefaults.shape(shape = CinematicGlass.PillShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White,
            contentColor = CinematicGlass.ObsidianGround,
            focusedContainerColor = Color.White,
            focusedContentColor = CinematicGlass.ObsidianGround,
            pressedContainerColor = Color.White.copy(alpha = 0.90f),
            pressedContentColor = CinematicGlass.ObsidianGround,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White),
                shape = CinematicGlass.PillShape,
            ),
            focusedBorder = Border(
                border = BorderStroke(2.5.dp, Color.White),
                shape = CinematicGlass.PillShape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(
                elevationColor = CinematicGlass.GlassGlowPrimary,
                elevation = 16.dp,
            ),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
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
    height: Dp = 38.dp,
) {
    val containerColor = if (isSelected) {
        CinematicGlass.GlassPillSelected
    } else {
        CinematicGlass.GlassPillFill
    }
    val borderColor = if (isSelected) {
        CinematicGlass.GlassBorderStrong
    } else {
        CinematicGlass.GlassBorderButton
    }

    Surface(
        onClick = onClick,
        modifier = modifier.height(height),
        shape = ClickableSurfaceDefaults.shape(shape = CinematicGlass.PillShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = containerColor,
            contentColor = Color(0xFFF2F4F7),
            focusedContainerColor = CinematicGlass.GlassPillFocused,
            focusedContentColor = Color.White,
            pressedContainerColor = CinematicGlass.GlassPillFocused,
            pressedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, borderColor),
                shape = CinematicGlass.PillShape,
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, Color.White),
                shape = CinematicGlass.PillShape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(
                elevationColor = CinematicGlass.GlassGlowSecondary,
                elevation = 14.dp,
            ),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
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
                    modifier = Modifier.size(17.dp),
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
            .border(1.dp, borderColor, CinematicGlass.BadgeShape)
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
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val cleanUrl = posterUrl?.trim().takeIf { !it.isNullOrEmpty() }
    var imageLoaded by remember(cleanUrl) { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape = CinematicGlass.PosterShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = CinematicGlass.GlassSurfaceCard,
            contentColor = Color.White,
            focusedContainerColor = CinematicGlass.GlassSurfaceCardFocused,
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                shape = CinematicGlass.PosterShape,
            ),
            focusedBorder = Border(
                border = BorderStroke(2.5.dp, Color.White),
                shape = CinematicGlass.PosterShape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(
                elevationColor = CinematicGlass.GlassGlowPrimary,
                elevation = 16.dp,
            ),
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CinematicGlass.AmbientObsidianBackdrop),
                contentAlignment = Alignment.Center,
            ) {
                if (cleanUrl != null) {
                    AsyncImage(
                        model = cleanUrl,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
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
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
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

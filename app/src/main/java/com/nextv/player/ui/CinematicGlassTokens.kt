package com.nextv.player.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.ui.theme.NexTVAmber

/**
 * Option A: Cinematic Glass visual tokens and frosted TV pill primitives.
 */
object CinematicGlassTokens {
    val GlassFill = Color(0x14FFFFFF)
    val GlassFillSelected = Color(0x24FFFFFF)
    val GlassFillFocused = Color(0x28FFFFFF)
    val GlassPrimaryFill = Color.White
    val GlassBorder = Color(0x1FFFFFFF)
    val GlassBorderSelected = Color(0x4DFFFFFF)
    val GlassBorderFocused = Color.White
    val GlassGlowColor = Color.White.copy(alpha = 0.36f)

    val GlassPanelBackdrop = Color(0xD90E1014)
    val GlassPanelBackdropSoft = Color(0xB8101216)
    val GlassPanelHighlight = Brush.verticalGradient(
        0.0f to Color.White.copy(alpha = 0.10f),
        0.22f to Color.White.copy(alpha = 0.03f),
        1.0f to Color.Transparent,
    )

    val GlassScrimOverlay = Color.Black.copy(alpha = 0.60f)

    val GlassTopScrim = Brush.verticalGradient(
        0.0f to Color.Black.copy(alpha = 0.82f),
        0.55f to Color.Black.copy(alpha = 0.32f),
        1.0f to Color.Transparent,
    )

    val GlassBottomScrim = Brush.verticalGradient(
        0.0f to Color.Transparent,
        0.32f to Color.Black.copy(alpha = 0.42f),
        1.0f to Color.Black.copy(alpha = 0.90f),
    )

    val GlassTextPrimary = Color.White
    val GlassTextSecondary = Color.White.copy(alpha = 0.74f)
    val GlassTextMuted = Color.White.copy(alpha = 0.54f)

    val PillShape: Shape = CircleShape
    val CardShape: Shape = RoundedCornerShape(20.dp)
    val RowShape: Shape = RoundedCornerShape(14.dp)
    val BadgeShape: Shape = RoundedCornerShape(8.dp)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun GlassPillButton(
    label: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = false,
    isSelected: Boolean = false,
    height: Dp = 42.dp,
    contentColor: Color = CinematicGlassTokens.GlassTextPrimary,
) {
    val containerColor = when {
        isPrimary -> CinematicGlassTokens.GlassPrimaryFill
        isSelected -> CinematicGlassTokens.GlassFillSelected
        else -> CinematicGlassTokens.GlassFill
    }
    val borderColor = if (isSelected) {
        CinematicGlassTokens.GlassBorderSelected
    } else {
        CinematicGlassTokens.GlassBorder
    }

    val resolvedContentColor = if (isPrimary) Color(0xFF08090C) else contentColor
    Surface(
        onClick = onClick,
        modifier = modifier.height(height),
        shape = ClickableSurfaceDefaults.shape(shape = CinematicGlassTokens.PillShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = containerColor,
            contentColor = resolvedContentColor,
            focusedContainerColor = if (isPrimary) Color.White else CinematicGlassTokens.GlassFillFocused,
            focusedContentColor = if (isPrimary) Color(0xFF08090C) else Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, borderColor),
                shape = CinematicGlassTokens.PillShape,
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, CinematicGlassTokens.GlassBorderFocused),
                shape = CinematicGlassTokens.PillShape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(
                elevationColor = CinematicGlassTokens.GlassGlowColor,
                elevation = 14.dp,
            ),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = if (icon != null) 16.dp else 18.dp),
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
                fontWeight = if (isPrimary || isSelected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun GlassBadgePill(
    text: String,
    modifier: Modifier = Modifier,
    textColor: Color = CinematicGlassTokens.GlassTextPrimary,
    fillColor: Color = CinematicGlassTokens.GlassFill,
    borderColor: Color = CinematicGlassTokens.GlassBorder,
) {
    Box(
        modifier = modifier
            .clip(CinematicGlassTokens.BadgeShape)
            .background(fillColor)
            .border(1.dp, borderColor, CinematicGlassTokens.BadgeShape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            maxLines = 1,
        )
    }
}

@Composable
internal fun GlassStatusPill(
    label: String,
    isWarning: Boolean,
    modifier: Modifier = Modifier,
) {
    val borderColor = if (isWarning) {
        NexTVAmber.copy(alpha = 0.72f)
    } else {
        CinematicGlassTokens.GlassBorder
    }
    val spinnerColor = if (isWarning) NexTVAmber else Color.White

    Row(
        modifier = modifier
            .clip(CinematicGlassTokens.PillShape)
            .background(CinematicGlassTokens.GlassPanelBackdropSoft)
            .border(1.dp, borderColor, CinematicGlassTokens.PillShape)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        androidx.compose.material3.CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 2.dp,
            color = spinnerColor,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (isWarning) NexTVAmber else CinematicGlassTokens.GlassTextPrimary,
        )
    }
}

@Composable
internal fun GlassModalSurface(
    modifier: Modifier = Modifier,
    shape: Shape = CinematicGlassTokens.CardShape,
    borderColor: Color = CinematicGlassTokens.GlassBorder,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(CinematicGlassTokens.GlassPanelBackdrop)
            .background(CinematicGlassTokens.GlassPanelHighlight)
            .border(1.dp, borderColor, shape),
        content = content,
    )
}

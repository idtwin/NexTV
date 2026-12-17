package com.nextv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVBackground
import com.nextv.ui.theme.NexTVBorder
import com.nextv.ui.theme.NexTVFocusRing
import com.nextv.ui.theme.NexTVSurface
import com.nextv.ui.theme.NexTVSurfaceElevated
import com.nextv.ui.theme.NexTVTextPrimary
import com.nextv.ui.theme.NexTVTextSecondary

data class ScreenActionPanel(
    val title: String,
    val description: String,
    val actionLabel: String,
    val icon: ImageVector,
    val accentColor: Color = NexTVAmber,
    val onClick: () -> Unit = {},
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PlaceholderScreenScaffold(
    title: String,
    subtitle: String,
    primaryPanel: ScreenActionPanel,
    secondaryPanels: List<ScreenActionPanel>,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    statusSummary: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NexTVBackground)
            .padding(horizontal = 32.dp, vertical = 20.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = NexTVTextPrimary,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = NexTVTextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(16.dp))

        FeaturedActionCard(
            panel = primaryPanel,
            modifier = Modifier
                .fillMaxWidth()
                .height(128.dp)
                .focusRequester(contentFocusRequester)
                .focusProperties {
                    left = railFocusRequester
                },
        )

        if (secondaryPanels.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                secondaryPanels.forEachIndexed { index, panel ->
                    val cardModifier = if (index == 0) {
                        Modifier
                            .weight(1f)
                            .height(112.dp)
                            .focusProperties { left = railFocusRequester }
                    } else {
                        Modifier
                            .weight(1f)
                            .height(112.dp)
                    }
                    SecondaryActionCard(
                        panel = panel,
                        modifier = cardModifier,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Spacer(modifier = Modifier.weight(1f))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(NexTVSurface)
                .border(1.dp, NexTVBorder, RoundedCornerShape(10.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Text(
                text = statusSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = NexTVTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FeaturedActionCard(
    panel: ScreenActionPanel,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(14.dp)

    Surface(
        onClick = panel.onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape = cardShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NexTVSurface,
            contentColor = NexTVTextPrimary,
            focusedContainerColor = NexTVSurfaceElevated,
            focusedContentColor = NexTVTextPrimary,
            pressedContainerColor = NexTVSurfaceElevated,
            pressedContentColor = NexTVTextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(width = 1.dp, color = NexTVBorder),
                shape = cardShape,
            ),
            focusedBorder = Border(
                border = BorderStroke(width = 2.dp, color = NexTVFocusRing),
                shape = cardShape,
            ),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(panel.accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = panel.icon,
                    contentDescription = null,
                    tint = panel.accentColor,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(modifier = Modifier.width(20.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = panel.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = NexTVTextPrimary,
                )
                Text(
                    text = panel.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = NexTVTextSecondary,
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(panel.accentColor.copy(alpha = 0.16f))
                    .border(1.dp, panel.accentColor.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = panel.actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = panel.accentColor,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SecondaryActionCard(
    panel: ScreenActionPanel,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(12.dp)

    Surface(
        onClick = panel.onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape = cardShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NexTVSurface,
            contentColor = NexTVTextPrimary,
            focusedContainerColor = NexTVSurfaceElevated,
            focusedContentColor = NexTVTextPrimary,
            pressedContainerColor = NexTVSurfaceElevated,
            pressedContentColor = NexTVTextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(width = 1.dp, color = NexTVBorder),
                shape = cardShape,
            ),
            focusedBorder = Border(
                border = BorderStroke(width = 2.dp, color = NexTVFocusRing),
                shape = cardShape,
            ),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = panel.icon,
                    contentDescription = null,
                    tint = panel.accentColor,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = panel.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = NexTVTextPrimary,
                    maxLines = 1,
                )
            }
            Text(
                text = panel.description,
                style = MaterialTheme.typography.bodyMedium,
                color = NexTVTextSecondary,
                maxLines = 2,
            )
            Text(
                text = panel.actionLabel,
                style = MaterialTheme.typography.labelMedium,
                color = panel.accentColor,
            )
        }
    }
}

package com.nextv.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.nextv.ui.navigation.NexTVNavItem
import com.nextv.ui.navigation.NexTVNavItems
import com.nextv.ui.navigation.NexTVRoute
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.appleTvFocusBloom

/**
 * Floating frosted-glass vertical navigation capsule. Stays collapsed as a slim 58.dp icon
 * rail during content browsing and expands smoothly to reveal destination labels on focus.
 */
@Composable
fun NavigationRail(
    activeRoute: NexTVRoute,
    railFocusRequesters: Map<NexTVRoute, FocusRequester>,
    onSelectRoute: (NexTVRoute) -> Unit,
    onMoveFocusToContent: () -> Unit,
    onActivateRoute: (NexTVRoute) -> Unit = onSelectRoute,
    focusEnabled: Boolean = true,
    onRailFocusChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var isRailFocused by remember { mutableStateOf(false) }
    val currentActiveRoute by rememberUpdatedState(activeRoute)
    var redirectingToActive by remember { mutableStateOf(false) }
    val railWidth by animateDpAsState(
        targetValue = if (isRailFocused) EXPANDED_RAIL_WIDTH else COLLAPSED_RAIL_WIDTH,
        animationSpec = tween(durationMillis = 180),
        label = "floatingRailWidth",
    )
    val showLabels = railWidth >= LABEL_REVEAL_THRESHOLD
    val capsuleShape = RoundedCornerShape(28.dp)
    val capsuleBorderBrush = if (isRailFocused) {
        CinematicGlass.TopLitGlassBorderStrongBrush
    } else {
        CinematicGlass.TopLitGlassBorderBrush
    }
    val capsuleFill = if (isRailFocused) {
        CinematicGlass.RailFillExpanded
    } else {
        CinematicGlass.RailFillCollapsed
    }

    Box(
        modifier = modifier
            .width(railWidth)
            .fillMaxHeight()
            .onFocusChanged { focusState ->
                val hasFocus = focusState.hasFocus
                if (isRailFocused != hasFocus) {
                    isRailFocused = hasFocus
                    onRailFocusChanged(hasFocus)
                }
            }
            .clip(capsuleShape)
            .background(capsuleFill)
            .background(CinematicGlass.RailSheen)
            .border(CinematicGlass.TopLitGlassStrokeWidth, capsuleBorderBrush, capsuleShape)
            .padding(vertical = 14.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (showLabels) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Start,
                ) {
                    VigilEmblemImage(
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "VIGIL",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 2.0.sp,
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    VigilEmblemImage(
                        modifier = Modifier.size(26.dp),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 8.dp)
                    .height(0.75.dp)
                    .background(Color(0x14FFFFFF)),
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .focusProperties {
                        onEnter = {
                            if (!isRailFocused && !redirectingToActive) {
                                redirectingToActive = true
                                cancelFocusChange()
                                try {
                                    runCatching {
                                        railFocusRequesters.getValue(currentActiveRoute).requestFocus()
                                    }
                                } finally {
                                    redirectingToActive = false
                                }
                            }
                        }
                    }
                    .focusGroup(),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                NexTVNavItems.forEach { item ->
                    val isSelected = item.route == activeRoute
                    val requester = railFocusRequesters.getValue(item.route)
                    RailNavButton(
                        item = item,
                        isSelected = isSelected,
                        showLabels = showLabels,
                        focusEnabled = focusEnabled,
                        focusRequester = requester,
                        onFocused = { onSelectRoute(item.route) },
                        onActivate = {
                            onActivateRoute(item.route)
                            onMoveFocusToContent()
                        },
                        onMoveRight = onMoveFocusToContent,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RailNavButton(
    item: NexTVNavItem,
    isSelected: Boolean,
    showLabels: Boolean,
    focusEnabled: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onActivate: () -> Unit,
    onMoveRight: () -> Unit,
) {
    val itemShape = RoundedCornerShape(11.dp)
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp),
        contentAlignment = Alignment.Center,
    ) {
        val buttonSizeModifier = if (showLabels) {
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
                .height(38.dp)
        } else {
            Modifier.size(38.dp)
        }

        Surface(
            onClick = onActivate,
            modifier = buttonSizeModifier
                .appleTvFocusBloom(
                    isFocused = isFocused,
                    cornerRadius = 11.dp,
                    focusedScale = 1.03f,
                    maxAlpha = 0.22f,
                    spread = 8.dp,
                    ambientUnfocusedAlpha = if (isSelected) 0.12f else 0f,
                )
                .focusRequester(focusRequester)
                .focusProperties { canFocus = focusEnabled }
                .onFocusChanged { focusState ->
                    isFocused = focusState.isFocused
                    if (focusState.isFocused && focusEnabled) {
                        onFocused()
                    }
                }
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.DirectionRight) {
                        onMoveRight()
                        true
                    } else {
                        false
                    }
                },
            shape = ClickableSurfaceDefaults.shape(shape = itemShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (isSelected) {
                    Color(0x26FFFFFF)
                } else {
                    Color.Transparent
                },
                contentColor = if (isSelected) Color.White else Color(0x99FFFFFF),
                focusedContainerColor = Color(0x30FFFFFF),
                focusedContentColor = Color.White,
                pressedContainerColor = Color(0x36FFFFFF),
                pressedContentColor = Color.White,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = if (isSelected) {
                        BorderStroke(
                            width = CinematicGlass.TopLitGlassStrokeWidth,
                            brush = CinematicGlass.TopLitGlassBorderStrongBrush,
                        )
                    } else {
                        BorderStroke(width = 0.dp, color = Color.Transparent)
                    },
                    shape = itemShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(width = CinematicGlass.FocusRimWidth, color = Color.White),
                    shape = itemShape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (showLabels) 11.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (showLabels) Arrangement.Start else Arrangement.Center,
            ) {
                Icon(
                    imageVector = if (isSelected || isFocused) item.icon else item.unselectedIcon,
                    contentDescription = item.label,
                    modifier = Modifier.size(19.dp),
                )
                if (showLabels) {
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = item.shortLabel,
                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.5.sp),
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

private val COLLAPSED_RAIL_WIDTH = 58.dp
private val EXPANDED_RAIL_WIDTH = 216.dp
private val LABEL_REVEAL_THRESHOLD = 116.dp

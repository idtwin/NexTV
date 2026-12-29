package com.nextv.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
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
import com.nextv.BuildConfig
import com.nextv.ui.navigation.NexTVNavItem
import com.nextv.ui.navigation.NexTVNavItems
import com.nextv.ui.navigation.NexTVRoute
import com.nextv.ui.theme.CinematicGlass
import kotlinx.coroutines.delay

val NAVIGATION_RAIL_COLLAPSED_WIDTH = 50.dp
val NAVIGATION_RAIL_EXPANDED_WIDTH = 180.dp
private val RAIL_ITEM_HEIGHT = 36.dp
private val RAIL_ITEM_SPACING = 8.dp
private val RAIL_ITEM_STRIDE = RAIL_ITEM_HEIGHT + RAIL_ITEM_SPACING
private val RAIL_STACK_HEIGHT = RAIL_ITEM_HEIGHT * NexTVNavItems.size + RAIL_ITEM_SPACING * (NexTVNavItems.size - 1)
private val RAIL_DRAWER_SHAPE = RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp)
private val RAIL_PILL_SHAPE = RoundedCornerShape(10.dp)

/**
 * Returns `[0f..1f]` highlight proximity for a rail item relative to the animated gliding pill index,
 * locking pill position, icon brightness/scale, and label illumination onto the exact same frame.
 */
fun computeRailItemHighlightProximity(
    animatedActiveIndex: Float,
    itemIndex: Int,
): Float {
    if (!animatedActiveIndex.isFinite()) return 0f
    return (1f - kotlin.math.abs(animatedActiveIndex - itemIndex.toFloat())).coerceIn(0f, 1f)
}

/**
 * Pure-Kotlin helper guaranteeing the `#E5A93C` active-route dot renders strictly
 * when the sidebar is collapsed (`!isExpanded`).
 */
fun shouldShowCollapsedRailActiveDot(
    isSelected: Boolean,
    isExpanded: Boolean,
): Boolean = isSelected && !isExpanded

enum class RailNavigationTrigger {
    FOCUS_STEP,
    ACTIVATE_OK,
    MOVE_RIGHT,
}

enum class RailSwitchAction {
    NO_OP,
    SCHEDULE_DEBOUNCED_SWITCH,
    COMMIT_AND_COLLAPSE,
    COLLAPSE_ONLY,
}

/**
 * Pure-Kotlin policy governing debounced auto-switching while browsing the rail
 * and immediate commit/collapse on `OK` or `DPAD_RIGHT`.
 */
fun resolveRailSwitchAction(
    highlightedRoute: NexTVRoute,
    activeRoute: NexTVRoute,
    trigger: RailNavigationTrigger,
    hasSecondaryOverlay: Boolean = false,
    autoSwitchDebounceMs: Long = ShellStartupRoutePolicy.RAIL_AUTO_SWITCH_DEBOUNCE_MS,
): RailSwitchAction = when (trigger) {
    RailNavigationTrigger.FOCUS_STEP -> if (highlightedRoute != activeRoute && autoSwitchDebounceMs > 0L) {
        RailSwitchAction.SCHEDULE_DEBOUNCED_SWITCH
    } else {
        RailSwitchAction.NO_OP
    }
    RailNavigationTrigger.ACTIVATE_OK -> RailSwitchAction.COMMIT_AND_COLLAPSE
    RailNavigationTrigger.MOVE_RIGHT -> if (highlightedRoute != activeRoute) {
        RailSwitchAction.COMMIT_AND_COLLAPSE
    } else if (hasSecondaryOverlay) {
        RailSwitchAction.COLLAPSE_ONLY
    } else {
        RailSwitchAction.COLLAPSE_ONLY
    }
}

/**
 * Flush-edge whisper-quiet vertical navigation rail. Unfocused, it sits as a slim 50.dp
 * transparent edge vignette with calmed 18.dp icons and a tiny amber active indicator.
 * When focused, it floats open into a slimmer 180.dp layered obsidian glass drawer with a
 * single gliding active pill synchronized with icon and label illumination, subtle amber accents,
 * and a quiet dynamic version micro-anchor.
 */
@Composable
fun NavigationRail(
    activeRoute: NexTVRoute,
    railFocusRequesters: Map<NexTVRoute, FocusRequester>,
    onSelectRoute: (NexTVRoute) -> Unit = {},
    onMoveFocusToContent: () -> Unit,
    onActivateRoute: (NexTVRoute) -> Unit = onSelectRoute,
    onCommitAndMoveRight: (NexTVRoute) -> Unit = { route ->
        onActivateRoute(route)
        onMoveFocusToContent()
    },
    autoSwitchDebounceMs: Long = ShellStartupRoutePolicy.RAIL_AUTO_SWITCH_DEBOUNCE_MS,
    hasSecondaryOverlay: Boolean = false,
    commitOnFocus: Boolean = false,
    focusEnabled: Boolean = true,
    onRailFocusChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var isRailFocused by remember { mutableStateOf(false) }
    var railEntrySettled by remember { mutableStateOf(false) }
    var pendingEntryRedirectTick by remember { mutableIntStateOf(0) }
    val currentActiveRoute by rememberUpdatedState(activeRoute)
    val currentOnSelectRoute by rememberUpdatedState(onSelectRoute)
    var redirectingToActive by remember { mutableStateOf(false) }
    val activeIndex = remember(activeRoute) {
        NexTVNavItems.indexOfFirst { it.route == activeRoute }.coerceAtLeast(0)
    }
    val currentActiveIndex by rememberUpdatedState(activeIndex)
    var focusedIndex by remember { mutableIntStateOf(activeIndex) }
    var pendingAutoSwitchRoute by remember { mutableStateOf<NexTVRoute?>(null) }
    var autoSwitchSerial by remember { mutableIntStateOf(0) }

    LaunchedEffect(activeIndex, isRailFocused) {
        if (!isRailFocused) {
            focusedIndex = activeIndex
        }
    }

    LaunchedEffect(pendingEntryRedirectTick) {
        if (pendingEntryRedirectTick > 0 && isRailFocused && !railEntrySettled) {
            val targetRoute = currentActiveRoute
            val targetIndex = currentActiveIndex
            focusedIndex = targetIndex
            runCatching { railFocusRequesters.getValue(targetRoute).requestFocus() }
        }
    }

    LaunchedEffect(isRailFocused, pendingAutoSwitchRoute, autoSwitchSerial, autoSwitchDebounceMs) {
        val targetRoute = pendingAutoSwitchRoute ?: return@LaunchedEffect
        if (!isRailFocused || autoSwitchDebounceMs <= 0L) return@LaunchedEffect
        delay(autoSwitchDebounceMs)
        if (isRailFocused && pendingAutoSwitchRoute == targetRoute) {
            pendingAutoSwitchRoute = null
            if (targetRoute != currentActiveRoute) {
                currentOnSelectRoute(targetRoute)
            }
        }
    }

    val widthAnimSpec = remember {
        tween<androidx.compose.ui.unit.Dp>(durationMillis = 180, easing = CinematicGlass.SmoothDecelEasing)
    }
    val progressAnimSpec = remember {
        tween<Float>(durationMillis = 180, easing = CinematicGlass.SmoothDecelEasing)
    }
    val pillAnimSpec = remember {
        tween<Float>(durationMillis = 120, easing = CinematicGlass.SmoothDecelEasing)
    }
    val railWidth by animateDpAsState(
        targetValue = if (isRailFocused) NAVIGATION_RAIL_EXPANDED_WIDTH else NAVIGATION_RAIL_COLLAPSED_WIDTH,
        animationSpec = widthAnimSpec,
        label = "floatingRailWidth",
    )
    val expandProgress by animateFloatAsState(
        targetValue = if (isRailFocused) 1f else 0f,
        animationSpec = progressAnimSpec,
        label = "floatingRailExpandProgress",
    )
    val pillTargetIndex = if (isRailFocused) focusedIndex else activeIndex
    val animatedActiveIndexState = animateFloatAsState(
        targetValue = pillTargetIndex.toFloat(),
        animationSpec = pillAnimSpec,
        label = "railAnimatedActiveIndex",
    )

    val density = LocalDensity.current
    val itemStridePx = remember(density) { with(density) { RAIL_ITEM_STRIDE.toPx() } }
    val wordmarkSlidePx = remember(density) { with(density) { 8.dp.toPx() } }
    val labelSlidePx = remember(density) { with(density) { 10.dp.toPx() } }

    val collapsedVignette = remember {
        Brush.horizontalGradient(
            0.0f to Color(0x6608090C),
            0.72f to Color(0x2808090C),
            1.0f to Color.Transparent,
        )
    }
    val expandedGlassHorizontal = remember {
        Brush.horizontalGradient(
            0.00f to Color(0xD8090B10),
            0.52f to Color(0xBF0E1117),
            1.00f to Color(0x9410131A),
        )
    }
    val expandedTopSheen = remember {
        Brush.verticalGradient(
            0.00f to Color.White.copy(alpha = 0.08f),
            0.36f to Color.White.copy(alpha = 0.02f),
            1.00f to Color.Transparent,
        )
    }
    val expandedRightEdge = remember {
        Brush.verticalGradient(
            0.00f to Color.White.copy(alpha = 0.04f),
            0.15f to Color.White.copy(alpha = 0.10f),
            0.85f to Color.White.copy(alpha = 0.09f),
            1.00f to Color.White.copy(alpha = 0.03f),
        )
    }
    val headerHairlineBrush = remember {
        Brush.horizontalGradient(
            0.00f to Color.Transparent,
            0.18f to Color.White.copy(alpha = 0.09f),
            0.82f to Color.White.copy(alpha = 0.09f),
            1.00f to Color.Transparent,
        )
    }
    val prismAmberGlint = remember {
        Brush.radialGradient(
            0.00f to ObsidianSettingsTokens.SwitchAmber.copy(alpha = 0.24f),
            0.55f to ObsidianSettingsTokens.SwitchAmber.copy(alpha = 0.06f),
            1.00f to Color.Transparent,
        )
    }
    val pillSheenBrush = remember {
        Brush.verticalGradient(
            0.00f to Color.White.copy(alpha = 0.08f),
            0.55f to Color.White.copy(alpha = 0.02f),
            1.00f to Color.Transparent,
        )
    }
    val pillBorderBrush = remember {
        Brush.verticalGradient(
            0.00f to Color.White.copy(alpha = 0.34f),
            0.50f to Color.White.copy(alpha = 0.14f),
            1.00f to Color.White.copy(alpha = 0.08f),
        )
    }
    val pillAmberIconGlow = remember {
        Brush.radialGradient(
            0.00f to ObsidianSettingsTokens.SwitchAmber.copy(alpha = 0.22f),
            0.55f to ObsidianSettingsTokens.SwitchAmber.copy(alpha = 0.05f),
            1.00f to Color.Transparent,
        )
    }

    Box(
        modifier = modifier
            .width(railWidth)
            .fillMaxHeight()
            .onFocusChanged { focusState ->
                val hasFocus = focusState.hasFocus
                if (isRailFocused != hasFocus) {
                    isRailFocused = hasFocus
                    if (!hasFocus) {
                        pendingAutoSwitchRoute = null
                        railEntrySettled = false
                        focusedIndex = currentActiveIndex
                    }
                    onRailFocusChanged(hasFocus)
                }
            }
            .background(collapsedVignette),
    ) {
        // Layered translucent obsidian glass drawer surface (GPU alpha fade, zero blur/offscreen)
        if (expandProgress > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = expandProgress }
                    .clip(RAIL_DRAWER_SHAPE)
                    .background(expandedGlassHorizontal)
                    .background(expandedTopSheen),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(0.75.dp)
                        .background(expandedRightEdge),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 18.dp, bottom = 14.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            // Single persistent brand header so the prism emblem never unmounts or jumps horizontally
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .padding(bottom = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (expandProgress > 0.01f) {
                    Box(
                        modifier = Modifier
                            .padding(start = 10.dp)
                            .size(30.dp)
                            .graphicsLayer { alpha = expandProgress }
                            .background(prismAmberGlint),
                    )
                }
                VigilEmblemImage(
                    modifier = Modifier
                        .padding(start = 15.dp)
                        .size(20.dp)
                        .alpha(0.68f + 0.32f * expandProgress),
                )
                if (expandProgress > 0.05f) {
                    val wordmarkProgress = ((expandProgress - 0.08f) / 0.72f).coerceIn(0f, 1f)
                    Text(
                        text = "VIGIL",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 2.4.sp,
                        ),
                        color = Color.White.copy(alpha = 0.94f),
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        softWrap = false,
                        modifier = Modifier
                            .padding(start = 45.dp, end = 12.dp)
                            .graphicsLayer {
                                alpha = wordmarkProgress
                                translationX = (1f - wordmarkProgress) * -wordmarkSlidePx
                            },
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 8.dp)
                    .height(0.5.dp)
                    .graphicsLayer { alpha = expandProgress }
                    .background(headerHairlineBrush),
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(RAIL_STACK_HEIGHT),
                ) {
                    // Single smooth-gliding translucent glass active pill
                    if (expandProgress > 0.01f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp)
                                .height(RAIL_ITEM_HEIGHT)
                                .graphicsLayer {
                                    alpha = expandProgress
                                    translationY = animatedActiveIndexState.value * itemStridePx
                                }
                                .clip(RAIL_PILL_SHAPE)
                                .background(Color(0x1DFFFFFF))
                                .background(pillSheenBrush)
                                .border(0.75.dp, pillBorderBrush, RAIL_PILL_SHAPE),
                        ) {
                            // Local soft amber radial glow behind the focused icon
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(start = 1.dp)
                                    .size(32.dp)
                                    .background(pillAmberIconGlow),
                            )
                            // Thin warm-amber left accent bar
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(start = 1.dp)
                                    .width(2.5.dp)
                                    .height(18.dp)
                                    .clip(CircleShape)
                                    .background(ObsidianSettingsTokens.SwitchAmber),
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .focusProperties {
                                onEnter = {
                                    if (!isRailFocused && !redirectingToActive) {
                                        val targetRequester = railFocusRequesters.getValue(currentActiveRoute)
                                        if (requestedFocusDirection != FocusDirection.Enter) {
                                            redirectingToActive = true
                                            try {
                                                val accepted = runCatching { targetRequester.requestFocus() }.getOrElse { false }
                                                if (!accepted) {
                                                    cancelFocusChange()
                                                }
                                            } finally {
                                                redirectingToActive = false
                                            }
                                        }
                                    }
                                }
                            }
                            .focusGroup(),
                        verticalArrangement = Arrangement.spacedBy(RAIL_ITEM_SPACING),
                        horizontalAlignment = Alignment.Start,
                    ) {
                        NexTVNavItems.forEachIndexed { index, item ->
                            val isSelected = item.route == activeRoute
                            val requester = railFocusRequesters.getValue(item.route)
                            RailNavButton(
                                item = item,
                                itemIndex = index,
                                isSelected = isSelected,
                                isExpanded = isRailFocused,
                                expandProgress = expandProgress,
                                animatedActiveIndexState = animatedActiveIndexState,
                                labelSlidePx = labelSlidePx,
                                focusEnabled = focusEnabled,
                                focusRequester = requester,
                                onFocused = {
                                    if (!railEntrySettled && index != currentActiveIndex) {
                                        focusedIndex = currentActiveIndex
                                        pendingAutoSwitchRoute = null
                                        val redirected = runCatching {
                                            railFocusRequesters.getValue(currentActiveRoute).requestFocus()
                                        }.getOrElse { false }
                                        if (!redirected) {
                                            pendingEntryRedirectTick++
                                        }
                                        return@RailNavButton
                                    }
                                    railEntrySettled = true
                                    focusedIndex = index
                                    if (commitOnFocus) {
                                        pendingAutoSwitchRoute = null
                                        onSelectRoute(item.route)
                                    } else {
                                        when (
                                            resolveRailSwitchAction(
                                                highlightedRoute = item.route,
                                                activeRoute = currentActiveRoute,
                                                trigger = RailNavigationTrigger.FOCUS_STEP,
                                                hasSecondaryOverlay = hasSecondaryOverlay,
                                                autoSwitchDebounceMs = autoSwitchDebounceMs,
                                            )
                                        ) {
                                            RailSwitchAction.SCHEDULE_DEBOUNCED_SWITCH -> {
                                                pendingAutoSwitchRoute = item.route
                                                autoSwitchSerial++
                                            }
                                            else -> {
                                                pendingAutoSwitchRoute = null
                                            }
                                        }
                                    }
                                },
                                onActivate = {
                                    pendingAutoSwitchRoute = null
                                    onActivateRoute(item.route)
                                    onMoveFocusToContent()
                                },
                                onMoveRight = {
                                    pendingAutoSwitchRoute = null
                                    when (
                                        resolveRailSwitchAction(
                                            highlightedRoute = item.route,
                                            activeRoute = currentActiveRoute,
                                            trigger = RailNavigationTrigger.MOVE_RIGHT,
                                            hasSecondaryOverlay = hasSecondaryOverlay,
                                            autoSwitchDebounceMs = autoSwitchDebounceMs,
                                        )
                                    ) {
                                        RailSwitchAction.COMMIT_AND_COLLAPSE -> {
                                            onCommitAndMoveRight(item.route)
                                        }
                                        else -> {
                                            onMoveFocusToContent()
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }

            // Quiet bottom micro-anchor visible only when expanded (zero extra focus stops)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .padding(start = 16.dp, end = 12.dp)
                    .focusProperties { canFocus = false }
                    .graphicsLayer {
                        alpha = ((expandProgress - 0.30f) / 0.70f).coerceIn(0f, 1f)
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start,
            ) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(ObsidianSettingsTokens.SwitchAmber.copy(alpha = 0.55f)),
                )
                Spacer(modifier = Modifier.width(7.dp))
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.8.sp,
                    ),
                    color = Color.White.copy(alpha = 0.34f),
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    softWrap = false,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RailNavButton(
    item: NexTVNavItem,
    itemIndex: Int,
    isSelected: Boolean,
    isExpanded: Boolean,
    expandProgress: Float,
    animatedActiveIndexState: State<Float>,
    labelSlidePx: Float,
    focusEnabled: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onActivate: () -> Unit,
    onMoveRight: () -> Unit,
) {
    val collapsedDotAlpha = (1f - expandProgress * 2.5f).coerceIn(0f, 1f)
    val showCollapsedDot = shouldShowCollapsedRailActiveDot(
        isSelected = isSelected,
        isExpanded = isExpanded,
    ) && collapsedDotAlpha > 0.01f
    val staggerDelay = itemIndex * 0.035f
    val labelProgress = ((expandProgress - 0.12f - staggerDelay) / 0.62f).coerceIn(0f, 1f)
    val highlightProximity = computeRailItemHighlightProximity(animatedActiveIndexState.value, itemIndex)
    val isVisuallyHighlighted = if (expandProgress < 0.5f) isSelected else highlightProximity >= 0.5f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(RAIL_ITEM_HEIGHT),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (showCollapsedDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 5.dp)
                    .size(4.dp)
                    .graphicsLayer { alpha = collapsedDotAlpha }
                    .clip(CircleShape)
                    .background(ObsidianSettingsTokens.SwitchAmber),
            )
        }

        val buttonModifier = if (expandProgress > 0.05f) {
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .height(RAIL_ITEM_HEIGHT)
        } else {
            Modifier
                .padding(start = 7.dp)
                .size(RAIL_ITEM_HEIGHT)
        }

        Surface(
            onClick = onActivate,
            modifier = buttonModifier
                .focusRequester(focusRequester)
                .focusProperties { canFocus = focusEnabled }
                .onFocusChanged { focusState ->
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
            shape = ClickableSurfaceDefaults.shape(shape = RAIL_PILL_SHAPE),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = Color.White,
                focusedContainerColor = Color.Transparent,
                focusedContentColor = Color.White,
                pressedContainerColor = Color(0x14FFFFFF),
                pressedContentColor = Color.White,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            border = ClickableSurfaceDefaults.border(
                border = Border.None,
                focusedBorder = Border.None,
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.CenterStart,
            ) {
                // Keep icon anchored at x = 25.dp in both collapsed (7+9+9) and expanded (8+8+9) states
                Icon(
                    imageVector = if (isVisuallyHighlighted) item.icon else item.unselectedIcon,
                    contentDescription = item.label,
                    modifier = Modifier
                        .padding(start = if (expandProgress > 0.05f) 8.dp else 9.dp)
                        .size(18.dp)
                        .graphicsLayer {
                            val proximity = computeRailItemHighlightProximity(
                                animatedActiveIndex = animatedActiveIndexState.value,
                                itemIndex = itemIndex,
                            )
                            val collapsedAlpha = if (isSelected) 0.94f else 0.54f
                            val expandedAlpha = 0.54f + 0.46f * proximity
                            val targetScale = 1f + ((0.96f + 0.10f * proximity) - 1f) * expandProgress
                            scaleX = targetScale
                            scaleY = targetScale
                            alpha = collapsedAlpha + (expandedAlpha - collapsedAlpha) * expandProgress
                        },
                )
                if (expandProgress > 0.08f) {
                    Text(
                        text = item.shortLabel,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 13.sp,
                            letterSpacing = 0.1.sp,
                        ),
                        fontWeight = if (highlightProximity >= 0.5f) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        softWrap = false,
                        modifier = Modifier
                            .padding(start = 37.dp, end = 10.dp)
                            .graphicsLayer {
                                val proximity = computeRailItemHighlightProximity(
                                    animatedActiveIndex = animatedActiveIndexState.value,
                                    itemIndex = itemIndex,
                                )
                                val highlightAlpha = 0.54f + 0.46f * proximity
                                alpha = labelProgress * highlightAlpha
                                translationX = (1f - labelProgress) * -labelSlidePx
                            },
                    )
                }
            }
        }
    }
}

package com.nextv.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.appleTvFocusBloom
import kotlinx.coroutines.delay
import kotlin.math.pow

/**
 * Neutral OLED obsidian palette tokens for the streamlined Phase 16 Settings experience.
 * Zero blue/navy tint; warm amber is reserved strictly for active capsule toggle tracks/glows.
 */
object ObsidianSettingsTokens {
    val Ground = Color(0xFF08090C)
    val Surface = Color(0xFF111318)
    val CategoryActive = Color(0xFF181B22)
    val CategoryFocused = Color(0xFF20242D)
    val RowFocused = Color(0x16FFFFFF)
    val Hairline = Color(0x16FFFFFF)
    val VerticalDivider = Color(0x16FFFFFF)
    val SectionLabel = Color(0xFF7E8594)
    val HelperText = Color(0xFF8E94A0)
    val ValueMuted = Color(0xFF8E94A0)
    val TitlePrimary = Color(0xFFF2F4F7)
    val Destructive = Color(0xFFEF6C66)
    val DestructiveFocused = Color(0xFFFF8A85)
    val SwitchOffTrack = Color(0xFF24272F)
    val SwitchOffBorder = Color(0x24FFFFFF)
    val SwitchOffThumb = Color(0xFF8F95A3)
    val SwitchAmber = Color(0xFFE5A93C)
    val SwitchAmberDark = Color(0xFF8C621B)
    val SwitchAmberGlow = Color(0xFFF3C56B)
}

/**
 * Slim capsule toggle switch (40.dp x 22.dp) with animated thumb slide, muted charcoal off-track,
 * and warm amber glow active track.
 */
@Composable
fun ObsidianCapsuleSwitch(
    checked: Boolean,
    modifier: Modifier = Modifier,
) {
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 21.dp else 3.dp,
        animationSpec = tween(durationMillis = 160),
        label = "capsuleThumbOffset",
    )
    val trackStart by animateColorAsState(
        targetValue = if (checked) ObsidianSettingsTokens.SwitchAmberDark else ObsidianSettingsTokens.SwitchOffTrack,
        animationSpec = tween(durationMillis = 160),
        label = "capsuleTrackStart",
    )
    val trackEnd by animateColorAsState(
        targetValue = if (checked) ObsidianSettingsTokens.SwitchAmber else ObsidianSettingsTokens.SwitchOffTrack,
        animationSpec = tween(durationMillis = 160),
        label = "capsuleTrackEnd",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) {
            ObsidianSettingsTokens.SwitchAmberGlow.copy(alpha = 0.70f)
        } else {
            ObsidianSettingsTokens.SwitchOffBorder
        },
        animationSpec = tween(durationMillis = 160),
        label = "capsuleBorderColor",
    )

    Box(
        modifier = modifier
            .drawBehind {
                if (!checked) return@drawBehind
                val spreadPx = 6.dp.toPx()
                val baseCorner = size.height / 2f
                val passes = 4
                for (step in passes downTo 1) {
                    val t = step.toFloat() / passes.toFloat()
                    val exp = spreadPx * t
                    val alpha = (0.28f * (1f - t).coerceAtLeast(0.08f).pow(1.8f) * 0.5f).coerceIn(0f, 1f)
                    drawRoundRect(
                        color = ObsidianSettingsTokens.SwitchAmber.copy(alpha = alpha),
                        topLeft = Offset(-exp, -exp),
                        size = Size(size.width + exp * 2f, size.height + exp * 2f),
                        cornerRadius = CornerRadius(baseCorner + exp, baseCorner + exp),
                    )
                }
            }
            .width(40.dp)
            .height(22.dp)
            .clip(CircleShape)
            .background(Brush.horizontalGradient(listOf(trackStart, trackEnd)))
            .border(CinematicGlass.TopLitGlassStrokeWidth, borderColor, CircleShape),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (checked) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                ObsidianSettingsTokens.SwitchAmberGlow.copy(alpha = 0.24f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
        }
        val thumbBrush = if (checked) {
            Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFF6DF),
                    Color(0xFFF5C76B),
                ),
            )
        } else {
            Brush.radialGradient(
                colors = listOf(
                    Color(0xFFB3B8C4),
                    ObsidianSettingsTokens.SwitchOffThumb,
                ),
            )
        }
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(16.dp)
                .clip(CircleShape)
                .background(thumbBrush),
        )
    }
}

/**
 * Quiet uppercase letter-spaced section header paired with a 0.75.dp bottom hairline.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SettingsSectionHeader(
    title: String,
    topPadding: Dp = 18.dp,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = topPadding),
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                letterSpacing = 1.4.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = ObsidianSettingsTokens.SectionLabel,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.75.dp)
                .background(ObsidianSettingsTokens.Hairline),
        )
    }
}

/**
 * Single full-width hairline toggle row (48.dp) with an embedded [ObsidianCapsuleSwitch].
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SettingsHairlineToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onFocused: () -> Unit = {},
    focusRequester: FocusRequester? = null,
    leftFocusRequester: FocusRequester? = null,
    enabled: Boolean = true,
    showBottomDivider: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    var isFocused by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        Surface(
            onClick = { onCheckedChange(!checked) },
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .appleTvFocusBloom(
                    isFocused = isFocused,
                    cornerRadius = 10.dp,
                    focusedScale = 1.015f,
                    maxAlpha = 0.18f,
                    spread = 7.dp,
                )
                .height(48.dp)
                .then(
                    if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier,
                )
                .focusProperties {
                    if (leftFocusRequester != null) left = leftFocusRequester
                    right = FocusRequester.Cancel
                }
                .onFocusChanged { state ->
                    isFocused = state.isFocused
                    if (state.isFocused) onFocused()
                },
            shape = ClickableSurfaceDefaults.shape(shape = shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = ObsidianSettingsTokens.TitlePrimary,
                focusedContainerColor = ObsidianSettingsTokens.RowFocused,
                focusedContentColor = Color.White,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = ObsidianSettingsTokens.SectionLabel,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(border = BorderStroke(0.dp, Color.Transparent), shape = shape),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = shape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 14.sp,
                        fontWeight = if (isFocused) FontWeight.Medium else FontWeight.Normal,
                    ),
                    color = if (enabled) ObsidianSettingsTokens.TitlePrimary else ObsidianSettingsTokens.SectionLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 16.dp),
                )
                ObsidianCapsuleSwitch(checked = checked)
            }
        }
        if (showBottomDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.75.dp)
                    .background(if (isFocused) Color.Transparent else ObsidianSettingsTokens.Hairline),
            )
        }
    }
}

/**
 * Single full-width hairline selector row (48.dp) showing the active value and caret (`▾`).
 * Pressing DPAD_CENTER opens [MinimalFilterMenuDialog]; DPAD_LEFT always exits cleanly back to
 * the left category list.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun <T> SettingsHairlineSelectRow(
    title: String,
    valueLabel: String,
    options: List<MinimalFilterMenuOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    dialogSubtitle: String? = null,
    onFocused: () -> Unit = {},
    focusRequester: FocusRequester? = null,
    leftFocusRequester: FocusRequester? = null,
    enabled: Boolean = true,
    showBottomDivider: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    var isFocused by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var restoreFocusTrigger by remember { mutableStateOf(false) }
    val rowFocusRequester = remember { FocusRequester() }

    LaunchedEffect(restoreFocusTrigger) {
        if (restoreFocusTrigger) {
            for (attempt in 0 until 6) {
                withFrameNanos { }
                val ok = runCatching { rowFocusRequester.requestFocus() }.getOrElse { false }
                if (ok && isFocused) break
            }
            if (!isFocused) {
                delay(40L)
                withFrameNanos { }
                if (!isFocused) {
                    runCatching { rowFocusRequester.requestFocus() }
                }
            }
            restoreFocusTrigger = false
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Surface(
            onClick = { showMenu = true },
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .appleTvFocusBloom(
                    isFocused = isFocused,
                    cornerRadius = 10.dp,
                    focusedScale = 1.015f,
                    maxAlpha = 0.18f,
                    spread = 7.dp,
                )
                .height(48.dp)
                .then(
                    if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier,
                )
                .focusRequester(rowFocusRequester)
                .focusProperties {
                    if (leftFocusRequester != null) left = leftFocusRequester
                    right = FocusRequester.Cancel
                }
                .onFocusChanged { state ->
                    isFocused = state.isFocused
                    if (state.isFocused) onFocused()
                },
            shape = ClickableSurfaceDefaults.shape(shape = shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = ObsidianSettingsTokens.TitlePrimary,
                focusedContainerColor = ObsidianSettingsTokens.RowFocused,
                focusedContentColor = Color.White,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = ObsidianSettingsTokens.SectionLabel,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(border = BorderStroke(0.dp, Color.Transparent), shape = shape),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = shape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 14.sp,
                        fontWeight = if (isFocused) FontWeight.Medium else FontWeight.Normal,
                    ),
                    color = if (enabled) ObsidianSettingsTokens.TitlePrimary else ObsidianSettingsTokens.SectionLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 16.dp),
                )
                Text(
                    text = "$valueLabel  ▾",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.5.sp,
                        fontWeight = if (isFocused) FontWeight.Medium else FontWeight.Normal,
                    ),
                    color = when {
                        !enabled -> ObsidianSettingsTokens.SectionLabel
                        isFocused -> Color.White
                        else -> ObsidianSettingsTokens.ValueMuted
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showBottomDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.75.dp)
                    .background(if (isFocused) Color.Transparent else ObsidianSettingsTokens.Hairline),
            )
        }
    }

    if (showMenu) {
        MinimalFilterMenuDialog(
            title = title,
            subtitle = dialogSubtitle,
            options = options,
            selectedValue = selectedValue,
            onSelect = { chosen ->
                onSelect(chosen)
            },
            onDismiss = {
                showMenu = false
                restoreFocusTrigger = true
            },
        )
    }
}

/**
 * Single full-width hairline action row (48.dp) with optional concise right-side status and chevron (`▸`).
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SettingsHairlineActionRow(
    title: String,
    statusText: String? = null,
    showChevron: Boolean = true,
    isDestructive: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
    onFocused: () -> Unit = {},
    focusRequester: FocusRequester? = null,
    leftFocusRequester: FocusRequester? = null,
    showBottomDivider: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    var isFocused by remember { mutableStateOf(false) }

    val titleColor = when {
        !enabled -> ObsidianSettingsTokens.SectionLabel
        isDestructive && isFocused -> ObsidianSettingsTokens.DestructiveFocused
        isDestructive -> ObsidianSettingsTokens.Destructive
        isFocused -> Color.White
        else -> ObsidianSettingsTokens.TitlePrimary
    }
    val statusColor = when {
        !enabled -> ObsidianSettingsTokens.SectionLabel
        isFocused -> Color.White
        else -> ObsidianSettingsTokens.ValueMuted
    }
    val rightText = buildString {
        if (!statusText.isNullOrBlank()) {
            append(statusText)
        }
        if (showChevron) {
            if (isNotEmpty()) append("  ")
            append("▸")
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .appleTvFocusBloom(
                    isFocused = isFocused,
                    cornerRadius = 10.dp,
                    focusedScale = 1.015f,
                    maxAlpha = 0.18f,
                    spread = 7.dp,
                )
                .height(48.dp)
                .then(
                    if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier,
                )
                .focusProperties {
                    if (leftFocusRequester != null) left = leftFocusRequester
                    right = FocusRequester.Cancel
                }
                .onFocusChanged { state ->
                    isFocused = state.isFocused
                    if (state.isFocused) onFocused()
                },
            shape = ClickableSurfaceDefaults.shape(shape = shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = titleColor,
                focusedContainerColor = ObsidianSettingsTokens.RowFocused,
                focusedContentColor = titleColor,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = ObsidianSettingsTokens.SectionLabel,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(border = BorderStroke(0.dp, Color.Transparent), shape = shape),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = shape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 14.sp,
                        fontWeight = if (isFocused) FontWeight.Medium else FontWeight.Normal,
                    ),
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 16.dp),
                )
                if (rightText.isNotEmpty()) {
                    Text(
                        text = rightText,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.5.sp,
                            fontWeight = if (isFocused) FontWeight.Medium else FontWeight.Normal,
                        ),
                        color = statusColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (showBottomDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.75.dp)
                    .background(if (isFocused) Color.Transparent else ObsidianSettingsTokens.Hairline),
            )
        }
    }
}

data class ObsidianActionSheetOption(
    val label: String,
    val subtitle: String? = null,
    val isDestructive: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * Compact neutral obsidian action sheet dialog for profile, account, and add-on management.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ObsidianActionSheetDialog(
    title: String,
    subtitle: String? = null,
    options: List<ObsidianActionSheetOption>,
    onDismiss: () -> Unit,
) {
    val firstEnabledIndex = options.indexOfFirst { it.enabled }.coerceAtLeast(0)
    val initialRequester = remember { FocusRequester() }
    var armedForConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { initialRequester.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler(enabled = true) { onDismiss() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f))
                .pointerInput(Unit) {
                    detectTapGestures { onDismiss() }
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .width(380.dp)
                    .heightIn(max = 460.dp)
                    .clip(CinematicGlass.DialogShape)
                    .background(Color(0xF5101216))
                    .border(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                        CinematicGlass.DialogShape,
                    )
                    .pointerInput(Unit) {
                        detectTapGestures { }
                    }
                    .onPreviewKeyEvent { keyEvent ->
                        val isConfirmKey = keyEvent.key == Key.DirectionCenter ||
                            keyEvent.key == Key.Enter ||
                            keyEvent.key == Key.NumPadEnter
                        when {
                            keyEvent.type == KeyEventType.KeyDown &&
                                (keyEvent.key == Key.Back || keyEvent.key == Key.Escape) -> {
                                onDismiss()
                                true
                            }
                            isConfirmKey && keyEvent.type == KeyEventType.KeyDown &&
                                keyEvent.nativeKeyEvent.repeatCount > 0 -> {
                                true
                            }
                            isConfirmKey && keyEvent.type == KeyEventType.KeyDown &&
                                keyEvent.nativeKeyEvent.repeatCount == 0 -> {
                                armedForConfirm = true
                                false
                            }
                            isConfirmKey && keyEvent.type == KeyEventType.KeyUp -> {
                                if (!armedForConfirm) {
                                    true
                                } else {
                                    armedForConfirm = false
                                    false
                                }
                            }
                            else -> false
                        }
                    }
                    .padding(vertical = 10.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = ObsidianSettingsTokens.TitlePrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianSettingsTokens.HelperText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .height(0.75.dp)
                        .background(ObsidianSettingsTokens.Hairline),
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                ) {
                    itemsIndexed(options) { index, option ->
                        val rowShape = RoundedCornerShape(0.dp)
                        val textColor = when {
                            !option.enabled -> ObsidianSettingsTokens.SectionLabel
                            option.isDestructive -> ObsidianSettingsTokens.Destructive
                            else -> ObsidianSettingsTokens.TitlePrimary
                        }
                        Surface(
                            onClick = {
                                onDismiss()
                                option.onClick()
                            },
                            enabled = option.enabled,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 42.dp)
                                .then(
                                    if (index == firstEnabledIndex) {
                                        Modifier.focusRequester(initialRequester)
                                    } else {
                                        Modifier
                                    },
                                ),
                            shape = ClickableSurfaceDefaults.shape(shape = rowShape),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = Color.Transparent,
                                contentColor = textColor,
                                focusedContainerColor = ObsidianSettingsTokens.RowFocused,
                                focusedContentColor = if (option.isDestructive) ObsidianSettingsTokens.DestructiveFocused else Color.White,
                                disabledContainerColor = Color.Transparent,
                                disabledContentColor = ObsidianSettingsTokens.SectionLabel,
                            ),
                            border = ClickableSurfaceDefaults.border(
                                border = Border(border = BorderStroke(0.dp, Color.Transparent), shape = rowShape),
                                focusedBorder = Border(
                                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                                    shape = rowShape,
                                ),
                            ),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = option.label,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (!option.subtitle.isNullOrBlank()) {
                                        Text(
                                            text = option.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ObsidianSettingsTokens.HelperText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (index < options.lastIndex) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp)
                                            .height(0.75.dp)
                                            .background(Color(0x14FFFFFF)),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact neutral obsidian confirmation dialog for destructive or maintenance actions.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ObsidianConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String = "Confirm",
    cancelLabel: String = "Cancel",
    isDestructive: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cancelFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { cancelFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler(enabled = true) { onDismiss() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        (keyEvent.key == Key.Back || keyEvent.key == Key.Escape)
                    ) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .width(420.dp)
                    .clip(CinematicGlass.DialogShape)
                    .background(Color(0xF5101216))
                    .border(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                        CinematicGlass.DialogShape,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = ObsidianSettingsTokens.TitlePrimary,
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                    color = ObsidianSettingsTokens.ValueMuted,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    val btnShape = RoundedCornerShape(10.dp)
                    var isCancelFocused by remember { mutableStateOf(false) }
                    var isConfirmFocused by remember { mutableStateOf(false) }

                    Surface(
                        onClick = onDismiss,
                        modifier = Modifier
                            .appleTvFocusBloom(
                                isFocused = isCancelFocused,
                                cornerRadius = 10.dp,
                                focusedScale = 1.03f,
                                maxAlpha = 0.22f,
                                spread = 8.dp,
                            )
                            .height(39.dp)
                            .focusRequester(cancelFocus)
                            .onFocusChanged { isCancelFocused = it.isFocused },
                        shape = ClickableSurfaceDefaults.shape(shape = btnShape),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = CinematicGlass.GlassButtonFill,
                            contentColor = ObsidianSettingsTokens.TitlePrimary,
                            focusedContainerColor = CinematicGlass.GlassButtonFocusedFill,
                            focusedContentColor = Color.White,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(
                                border = BorderStroke(
                                    CinematicGlass.TopLitGlassStrokeWidth,
                                    CinematicGlass.TopLitGlassBorderBrush,
                                ),
                                shape = btnShape,
                            ),
                            focusedBorder = Border(
                                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                                shape = btnShape,
                            ),
                        ),
                        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = cancelLabel,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 13.5.sp,
                                    letterSpacing = 0.1.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            onDismiss()
                            onConfirm()
                        },
                        modifier = Modifier
                            .appleTvFocusBloom(
                                isFocused = isConfirmFocused,
                                cornerRadius = 10.dp,
                                focusedScale = 1.03f,
                                glowColor = if (isDestructive) Color(0xFFEF6C66) else Color.White,
                                maxAlpha = 0.26f,
                                spread = 9.dp,
                            )
                            .height(39.dp)
                            .onFocusChanged { isConfirmFocused = it.isFocused },
                        shape = ClickableSurfaceDefaults.shape(shape = btnShape),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isDestructive) Color(0x28E53935) else CinematicGlass.PrimaryCtaFill,
                            contentColor = if (isDestructive) ObsidianSettingsTokens.DestructiveFocused else ObsidianSettingsTokens.Ground,
                            focusedContainerColor = if (isDestructive) Color(0xFFE53935) else CinematicGlass.PrimaryCtaFill,
                            focusedContentColor = if (isDestructive) Color.White else ObsidianSettingsTokens.Ground,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(
                                border = if (isDestructive) {
                                    BorderStroke(
                                        CinematicGlass.TopLitGlassStrokeWidth,
                                        ObsidianSettingsTokens.Destructive.copy(alpha = 0.55f),
                                    )
                                } else {
                                    BorderStroke(
                                        CinematicGlass.TopLitGlassStrokeWidth,
                                        CinematicGlass.TopLitGlassBorderStrongBrush,
                                    )
                                },
                                shape = btnShape,
                            ),
                            focusedBorder = Border(
                                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                                shape = btnShape,
                            ),
                        ),
                        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = confirmLabel,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 13.5.sp,
                                    letterSpacing = 0.1.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

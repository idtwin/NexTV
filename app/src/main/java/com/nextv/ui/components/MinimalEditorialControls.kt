package com.nextv.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.NexTVAmber

/**
 * Borderless Apple TV+ / Infuse-style underline search bar preserving non-trapping 5-way D-pad editing.
 * DPAD_CENTER enters typing mode; DPAD_DOWN exits directly into tabs/filters/results;
 * DPAD_LEFT at start jumps cleanly back to the floating navigation rail; BACK exits editing.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun MinimalUnderlineSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    placeholder: String,
    searchFocusRequester: FocusRequester,
    leftFocusRequester: FocusRequester,
    downFocusRequester: FocusRequester,
    rightFocusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    height: Dp = 40.dp,
    modifier: Modifier = Modifier,
) {
    var isBoxFocused by remember { mutableStateOf(false) }
    var isEditing by remember { mutableStateOf(false) }
    var wasTextFieldFocused by remember { mutableStateOf(false) }
    var isClearFocused by remember { mutableStateOf(false) }
    var textFieldValue by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    val textFieldFocusRequester = remember { FocusRequester() }
    val clearFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val hostView = LocalView.current

    if (textFieldValue.text != query) {
        textFieldValue = TextFieldValue(text = query, selection = TextRange(query.length))
    }

    fun exitEditingTo(target: FocusRequester?) {
        hideTvSoftKeyboard(hostView, keyboardController)
        val moved = if (target != null) {
            runCatching { target.requestFocus() }.getOrElse { false }
        } else {
            false
        }
        if (!moved) {
            runCatching { searchFocusRequester.requestFocus() }
        }
        isEditing = false
    }

    BackHandler(enabled = isEditing) {
        if (isTvImeVisible(hostView)) {
            hideTvSoftKeyboard(hostView, keyboardController)
        } else {
            exitEditingTo(searchFocusRequester)
        }
    }

    LaunchedEffect(isEditing) {
        if (isEditing) {
            withFrameNanos { }
            runCatching { textFieldFocusRequester.requestFocus() }
            withFrameNanos { }
            showTvSoftKeyboard(hostView, keyboardController)
        }
    }

    val activeHighlight = isBoxFocused || isEditing
    val underlineColor by animateColorAsState(
        targetValue = if (activeHighlight) Color.White else Color.White.copy(alpha = 0.24f),
        animationSpec = tween(durationMillis = 150),
        label = "searchUnderlineColor",
    )
    val effectiveRightTarget = when {
        query.isNotEmpty() -> clearFocusRequester
        rightFocusRequester != null -> rightFocusRequester
        else -> null
    }

    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(height)
                    .focusRequester(searchFocusRequester)
                    .focusProperties {
                        left = leftFocusRequester
                        down = downFocusRequester
                        if (upFocusRequester != null) {
                            up = upFocusRequester
                        }
                        right = effectiveRightTarget ?: FocusRequester.Cancel
                    }
                    .onFocusChanged { state ->
                        isBoxFocused = state.hasFocus
                        if (!state.hasFocus) {
                            isEditing = false
                        }
                    }
                    .onPreviewKeyEvent { keyEvent ->
                        if (wasTextFieldFocused || keyEvent.type != KeyEventType.KeyDown) {
                            return@onPreviewKeyEvent false
                        }
                        when (keyEvent.key) {
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                isEditing = true
                                true
                            }
                            Key.DirectionDown -> {
                                keyboardController?.hide()
                                runCatching { downFocusRequester.requestFocus() }
                                true
                            }
                            Key.DirectionUp -> {
                                if (upFocusRequester != null) {
                                    keyboardController?.hide()
                                    runCatching { upFocusRequester.requestFocus() }
                                    true
                                } else {
                                    false
                                }
                            }
                            Key.DirectionLeft -> {
                                keyboardController?.hide()
                                runCatching { leftFocusRequester.requestFocus() }
                                true
                            }
                            Key.DirectionRight -> {
                                if (effectiveRightTarget != null) {
                                    keyboardController?.hide()
                                    runCatching { effectiveRightTarget.requestFocus() }
                                }
                                true
                            }
                            else -> {
                                val unicode = keyEvent.nativeKeyEvent.unicodeChar
                                if (unicode > 0 && !Character.isISOControl(unicode)) {
                                    val updated = query + unicode.toChar()
                                    textFieldValue = TextFieldValue(
                                        text = updated,
                                        selection = TextRange(updated.length),
                                    )
                                    onQueryChange(updated)
                                    isEditing = true
                                    true
                                } else {
                                    false
                                }
                            }
                        }
                    }
                    .focusable(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = if (activeHighlight) Color.White else Color.White.copy(alpha = 0.56f),
                    modifier = Modifier.size(18.dp),
                )

                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                            color = Color.White.copy(alpha = 0.44f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = textFieldValue,
                        onValueChange = { next ->
                            textFieldValue = next
                            onQueryChange(next.text)
                        },
                        singleLine = true,
                        cursorBrush = SolidColor(Color.White),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = Color.White,
                            fontSize = 15.sp,
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { exitEditingTo(downFocusRequester) },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(textFieldFocusRequester)
                            .focusProperties {
                                canFocus = isEditing
                                down = downFocusRequester
                                if (upFocusRequester != null) {
                                    up = upFocusRequester
                                }
                            }
                            .onFocusChanged { state ->
                                if (wasTextFieldFocused && !state.isFocused) {
                                    isEditing = false
                                }
                                wasTextFieldFocused = state.isFocused
                            }
                            .onPreviewKeyEvent { keyEvent ->
                                if (keyEvent.type != KeyEventType.KeyDown) {
                                    return@onPreviewKeyEvent false
                                }
                                when (keyEvent.key) {
                                    Key.DirectionDown -> {
                                        exitEditingTo(downFocusRequester)
                                        true
                                    }
                                    Key.DirectionUp -> {
                                        if (upFocusRequester != null) {
                                            exitEditingTo(upFocusRequester)
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    Key.DirectionRight -> {
                                        val atEnd = textFieldValue.text.isEmpty() ||
                                            (textFieldValue.selection.collapsed &&
                                                textFieldValue.selection.end >= textFieldValue.text.length)
                                        if (atEnd && effectiveRightTarget != null) {
                                            exitEditingTo(effectiveRightTarget)
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    Key.DirectionLeft -> {
                                        val atStart = textFieldValue.text.isEmpty() ||
                                            (textFieldValue.selection.collapsed &&
                                                textFieldValue.selection.start == 0)
                                        if (atStart) {
                                            exitEditingTo(leftFocusRequester)
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                        showTvSoftKeyboard(hostView, keyboardController)
                                        true
                                    }
                                    Key.Back, Key.Escape -> {
                                        if (isTvImeVisible(hostView)) {
                                            hideTvSoftKeyboard(hostView, keyboardController)
                                        } else {
                                            exitEditingTo(searchFocusRequester)
                                        }
                                        true
                                    }
                                    else -> false
                                }
                            },
                    )
                }
            }

            if (query.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .focusRequester(clearFocusRequester)
                        .focusProperties {
                            left = searchFocusRequester
                            down = downFocusRequester
                            if (upFocusRequester != null) {
                                up = upFocusRequester
                            }
                            right = rightFocusRequester ?: FocusRequester.Cancel
                        }
                        .onFocusChanged { isClearFocused = it.isFocused }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                onClear()
                                runCatching { searchFocusRequester.requestFocus() }
                            },
                        )
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.type == KeyEventType.KeyDown &&
                                (keyEvent.key == Key.DirectionCenter || keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter)
                            ) {
                                onClear()
                                runCatching { searchFocusRequester.requestFocus() }
                                true
                            } else {
                                false
                            }
                        }
                        .focusable()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = if (isClearFocused) Color.White else Color.White.copy(alpha = 0.60f),
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isClearFocused) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isClearFocused) Color.White else Color.White.copy(alpha = 0.64f),
                        maxLines = 1,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (activeHighlight) 2.dp else 1.dp)
                .background(underlineColor),
        )
    }
}

/**
 * Clean horizontal text-only tabs with a crisp 2dp white underline beneath the active tab.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun <T> EditorialUnderlineTabs(
    tabs: List<T>,
    selectedTab: T,
    labelProvider: (T) -> String,
    onSelect: (T) -> Unit,
    tabRequesters: Map<T, FocusRequester>,
    leftFocusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    trailingHint: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, tab ->
                    val isSelected = tab == selectedTab
                    var isFocused by remember { mutableStateOf(false) }
                    val requester = tabRequesters[tab] ?: remember { FocusRequester() }
                    val textColor by animateColorAsState(
                        targetValue = when {
                            isFocused -> Color.White
                            isSelected -> Color.White
                            else -> Color.White.copy(alpha = 0.54f)
                        },
                        animationSpec = tween(durationMillis = 120),
                        label = "tabTextColor",
                    )
                    val indicatorColor by animateColorAsState(
                        targetValue = when {
                            isSelected -> Color.White
                            isFocused -> Color.White.copy(alpha = 0.45f)
                            else -> Color.Transparent
                        },
                        animationSpec = tween(durationMillis = 120),
                        label = "tabIndicatorColor",
                    )

                    Column(
                        modifier = Modifier
                            .focusRequester(requester)
                            .focusProperties {
                                if (index == 0) {
                                    left = leftFocusRequester ?: FocusRequester.Cancel
                                }
                                if (upFocusRequester != null) up = upFocusRequester
                                if (downFocusRequester != null) down = downFocusRequester
                            }
                            .onFocusChanged { isFocused = it.isFocused }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onSelect(tab) },
                            )
                            .onPreviewKeyEvent { keyEvent ->
                                if (keyEvent.type == KeyEventType.KeyDown &&
                                    (keyEvent.key == Key.DirectionCenter || keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter)
                                ) {
                                    onSelect(tab)
                                    true
                                } else {
                                    false
                                }
                            }
                            .focusable(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = labelProvider(tab),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 14.sp,
                                letterSpacing = 0.2.sp,
                            ),
                            fontWeight = if (isSelected || isFocused) FontWeight.SemiBold else FontWeight.Normal,
                            color = textColor,
                            maxLines = 1,
                            modifier = Modifier.padding(vertical = 7.dp),
                        )
                        Box(
                            modifier = Modifier
                                .width(48.dp)
                                .height(2.dp)
                                .background(indicatorColor),
                        )
                    }
                }
            }
            if (!trailingHint.isNullOrBlank()) {
                Text(
                    text = trailingHint,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        letterSpacing = 0.2.sp,
                    ),
                    color = Color(0xFF727782),
                    maxLines = 1,
                    modifier = Modifier.padding(start = 16.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.10f)),
        )
    }
}

data class HairlineFilterItem(
    val id: String,
    val label: String,
    val isActive: Boolean = false,
    val showCaret: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * Unboxed flat horizontal filter strip separated by subtle vertical hairlines, zero pill outlines.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HairlineFilterStrip(
    items: List<HairlineFilterItem>,
    itemRequesters: Map<String, FocusRequester>,
    leftFocusRequester: FocusRequester,
    showReset: Boolean = false,
    onReset: (() -> Unit)? = null,
    resetFocusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    height: Dp = 30.dp,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                if (index > 0) {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .width(1.dp)
                            .height(13.dp)
                            .background(Color.White.copy(alpha = 0.16f)),
                    )
                }

                var isFocused by remember { mutableStateOf(false) }
                val requester = itemRequesters[item.id] ?: remember { FocusRequester() }
                val textColor by animateColorAsState(
                    targetValue = when {
                        isFocused -> Color.White
                        item.isActive -> Color.White.copy(alpha = 0.96f)
                        else -> Color.White.copy(alpha = 0.72f)
                    },
                    animationSpec = tween(durationMillis = 120),
                    label = "filterItemTextColor",
                )
                val underlineColor = when {
                    isFocused -> Color.White
                    item.isActive -> NexTVAmber.copy(alpha = 0.75f)
                    else -> Color.Transparent
                }
                val displayLabel = if (item.showCaret) "${item.label} ▾" else item.label

                Column(
                    modifier = Modifier
                        .focusRequester(requester)
                        .focusProperties {
                            if (index == 0) left = leftFocusRequester
                            if (upFocusRequester != null) up = upFocusRequester
                            if (downFocusRequester != null) down = downFocusRequester
                        }
                        .onFocusChanged { isFocused = it.isFocused }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = item.onClick,
                        )
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.type == KeyEventType.KeyDown &&
                                (keyEvent.key == Key.DirectionCenter || keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter)
                            ) {
                                item.onClick()
                                true
                            } else {
                                false
                            }
                        }
                        .focusable()
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = displayLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            letterSpacing = 0.2.sp,
                        ),
                        fontWeight = if (isFocused || item.isActive) FontWeight.SemiBold else FontWeight.Normal,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .width(24.dp)
                            .height(2.dp)
                            .background(underlineColor),
                    )
                }
            }
        }

        if (showReset && onReset != null) {
            var isResetFocused by remember { mutableStateOf(false) }
            val resetReq = resetFocusRequester ?: remember { FocusRequester() }
            Column(
                modifier = Modifier
                    .padding(start = 12.dp)
                    .focusRequester(resetReq)
                    .focusProperties {
                        if (upFocusRequester != null) up = upFocusRequester
                        if (downFocusRequester != null) down = downFocusRequester
                    }
                    .onFocusChanged { isResetFocused = it.isFocused }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onReset,
                    )
                    .onPreviewKeyEvent { keyEvent ->
                        if (keyEvent.type == KeyEventType.KeyDown &&
                            (keyEvent.key == Key.DirectionCenter || keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter)
                        ) {
                            onReset()
                            true
                        } else {
                            false
                        }
                    }
                    .focusable()
                    .padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Reset",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.sp,
                        letterSpacing = 0.2.sp,
                    ),
                    fontWeight = if (isResetFocused) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isResetFocused) Color.White else Color.White.copy(alpha = 0.56f),
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .height(2.dp)
                        .background(if (isResetFocused) Color.White else Color.Transparent),
                )
            }
        }
    }
}

data class MinimalFilterMenuOption<T>(
    val value: T,
    val label: String,
    val subtitle: String? = null,
)

/**
 * Compact frosted glass filter selection dialog. Selecting any row applies immediately
 * and closes the menu; BACK / ESC dismisses cleanly so the caller can restore focus.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun <T> MinimalFilterMenuDialog(
    title: String,
    options: List<MinimalFilterMenuOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
) {
    val selectedIndex = options.indexOfFirst { it.value == selectedValue }.coerceAtLeast(0)
    val initialRequester = remember { FocusRequester() }

    LaunchedEffect(options.size) {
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
                .background(Color.Black.copy(alpha = 0.56f))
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
                .focusProperties { canFocus = false }
                .pointerInput(Unit) {
                    detectTapGestures { onDismiss() }
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .width(340.dp)
                    .heightIn(max = 420.dp)
                    .clip(CinematicGlass.DialogShape)
                    .background(CinematicGlass.GlassDrawerFill)
                    .border(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                        CinematicGlass.DialogShape,
                    )
                    .focusProperties { canFocus = false }
                    .pointerInput(Unit) {
                        detectTapGestures { }
                    }
                    .padding(vertical = 10.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = title.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            letterSpacing = 1.2.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color.White.copy(alpha = 0.62f),
                        maxLines = 1,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = CinematicGlass.MutedMeta,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .height(0.75.dp)
                        .background(Color.White.copy(alpha = 0.10f)),
                )

                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    itemsIndexed(options) { index, option ->
                        val isSelected = option.value == selectedValue
                        val rowShape = RoundedCornerShape(0.dp)
                        Surface(
                            onClick = {
                                onSelect(option.value)
                                onDismiss()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 42.dp)
                                .then(
                                    if (index == selectedIndex) {
                                        Modifier.focusRequester(initialRequester)
                                    } else {
                                        Modifier
                                    },
                                ),
                            shape = ClickableSurfaceDefaults.shape(shape = rowShape),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = Color.Transparent,
                                contentColor = if (isSelected) Color.White else Color.White.copy(alpha = 0.78f),
                                focusedContainerColor = Color.White.copy(alpha = 0.16f),
                                focusedContentColor = Color.White,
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
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = option.label,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                                            fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (!option.subtitle.isNullOrBlank()) {
                                            Text(
                                                text = option.subtitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = CinematicGlass.MutedMeta,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected",
                                            tint = Color.White,
                                            modifier = Modifier
                                                .padding(start = 10.dp)
                                                .size(16.dp),
                                        )
                                    }
                                }
                                if (index < options.lastIndex) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 18.dp)
                                            .height(0.75.dp)
                                            .background(Color.White.copy(alpha = 0.08f)),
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
 * Frosted corner micro-badge shown on watched movies and completed episodes.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun WatchedCornerBadge(
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Color(0xCC101216))
            .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(11.dp),
        )
        Text(
            text = "WATCHED",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                letterSpacing = 0.5.sp,
            ),
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
        )
    }
}

/**
 * Warm frosted amber/gold counter badge for Watchlist & Continue Watching series with unwatched aired episodes.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NewEpisodesCornerBadge(
    count: Int,
    expanded: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (count <= 0) return
    val text = if (expanded) {
        "+$count NEW EPISODE${if (count == 1) "" else "S"}"
    } else {
        "+$count NEW"
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Color(0xDE2B1D08))
            .border(1.dp, NexTVAmber.copy(alpha = 0.72f), RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                letterSpacing = 0.5.sp,
            ),
            fontWeight = FontWeight.Bold,
            color = Color(0xFFFFD67A),
            maxLines = 1,
        )
    }
}

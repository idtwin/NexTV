package com.nextv.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
 * Collapsible Cinematic Glass inline search bar that keeps a SINGLE persistent focusable container
 * mounted across collapsed and expanded states so focus never drops to the navigation rail when
 * toggling expand/collapse.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvInlineSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    collapsedLabel: String = "Search",
    expandedWidth: Dp = 248.dp,
    height: Dp = 36.dp,
    searchFocusRequester: FocusRequester = remember { FocusRequester() },
    leftFocusRequester: FocusRequester? = null,
    rightFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
) {
    var isExpanded by remember { mutableStateOf(query.isNotEmpty()) }
    var isBoxFocused by remember { mutableStateOf(false) }
    var isClearFocused by remember { mutableStateOf(false) }
    var isEditing by remember { mutableStateOf(false) }
    var wasTextFieldFocused by remember { mutableStateOf(false) }
    var textFieldValue by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    val textFieldFocusRequester = remember { FocusRequester() }
    val clearButtonRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    if (query.isNotEmpty() && !isExpanded) {
        isExpanded = true
    }
    if (textFieldValue.text != query) {
        textFieldValue = TextFieldValue(text = query, selection = TextRange(query.length))
    }

    BackHandler(enabled = isEditing) {
        isEditing = false
        keyboardController?.hide()
        runCatching { searchFocusRequester.requestFocus() }
    }

    LaunchedEffect(isEditing, isExpanded) {
        if (isEditing && isExpanded) {
            withFrameNanos { }
            runCatching { textFieldFocusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    val shape = CircleShape
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier
                .width(if (isExpanded) expandedWidth else 104.dp)
                .height(height)
                .clip(shape)
                .background(
                    if (isBoxFocused || isEditing) {
                        CinematicGlass.GlassPillFocused
                    } else {
                        CinematicGlass.GlassPillFill
                    },
                )
                .border(
                    width = if (isBoxFocused || isEditing) 2.dp else 1.dp,
                    color = if (isBoxFocused || isEditing) Color.White else CinematicGlass.GlassBorder,
                    shape = shape,
                )
                .focusRequester(searchFocusRequester)
                .focusProperties {
                    leftFocusRequester?.let { left = it }
                    downFocusRequester?.let { down = it }
                    right = if (isExpanded) {
                        clearButtonRequester
                    } else {
                        rightFocusRequester ?: FocusRequester.Cancel
                    }
                }
                .onFocusChanged { state ->
                    isBoxFocused = state.hasFocus
                    if (!state.hasFocus) {
                        isEditing = false
                        if (!isClearFocused && query.isEmpty()) {
                            isExpanded = false
                        }
                    }
                }
                .onPreviewKeyEvent { keyEvent ->
                    if (wasTextFieldFocused || keyEvent.type != KeyEventType.KeyDown) {
                        return@onPreviewKeyEvent false
                    }
                    when (keyEvent.key) {
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            isExpanded = true
                            isEditing = true
                            true
                        }

                        Key.DirectionDown -> {
                            keyboardController?.hide()
                            if (downFocusRequester != null) {
                                runCatching { downFocusRequester.requestFocus() }
                                true
                            } else {
                                false
                            }
                        }

                        Key.DirectionLeft -> {
                            keyboardController?.hide()
                            if (leftFocusRequester != null) {
                                runCatching { leftFocusRequester.requestFocus() }
                                true
                            } else {
                                false
                            }
                        }

                        Key.DirectionRight -> {
                            keyboardController?.hide()
                            val target = if (isExpanded) clearButtonRequester else rightFocusRequester
                            if (target != null) {
                                runCatching { target.requestFocus() }
                                true
                            } else {
                                false
                            }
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
                                isExpanded = true
                                isEditing = true
                                true
                            } else {
                                false
                            }
                        }
                    }
                }
                .focusable()
                .padding(horizontal = if (isExpanded) 12.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = if (isBoxFocused || isEditing) NexTVAmber else Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(16.dp),
            )

            if (!isExpanded) {
                Text(
                    text = collapsedLabel,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = Color.White.copy(alpha = 0.56f),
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
                        cursorBrush = SolidColor(NexTVAmber),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = Color.White,
                            fontSize = 12.sp,
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                isEditing = false
                                keyboardController?.hide()
                                downFocusRequester?.let { runCatching { it.requestFocus() } }
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(textFieldFocusRequester)
                            .focusProperties {
                                canFocus = isEditing && isExpanded
                                downFocusRequester?.let { down = it }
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
                                        isEditing = false
                                        keyboardController?.hide()
                                        if (downFocusRequester != null) {
                                            runCatching { downFocusRequester.requestFocus() }
                                            true
                                        } else {
                                            false
                                        }
                                    }

                                    Key.DirectionRight -> {
                                        val atEnd = textFieldValue.text.isEmpty() ||
                                            (textFieldValue.selection.collapsed &&
                                                textFieldValue.selection.end >= textFieldValue.text.length)
                                        if (atEnd) {
                                            isEditing = false
                                            keyboardController?.hide()
                                            runCatching { clearButtonRequester.requestFocus() }
                                            true
                                        } else {
                                            false
                                        }
                                    }

                                    Key.DirectionLeft -> {
                                        val atStart = textFieldValue.text.isEmpty() ||
                                            (textFieldValue.selection.collapsed &&
                                                textFieldValue.selection.start == 0)
                                        if (atStart && leftFocusRequester != null) {
                                            isEditing = false
                                            keyboardController?.hide()
                                            runCatching { leftFocusRequester.requestFocus() }
                                            true
                                        } else {
                                            false
                                        }
                                    }

                                    Key.Back, Key.Escape -> {
                                        isEditing = false
                                        keyboardController?.hide()
                                        runCatching { searchFocusRequester.requestFocus() }
                                        true
                                    }

                                    else -> false
                                }
                            },
                    )
                }
            }
        }

        if (isExpanded) {
            Surface(
                onClick = {
                    keyboardController?.hide()
                    isEditing = false
                    if (query.isNotEmpty()) {
                        onClear()
                        runCatching { searchFocusRequester.requestFocus() }
                    } else {
                        isExpanded = false
                        runCatching { searchFocusRequester.requestFocus() }
                    }
                },
                modifier = Modifier
                    .size(height)
                    .focusRequester(clearButtonRequester)
                    .onFocusChanged { state ->
                        isClearFocused = state.hasFocus
                        if (!state.hasFocus && !isBoxFocused && query.isEmpty()) {
                            isExpanded = false
                        }
                    }
                    .focusProperties {
                        left = searchFocusRequester
                        rightFocusRequester?.let { right = it }
                        downFocusRequester?.let { down = it }
                    },
                shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = CinematicGlass.GlassPillFill,
                    contentColor = Color.White,
                    focusedContainerColor = CinematicGlass.GlassPillFocused,
                    focusedContentColor = Color.White,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(
                        border = BorderStroke(1.dp, CinematicGlass.GlassBorder),
                        shape = CircleShape,
                    ),
                    focusedBorder = Border(
                        border = BorderStroke(2.dp, Color.White),
                        shape = CircleShape,
                    ),
                ),
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = if (query.isNotEmpty()) "Clear search" else "Close search",
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

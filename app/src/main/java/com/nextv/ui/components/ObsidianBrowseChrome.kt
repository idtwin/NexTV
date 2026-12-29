package com.nextv.ui.components

import android.content.Context
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed as lazyRowItemsIndexed
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.delay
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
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
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.appleTvFocusBloom

/**
 * Reusable translucent obsidian glass `Filter` + `Search` button pair used both inside
 * [ObsidianBrowseHeaderBar] (Live TV, EPG) and inline on the Movies/Series Shelf Hub action row.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ObsidianFilterSearchCluster(
    hasActiveFilter: Boolean = false,
    hasActiveSearch: Boolean = false,
    filterFocusRequester: FocusRequester,
    searchFocusRequester: FocusRequester,
    leftFocusRequester: FocusRequester,
    extraFilterFocusRequester: FocusRequester? = null,
    categoriesFocusRequester: FocusRequester? = null,
    extraCategoriesFocusRequester: FocusRequester? = null,
    categoriesLabel: String = "Categories",
    hasActiveCategory: Boolean = false,
    gridFocusRequester: FocusRequester? = null,
    azFocusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = FocusRequester.Cancel,
    downFocusRequester: FocusRequester? = null,
    rightFocusRequester: FocusRequester? = null,
    buttonHeight: Dp = 36.dp,
    onOpenCategories: (() -> Unit)? = null,
    onOpenGrid: (() -> Unit)? = null,
    onOpenAzJump: (() -> Unit)? = null,
    onOpenFilter: () -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isCategoriesFocused by remember { mutableStateOf(false) }
    var isGridFocused by remember { mutableStateOf(false) }
    var isAzFocused by remember { mutableStateOf(false) }
    var isFilterFocused by remember { mutableStateOf(false) }
    var isSearchFocused by remember { mutableStateOf(false) }
    val buttonShape = RoundedCornerShape(10.dp)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (categoriesFocusRequester != null && onOpenCategories != null) {
            Surface(
                onClick = onOpenCategories,
                modifier = Modifier
                    .appleTvFocusBloom(
                        isFocused = isCategoriesFocused,
                        cornerRadius = 10.dp,
                        focusedScale = 1.0f,
                        maxAlpha = 0.24f,
                        spread = 8.dp,
                    )
                    .height(buttonHeight)
                    .focusRequester(categoriesFocusRequester)
                    .then(
                        if (extraCategoriesFocusRequester != null) {
                            Modifier.focusRequester(extraCategoriesFocusRequester)
                        } else {
                            Modifier
                        },
                    )
                    .focusProperties {
                        left = leftFocusRequester
                        right = gridFocusRequester?.takeIf { onOpenGrid != null }
                            ?: azFocusRequester?.takeIf { onOpenAzJump != null }
                            ?: filterFocusRequester
                        if (upFocusRequester != null) up = upFocusRequester
                        if (downFocusRequester != null) down = downFocusRequester
                    }
                    .onFocusChanged { isCategoriesFocused = it.isFocused },
                shape = ClickableSurfaceDefaults.shape(shape = buttonShape),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (hasActiveCategory) {
                        CinematicGlass.GlassButtonSelectedFill
                    } else {
                        CinematicGlass.GlassButtonFill
                    },
                    contentColor = Color(0xFFF2F4F7),
                    focusedContainerColor = CinematicGlass.GlassButtonFocusedFill,
                    focusedContentColor = Color.White,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(
                        border = BorderStroke(
                            CinematicGlass.PillBorderWidth,
                            CinematicGlass.TopLitGlassBorderBrush,
                        ),
                        shape = buttonShape,
                    ),
                    focusedBorder = Border(
                        border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                        shape = buttonShape,
                    ),
                ),
                glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Category,
                        contentDescription = "Categories",
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = categoriesLabel,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.sp,
                            letterSpacing = 0.1.sp,
                        ),
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 156.dp),
                    )
                    if (hasActiveCategory) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(ObsidianSettingsTokens.SwitchAmber),
                        )
                    }
                }
            }
        }

        if (gridFocusRequester != null && onOpenGrid != null) {
            Surface(
                onClick = onOpenGrid,
                modifier = Modifier
                    .appleTvFocusBloom(
                        isFocused = isGridFocused,
                        cornerRadius = 10.dp,
                        focusedScale = 1.0f,
                        maxAlpha = 0.24f,
                        spread = 8.dp,
                    )
                    .height(buttonHeight)
                    .focusRequester(gridFocusRequester)
                    .focusProperties {
                        left = categoriesFocusRequester?.takeIf { onOpenCategories != null } ?: leftFocusRequester
                        right = azFocusRequester?.takeIf { onOpenAzJump != null } ?: filterFocusRequester
                        if (upFocusRequester != null) up = upFocusRequester
                        if (downFocusRequester != null) down = downFocusRequester
                    }
                    .onFocusChanged { isGridFocused = it.isFocused },
                shape = ClickableSurfaceDefaults.shape(shape = buttonShape),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = CinematicGlass.GlassButtonFill,
                    contentColor = Color(0xFFF2F4F7),
                    focusedContainerColor = CinematicGlass.GlassButtonFocusedFill,
                    focusedContentColor = Color.White,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(
                        border = BorderStroke(
                            CinematicGlass.PillBorderWidth,
                            CinematicGlass.TopLitGlassBorderBrush,
                        ),
                        shape = buttonShape,
                    ),
                    focusedBorder = Border(
                        border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                        shape = buttonShape,
                    ),
                ),
                glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CalendarViewWeek,
                        contentDescription = "EPG Grid",
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = "Grid",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.sp,
                            letterSpacing = 0.1.sp,
                        ),
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }

        if (azFocusRequester != null && onOpenAzJump != null) {
            Surface(
                onClick = onOpenAzJump,
                modifier = Modifier
                    .appleTvFocusBloom(
                        isFocused = isAzFocused,
                        cornerRadius = 10.dp,
                        focusedScale = 1.0f,
                        maxAlpha = 0.24f,
                        spread = 8.dp,
                    )
                    .height(buttonHeight)
                    .focusRequester(azFocusRequester)
                    .focusProperties {
                        left = gridFocusRequester?.takeIf { onOpenGrid != null }
                            ?: categoriesFocusRequester?.takeIf { onOpenCategories != null }
                            ?: leftFocusRequester
                        right = filterFocusRequester
                        if (upFocusRequester != null) up = upFocusRequester
                        if (downFocusRequester != null) down = downFocusRequester
                    }
                    .onFocusChanged { isAzFocused = it.isFocused },
                shape = ClickableSurfaceDefaults.shape(shape = buttonShape),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = CinematicGlass.GlassButtonFill,
                    contentColor = Color(0xFFF2F4F7),
                    focusedContainerColor = CinematicGlass.GlassButtonFocusedFill,
                    focusedContentColor = Color.White,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(
                        border = BorderStroke(
                            CinematicGlass.PillBorderWidth,
                            CinematicGlass.TopLitGlassBorderBrush,
                        ),
                        shape = buttonShape,
                    ),
                    focusedBorder = Border(
                        border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                        shape = buttonShape,
                    ),
                ),
                glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "A–Z",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.sp,
                            letterSpacing = 0.2.sp,
                        ),
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }

        Surface(
            onClick = onOpenFilter,
            modifier = Modifier
                .appleTvFocusBloom(
                    isFocused = isFilterFocused,
                    cornerRadius = 10.dp,
                    focusedScale = 1.0f,
                    maxAlpha = 0.24f,
                    spread = 8.dp,
                )
                .height(buttonHeight)
                .focusRequester(filterFocusRequester)
                .then(
                    if (extraFilterFocusRequester != null) {
                        Modifier.focusRequester(extraFilterFocusRequester)
                    } else {
                        Modifier
                    },
                )
                .focusProperties {
                    left = azFocusRequester?.takeIf { onOpenAzJump != null }
                        ?: gridFocusRequester?.takeIf { onOpenGrid != null }
                        ?: categoriesFocusRequester?.takeIf { onOpenCategories != null }
                        ?: leftFocusRequester
                    right = searchFocusRequester
                    if (upFocusRequester != null) up = upFocusRequester
                    if (downFocusRequester != null) down = downFocusRequester
                }
                .onFocusChanged { isFilterFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = buttonShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = CinematicGlass.GlassButtonFill,
                contentColor = Color(0xFFF2F4F7),
                focusedContainerColor = CinematicGlass.GlassButtonFocusedFill,
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(
                        CinematicGlass.PillBorderWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                    ),
                    shape = buttonShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = buttonShape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = "Filter",
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Filter",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 13.sp,
                        letterSpacing = 0.1.sp,
                    ),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                if (hasActiveFilter) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(ObsidianSettingsTokens.SwitchAmber),
                    )
                }
            }
        }

        Surface(
            onClick = onOpenSearch,
            modifier = Modifier
                .appleTvFocusBloom(
                    isFocused = isSearchFocused,
                    cornerRadius = 10.dp,
                    focusedScale = 1.0f,
                    maxAlpha = 0.24f,
                    spread = 8.dp,
                )
                .width(38.dp)
                .height(buttonHeight)
                .focusRequester(searchFocusRequester)
                .focusProperties {
                    left = filterFocusRequester
                    right = rightFocusRequester ?: FocusRequester.Cancel
                    if (upFocusRequester != null) up = upFocusRequester
                    if (downFocusRequester != null) down = downFocusRequester
                }
                .onFocusChanged { isSearchFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = buttonShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = CinematicGlass.GlassButtonFill,
                contentColor = Color(0xFFF2F4F7),
                focusedContainerColor = CinematicGlass.GlassButtonFocusedFill,
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(
                        CinematicGlass.PillBorderWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                    ),
                    shape = buttonShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = buttonShape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search",
                    modifier = Modifier
                        .size(17.dp)
                        .align(Alignment.Center),
                )
                if (hasActiveSearch) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(5.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(ObsidianSettingsTokens.SwitchAmber),
                    )
                }
            }
        }
    }
}

/**
 * Uncluttered single-row top browse header shared across Live TV and TV Guide.
 * Displays only the clean section title (+ optional subtle active filter/search chips) on the left
 * and sleek `Filter` + `Search` frosted glass buttons on the right beside the quiet clock.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ObsidianBrowseHeaderBar(
    title: String,
    activeFilterChips: List<String> = emptyList(),
    hasActiveFilter: Boolean = false,
    hasActiveSearch: Boolean = false,
    filterFocusRequester: FocusRequester,
    searchFocusRequester: FocusRequester,
    leftFocusRequester: FocusRequester,
    extraFilterFocusRequester: FocusRequester? = null,
    categoriesFocusRequester: FocusRequester? = null,
    extraCategoriesFocusRequester: FocusRequester? = null,
    categoriesLabel: String = "Categories",
    hasActiveCategory: Boolean = false,
    gridFocusRequester: FocusRequester? = null,
    azFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    rightFocusRequester: FocusRequester? = null,
    onOpenCategories: (() -> Unit)? = null,
    onOpenGrid: (() -> Unit)? = null,
    onOpenAzJump: (() -> Unit)? = null,
    onOpenFilter: () -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.2).sp,
                ),
                color = Color(0xFFF2F4F7),
                maxLines = 1,
            )
            if (activeFilterChips.isNotEmpty()) {
                Text(
                    text = "  ·  " + activeFilterChips.joinToString("  ·  "),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    color = CinematicGlass.MutedMeta,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        ObsidianFilterSearchCluster(
            hasActiveFilter = hasActiveFilter,
            hasActiveSearch = hasActiveSearch,
            filterFocusRequester = filterFocusRequester,
            searchFocusRequester = searchFocusRequester,
            leftFocusRequester = leftFocusRequester,
            extraFilterFocusRequester = extraFilterFocusRequester,
            categoriesFocusRequester = categoriesFocusRequester,
            extraCategoriesFocusRequester = extraCategoriesFocusRequester,
            categoriesLabel = categoriesLabel,
            hasActiveCategory = hasActiveCategory,
            gridFocusRequester = gridFocusRequester,
            azFocusRequester = azFocusRequester,
            upFocusRequester = FocusRequester.Cancel,
            downFocusRequester = downFocusRequester,
            rightFocusRequester = rightFocusRequester,
            buttonHeight = 36.dp,
            onOpenCategories = onOpenCategories,
            onOpenGrid = onOpenGrid,
            onOpenAzJump = onOpenAzJump,
            onOpenFilter = onOpenFilter,
            onOpenSearch = onOpenSearch,
        )
    }
}

internal fun showTvSoftKeyboard(
    view: View,
    keyboardController: SoftwareKeyboardController?,
) {
    keyboardController?.show()
    view.post {
        val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
    }
}

internal fun hideTvSoftKeyboard(
    view: View,
    keyboardController: SoftwareKeyboardController?,
) {
    keyboardController?.hide()
    val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    imm?.hideSoftInputFromWindow(view.windowToken, 0)
}

internal fun isTvImeVisible(view: View): Boolean =
    ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true

/**
 * Sleek frosted obsidian inline search overlay triggered from the top-right Search icon button.
 * Reliably opens the Android TV on-screen keyboard (window focus wait + `InputMethodManager` fallback),
 * shows live Trending quick-search chips when empty, dismisses keyboard first on `BACK`,
 * and navigates cleanly to suggestions on `DPAD_DOWN`.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ObsidianInlineSearchOverlay(
    isOpen: Boolean,
    query: String,
    placeholder: String,
    trendingSuggestions: List<String> = emptyList(),
    trendingSectionLabel: String = "Trending Searches",
    onSuggestionSelected: ((String) -> Unit)? = null,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!isOpen) return

    val inputRequester = remember { FocusRequester() }
    val clearRequester = remember { FocusRequester() }
    val firstChipRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val hostView = LocalView.current
    var textFieldValue by remember {
        mutableStateOf(TextFieldValue(text = query, selection = TextRange(query.length)))
    }
    var isClearFocused by remember { mutableStateOf(false) }
    var isInputFocused by remember { mutableStateOf(false) }
    var activeDialogView by remember { mutableStateOf<View?>(null) }

    if (textFieldValue.text != query) {
        textFieldValue = TextFieldValue(text = query, selection = TextRange(query.length))
    }

    val effectiveView = activeDialogView ?: hostView
    val showChips = query.isBlank() && trendingSuggestions.isNotEmpty()

    val closeOverlay: () -> Unit = {
        hideTvSoftKeyboard(effectiveView, keyboardController)
        onDismiss()
    }

    val handleBackPress: () -> Unit = {
        if (isTvImeVisible(effectiveView)) {
            hideTvSoftKeyboard(effectiveView, keyboardController)
        } else {
            closeOverlay()
        }
    }

    Dialog(
        onDismissRequest = closeOverlay,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val dialogView = LocalView.current
        val dialogWindow = (dialogView.parent as? DialogWindowProvider)?.window
        LaunchedEffect(dialogWindow) {
            activeDialogView = dialogView
            dialogWindow?.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
            )
            // Wait for the Dialog window to acquire focus before requesting IME on Android TV
            var waited = 0
            while (!dialogView.hasWindowFocus() && waited < 300) {
                delay(20L)
                waited += 20
            }
            withFrameNanos { }
            runCatching { inputRequester.requestFocus() }
            withFrameNanos { }
            showTvSoftKeyboard(dialogView, keyboardController)
            delay(120L)
            if (!isTvImeVisible(dialogView)) {
                showTvSoftKeyboard(dialogView, keyboardController)
            }
        }

        BackHandler(enabled = true) { handleBackPress() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.50f))
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        (keyEvent.key == Key.Back || keyEvent.key == Key.Escape)
                    ) {
                        handleBackPress()
                        true
                    } else {
                        false
                    }
                }
                .focusProperties { canFocus = false }
                .pointerInput(Unit) {
                    detectTapGestures { closeOverlay() }
                },
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .padding(top = 48.dp)
                    .width(560.dp)
                    .pointerInput(Unit) { detectTapGestures { } },
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CinematicGlass.DialogShape)
                        .background(Color(0xF5101216))
                        .border(
                            width = if (isInputFocused) CinematicGlass.FocusRimWidth else 1.dp,
                            color = if (isInputFocused) Color.White else Color(0x32FFFFFF),
                            shape = CinematicGlass.DialogShape,
                        )
                        .focusProperties { canFocus = false }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    runCatching { inputRequester.requestFocus() }
                                    showTvSoftKeyboard(dialogView, keyboardController)
                                },
                            ),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                                color = CinematicGlass.MutedMeta,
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
                                onSearch = { closeOverlay() },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(inputRequester)
                                .onFocusChanged { state ->
                                    isInputFocused = state.isFocused
                                }
                                .focusProperties {
                                    if (query.isNotEmpty()) right = clearRequester
                                    if (showChips) down = firstChipRequester
                                }
                                .onPreviewKeyEvent { keyEvent ->
                                    if (keyEvent.type != KeyEventType.KeyDown) {
                                        return@onPreviewKeyEvent false
                                    }
                                    when (keyEvent.key) {
                                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                            showTvSoftKeyboard(dialogView, keyboardController)
                                            true
                                        }
                                        Key.DirectionDown -> {
                                            if (showChips) {
                                                hideTvSoftKeyboard(dialogView, keyboardController)
                                                runCatching { firstChipRequester.requestFocus() }
                                                true
                                            } else {
                                                closeOverlay()
                                                true
                                            }
                                        }
                                        Key.Back, Key.Escape -> {
                                            handleBackPress()
                                            true
                                        }
                                        else -> false
                                    }
                                },
                        )
                    }

                    if (query.isNotEmpty()) {
                        val clearShape = RoundedCornerShape(8.dp)
                        Surface(
                            onClick = {
                                onClear()
                                textFieldValue = TextFieldValue(text = "", selection = TextRange.Zero)
                                runCatching { inputRequester.requestFocus() }
                                showTvSoftKeyboard(dialogView, keyboardController)
                            },
                            modifier = Modifier
                                .height(30.dp)
                                .focusRequester(clearRequester)
                                .focusProperties {
                                    left = inputRequester
                                    if (showChips) down = firstChipRequester
                                }
                                .onFocusChanged { isClearFocused = it.isFocused },
                            shape = ClickableSurfaceDefaults.shape(shape = clearShape),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = Color(0xCC0D1015),
                                contentColor = Color(0xFFF2F4F7),
                                focusedContainerColor = Color(0x30FFFFFF),
                                focusedContentColor = Color.White,
                            ),
                            border = ClickableSurfaceDefaults.border(
                                border = Border(
                                    border = BorderStroke(1.dp, Color(0x28FFFFFF)),
                                    shape = clearShape,
                                ),
                                focusedBorder = Border(
                                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                                    shape = clearShape,
                                ),
                            ),
                            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = "Clear",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                if (showChips) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CinematicGlass.DialogShape)
                            .background(Color(0xEB101216))
                            .border(1.dp, Color(0x1EFFFFFF), CinematicGlass.DialogShape)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = trendingSectionLabel.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                letterSpacing = 1.2.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = CinematicGlass.MutedMeta,
                            maxLines = 1,
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            lazyRowItemsIndexed(
                                items = trendingSuggestions,
                                key = { idx, label -> "trend_chip:$idx:$label" },
                            ) { index, chipLabel ->
                                val chipShape = RoundedCornerShape(10.dp)
                                Surface(
                                    onClick = {
                                        textFieldValue = TextFieldValue(
                                            text = chipLabel,
                                            selection = TextRange(chipLabel.length),
                                        )
                                        if (onSuggestionSelected != null) {
                                            onSuggestionSelected(chipLabel)
                                        } else {
                                            onQueryChange(chipLabel)
                                        }
                                        closeOverlay()
                                    },
                                    modifier = Modifier
                                        .height(32.dp)
                                        .then(
                                            if (index == 0) Modifier.focusRequester(firstChipRequester)
                                            else Modifier,
                                        )
                                        .focusProperties {
                                            up = inputRequester
                                        },
                                    shape = ClickableSurfaceDefaults.shape(shape = chipShape),
                                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                                    colors = ClickableSurfaceDefaults.colors(
                                        containerColor = Color(0xCC0D1015),
                                        contentColor = Color(0xFFF2F4F7),
                                        focusedContainerColor = Color.White,
                                        focusedContentColor = CinematicGlass.ObsidianGround,
                                    ),
                                    border = ClickableSurfaceDefaults.border(
                                        border = Border(
                                            border = BorderStroke(1.dp, Color(0x26FFFFFF)),
                                            shape = chipShape,
                                        ),
                                        focusedBorder = Border(
                                            border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                                            shape = chipShape,
                                        ),
                                    ),
                                    glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .padding(horizontal = 12.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = chipLabel,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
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
}

/**
 * Streamlined right-docked neutral obsidian frosted filter drawer styled identically
 * to Phase 16's hairline Settings controls (`width = 340.dp`, `#0E1015` at 96% opacity).
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ObsidianFilterDrawer(
    isOpen: Boolean,
    subtitle: String,
    onDismiss: () -> Unit,
    title: String = "Filter & Sort",
    content: LazyListScope.(firstItemRequester: FocusRequester) -> Unit,
) {
    if (!isOpen) return

    val firstItemRequester = remember { FocusRequester() }
    var slideEntered by remember { mutableStateOf(false) }
    val offsetX by animateDpAsState(
        targetValue = if (slideEntered) 0.dp else 340.dp,
        animationSpec = tween(durationMillis = 180),
        label = "obsidianFilterDrawerSlide",
    )

    LaunchedEffect(Unit) {
        slideEntered = true
        withFrameNanos { }
        withFrameNanos { }
        runCatching { firstItemRequester.requestFocus() }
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
                .background(Color.Black.copy(alpha = 0.52f))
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
        ) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .offset(x = offsetX)
                    .width(340.dp)
                    .fillMaxHeight()
                    .background(Color(0xF50E1015))
                    .focusProperties { canFocus = false }
                    .pointerInput(Unit) {
                        detectTapGestures { }
                    },
            ) {
                // Left 0.85.dp top-lit glass vertical hairline
                Box(
                    modifier = Modifier
                        .width(CinematicGlass.TopLitGlassStrokeWidth)
                        .fillMaxHeight()
                        .background(CinematicGlass.TopLitGlassBorderBrush),
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = ObsidianSettingsTokens.TitlePrimary,
                            maxLines = 1,
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = CinematicGlass.MutedMeta,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.75.dp)
                            .background(Color(0x16FFFFFF)),
                    )

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        content(firstItemRequester)
                    }
                }
            }
        }
    }
}

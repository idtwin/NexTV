package com.nextv.feature.livetv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.nextv.data.iptv.CategoryPrefixExtractor
import com.nextv.ui.theme.CinematicGlass
import kotlinx.coroutines.launch

private val GroupObsidianBg = Color(0xFF08090B)
private val GroupPanelBg = Color(0xF7111215)
private val GroupPillBg = Color(0xFF141519)
private val GroupBorderSubtle = Color.White.copy(alpha = 0.08f)
private val GroupAmber = Color(0xFFE5A93C)
private val GroupTextPrimary = Color(0xFFF4F5F7)
private val GroupTextMuted = Color(0xFF8E939E)

/**
 * Minimal True Obsidian Glass dialog for showing/hiding Live TV groups (categories) with
 * auto-detected prefix chips, fast whitelist actions (`Keep Only Filtered`), and D-pad-safe
 * search input that never traps focus or auto-opens the soft keyboard.
 * Changes persist immediately in Room (`categories.isHidden`) and survive playlist re-syncs.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ManageGroupsDialog(
    isOpen: Boolean,
    categories: List<LiveTvCategoryItem>,
    onToggleCategoryHidden: (categoryId: Long, isHidden: Boolean) -> Unit,
    onShowAll: () -> Unit,
    onHideAll: () -> Unit,
    onKeepOnlyFiltered: (List<Long>) -> Unit = {},
    onDismiss: () -> Unit,
) {
    if (!isOpen) return

    var filterQuery by remember { mutableStateOf("") }
    var textFieldValue by remember { mutableStateOf(TextFieldValue("")) }
    var selectedPrefix by remember { mutableStateOf<String?>(null) }
    var isEditingSearch by remember { mutableStateOf(false) }
    var isSearchBoxFocused by remember { mutableStateOf(false) }
    var wasTextFieldFocused by remember { mutableStateOf(false) }

    val coroutineScope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchBoxRequester = remember { FocusRequester() }
    val textFieldRequester = remember { FocusRequester() }
    val hideAllRequester = remember { FocusRequester() }
    val keepOnlyRequester = remember { FocusRequester() }
    val showAllRequester = remember { FocusRequester() }
    val doneRequester = remember { FocusRequester() }
    val firstChipRequester = remember { FocusRequester() }
    val firstRowRequester = remember { FocusRequester() }

    if (textFieldValue.text != filterQuery) {
        textFieldValue = TextFieldValue(filterQuery, TextRange(filterQuery.length))
    }

    val prefixChips = remember(categories) {
        CategoryPrefixExtractor.extractPrefixes(categories.map { it.name })
    }
    val filtered = remember(categories, filterQuery, selectedPrefix) {
        val q = filterQuery.trim().lowercase()
        categories.filter { item ->
            CategoryPrefixExtractor.matchesPrefix(item.name, selectedPrefix) &&
                (q.isEmpty() || item.name.lowercase().contains(q))
        }
    }
    val visibleCount = remember(categories) { categories.count { !it.isHidden } }
    val hiddenCount = categories.size - visibleCount
    val hasActiveFilter = selectedPrefix != null || filterQuery.isNotBlank()

    val downFromSearch: () -> FocusRequester = {
        when {
            prefixChips.isNotEmpty() -> firstChipRequester
            filtered.isNotEmpty() -> firstRowRequester
            else -> doneRequester
        }
    }

    val exitSearchTo: (FocusRequester?) -> Unit = { target ->
        keyboardController?.hide()
        isEditingSearch = false
        coroutineScope.launch {
            withFrameNanos { }
            val orderedTargets = listOfNotNull(
                target,
                firstChipRequester.takeIf { prefixChips.isNotEmpty() },
                firstRowRequester.takeIf { filtered.isNotEmpty() },
                doneRequester,
            )
            for (req in orderedTargets) {
                if (runCatching { req.requestFocus() }.getOrElse { false }) break
            }
        }
    }

    LaunchedEffect(isEditingSearch) {
        if (isEditingSearch) {
            withFrameNanos { }
            runCatching { textFieldRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        val entry = when {
            prefixChips.isNotEmpty() -> firstChipRequester
            filtered.isNotEmpty() -> firstRowRequester
            else -> doneRequester
        }
        val landed = runCatching { entry.requestFocus() }.getOrElse { false }
        if (!landed) {
            runCatching { doneRequester.requestFocus() }
        }
    }

    Dialog(
        onDismissRequest = {
            if (isEditingSearch) exitSearchTo(searchBoxRequester) else onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler(enabled = true) {
            if (isEditingSearch) exitSearchTo(searchBoxRequester) else onDismiss()
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.68f))
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        (keyEvent.key == Key.Back || keyEvent.key == Key.Escape)
                    ) {
                        if (isEditingSearch) {
                            exitSearchTo(searchBoxRequester)
                        } else {
                            onDismiss()
                        }
                        true
                    } else {
                        false
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures {
                        if (isEditingSearch) exitSearchTo(searchBoxRequester) else onDismiss()
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val panelShape = RoundedCornerShape(14.dp)
            Column(
                modifier = Modifier
                    .width(640.dp)
                    .fillMaxHeight(0.86f)
                    .clip(panelShape)
                    .background(GroupPanelBg)
                    .border(1.dp, GroupBorderSubtle, panelShape)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                // Header with whitelist actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Manage Groups",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = GroupTextPrimary,
                            maxLines = 1,
                        )
                        Text(
                            text = if (hasActiveFilter) {
                                "$visibleCount visible · $hiddenCount hidden · ${filtered.size} shown"
                            } else {
                                "$visibleCount visible · $hiddenCount hidden"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = GroupTextMuted,
                            maxLines = 1,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ManageGroupsPillButton(
                            label = "Hide All",
                            modifier = Modifier
                                .focusRequester(hideAllRequester)
                                .focusProperties {
                                    left = FocusRequester.Cancel
                                    right = keepOnlyRequester
                                    down = searchBoxRequester
                                },
                            onClick = onHideAll,
                        )
                        ManageGroupsPillButton(
                            label = "Keep Only Filtered",
                            modifier = Modifier
                                .focusRequester(keepOnlyRequester)
                                .focusProperties {
                                    left = hideAllRequester
                                    right = showAllRequester
                                    down = searchBoxRequester
                                },
                            onClick = { onKeepOnlyFiltered(filtered.map { it.id }) },
                        )
                        ManageGroupsPillButton(
                            label = "Show All",
                            modifier = Modifier
                                .focusRequester(showAllRequester)
                                .focusProperties {
                                    left = keepOnlyRequester
                                    right = doneRequester
                                    down = searchBoxRequester
                                },
                            onClick = onShowAll,
                        )
                        ManageGroupsPillButton(
                            label = "Done",
                            isPrimary = true,
                            modifier = Modifier
                                .focusRequester(doneRequester)
                                .focusProperties {
                                    left = showAllRequester
                                    right = FocusRequester.Cancel
                                    down = searchBoxRequester
                                },
                            onClick = onDismiss,
                        )
                    }
                }

                // D-pad safe filter input (press OK to edit; DPAD_DOWN / DPAD_UP / Done / Back cleanly exit)
                val inputShape = RoundedCornerShape(10.dp)
                val searchActive = isSearchBoxFocused || isEditingSearch
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .clip(inputShape)
                        .background(GroupPillBg)
                        .border(
                            width = if (searchActive) CinematicGlass.FocusRimWidth else 1.dp,
                            color = if (searchActive) Color.White else GroupBorderSubtle,
                            shape = inputShape,
                        )
                        .focusRequester(searchBoxRequester)
                        .focusProperties {
                            up = doneRequester
                            down = downFromSearch()
                            left = FocusRequester.Cancel
                            right = FocusRequester.Cancel
                        }
                        .onFocusChanged { state ->
                            isSearchBoxFocused = state.hasFocus
                            if (!state.hasFocus && isEditingSearch) {
                                keyboardController?.hide()
                                isEditingSearch = false
                            }
                        }
                        .onPreviewKeyEvent { keyEvent ->
                            if (wasTextFieldFocused || keyEvent.type != KeyEventType.KeyDown) {
                                return@onPreviewKeyEvent false
                            }
                            when (keyEvent.key) {
                                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                    isEditingSearch = true
                                    true
                                }
                                Key.DirectionDown -> {
                                    exitSearchTo(downFromSearch())
                                    true
                                }
                                Key.DirectionUp -> {
                                    exitSearchTo(doneRequester)
                                    true
                                }
                                else -> {
                                    val unicode = keyEvent.nativeKeyEvent.unicodeChar
                                    if (unicode > 0 && !Character.isISOControl(unicode)) {
                                        val updated = filterQuery + unicode.toChar()
                                        filterQuery = updated
                                        textFieldValue = TextFieldValue(updated, TextRange(updated.length))
                                        isEditingSearch = true
                                        true
                                    } else {
                                        false
                                    }
                                }
                            }
                        }
                        .focusable()
                        .pointerInput(Unit) {
                            detectTapGestures { isEditingSearch = true }
                        }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = if (searchActive) GroupAmber else GroupTextMuted,
                        modifier = Modifier.size(16.dp),
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (filterQuery.isEmpty()) {
                            Text(
                                text = if (isEditingSearch) "Type to filter groups..." else "Filter groups... (Press OK to type)",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                color = GroupTextMuted,
                                maxLines = 1,
                            )
                        }
                        BasicTextField(
                            value = textFieldValue,
                            onValueChange = { next ->
                                textFieldValue = next
                                filterQuery = next.text
                            },
                            singleLine = true,
                            cursorBrush = SolidColor(GroupAmber),
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 13.sp,
                                color = GroupTextPrimary,
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = { exitSearchTo(downFromSearch()) },
                                onDone = { exitSearchTo(downFromSearch()) },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(textFieldRequester)
                                .focusProperties {
                                    canFocus = isEditingSearch
                                    up = doneRequester
                                    down = downFromSearch()
                                }
                                .onFocusChanged { state ->
                                    if (wasTextFieldFocused && !state.isFocused) {
                                        isEditingSearch = false
                                    }
                                    wasTextFieldFocused = state.isFocused
                                }
                                .onPreviewKeyEvent { keyEvent ->
                                    if (keyEvent.type != KeyEventType.KeyDown) {
                                        return@onPreviewKeyEvent false
                                    }
                                    when (keyEvent.key) {
                                        Key.DirectionDown -> {
                                            exitSearchTo(downFromSearch())
                                            true
                                        }
                                        Key.DirectionUp -> {
                                            exitSearchTo(doneRequester)
                                            true
                                        }
                                        Key.Back, Key.Escape -> {
                                            exitSearchTo(searchBoxRequester)
                                            true
                                        }
                                        else -> false
                                    }
                                },
                        )
                    }
                }

                // Auto-detected Prefix Chips (`All`, `US`, `UK`, `SPORTS`, etc.)
                if (prefixChips.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                    ) {
                        item(key = "prefix_ALL") {
                            ManageGroupsPrefixChip(
                                label = "All (${categories.size})",
                                isSelected = selectedPrefix == null,
                                modifier = Modifier
                                    .focusRequester(firstChipRequester)
                                    .focusProperties {
                                        up = searchBoxRequester
                                        if (filtered.isNotEmpty()) down = firstRowRequester
                                    },
                                onClick = { selectedPrefix = null },
                            )
                        }
                        itemsIndexed(
                            items = prefixChips,
                            key = { _, chip -> "prefix_${chip.prefix}" },
                        ) { _, chip ->
                            val isSelected = selectedPrefix.equals(chip.prefix, ignoreCase = true)
                            ManageGroupsPrefixChip(
                                label = "${chip.prefix} (${chip.groupCount})",
                                isSelected = isSelected,
                                modifier = Modifier.focusProperties {
                                    up = searchBoxRequester
                                    if (filtered.isNotEmpty()) down = firstRowRequester
                                },
                                onClick = {
                                    selectedPrefix = if (isSelected) null else chip.prefix
                                },
                            )
                        }
                    }
                }

                // Hairline scrollable list
                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (categories.isEmpty()) {
                                "No groups synced yet."
                            } else {
                                "No groups match current filter."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = GroupTextMuted,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        itemsIndexed(
                            items = filtered,
                            key = { idx, item ->
                                if (item.id > 0L) "manage_grp_${item.id}" else "manage_grp_idx_$idx"
                            },
                        ) { index, item ->
                            ManageGroupToggleRow(
                                item = item,
                                modifier = Modifier
                                    .then(if (index == 0) Modifier.focusRequester(firstRowRequester) else Modifier)
                                    .focusProperties {
                                        if (index == 0) {
                                            up = if (prefixChips.isNotEmpty()) firstChipRequester else searchBoxRequester
                                        }
                                    },
                                onToggle = { onToggleCategoryHidden(item.id, !item.isHidden) },
                            )
                        }
                    }
                }

                Text(
                    text = "Pick a prefix chip + Keep Only Filtered to trim 50k playlists in seconds",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = GroupTextMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ManageGroupsPrefixChip(
    label: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(999.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(30.dp),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) Color(0x28E5A93C) else GroupPillBg,
            contentColor = if (isSelected) GroupAmber else GroupTextPrimary,
            focusedContainerColor = Color.White,
            focusedContentColor = GroupObsidianBg,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    1.dp,
                    if (isSelected) GroupAmber.copy(alpha = 0.72f) else GroupBorderSubtle,
                ),
                shape = shape,
            ),
            focusedBorder = Border(
                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                shape = shape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 11.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.5.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ManageGroupsPillButton(
    label: String,
    isPrimary: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(34.dp),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isPrimary) Color.White else GroupPillBg,
            contentColor = if (isPrimary) GroupObsidianBg else GroupTextPrimary,
            focusedContainerColor = Color.White,
            focusedContentColor = GroupObsidianBg,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, if (isPrimary) Color.White else GroupBorderSubtle),
                shape = shape,
            ),
            focusedBorder = Border(
                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                shape = shape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 11.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ManageGroupToggleRow(
    item: LiveTvCategoryItem,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
) {
    val shape = RoundedCornerShape(9.dp)
    val isVisible = !item.isHidden
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onToggle,
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0xFF111215),
            contentColor = if (isVisible) GroupTextPrimary else GroupTextMuted,
            focusedContainerColor = Color(0xFF17181C),
            focusedContentColor = GroupTextPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, GroupBorderSubtle), shape = shape),
            focusedBorder = Border(border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White), shape = shape),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (isVisible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                contentDescription = null,
                tint = if (isVisible) GroupAmber else GroupTextMuted,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.5.sp,
                    fontWeight = if (isFocused || isVisible) FontWeight.Medium else FontWeight.Normal,
                ),
                color = if (isVisible || isFocused) GroupTextPrimary else GroupTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (item.isPinned) {
                Icon(
                    imageVector = Icons.Rounded.PushPin,
                    contentDescription = "Pinned",
                    tint = GroupAmber.copy(alpha = 0.85f),
                    modifier = Modifier.size(13.dp),
                )
            }
            Text(
                text = "${item.channelCount}",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                color = GroupTextMuted,
                maxLines = 1,
            )
            // Compact obsidian toggle pill
            Box(
                modifier = Modifier
                    .width(34.dp)
                    .height(18.dp)
                    .clip(CircleShape)
                    .background(if (isVisible) GroupAmber else Color(0xFF2A2C32))
                    .padding(2.dp),
                contentAlignment = if (isVisible) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(if (isVisible) GroupObsidianBg else Color(0xFF7D8594)),
                )
            }
        }
    }
}

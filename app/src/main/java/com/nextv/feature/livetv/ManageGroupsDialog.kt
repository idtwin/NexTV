package com.nextv.feature.livetv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
import com.nextv.ui.theme.CinematicGlass

private val GroupObsidianBg = Color(0xFF08090C)
private val GroupPanelBg = Color(0xF7101216)
private val GroupPillBg = Color(0xCC0D1015)
private val GroupBorderSubtle = Color(0x22FFFFFF)
private val GroupAmber = Color(0xFFE5A93C)
private val GroupTextPrimary = Color(0xFFF2F4F7)
private val GroupTextMuted = Color(0x8CF2F4F7)

/**
 * Minimal True Obsidian Glass dialog for showing/hiding Live TV groups (categories).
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
    onDismiss: () -> Unit,
) {
    if (!isOpen) return

    var filterQuery by remember { mutableStateOf("") }
    val searchRequester = remember { FocusRequester() }
    val showAllRequester = remember { FocusRequester() }
    val hideAllRequester = remember { FocusRequester() }
    val doneRequester = remember { FocusRequester() }
    val firstRowRequester = remember { FocusRequester() }

    val filtered = remember(categories, filterQuery) {
        val q = filterQuery.trim().lowercase()
        if (q.isEmpty()) categories else categories.filter { it.name.lowercase().contains(q) }
    }
    val visibleCount = remember(categories) { categories.count { !it.isHidden } }
    val hiddenCount = categories.size - visibleCount

    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        runCatching {
            if (filtered.isNotEmpty()) firstRowRequester.requestFocus()
            else doneRequester.requestFocus()
        }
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
                .background(Color.Black.copy(alpha = 0.68f))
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
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
            contentAlignment = Alignment.Center,
        ) {
            val panelShape = RoundedCornerShape(14.dp)
            Column(
                modifier = Modifier
                    .width(560.dp)
                    .fillMaxHeight(0.84f)
                    .clip(panelShape)
                    .background(GroupPanelBg)
                    .border(1.dp, GroupBorderSubtle, panelShape)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header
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
                            text = "$visibleCount visible · $hiddenCount hidden",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = GroupTextMuted,
                            maxLines = 1,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ManageGroupsPillButton(
                            label = "Show All",
                            modifier = Modifier
                                .focusRequester(showAllRequester)
                                .focusProperties {
                                    right = hideAllRequester
                                    down = searchRequester
                                },
                            onClick = onShowAll,
                        )
                        ManageGroupsPillButton(
                            label = "Hide All",
                            modifier = Modifier
                                .focusRequester(hideAllRequester)
                                .focusProperties {
                                    left = showAllRequester
                                    right = doneRequester
                                    down = searchRequester
                                },
                            onClick = onHideAll,
                        )
                        ManageGroupsPillButton(
                            label = "Done",
                            isPrimary = true,
                            modifier = Modifier
                                .focusRequester(doneRequester)
                                .focusProperties {
                                    left = hideAllRequester
                                    down = searchRequester
                                },
                            onClick = onDismiss,
                        )
                    }
                }

                // Filter input
                val inputShape = RoundedCornerShape(10.dp)
                var isSearchFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .clip(inputShape)
                        .background(GroupPillBg)
                        .border(
                            width = if (isSearchFocused) CinematicGlass.FocusRimWidth else 1.dp,
                            color = if (isSearchFocused) Color.White else GroupBorderSubtle,
                            shape = inputShape,
                        )
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = GroupTextMuted,
                        modifier = Modifier.size(16.dp),
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (filterQuery.isEmpty()) {
                            Text(
                                text = "Filter groups...",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                color = GroupTextMuted,
                                maxLines = 1,
                            )
                        }
                        BasicTextField(
                            value = filterQuery,
                            onValueChange = { filterQuery = it },
                            singleLine = true,
                            cursorBrush = SolidColor(GroupAmber),
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 13.sp,
                                color = GroupTextPrimary,
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchRequester)
                                .focusProperties {
                                    up = doneRequester
                                    if (filtered.isNotEmpty()) down = firstRowRequester
                                }
                                .onFocusChanged { isSearchFocused = it.isFocused },
                        )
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
                            text = if (categories.isEmpty()) "No groups synced yet." else "No groups match \"$filterQuery\".",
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
                                        if (index == 0) up = searchRequester
                                    },
                                onToggle = { onToggleCategoryHidden(item.id, !item.isHidden) },
                            )
                        }
                    }
                }

                Text(
                    text = "Press OK to show or hide a group · Changes persist across re-syncs",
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
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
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
            containerColor = Color(0x660D1015),
            contentColor = if (isVisible) GroupTextPrimary else GroupTextMuted,
            focusedContainerColor = Color(0xFF1A1E26),
            focusedContentColor = GroupTextPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, Color(0x14FFFFFF)), shape = shape),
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
                    .background(if (isVisible) GroupAmber else Color(0xFF232730))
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

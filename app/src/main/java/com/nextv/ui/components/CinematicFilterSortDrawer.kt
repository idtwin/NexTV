package com.nextv.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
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
import com.nextv.ui.theme.NexTVAmber

/**
 * Option model used by [GlassDropdownField].
 */
data class GlassDropdownOption<T>(
    val value: T,
    val label: String,
    val subtitle: String? = null,
)

/**
 * Reusable right-docked Cinematic Glass slide-out `FILTER & SORT` drawer hosted in a
 * full-window [Dialog] so it renders cleanly above `TopStatusBar` and `NavigationRail` on all
 * screens with strict TV D-pad focus containment.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun CinematicFilterSortDrawer(
    isOpen: Boolean,
    applyButtonLabel: String,
    onResetAll: () -> Unit,
    onClearAll: () -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "FILTER & SORT",
    drawerWidthDp: Int = 360,
    content: @Composable ColumnScope.(firstItemRequester: FocusRequester) -> Unit,
) {
    if (!isOpen) return

    val firstItemRequester = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val drawerShape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        LaunchedEffect(Unit) {
            withFrameNanos { }
            withFrameNanos { }
            runCatching { firstItemRequester.requestFocus() }
        }

        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f)),
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(drawerWidthDp.dp)
                    .fillMaxHeight()
                    .clip(drawerShape)
                    .background(CinematicGlass.GlassDrawerFill)
                    .border(
                        width = 1.dp,
                        color = CinematicGlass.GlassBorderStrong,
                        shape = drawerShape,
                    )
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                // Header: Close X + FILTER & SORT + Reset All
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(34.dp)
                            .focusProperties {
                                left = FocusRequester.Cancel
                                down = firstItemRequester
                            },
                        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color.White.copy(alpha = 0.12f),
                            contentColor = Color.White,
                            focusedContainerColor = Color.White,
                            focusedContentColor = CinematicGlass.ObsidianGround,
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
                                contentDescription = "Close filters",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.sp,
                            letterSpacing = 0.9.sp,
                        ),
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    Surface(
                        onClick = onResetAll,
                        modifier = Modifier
                            .height(30.dp)
                            .focusProperties {
                                right = FocusRequester.Cancel
                                down = firstItemRequester
                            },
                        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = NexTVAmber.copy(alpha = 0.22f),
                            contentColor = NexTVAmber,
                            focusedContainerColor = NexTVAmber,
                            focusedContentColor = CinematicGlass.ObsidianGround,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(
                                border = BorderStroke(1.dp, NexTVAmber.copy(alpha = 0.65f)),
                                shape = CircleShape,
                            ),
                            focusedBorder = Border(
                                border = BorderStroke(2.dp, Color.White),
                                shape = CircleShape,
                            ),
                        ),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Reset All",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.12f)),
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Scrollable filter sections
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(end = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    content(firstItemRequester)
                }

                Spacer(modifier = Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.12f)),
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Prominent APPLY FILTERS button + Clear All beneath
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        onClick = onApply,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .focusProperties {
                                left = FocusRequester.Cancel
                                right = FocusRequester.Cancel
                            },
                        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color.White,
                            contentColor = CinematicGlass.ObsidianGround,
                            focusedContainerColor = NexTVAmber,
                            focusedContentColor = CinematicGlass.ObsidianGround,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(
                                border = BorderStroke(1.dp, Color.White),
                                shape = CircleShape,
                            ),
                            focusedBorder = Border(
                                border = BorderStroke(2.5.dp, Color.White),
                                shape = CircleShape,
                            ),
                        ),
                        glow = ClickableSurfaceDefaults.glow(
                            focusedGlow = Glow(
                                elevationColor = CinematicGlass.GlassGlowPrimary,
                                elevation = 14.dp,
                            ),
                        ),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = applyButtonLabel,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 12.sp,
                                    letterSpacing = 0.6.sp,
                                ),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Surface(
                        onClick = onClearAll,
                        modifier = Modifier
                            .height(28.dp)
                            .focusProperties {
                                left = FocusRequester.Cancel
                                right = FocusRequester.Cancel
                                down = FocusRequester.Cancel
                            },
                        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color.Transparent,
                            contentColor = Color.White.copy(alpha = 0.72f),
                            focusedContainerColor = Color.White.copy(alpha = 0.14f),
                            focusedContentColor = Color.White,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(border = BorderStroke(0.dp, Color.Transparent), shape = CircleShape),
                            focusedBorder = Border(border = BorderStroke(1.5.dp, Color.White), shape = CircleShape),
                        ),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Clear All",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * TV-safe frosted glass dropdown control that expands an inline scrollable option list instead
 * of using a native Android spinner. Selecting an option or pressing BACK collapses the list
 * and returns focus straight back to this dropdown trigger.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun <T> GlassDropdownField(
    sectionLabel: String,
    selectedLabel: String,
    options: List<GlassDropdownOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    triggerFocusRequester: FocusRequester = remember { FocusRequester() },
    helperText: String? = null,
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    var wasExpanded by remember { mutableStateOf(false) }
    val selectedOptionRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val fieldShape = RoundedCornerShape(10.dp)
    val selectedIndex = remember(options, selectedValue) {
        options.indexOfFirst { it.value == selectedValue }.coerceAtLeast(0)
    }

    BackHandler(enabled = expanded) {
        expanded = false
    }

    LaunchedEffect(expanded) {
        if (expanded) {
            if (selectedIndex > 0) {
                runCatching { listState.scrollToItem(selectedIndex) }
            }
            withFrameNanos { }
            withFrameNanos { }
            runCatching { selectedOptionRequester.requestFocus() }
        } else if (wasExpanded) {
            withFrameNanos { }
            runCatching { triggerFocusRequester.requestFocus() }
        }
        wasExpanded = expanded
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = sectionLabel.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                letterSpacing = 0.9.sp,
            ),
            fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = 0.62f),
            maxLines = 1,
        )

        Surface(
            onClick = {
                if (enabled && options.isNotEmpty()) {
                    expanded = !expanded
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .focusRequester(triggerFocusRequester)
                .focusProperties {
                    left = FocusRequester.Cancel
                    right = FocusRequester.Cancel
                },
            shape = ClickableSurfaceDefaults.shape(shape = fieldShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (expanded) {
                    Color.White.copy(alpha = 0.16f)
                } else {
                    Color.White.copy(alpha = 0.08f)
                },
                contentColor = if (enabled) Color.White else Color.White.copy(alpha = 0.44f),
                focusedContainerColor = Color.White.copy(alpha = 0.22f),
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(
                        1.dp,
                        if (expanded) NexTVAmber.copy(alpha = 0.78f) else CinematicGlass.GlassBorder,
                    ),
                    shape = fieldShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(2.dp, Color.White),
                    shape = fieldShape,
                ),
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = selectedLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = if (expanded) NexTVAmber else Color.White.copy(alpha = 0.78f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (!helperText.isNullOrBlank() && !expanded) {
            Text(
                text = helperText,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = Color.White.copy(alpha = 0.50f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        AnimatedVisibility(visible = expanded) {
            val panelShape = RoundedCornerShape(10.dp)
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 186.dp)
                    .clip(panelShape)
                    .background(Color(0xFF121418))
                    .border(1.dp, CinematicGlass.GlassBorderStrong, panelShape),
                contentPadding = PaddingValues(vertical = 4.dp, horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                itemsIndexed(
                    items = options,
                    key = { index, opt -> "${index}_${opt.label}" },
                ) { index, option ->
                    val isSelected = option.value == selectedValue
                    val optionShape = RoundedCornerShape(8.dp)
                    Surface(
                        onClick = {
                            onSelect(option.value)
                            expanded = false
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (index == selectedIndex) {
                                    Modifier.focusRequester(selectedOptionRequester)
                                } else {
                                    Modifier
                                },
                            )
                            .focusProperties {
                                left = FocusRequester.Cancel
                                right = FocusRequester.Cancel
                            }
                            .onPreviewKeyEvent { keyEvent ->
                                if (keyEvent.type == KeyEventType.KeyDown &&
                                    (keyEvent.key == Key.Back || keyEvent.key == Key.Escape)
                                ) {
                                    expanded = false
                                    true
                                } else {
                                    false
                                }
                            },
                        shape = ClickableSurfaceDefaults.shape(shape = optionShape),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isSelected) {
                                NexTVAmber.copy(alpha = 0.18f)
                            } else {
                                Color.Transparent
                            },
                            contentColor = if (isSelected) NexTVAmber else Color.White.copy(alpha = 0.88f),
                            focusedContainerColor = Color.White.copy(alpha = 0.24f),
                            focusedContentColor = Color.White,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) NexTVAmber.copy(alpha = 0.45f) else Color.Transparent,
                                ),
                                shape = optionShape,
                            ),
                            focusedBorder = Border(
                                border = BorderStroke(2.dp, Color.White),
                                shape = optionShape,
                            ),
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!option.subtitle.isNullOrBlank()) {
                                    Text(
                                        text = option.subtitle,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = Color.White.copy(alpha = 0.56f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = NexTVAmber,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact pill chip for multi-select quick genre tags and Live TV quick toggles inside
 * [CinematicFilterSortDrawer].
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun GlassFilterTagPill(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(30.dp),
        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) {
                NexTVAmber.copy(alpha = 0.24f)
            } else {
                Color.White.copy(alpha = 0.08f)
            },
            contentColor = if (isSelected) NexTVAmber else Color.White.copy(alpha = 0.86f),
            focusedContainerColor = if (isSelected) NexTVAmber else Color.White.copy(alpha = 0.26f),
            focusedContentColor = if (isSelected) CinematicGlass.ObsidianGround else Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    1.dp,
                    if (isSelected) NexTVAmber.copy(alpha = 0.78f) else CinematicGlass.GlassBorder,
                ),
                shape = CircleShape,
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, Color.White),
                shape = CircleShape,
            ),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

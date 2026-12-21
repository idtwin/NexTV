package com.nextv.feature.vod

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.RestartAlt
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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
import com.nextv.data.metadata.TmdbGenreCatalog
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.CinematicGlassPillButton
import com.nextv.ui.theme.CinematicPrimaryPillButton

private val RatingThresholds: List<Pair<String, Double?>> = listOf(
    "Any Rating" to null,
    "6.0+" to 6.0,
    "7.0+" to 7.0,
    "8.0+" to 8.0,
)

/**
 * Reusable obsidian frosted-glass Filter & Browse overlay drawer for Home, Movies, and Series.
 */
@OptIn(
    ExperimentalTvMaterial3Api::class,
    ExperimentalLayoutApi::class,
    ExperimentalComposeUiApi::class,
)
@Composable
fun CinematicFilterBrowseDrawer(
    isOpen: Boolean,
    currentFilter: VodFilterState,
    showMediaTypeFilter: Boolean,
    onApply: (VodFilterState) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!isOpen) return

    var draft by remember(isOpen, currentFilter) { mutableStateOf(currentFilter) }
    val initialFocusRequester = remember { FocusRequester() }
    val applyButtonRequester = remember { FocusRequester() }

    BackHandler(enabled = true) {
        onDismiss()
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { initialFocusRequester.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .focusGroup()
            .focusProperties {
                onExit = { cancelFocusChange() }
            },
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(420.dp)
                .fillMaxHeight()
                .padding(18.dp)
                .clip(CinematicGlass.DrawerShape)
                .background(CinematicGlass.GlassDrawerFill)
                .background(CinematicGlass.RailSheen)
                .border(1.dp, Color.White.copy(alpha = 0.22f), CinematicGlass.DrawerShape),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 22.dp, vertical = 20.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FilterList,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                        Column {
                            Text(
                                text = "Filter & Browse",
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                            )
                            Text(
                                text = draft.summaryLabel(includeMediaFilter = showMediaTypeFilter),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.68f),
                            )
                        }
                    }

                    DrawerIconCloseButton(onClick = onDismiss)
                }

                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.14f)),
                )
                Spacer(modifier = Modifier.height(12.dp))

                // Scrollable filter options
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    if (showMediaTypeFilter) {
                        item(key = "catalog_type_section") {
                            DrawerSection(title = "CATALOG") {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    HomeMediaFilter.entries.forEachIndexed { idx, option ->
                                        DrawerChoiceChip(
                                            label = option.label,
                                            isSelected = draft.mediaFilter == option,
                                            modifier = if (idx == 0) {
                                                Modifier.focusRequester(initialFocusRequester)
                                            } else {
                                                Modifier
                                            },
                                            onClick = { draft = draft.copy(mediaFilter = option) },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "sort_section") {
                        DrawerSection(title = "SORT BY") {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                VodSortOption.entries.forEachIndexed { idx, option ->
                                    DrawerChoiceChip(
                                        label = option.label,
                                        isSelected = draft.sort == option,
                                        modifier = if (!showMediaTypeFilter && idx == 0) {
                                            Modifier.focusRequester(initialFocusRequester)
                                        } else {
                                            Modifier
                                        },
                                        onClick = { draft = draft.copy(sort = option) },
                                    )
                                }
                            }
                        }
                    }

                    item(key = "genre_section") {
                        DrawerSection(title = "GENRE") {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TmdbGenreCatalog.browseGenres.forEach { genre ->
                                    val selected = draft.genreLabel.equals(genre.label, ignoreCase = true)
                                    DrawerChoiceChip(
                                        label = genre.label,
                                        isSelected = selected,
                                        onClick = { draft = draft.copy(genreLabel = genre.label) },
                                    )
                                }
                            }
                        }
                    }

                    item(key = "rating_section") {
                        DrawerSection(title = "MINIMUM TMDB RATING") {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                RatingThresholds.forEach { (label, threshold) ->
                                    DrawerChoiceChip(
                                        label = label,
                                        isSelected = draft.minRating == threshold,
                                        onClick = { draft = draft.copy(minRating = threshold) },
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.14f)),
                )
                Spacer(modifier = Modifier.height(14.dp))

                // Footer action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CinematicPrimaryPillButton(
                        label = "Apply Filters",
                        icon = Icons.Rounded.Check,
                        onClick = {
                            onApply(draft)
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(applyButtonRequester),
                        height = 40.dp,
                    )

                    CinematicGlassPillButton(
                        label = "Reset",
                        leadingIcon = Icons.Rounded.RestartAlt,
                        onClick = {
                            draft = VodFilterState()
                            onReset()
                            onDismiss()
                        },
                        height = 40.dp,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DrawerSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                letterSpacing = 1.2.sp,
            ),
            color = Color.White.copy(alpha = 0.62f),
        )
        content()
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DrawerChoiceChip(
    label: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(34.dp),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) Color.White else Color.White.copy(alpha = 0.10f),
            contentColor = if (isSelected) CinematicGlass.ObsidianGround else Color.White.copy(alpha = 0.88f),
            focusedContainerColor = if (isSelected) Color.White else Color.White.copy(alpha = 0.28f),
            focusedContentColor = if (isSelected) CinematicGlass.ObsidianGround else Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    1.dp,
                    if (isSelected) Color.White else Color.White.copy(alpha = 0.18f),
                ),
                shape = shape,
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, Color.White),
                shape = shape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(
                elevationColor = CinematicGlass.GlassGlowSecondary,
                elevation = 10.dp,
            ),
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 13.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DrawerIconCloseButton(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(34.dp),
        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.12f),
            contentColor = Color.White,
            focusedContainerColor = Color.White.copy(alpha = 0.28f),
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                shape = CircleShape,
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, Color.White),
                shape = CircleShape,
            ),
        ),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Close Filter Drawer",
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

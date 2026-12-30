package com.nextv.feature.livetv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.style.TextAlign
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
import com.nextv.ui.theme.CinematicGlass

private val RailGroundFocused = Color(0xA8101216)
private val RailHairline = Color(0x1FFFFFFF)
private val RailDivider = Color(0x18FFFFFF)
private val RailObsidianDark = Color(0xFF08090C)
private val RailActiveAmber = Color(0xFFE5A93C)
private val RailActiveAmberFill = Color(0x1AE5A93C)
private val RailTextMuted = Color(0x7AF2F4F7)
private val RailIconMuted = Color(0x99F2F4F7)

/**
 * Slim vertical obsidian fast-jump rail placed along the right edge of Live TV and EPG lists.
 * Contains a sticky `↑` button returning to index 0 / Filter, plus populated A-Z / '#' buckets.
 * Empty buckets are skipped / strict no-ops. D-pad `Left` exits deterministically back to the channel list.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ChannelFastJumpRail(
    alphaIndex: ChannelAlphaIndex,
    activeBucket: String?,
    entryRequester: FocusRequester,
    topJumpRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    onJumpToTopAndFilter: () -> Unit,
    onJumpToBucket: (Int) -> Unit,
    onExitToChannelList: (Int?) -> Unit,
    canFocus: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val populated = remember(alphaIndex) { alphaIndex.enabledBuckets }
    val railListState = rememberLazyListState()
    val railShape = RoundedCornerShape(10.dp)
    val itemShape = RoundedCornerShape(5.dp)
    var isRailFocused by remember { mutableStateOf(false) }

    LaunchedEffect(activeBucket, populated) {
        if (activeBucket == null) return@LaunchedEffect
        val idx = populated.indexOfFirst { it.label == activeBucket }
        if (idx >= 0) {
            val visible = railListState.layoutInfo.visibleItemsInfo.any { it.index == idx }
            if (!visible) {
                runCatching { railListState.scrollToItem(idx) }
            }
        }
    }

    Column(
        modifier = modifier
            .width(24.dp)
            .fillMaxHeight()
            .clip(railShape)
            .background(if (isRailFocused) RailGroundFocused else Color.Transparent)
            .border(
                width = 0.75.dp,
                color = if (isRailFocused) RailHairline else Color.Transparent,
                shape = railShape,
            )
            .padding(vertical = 4.dp, horizontal = 2.dp)
            .onFocusChanged { isRailFocused = it.hasFocus }
            .focusGroup(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        var isTopFocused by remember { mutableStateOf(false) }

        Surface(
            onClick = onJumpToTopAndFilter,
            modifier = Modifier
                .size(width = 20.dp, height = 18.dp)
                .focusRequester(topJumpRequester)
                .then(
                    if (populated.isEmpty()) Modifier.focusRequester(entryRequester) else Modifier,
                )
                .focusProperties {
                    this.canFocus = canFocus
                    up = upFocusRequester
                    right = FocusRequester.Cancel
                }
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                        onExitToChannelList(null)
                        true
                    } else {
                        false
                    }
                }
                .onFocusChanged { isTopFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = itemShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = RailIconMuted,
                focusedContainerColor = Color.White,
                focusedContentColor = RailObsidianDark,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(0.dp, Color.Transparent),
                    shape = itemShape,
                ),
                focusedBorder = Border(
                    border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                    shape = itemShape,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = "Jump to top and Filter",
                    tint = if (isTopFocused) RailObsidianDark else RailIconMuted,
                    modifier = Modifier.size(13.dp),
                )
            }
        }

        if (populated.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .width(12.dp)
                    .height(0.5.dp)
                    .background(RailDivider),
            )

            val entryIndex = remember(populated, activeBucket) {
                populated.indexOfFirst { it.label == activeBucket }.takeIf { it >= 0 } ?: 0
            }

            LazyColumn(
                state = railListState,
                modifier = Modifier
                    .weight(1f)
                    .width(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                contentPadding = PaddingValues(vertical = 1.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                itemsIndexed(
                    items = populated,
                    key = { _, bucket -> bucket.label },
                ) { index, bucket ->
                    val isActive = bucket.label == activeBucket
                    val isEntry = index == entryIndex
                    var isFocused by remember { mutableStateOf(false) }

                    Surface(
                        onClick = {
                            alphaIndex.resolveBucketJump(bucket)?.let(onJumpToBucket)
                        },
                        modifier = Modifier
                            .size(width = 20.dp, height = 17.dp)
                            .then(
                                if (isEntry) Modifier.focusRequester(entryRequester) else Modifier,
                            )
                            .focusProperties {
                                this.canFocus = canFocus
                                if (index == 0) up = topJumpRequester
                                right = FocusRequester.Cancel
                                if (index == populated.lastIndex) down = FocusRequester.Cancel
                            }
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (event.key) {
                                    Key.DirectionLeft -> {
                                        onExitToChannelList(alphaIndex.resolveBucketJump(bucket))
                                        true
                                    }
                                    Key.DirectionCenter, Key.Enter -> {
                                        alphaIndex.resolveBucketJump(bucket) == null
                                    }
                                    else -> false
                                }
                            }
                            .onFocusChanged { isFocused = it.isFocused },
                        shape = ClickableSurfaceDefaults.shape(shape = itemShape),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isActive) RailActiveAmberFill else Color.Transparent,
                            contentColor = if (isActive) RailActiveAmber else RailTextMuted,
                            focusedContainerColor = Color.White,
                            focusedContentColor = RailObsidianDark,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(
                                border = BorderStroke(0.dp, Color.Transparent),
                                shape = itemShape,
                            ),
                            focusedBorder = Border(
                                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                                shape = itemShape,
                            ),
                        ),
                        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = bucket.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.5.sp,
                                    fontWeight = if (isActive || isFocused) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = when {
                                    isFocused -> RailObsidianDark
                                    isActive -> RailActiveAmber
                                    else -> RailTextMuted
                                },
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

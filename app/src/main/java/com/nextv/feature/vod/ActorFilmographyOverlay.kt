package com.nextv.feature.vod

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Tv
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
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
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
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.nextv.data.metadata.WatchTrackingKeys
import com.nextv.ui.components.EditorialUnderlineTabs
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.appleTvFocusBloom

private val FilmographyObsidian = Color(0xFF08090C)
private val FilmographyPlaceholder = Color(0xFF181B22)
private val FilmographyWhite = Color(0xFFF2F4F7)
private val FilmographyBio = Color(0xFFB8BDC7)
private const val FILMOGRAPHY_COLUMNS = 6

/**
 * Full-screen neutral obsidian Actor Filmography overlay opened when selecting a cast portrait
 * in `VodDetailScreen`. Supports `All` / `Movies` / `Series` hairline underline filtering,
 * a clean 6-column poster grid, and strict `BACK` restoration back to the cast portrait.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ActorFilmographyOverlay(
    state: ActorFilmographyState,
    watchedKeys: Set<String>,
    onSelectFilter: (ActorFilmographyFilter) -> Unit,
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(enabled = true) { onClose() }

    val tabRequesters = remember {
        ActorFilmographyFilter.entries.associateWith { FocusRequester() }
    }
    val gridFirstItemRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    val filteredItems = state.filteredItems

    LaunchedEffect(state.personId) {
        for (attempt in 0 until 6) {
            withFrameNanos { }
            if (runCatching { tabRequesters.getValue(state.selectedFilter).requestFocus() }.getOrElse { false }) {
                break
            }
        }
    }

    LaunchedEffect(state.selectedFilter) {
        gridState.scrollToItem(0)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FilmographyObsidian)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown &&
                    (keyEvent.key == Key.Back || keyEvent.key == Key.Escape)
                ) {
                    onClose()
                    true
                } else {
                    false
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 48.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Actor Header: circular portrait + name + department + 2-line bio
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                var portraitLoaded by remember(state.profileUrl) { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(FilmographyPlaceholder)
                        .border(
                            CinematicGlass.TopLitGlassStrokeWidth,
                            CinematicGlass.TopLitGlassBorderStrongBrush,
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!state.profileUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = state.profileUrl,
                            contentDescription = state.name,
                            contentScale = ContentScale.Crop,
                            filterQuality = FilterQuality.High,
                            modifier = Modifier.fillMaxSize(),
                            onState = { imgState ->
                                portraitLoaded = imgState is AsyncImagePainter.State.Success
                            },
                        )
                    }
                    if (!portraitLoaded) {
                        Text(
                            text = state.initials,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 24.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = Color(0xFFD5DAE2),
                            maxLines = 1,
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = state.name,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontSize = 26.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = FilmographyWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!state.knownForDepartment.isNullOrBlank()) {
                            Text(
                                text = state.knownForDepartment.uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    letterSpacing = 1.2.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = CinematicGlass.MutedMeta,
                                maxLines = 1,
                            )
                        }
                    }

                    val bio = state.biography?.trim().orEmpty()
                    if (bio.isNotEmpty()) {
                        Text(
                            text = bio,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.5.sp,
                                lineHeight = 19.sp,
                            ),
                            color = FilmographyBio,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Subtle hairline underline filter tabs
            EditorialUnderlineTabs(
                tabs = ActorFilmographyFilter.entries,
                selectedTab = state.selectedFilter,
                labelProvider = { it.label },
                onSelect = onSelectFilter,
                tabRequesters = tabRequesters,
                leftFocusRequester = null,
                upFocusRequester = FocusRequester.Cancel,
                downFocusRequester = if (filteredItems.isNotEmpty()) gridFirstItemRequester else FocusRequester.Cancel,
                trailingHint = if (!state.isLoading && state.items.isNotEmpty()) {
                    "${filteredItems.size} title${if (filteredItems.size == 1) "" else "s"}  •  Back to Return"
                } else {
                    "Back to Return"
                },
            )

            // 6-column poster grid body
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.isLoading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Loading filmography...",
                                style = MaterialTheme.typography.titleMedium,
                                color = CinematicGlass.MutedMeta,
                            )
                        }
                    }

                    state.errorMessage != null -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = state.errorMessage,
                                style = MaterialTheme.typography.bodyLarge,
                                color = CinematicGlass.MutedMeta,
                            )
                        }
                    }

                    filteredItems.isEmpty() -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "No ${state.selectedFilter.label.lowercase()} credits available.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = CinematicGlass.MutedMeta,
                            )
                        }
                    }

                    else -> {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(FILMOGRAPHY_COLUMNS),
                            modifier = Modifier
                                .fillMaxSize()
                                .focusRestorer(gridFirstItemRequester),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            itemsIndexed(
                                items = filteredItems,
                                key = { _, item -> "${item.mediaType}:${item.tmdbId}" },
                            ) { index, item ->
                                val watchedKey = if (item.mediaType == "tv") {
                                    WatchTrackingKeys.seriesKey(item.tmdbId)
                                } else {
                                    WatchTrackingKeys.movieKey(item.tmdbId)
                                }
                                val isWatched = watchedKey in watchedKeys
                                FilmographyPosterTile(
                                    item = item,
                                    isWatched = isWatched,
                                    modifier = Modifier
                                        .then(
                                            if (index == 0) Modifier.focusRequester(gridFirstItemRequester) else Modifier,
                                        )
                                        .focusProperties {
                                            if (index < FILMOGRAPHY_COLUMNS) {
                                                up = tabRequesters.getValue(state.selectedFilter)
                                            }
                                            if (index % FILMOGRAPHY_COLUMNS == 0) {
                                                left = FocusRequester.Cancel
                                            }
                                        },
                                    onClick = { onOpenVodDetail(item.tmdbId, item.mediaType) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FilmographyPosterTile(
    item: VodPosterItem,
    isWatched: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    var imageLoaded by remember(item.posterUrl) { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            onClick = onClick,
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .appleTvFocusBloom(
                    isFocused = isFocused,
                    cornerRadius = 10.dp,
                    focusedScale = 1.04f,
                    maxAlpha = 0.24f,
                    spread = 9.dp,
                )
                .onFocusChanged { isFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = FilmographyPlaceholder,
                contentColor = FilmographyWhite,
                focusedContainerColor = Color(0xFF20242D),
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(
                    border = BorderStroke(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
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
            Box(modifier = Modifier.fillMaxSize()) {
                if (!item.posterUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = item.posterUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        modifier = Modifier.fillMaxSize(),
                        onState = { state ->
                            imageLoaded = state is AsyncImagePainter.State.Success
                        },
                    )
                }
                if (!imageLoaded) {
                    Icon(
                        imageVector = if (item.mediaType == "tv") Icons.Rounded.Tv else Icons.Rounded.Movie,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.42f),
                        modifier = Modifier
                            .size(28.dp)
                            .align(Alignment.Center),
                    )
                }
                if (isWatched) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(0xCC121418))
                            .border(0.85.dp, Color(0x38FFFFFF), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Watched",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = if (isFocused) Color.White else FilmographyWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!item.yearLabel.isNullOrBlank()) {
                Text(
                    text = item.yearLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = CinematicGlass.MutedMeta,
                    maxLines = 1,
                )
            }
        }
    }
}

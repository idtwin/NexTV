package com.nextv.feature.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.ui.focus.focusRestorer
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.feature.vod.VodGridPosterCard
import com.nextv.player.PlaybackRequest
import com.nextv.ui.components.NexTVAsyncImage
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVBackground
import com.nextv.ui.theme.NexTVBorder
import com.nextv.ui.theme.NexTVConnectedGreen
import com.nextv.ui.theme.NexTVFocusRing
import com.nextv.ui.theme.NexTVLiveRed
import com.nextv.ui.theme.NexTVSurface
import com.nextv.ui.theme.NexTVSurfaceElevated
import com.nextv.ui.theme.NexTVTextMuted
import com.nextv.ui.theme.NexTVTextPrimary
import com.nextv.ui.theme.NexTVTextSecondary

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SearchTorrentsScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSettings: () -> Unit,
    onOpenVodDetail: (tmdbId: Long, mediaType: String) -> Unit,
    onLaunchPlayback: (PlaybackRequest) -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var torrentPendingDelete by remember { mutableStateOf<RdTorrentItemUi?>(null) }
    val vodRowRequester = remember { FocusRequester() }
    val firstVodRequester = remember { FocusRequester() }
    val filterChipRequesters = remember { SearchFilterTab.entries.associateWith { FocusRequester() } }
    val activeFilterChipRequester = filterChipRequesters.getValue(uiState.selectedFilter)
    val clearButtonRequester = remember { FocusRequester() }

    LaunchedEffect(uiState.pendingPlaybackRequest) {
        val req = uiState.pendingPlaybackRequest ?: return@LaunchedEffect
        onLaunchPlayback(req)
        viewModel.consumePlaybackRequest()
    }

    val showLive = uiState.selectedFilter == SearchFilterTab.ALL ||
        uiState.selectedFilter == SearchFilterTab.LIVE_TV
    val showVod = uiState.selectedFilter == SearchFilterTab.ALL ||
        uiState.selectedFilter == SearchFilterTab.VOD
    val showTorrents = uiState.selectedFilter == SearchFilterTab.ALL ||
        uiState.selectedFilter == SearchFilterTab.TORRENTS

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NexTVBackground)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchQueryInputBox(
                query = uiState.query,
                onQueryChange = viewModel::updateQuery,
                boxFocusRequester = contentFocusRequester,
                leftFocusRequester = railFocusRequester,
                downFocusRequester = activeFilterChipRequester,
                rightFocusRequester = clearButtonRequester.takeIf { uiState.query.isNotEmpty() },
                modifier = Modifier.weight(1f),
            )

            if (uiState.query.isNotEmpty()) {
                CompactSearchActionButton(
                    label = "Clear",
                    icon = Icons.Rounded.Close,
                    accentColor = NexTVTextPrimary,
                    modifier = Modifier
                        .focusRequester(clearButtonRequester)
                        .focusProperties {
                            left = contentFocusRequester
                            down = activeFilterChipRequester
                        },
                    onClick = {
                        viewModel.clearQuery()
                        runCatching { contentFocusRequester.requestFocus() }
                    },
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchFilterTab.entries.forEachIndexed { index, tab ->
                val isSelected = uiState.selectedFilter == tab
                SearchFilterChip(
                    label = tab.label,
                    isSelected = isSelected,
                    modifier = Modifier
                        .focusRequester(filterChipRequesters.getValue(tab))
                        .focusProperties {
                            up = contentFocusRequester
                            if (index == 0) {
                                left = railFocusRequester
                            }
                        },
                    onClick = { viewModel.selectFilter(tab) },
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (showLive) {
                item(key = "live_search_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SearchSectionHeader(
                            title = "LIVE TV CHANNELS",
                            accentColor = NexTVLiveRed,
                            trailingLabel = if (uiState.query.isNotBlank()) {
                                "${uiState.channelMatches.size} matches"
                            } else {
                                null
                            },
                        )

                        when {
                            uiState.query.isBlank() -> {
                                SearchInfoBanner(
                                    text = "Type at least 1 character to search synced IPTV channel names locally.",
                                )
                            }

                            uiState.channelMatches.isEmpty() -> {
                                SearchInfoBanner(
                                    text = "No Live TV channels match \"${uiState.query.trim()}\".",
                                )
                            }

                            else -> {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    itemsIndexed(
                                        items = uiState.channelMatches,
                                        key = { _, channel -> channel.id },
                                    ) { index, channel ->
                                        SearchLiveChannelCard(
                                            channel = channel,
                                            modifier = if (index == 0) {
                                                Modifier.focusProperties { left = railFocusRequester }
                                            } else {
                                                Modifier
                                            },
                                            onClick = {
                                                onLaunchPlayback(
                                                    PlaybackRequest.LiveChannel(
                                                        channelId = channel.id,
                                                        streamUrl = channel.streamUrl,
                                                        channelName = channel.name,
                                                        logoUrl = channel.logoUrl,
                                                    ),
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showVod) {
                item(key = "vod_search_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SearchSectionHeader(
                            title = "MOVIES & SERIES (TMDB)",
                            accentColor = NexTVAmber,
                            trailingLabel = when {
                                uiState.isSearchingVod -> "Searching..."
                                uiState.vodMatches.isNotEmpty() -> "${uiState.vodMatches.size} results"
                                else -> null
                            },
                        )

                        when {
                            !uiState.hasTmdbKey -> {
                                ClickableSetupBanner(
                                    title = "TMDB Search Unavailable",
                                    subtitle = "Add your personal TMDB API key in Settings to search movies and series.",
                                    actionLabel = "Open Settings",
                                    modifier = Modifier.focusProperties { left = railFocusRequester },
                                    onClick = onOpenSettings,
                                )
                            }

                            uiState.query.trim().length < 2 -> {
                                SearchInfoBanner(
                                    text = "Type at least 2 characters to search TMDB movies and TV series.",
                                )
                            }

                            uiState.vodSearchError != null -> {
                                SearchInfoBanner(
                                    text = uiState.vodSearchError.orEmpty(),
                                    isError = true,
                                )
                            }

                            uiState.vodMatches.isEmpty() && !uiState.isSearchingVod -> {
                                SearchInfoBanner(
                                    text = "No TMDB movies or series found for \"${uiState.query.trim()}\".",
                                )
                            }

                            uiState.vodMatches.isNotEmpty() -> {
                                LazyRow(
                                    modifier = Modifier
                                        .focusRequester(vodRowRequester)
                                        .focusRestorer(firstVodRequester),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    itemsIndexed(
                                        items = uiState.vodMatches,
                                        key = { _, item -> item.mediaKey },
                                    ) { index, item ->
                                        VodGridPosterCard(
                                            item = item,
                                            cardWidthDp = 122,
                                            modifier = Modifier
                                                .then(
                                                    if (index == 0) {
                                                        Modifier
                                                            .focusRequester(firstVodRequester)
                                                            .focusProperties { left = railFocusRequester }
                                                    } else {
                                                        Modifier
                                                    },
                                                ),
                                            onClick = { onOpenVodDetail(item.tmdbId, item.mediaType) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showTorrents) {
                item(key = "rd_torrents_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val activeLabel = if (uiState.hasRealDebridToken && uiState.activeTorrentsLimit > 0) {
                            "Active: ${uiState.activeTorrentsNb} / ${uiState.activeTorrentsLimit}"
                        } else if (uiState.hasRealDebridToken) {
                            "${uiState.filteredTorrents.size} torrent(s)"
                        } else {
                            null
                        }
                        SearchSectionHeader(
                            title = "MY REAL-DEBRID TORRENTS",
                            accentColor = NexTVConnectedGreen,
                            trailingLabel = activeLabel,
                            modifier = Modifier.weight(1f),
                        )

                        if (uiState.hasRealDebridToken) {
                            CompactSearchActionButton(
                                label = if (uiState.isLoadingTorrents) "Refreshing..." else "Refresh",
                                icon = Icons.Rounded.Refresh,
                                accentColor = NexTVAmber,
                                onClick = viewModel::refreshTorrents,
                            )
                        }
                    }
                }

                when {
                    !uiState.hasRealDebridToken -> {
                        item(key = "rd_unconfigured") {
                            ClickableSetupBanner(
                                title = "Real-Debrid Cloud Disconnected",
                                subtitle = "Link your Real-Debrid API token in Settings to list, unrestrict, and manage your cloud torrents.",
                                actionLabel = "Open Settings",
                                modifier = Modifier.focusProperties { left = railFocusRequester },
                                onClick = onOpenSettings,
                            )
                        }
                    }

                    uiState.torrentsError != null && uiState.filteredTorrents.isEmpty() -> {
                        item(key = "rd_error") {
                            SearchInfoBanner(
                                text = uiState.torrentsError.orEmpty(),
                                isError = true,
                            )
                        }
                    }

                    uiState.filteredTorrents.isEmpty() && !uiState.isLoadingTorrents -> {
                        item(key = "rd_empty") {
                            SearchInfoBanner(
                                text = if (uiState.query.isBlank()) {
                                    "Your Real-Debrid torrent list is empty."
                                } else {
                                    "No Real-Debrid torrents match \"${uiState.query.trim()}\"."
                                },
                            )
                        }
                    }

                    else -> {
                        if (!uiState.torrentActionError.isNullOrBlank()) {
                            item(key = "rd_action_error") {
                                SearchInfoBanner(
                                    text = uiState.torrentActionError.orEmpty(),
                                    isError = true,
                                )
                            }
                        }

                        itemsIndexed(
                            items = uiState.filteredTorrents,
                            key = { _, torrent -> torrent.id },
                        ) { _, torrent ->
                            RdTorrentRow(
                                torrent = torrent,
                                isBusy = uiState.actionTorrentId == torrent.id,
                                railFocusRequester = railFocusRequester,
                                onPlay = { viewModel.playTorrent(torrent) },
                                onRequestDelete = { torrentPendingDelete = torrent },
                            )
                        }
                    }
                }
            }
        }
    }

    torrentPendingDelete?.let { target ->
        ConfirmDeleteTorrentDialog(
            torrent = target,
            onConfirm = {
                viewModel.deleteTorrent(target.id)
                torrentPendingDelete = null
            },
            onDismiss = { torrentPendingDelete = null },
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchQueryInputBox(
    query: String,
    onQueryChange: (String) -> Unit,
    boxFocusRequester: FocusRequester,
    leftFocusRequester: FocusRequester,
    downFocusRequester: FocusRequester,
    rightFocusRequester: FocusRequester?,
    modifier: Modifier = Modifier,
) {
    var isBoxFocused by remember { mutableStateOf(false) }
    var isEditing by remember { mutableStateOf(false) }
    var wasTextFieldFocused by remember { mutableStateOf(false) }
    var textFieldValue by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    val textFieldFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val shape = RoundedCornerShape(12.dp)

    if (textFieldValue.text != query) {
        textFieldValue = TextFieldValue(text = query, selection = TextRange(query.length))
    }

    fun exitEditingTo(target: FocusRequester?) {
        keyboardController?.hide()
        val moved = if (target != null) {
            runCatching { target.requestFocus() }.getOrElse { false }
        } else {
            false
        }
        if (!moved) {
            runCatching { boxFocusRequester.requestFocus() }
        }
        isEditing = false
    }

    BackHandler(enabled = isEditing) {
        exitEditingTo(boxFocusRequester)
    }

    LaunchedEffect(isEditing) {
        if (isEditing) {
            withFrameNanos { }
            runCatching { textFieldFocusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    Row(
        modifier = modifier
            .height(46.dp)
            .clip(shape)
            .background(NexTVSurface)
            .border(
                width = if (isBoxFocused || isEditing) 2.dp else 1.dp,
                color = if (isBoxFocused || isEditing) NexTVFocusRing else NexTVBorder,
                shape = shape,
            )
            .focusRequester(boxFocusRequester)
            .focusProperties {
                left = leftFocusRequester
                down = downFocusRequester
                right = rightFocusRequester ?: FocusRequester.Cancel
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

                    Key.DirectionLeft -> {
                        keyboardController?.hide()
                        runCatching { leftFocusRequester.requestFocus() }
                        true
                    }

                    Key.DirectionRight -> {
                        if (rightFocusRequester != null) {
                            keyboardController?.hide()
                            runCatching { rightFocusRequester.requestFocus() }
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
            .focusable()
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = if (isBoxFocused || isEditing) NexTVAmber else NexTVTextSecondary,
            modifier = Modifier.size(20.dp),
        )

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "Search Live TV channels, TMDB movies/series, or RD torrents...",
                    style = MaterialTheme.typography.bodyLarge,
                    color = NexTVTextMuted,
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
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = NexTVTextPrimary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        exitEditingTo(downFocusRequester)
                    },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(textFieldFocusRequester)
                    .focusProperties {
                        canFocus = isEditing
                        down = downFocusRequester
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

                            Key.DirectionRight -> {
                                val atEnd = textFieldValue.text.isEmpty() ||
                                    (textFieldValue.selection.collapsed &&
                                        textFieldValue.selection.end >= textFieldValue.text.length)
                                if (atEnd && rightFocusRequester != null) {
                                    exitEditingTo(rightFocusRequester)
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

                            Key.Back, Key.Escape -> {
                                exitEditingTo(boxFocusRequester)
                                true
                            }

                            else -> false
                        }
                    },
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchFilterChip(
    label: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(36.dp),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) NexTVAmber.copy(alpha = 0.2f) else NexTVSurface,
            contentColor = if (isSelected) NexTVAmber else NexTVTextSecondary,
            focusedContainerColor = NexTVAmber,
            focusedContentColor = NexTVBackground,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, if (isSelected) NexTVAmber else NexTVBorder),
                shape = shape,
            ),
            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SearchLiveChannelCard(
    channel: ChannelEntity,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.size(width = 198.dp, height = 74.dp),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NexTVSurface,
            contentColor = NexTVTextPrimary,
            focusedContainerColor = NexTVSurfaceElevated,
            focusedContentColor = NexTVTextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, NexTVBorder), shape = shape),
            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NexTVAsyncImage(
                url = channel.logoUrl,
                contentDescription = channel.effectiveName,
                fallbackIcon = Icons.Rounded.LiveTv,
                fallbackLabel = channel.effectiveName,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = channel.effectiveName,
                    style = MaterialTheme.typography.titleSmall,
                    color = NexTVTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Watch Live",
                    style = MaterialTheme.typography.labelSmall,
                    color = NexTVLiveRed,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RdTorrentRow(
    torrent: RdTorrentItemUi,
    isBusy: Boolean,
    railFocusRequester: FocusRequester,
    onPlay: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val statusLower = torrent.status.lowercase()
    val statusColor = when {
        statusLower == "downloaded" -> NexTVConnectedGreen
        statusLower in setOf("magnet_error", "error", "virus", "dead") -> NexTVLiveRed
        else -> NexTVAmber
    }
    val playButtonShape = RoundedCornerShape(10.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(NexTVSurface)
            .border(1.dp, NexTVBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.CloudQueue,
            contentDescription = null,
            tint = statusColor,
            modifier = Modifier.size(24.dp),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = torrent.filename,
                style = MaterialTheme.typography.titleSmall,
                color = NexTVTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = torrent.sizeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = NexTVTextSecondary,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(statusColor.copy(alpha = 0.18f))
                        .border(1.dp, statusColor.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    val statusText = if (!torrent.isPlayable && torrent.progressPercent in 1..99) {
                        "${torrent.status} (${torrent.progressPercent}%)"
                    } else {
                        torrent.status
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                    )
                }
            }
        }

        if (torrent.isPlayable) {
            Surface(
                onClick = onPlay,
                modifier = Modifier
                    .height(38.dp)
                    .focusProperties { left = railFocusRequester },
                shape = ClickableSurfaceDefaults.shape(shape = playButtonShape),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = NexTVAmber.copy(alpha = 0.2f),
                    contentColor = NexTVAmber,
                    focusedContainerColor = NexTVAmber,
                    focusedContentColor = NexTVBackground,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(border = BorderStroke(1.dp, NexTVAmber), shape = playButtonShape),
                    focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = playButtonShape),
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (isBusy) "Opening..." else "Play",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        Surface(
            onClick = onRequestDelete,
            modifier = Modifier
                .size(width = 96.dp, height = 38.dp)
                .then(
                    if (!torrent.isPlayable) {
                        Modifier.focusProperties { left = railFocusRequester }
                    } else {
                        Modifier
                    },
                ),
            shape = ClickableSurfaceDefaults.shape(shape = playButtonShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = NexTVBackground,
                contentColor = NexTVLiveRed,
                focusedContainerColor = NexTVLiveRed,
                focusedContentColor = NexTVTextPrimary,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(border = BorderStroke(1.dp, NexTVLiveRed.copy(alpha = 0.6f)), shape = playButtonShape),
                focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = playButtonShape),
            ),
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Delete",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ConfirmDeleteTorrentDialog(
    torrent: RdTorrentItemUi,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cancelRequester = remember { FocusRequester() }
    LaunchedEffect(torrent.id) {
        withFrameNanos { }
        runCatching { cancelRequester.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .width(500.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(NexTVSurface)
                .border(1.5.dp, NexTVBorder, RoundedCornerShape(16.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Delete Torrent from Real-Debrid?",
                style = MaterialTheme.typography.titleLarge,
                color = NexTVTextPrimary,
            )
            Text(
                text = torrent.filename,
                style = MaterialTheme.typography.bodyMedium,
                color = NexTVTextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                CompactSearchActionButton(
                    label = "Cancel",
                    icon = Icons.Rounded.Close,
                    accentColor = NexTVTextPrimary,
                    modifier = Modifier.focusRequester(cancelRequester),
                    onClick = onDismiss,
                )
                CompactSearchActionButton(
                    label = "Delete",
                    icon = Icons.Rounded.DeleteOutline,
                    accentColor = NexTVLiveRed,
                    onClick = onConfirm,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CompactSearchActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(38.dp),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NexTVSurface,
            contentColor = accentColor,
            focusedContainerColor = accentColor,
            focusedContentColor = NexTVBackground,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, NexTVBorder), shape = shape),
            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ClickableSetupBanner(
    title: String,
    subtitle: String,
    actionLabel: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NexTVSurface,
            contentColor = NexTVTextPrimary,
            focusedContainerColor = NexTVSurfaceElevated,
            focusedContentColor = NexTVTextPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, NexTVBorder), shape = shape),
            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = NexTVTextPrimary,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = NexTVTextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = NexTVAmber,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

@Composable
private fun SearchInfoBanner(
    text: String,
    isError: Boolean = false,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isError) NexTVLiveRed.copy(alpha = 0.14f) else NexTVSurface)
            .border(
                width = 1.dp,
                color = if (isError) NexTVLiveRed.copy(alpha = 0.55f) else NexTVBorder,
                shape = RoundedCornerShape(10.dp),
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) NexTVTextPrimary else NexTVTextSecondary,
        )
    }
}

@Composable
private fun SearchSectionHeader(
    title: String,
    accentColor: Color,
    trailingLabel: String? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 4.dp, height = 14.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accentColor),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = NexTVTextPrimary,
            )
        }
        if (!trailingLabel.isNullOrBlank()) {
            Text(
                text = trailingLabel,
                style = MaterialTheme.typography.labelSmall,
                color = NexTVTextSecondary,
            )
        }
    }
}

package com.nextv.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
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
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.iptv.XmltvChannelEntry
import com.nextv.player.PlaybackRequest
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.appleTvFocusBloom

/**
 * Contextual payload passed into [ChannelQuickActionsSheet] from Live TV and TV Guide (EPG).
 */
data class ChannelQuickActionTarget(
    val channel: ChannelEntity,
    val playbackRequest: PlaybackRequest.LiveChannel,
)

/**
 * True Obsidian Glass action sheet for Live TV & EPG channel quick actions.
 */
@Composable
fun ChannelQuickActionsSheet(
    target: ChannelQuickActionTarget,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAssignEpg: () -> Unit,
    onRemoveFromPlaylist: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ch = target.channel
    val epgSubtitle = when {
        !ch.customEpgChannelId.isNullOrBlank() -> "Pinned: ${ch.customEpgChannelId}"
        !ch.epgChannelId.isNullOrBlank() -> "Auto: ${ch.epgChannelId}"
        else -> "No EPG assigned"
    }
    val options = listOf(
        ObsidianActionSheetOption(
            label = "Play Channel",
            onClick = onPlay,
        ),
        ObsidianActionSheetOption(
            label = if (ch.isFavorite) "Remove from Favorites" else "Add to Favorites",
            onClick = onToggleFavorite,
        ),
        ObsidianActionSheetOption(
            label = "Assign EPG Guide...",
            subtitle = epgSubtitle,
            onClick = onAssignEpg,
        ),
        ObsidianActionSheetOption(
            label = "Remove from Playlist",
            subtitle = "Hide everywhere; restorable in Settings → Hidden Channels",
            isDestructive = true,
            onClick = onRemoveFromPlaylist,
        ),
    )

    ObsidianActionSheetDialog(
        title = ch.effectiveName,
        subtitle = ch.effectiveChannelNumber?.let { "Channel %03d".format(it) },
        options = options,
        onDismiss = onDismiss,
    )
}

/**
 * Lightweight searchable True Obsidian Glass picker over loaded XMLTV `<channel>` entries
 * allowing users to pin a sticky `customEpgChannelId` override or clear an existing override.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AssignEpgGuideDialog(
    channel: ChannelEntity,
    entries: List<XmltvChannelEntry>,
    onAssign: (xmltvChannelId: String) -> Unit,
    onClearOverride: () -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember(channel.id) { mutableStateOf("") }
    val searchRequester = remember { FocusRequester() }
    val closeRequester = remember { FocusRequester() }
    val firstItemRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var armedForConfirm by remember { mutableStateOf(false) }

    val filtered = remember(entries, query) {
        val clean = query.trim().lowercase()
        val matches = if (clean.isEmpty()) {
            entries
        } else {
            entries.filter { entry ->
                entry.id.lowercase().contains(clean) ||
                    entry.displayNames.any { it.lowercase().contains(clean) }
            }
        }
        matches.take(80)
    }

    LaunchedEffect(entries.isNotEmpty()) {
        withFrameNanos { }
        val target = if (entries.isNotEmpty()) firstItemRequester else closeRequester
        runCatching { target.requestFocus() }
    }

    val hasManualOverride = !channel.customEpgChannelId.isNullOrBlank()
    val currentEffectiveId = channel.effectiveEpgChannelId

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
                .background(Color.Black.copy(alpha = 0.66f))
                .pointerInput(Unit) {
                    detectTapGestures { onDismiss() }
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .width(560.dp)
                    .heightIn(min = 320.dp, max = 520.dp)
                    .clip(CinematicGlass.DialogShape)
                    .background(Color(0xF5101216))
                    .border(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                        CinematicGlass.DialogShape,
                    )
                    .pointerInput(Unit) {
                        detectTapGestures { }
                    }
                    .onPreviewKeyEvent { keyEvent ->
                        val isConfirm = keyEvent.key == Key.DirectionCenter ||
                            keyEvent.key == Key.Enter ||
                            keyEvent.key == Key.NumPadEnter
                        when {
                            keyEvent.type == KeyEventType.KeyDown &&
                                (keyEvent.key == Key.Back || keyEvent.key == Key.Escape) -> {
                                onDismiss()
                                true
                            }
                            isConfirm && keyEvent.type == KeyEventType.KeyDown &&
                                keyEvent.nativeKeyEvent.repeatCount > 0 -> {
                                true
                            }
                            isConfirm && keyEvent.type == KeyEventType.KeyDown &&
                                keyEvent.nativeKeyEvent.repeatCount == 0 -> {
                                armedForConfirm = true
                                false
                            }
                            isConfirm && keyEvent.type == KeyEventType.KeyUp -> {
                                if (!armedForConfirm) {
                                    true
                                } else {
                                    armedForConfirm = false
                                    false
                                }
                            }
                            else -> false
                        }
                    }
                    .padding(vertical = 14.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Assign EPG Guide",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = ObsidianSettingsTokens.TitlePrimary,
                        )
                        Text(
                            text = channel.effectiveName + (currentEffectiveId?.let { " • Current: $it" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianSettingsTokens.HelperText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Surface(
                        onClick = onDismiss,
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color(0x14FFFFFF),
                            contentColor = ObsidianSettingsTokens.TitlePrimary,
                            focusedContainerColor = Color.White,
                            focusedContentColor = Color(0xFF08090C),
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(
                                border = BorderStroke(CinematicGlass.TopLitGlassStrokeWidth, Color(0x22FFFFFF)),
                                shape = RoundedCornerShape(10.dp),
                            ),
                            focusedBorder = Border(
                                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                                shape = RoundedCornerShape(10.dp),
                            ),
                        ),
                        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                        modifier = Modifier
                            .height(38.dp)
                            .focusRequester(closeRequester),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Close",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }
                }

                // Search Bar
                var searchFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF08090C))
                        .border(
                            width = if (searchFocused) CinematicGlass.FocusRimWidth else CinematicGlass.TopLitGlassStrokeWidth,
                            color = if (searchFocused) Color.White else Color(0x26FFFFFF),
                            shape = RoundedCornerShape(10.dp),
                        )
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = ObsidianSettingsTokens.ValueMuted,
                        modifier = Modifier.size(16.dp),
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Search XMLTV channel name or ID...",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianSettingsTokens.SectionLabel,
                                maxLines = 1,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = ObsidianSettingsTokens.TitlePrimary,
                                fontSize = 13.5.sp,
                            ),
                            cursorBrush = SolidColor(NexTVAmber),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    keyboardController?.hide()
                                    if (filtered.isNotEmpty()) {
                                        runCatching { firstItemRequester.requestFocus() }
                                    }
                                },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchRequester)
                                .onFocusChanged { searchFocused = it.isFocused }
                                .onPreviewKeyEvent { keyEvent ->
                                    if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (keyEvent.key) {
                                        Key.DirectionDown -> {
                                            keyboardController?.hide()
                                            if (filtered.isNotEmpty()) {
                                                runCatching { firstItemRequester.requestFocus() }
                                            }
                                            true
                                        }
                                        Key.DirectionUp -> {
                                            keyboardController?.hide()
                                            runCatching { closeRequester.requestFocus() }
                                            true
                                        }
                                        else -> false
                                    }
                                },
                        )
                    }
                    if (query.isNotEmpty()) {
                        Surface(
                            onClick = { query = "" },
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(6.dp)),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = Color.Transparent,
                                contentColor = ObsidianSettingsTokens.ValueMuted,
                                focusedContainerColor = Color(0x22FFFFFF),
                                focusedContentColor = Color.White,
                            ),
                            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search",
                                modifier = Modifier
                                    .padding(4.dp)
                                    .size(14.dp),
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.75.dp)
                        .background(ObsidianSettingsTokens.Hairline),
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    if (hasManualOverride) {
                        item(key = "clear_manual_override") {
                            var rowFocused by remember { mutableStateOf(false) }
                            Surface(
                                onClick = {
                                    onClearOverride()
                                    onDismiss()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .appleTvFocusBloom(
                                        isFocused = rowFocused,
                                        cornerRadius = 0.dp,
                                        focusedScale = 1.0f,
                                        maxAlpha = 0.14f,
                                        spread = 4.dp,
                                    )
                                    .onFocusChanged { rowFocused = it.isFocused },
                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(0.dp)),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = Color.Transparent,
                                    contentColor = ObsidianSettingsTokens.Destructive,
                                    focusedContainerColor = ObsidianSettingsTokens.RowFocused,
                                    focusedContentColor = ObsidianSettingsTokens.DestructiveFocused,
                                ),
                                border = ClickableSurfaceDefaults.border(
                                    border = Border(
                                        border = BorderStroke(0.dp, Color.Transparent),
                                        shape = RoundedCornerShape(0.dp),
                                    ),
                                    focusedBorder = Border(
                                        border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                                        shape = RoundedCornerShape(0.dp),
                                    ),
                                ),
                                glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 10.dp),
                                ) {
                                    Text(
                                        text = "Clear Manual EPG Override",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    )
                                    Text(
                                        text = "Return to automatic EPG matching on next sync",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ObsidianSettingsTokens.HelperText,
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(0.75.dp)
                                    .background(ObsidianSettingsTokens.Hairline),
                            )
                        }
                    }

                    if (filtered.isEmpty()) {
                        item(key = "empty_epg_entries") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (entries.isEmpty()) {
                                        "No XMLTV channels are indexed yet. Sync a playlist first."
                                    } else {
                                        "No XMLTV channels match \"$query\"."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianSettingsTokens.HelperText,
                                )
                            }
                        }
                    } else {
                        itemsIndexed(filtered, key = { _, entry -> entry.id }) { index, entry ->
                            val isSelected = currentEffectiveId.equals(entry.id, ignoreCase = true)
                            var rowFocused by remember { mutableStateOf(false) }
                            val primaryTitle = entry.displayNames.firstOrNull()?.takeIf { it.isNotBlank() } ?: entry.id
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Surface(
                                    onClick = {
                                        onAssign(entry.id)
                                        onDismiss()
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 46.dp)
                                        .then(
                                            if (index == 0) Modifier.focusRequester(firstItemRequester) else Modifier,
                                        )
                                        .onFocusChanged { rowFocused = it.isFocused },
                                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(0.dp)),
                                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                                    colors = ClickableSurfaceDefaults.colors(
                                        containerColor = if (isSelected) Color(0x14E5A93C) else Color.Transparent,
                                        contentColor = ObsidianSettingsTokens.TitlePrimary,
                                        focusedContainerColor = ObsidianSettingsTokens.RowFocused,
                                        focusedContentColor = Color.White,
                                    ),
                                    border = ClickableSurfaceDefaults.border(
                                        border = Border(
                                            border = BorderStroke(0.dp, Color.Transparent),
                                            shape = RoundedCornerShape(0.dp),
                                        ),
                                        focusedBorder = Border(
                                            border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                                            shape = RoundedCornerShape(0.dp),
                                        ),
                                    ),
                                    glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                text = primaryTitle,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontSize = 14.sp,
                                                    fontWeight = if (isSelected || rowFocused) FontWeight.Medium else FontWeight.Normal,
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = entry.id,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ObsidianSettingsTokens.HelperText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (isSelected) {
                                            Text(
                                                text = "Active",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = NexTVAmber,
                                            )
                                        }
                                    }
                                }
                                if (index < filtered.lastIndex) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(0.75.dp)
                                            .background(ObsidianSettingsTokens.Hairline),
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
 * Brief centered Obsidian confirmation toast (e.g. `Removed "ESPN HD"`).
 */
@Composable
fun ObsidianCenterToast(
    message: String?,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = fadeIn(animationSpec = tween(durationMillis = 150)),
        exit = fadeOut(animationSpec = tween(durationMillis = 200)),
        modifier = modifier,
    ) {
        val shape = RoundedCornerShape(10.dp)
        Box(
            modifier = Modifier
                .clip(shape)
                .background(Color(0xF0101216))
                .border(
                    width = CinematicGlass.TopLitGlassStrokeWidth,
                    brush = CinematicGlass.TopLitGlassBorderBrush,
                    shape = shape,
                )
                .padding(horizontal = 18.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = message.orEmpty(),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = ObsidianSettingsTokens.TitlePrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

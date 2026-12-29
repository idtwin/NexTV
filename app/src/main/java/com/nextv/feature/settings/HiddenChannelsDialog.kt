package com.nextv.feature.settings

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.ui.components.ObsidianSettingsTokens
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.appleTvFocusBloom

sealed interface HiddenRestoreFocusTarget {
    data class ChannelRow(val channelId: Long) : HiddenRestoreFocusTarget
    data object DoneButton : HiddenRestoreFocusTarget
}

/**
 * Picks the deterministic next D-pad focus target after restoring [restoredChannelId] from
 * [channelIdsBeforeRestore]: prefers the next surviving row, then the previous surviving row,
 * then [HiddenRestoreFocusTarget.DoneButton] when the list becomes empty.
 */
fun resolveHiddenRestoreFocusTarget(
    channelIdsBeforeRestore: List<Long>,
    restoredChannelId: Long,
): HiddenRestoreFocusTarget {
    if (channelIdsBeforeRestore.isEmpty()) return HiddenRestoreFocusTarget.DoneButton
    val index = channelIdsBeforeRestore.indexOf(restoredChannelId)
    val survivingId = if (index >= 0) {
        channelIdsBeforeRestore.getOrNull(index + 1)
            ?: channelIdsBeforeRestore.getOrNull(index - 1)
    } else {
        channelIdsBeforeRestore.firstOrNull { it != restoredChannelId }
    }
    return if (survivingId != null) {
        HiddenRestoreFocusTarget.ChannelRow(survivingId)
    } else {
        HiddenRestoreFocusTarget.DoneButton
    }
}

private data class PendingHiddenRestore(
    val removedId: Long,
    val target: HiddenRestoreFocusTarget,
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HiddenChannelsDialog(
    hiddenChannels: List<ChannelEntity>,
    onRestoreChannel: (Long) -> Unit,
    onRestoreAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val closeRequester = remember { FocusRequester() }
    val restoreAllRequester = remember { FocusRequester() }
    val rowRequesters = remember { mutableMapOf<Long, FocusRequester>() }
    var pendingRestore by remember { mutableStateOf<PendingHiddenRestore?>(null) }
    var focusedChannelId by remember { mutableStateOf<Long?>(null) }
    var isDoneFocused by remember { mutableStateOf(false) }
    var isRestoreAllFocused by remember { mutableStateOf(false) }
    var wasEmpty by remember { mutableStateOf(hiddenChannels.isEmpty()) }

    val latestHiddenChannels by rememberUpdatedState(hiddenChannels)
    val latestFocusedChannelId by rememberUpdatedState(focusedChannelId)
    val latestIsDoneFocused by rememberUpdatedState(isDoneFocused)
    val latestIsRestoreAllFocused by rememberUpdatedState(isRestoreAllFocused)

    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        val initial = if (latestHiddenChannels.isNotEmpty()) restoreAllRequester else closeRequester
        runCatching { initial.requestFocus() }
    }

    LaunchedEffect(hiddenChannels) {
        val liveIds = hiddenChannels.mapTo(HashSet(hiddenChannels.size)) { it.id }
        rowRequesters.keys.retainAll(liveIds)
        val isNowEmpty = hiddenChannels.isEmpty()
        if (!wasEmpty && isNowEmpty && pendingRestore == null) {
            withFrameNanos { }
            runCatching { closeRequester.requestFocus() }
        }
        wasEmpty = isNowEmpty
    }

    val pendingRemovedStillPresent = pendingRestore?.let { req ->
        hiddenChannels.any { it.id == req.removedId }
    } ?: false

    LaunchedEffect(pendingRestore, pendingRemovedStillPresent) {
        val request = pendingRestore ?: return@LaunchedEffect
        if (pendingRemovedStillPresent) return@LaunchedEffect

        for (attempt in 0 until 6) {
            withFrameNanos { }
            val currentList = latestHiddenChannels
            val (targetRequester, expectsChannelId, expectsDone) = when (val t = request.target) {
                is HiddenRestoreFocusTarget.ChannelRow -> {
                    if (currentList.any { it.id == t.channelId }) {
                        Triple(rowRequesters[t.channelId] ?: closeRequester, t.channelId, false)
                    } else {
                        val fallbackId = currentList.firstOrNull()?.id
                        if (fallbackId != null) {
                            Triple(rowRequesters[fallbackId] ?: restoreAllRequester, fallbackId, false)
                        } else {
                            Triple(closeRequester, null, true)
                        }
                    }
                }
                HiddenRestoreFocusTarget.DoneButton -> {
                    if (currentList.isEmpty()) {
                        Triple(closeRequester, null, true)
                    } else {
                        Triple(restoreAllRequester, null, false)
                    }
                }
            }
            val requested = runCatching { targetRequester.requestFocus() }.getOrElse { false }
            withFrameNanos { }
            val landed = when {
                expectsChannelId != null -> latestFocusedChannelId == expectsChannelId
                expectsDone -> latestIsDoneFocused
                else -> latestIsRestoreAllFocused || latestIsDoneFocused || latestFocusedChannelId != null
            }
            if (requested && landed) break
        }
        pendingRestore = null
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
                .background(Color.Black.copy(alpha = 0.66f))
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
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .width(560.dp)
                    .heightIn(min = 240.dp, max = 500.dp)
                    .clip(CinematicGlass.DialogShape)
                    .background(Color(0xF5101216))
                    .border(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                        CinematicGlass.DialogShape,
                    )
                    .focusProperties { canFocus = false }
                    .pointerInput(Unit) {
                        detectTapGestures { }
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hidden Channels",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = ObsidianSettingsTokens.TitlePrimary,
                        )
                        Text(
                            text = if (hiddenChannels.isEmpty()) {
                                "No channels removed from your playlists."
                            } else {
                                "${hiddenChannels.size} channel(s) hidden across Live TV, Guide & zapping."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianSettingsTokens.HelperText,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (hiddenChannels.isNotEmpty()) {
                            ObsidianDialogButton(
                                label = "Restore All",
                                isPrimary = true,
                                modifier = Modifier
                                    .focusRequester(restoreAllRequester)
                                    .onFocusChanged { isRestoreAllFocused = it.isFocused },
                                onClick = {
                                    onRestoreAll()
                                    runCatching { closeRequester.requestFocus() }
                                },
                            )
                        }
                        ObsidianDialogButton(
                            label = "Done",
                            isPrimary = hiddenChannels.isEmpty(),
                            modifier = Modifier
                                .focusRequester(closeRequester)
                                .onFocusChanged { isDoneFocused = it.isFocused },
                            onClick = onDismiss,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .height(0.75.dp)
                        .background(ObsidianSettingsTokens.Hairline),
                )

                if (hiddenChannels.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Long-press OK on any channel in Live TV or TV Guide to remove it from view.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianSettingsTokens.HelperText,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                    ) {
                        itemsIndexed(hiddenChannels, key = { _, ch -> ch.id }) { index, channel ->
                            val rowRequester = rowRequesters.getOrPut(channel.id) { FocusRequester() }
                            var isFocused by remember { mutableStateOf(false) }

                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 12.dp),
                                    ) {
                                        Text(
                                            text = channel.effectiveName,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Medium,
                                            ),
                                            color = ObsidianSettingsTokens.TitlePrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val numText = channel.effectiveChannelNumber?.let { "#%03d".format(it) } ?: "No #"
                                        val epgText = channel.effectiveEpgChannelId?.let { " • $it" }.orEmpty()
                                        Text(
                                            text = "$numText$epgText",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ObsidianSettingsTokens.HelperText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }

                                    Surface(
                                        onClick = {
                                            val target = resolveHiddenRestoreFocusTarget(
                                                channelIdsBeforeRestore = hiddenChannels.map { it.id },
                                                restoredChannelId = channel.id,
                                            )
                                            pendingRestore = PendingHiddenRestore(
                                                removedId = channel.id,
                                                target = target,
                                            )
                                            onRestoreChannel(channel.id)
                                        },
                                        modifier = Modifier
                                            .height(38.dp)
                                            .appleTvFocusBloom(
                                                isFocused = isFocused,
                                                cornerRadius = 10.dp,
                                                focusedScale = 1.03f,
                                                maxAlpha = 0.20f,
                                                spread = 6.dp,
                                            )
                                            .focusRequester(rowRequester)
                                            .onFocusChanged { state ->
                                                isFocused = state.isFocused
                                                if (state.isFocused) {
                                                    focusedChannelId = channel.id
                                                } else if (focusedChannelId == channel.id) {
                                                    focusedChannelId = null
                                                }
                                            },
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
                                                border = BorderStroke(CinematicGlass.TopLitGlassStrokeWidth, Color(0x24FFFFFF)),
                                                shape = RoundedCornerShape(10.dp),
                                            ),
                                            focusedBorder = Border(
                                                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                                                shape = RoundedCornerShape(10.dp),
                                            ),
                                        ),
                                        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .padding(horizontal = 14.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = "Restore",
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                ),
                                            )
                                        }
                                    }
                                }
                                if (index < hiddenChannels.lastIndex) {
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

@Composable
fun BackupEpgUrlsDialog(
    initialUrls: List<String>,
    onSave: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initialUrls.joinToString("\n")) }
    var isInputFocused by remember { mutableStateOf(false) }
    val inputRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { inputRequester.requestFocus() }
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
                .background(Color.Black.copy(alpha = 0.66f))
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
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .width(560.dp)
                    .clip(CinematicGlass.DialogShape)
                    .background(Color(0xF5101216))
                    .border(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                        CinematicGlass.DialogShape,
                    )
                    .focusProperties { canFocus = false }
                    .pointerInput(Unit) {
                        detectTapGestures { }
                    }
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Custom Backup EPG URLs",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = ObsidianSettingsTokens.TitlePrimary,
                    )
                    Text(
                        text = "One http:// or https:// XMLTV (.xml or .xml.gz) URL per line. Checked after your provider EPG and before regional auto-fallback.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianSettingsTokens.HelperText,
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 112.dp, max = 180.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF08090C))
                        .border(
                            width = if (isInputFocused) CinematicGlass.FocusRimWidth else CinematicGlass.TopLitGlassStrokeWidth,
                            color = if (isInputFocused) Color.White else Color(0x26FFFFFF),
                            shape = RoundedCornerShape(10.dp),
                        )
                        .padding(12.dp),
                ) {
                    if (text.isEmpty()) {
                        Text(
                            text = "https://example.invalid/backup-epg.xml.gz",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianSettingsTokens.SectionLabel,
                        )
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = ObsidianSettingsTokens.TitlePrimary,
                            fontSize = 13.sp,
                        ),
                        cursorBrush = SolidColor(NexTVAmber),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 88.dp)
                            .focusRequester(inputRequester)
                            .onFocusChanged { isInputFocused = it.isFocused },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    ObsidianDialogButton(
                        label = "Cancel",
                        isPrimary = false,
                        onClick = onDismiss,
                    )
                    ObsidianDialogButton(
                        label = "Save URLs",
                        isPrimary = true,
                        onClick = {
                            val parsed = text.lineSequence()
                                .map { it.trim() }
                                .filter {
                                    it.startsWith("http://", ignoreCase = true) ||
                                        it.startsWith("https://", ignoreCase = true)
                                }
                                .distinct()
                                .toList()
                            onSave(parsed)
                            onDismiss()
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ObsidianDialogButton(
    label: String,
    isPrimary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = modifier
            .height(38.dp)
            .appleTvFocusBloom(
                isFocused = isFocused,
                cornerRadius = 10.dp,
                focusedScale = 1.03f,
                maxAlpha = 0.20f,
                spread = 6.dp,
            )
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isPrimary) Color.White else Color(0x14FFFFFF),
            contentColor = if (isPrimary) Color(0xFF08090C) else ObsidianSettingsTokens.TitlePrimary,
            focusedContainerColor = Color.White,
            focusedContentColor = Color(0xFF08090C),
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    CinematicGlass.TopLitGlassStrokeWidth,
                    if (isPrimary) Color.White else Color(0x24FFFFFF),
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
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
            )
        }
    }
}

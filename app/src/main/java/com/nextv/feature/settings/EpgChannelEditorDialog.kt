package com.nextv.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.data.db.entity.ChannelEntity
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
fun EpgChannelEditorDialog(
    profiles: List<IptvProfileUiItem>,
    editorState: EpgEditorUiState,
    onSelectProfile: (String) -> Unit,
    onSelectCategory: (Long?) -> Unit,
    onAdjustOffset: (profileId: String, deltaMinutes: Int) -> Unit,
    onResetOffset: (profileId: String) -> Unit,
    onToggleCategoryHidden: (categoryId: Long, isHidden: Boolean) -> Unit,
    onToggleChannelHidden: (channelId: Long, isHidden: Boolean) -> Unit,
    onSaveChannelEdit: (
        channelId: Long,
        customName: String?,
        customNumber: Int?,
        customEpgChannelId: String?,
        isHidden: Boolean,
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    val closeFocus = remember { FocusRequester() }
    var editingChannel by remember { mutableStateOf<ChannelEntity?>(null) }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { closeFocus.requestFocus() }
    }

    val activeProfileItem = profiles.firstOrNull { it.profile.id == editorState.profileId }
    val currentOffsetMinutes = activeProfileItem?.profile?.epgTimeOffsetMinutes ?: 0

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .width(860.dp)
                .height(470.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFA101216))
                .border(1.25.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(20.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "EPG & Channel Editor",
                        style = MaterialTheme.typography.headlineSmall,
                        color = NexTVTextPrimary,
                    )
                    Text(
                        text = "Adjust EPG time-shift (-12h to +12h), hide/unhide categories, or customize channels.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NexTVTextSecondary,
                    )
                }
                EditorPillButton(
                    label = "Done",
                    accentColor = NexTVTextPrimary,
                    modifier = Modifier.focusRequester(closeFocus),
                    onClick = onDismiss,
                )
            }

            if (profiles.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Add and sync a Live TV profile first to edit categories and channels.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NexTVTextSecondary,
                    )
                }
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(profiles, key = { it.profile.id }) { item ->
                        val selected = item.profile.id == editorState.profileId
                        EditorPillButton(
                            label = item.profile.name,
                            accentColor = if (selected) NexTVAmber else NexTVTextSecondary,
                            isSelected = selected,
                            onClick = { onSelectProfile(item.profile.id) },
                        )
                    }
                }

                if (activeProfileItem != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(NexTVBackground)
                            .border(1.dp, NexTVBorder, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(
                                text = "EPG Time-Shift Offset",
                                style = MaterialTheme.typography.labelMedium,
                                color = NexTVTextSecondary,
                            )
                            Text(
                                text = formatEpgOffset(currentOffsetMinutes) + " (re-sync profile to shift stored guide)",
                                style = MaterialTheme.typography.labelSmall,
                                color = NexTVAmber,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            EditorPillButton(
                                label = "-1h",
                                accentColor = NexTVTextPrimary,
                                onClick = { onAdjustOffset(activeProfileItem.profile.id, -60) },
                            )
                            EditorPillButton(
                                label = "-30m",
                                accentColor = NexTVTextPrimary,
                                onClick = { onAdjustOffset(activeProfileItem.profile.id, -30) },
                            )
                            EditorPillButton(
                                label = "0h",
                                accentColor = NexTVTextSecondary,
                                onClick = { onResetOffset(activeProfileItem.profile.id) },
                            )
                            EditorPillButton(
                                label = "+30m",
                                accentColor = NexTVTextPrimary,
                                onClick = { onAdjustOffset(activeProfileItem.profile.id, 30) },
                            )
                            EditorPillButton(
                                label = "+1h",
                                accentColor = NexTVTextPrimary,
                                onClick = { onAdjustOffset(activeProfileItem.profile.id, 60) },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Left: Categories
                    Column(
                        modifier = Modifier
                            .width(270.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(12.dp))
                            .background(NexTVBackground)
                            .border(1.dp, NexTVBorder, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Categories (${editorState.categories.size})",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = NexTVTextSecondary,
                        )
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                EditorPillButton(
                                    label = "All Categories",
                                    accentColor = if (editorState.selectedCategoryId == null) NexTVAmber else NexTVTextPrimary,
                                    isSelected = editorState.selectedCategoryId == null,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { onSelectCategory(null) },
                                )
                            }
                            items(editorState.categories, key = { it.id }) { cat ->
                                val selected = editorState.selectedCategoryId == cat.id
                                val count = editorState.categoryChannelCounts[cat.id] ?: 0
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    EditorPillButton(
                                        label = "${cat.name} ($count)",
                                        accentColor = when {
                                            cat.isHidden -> NexTVTextMuted
                                            selected -> NexTVAmber
                                            else -> NexTVTextPrimary
                                        },
                                        isSelected = selected,
                                        modifier = Modifier.weight(1f),
                                        onClick = { onSelectCategory(cat.id) },
                                    )
                                    EditorPillButton(
                                        label = if (cat.isHidden) "Show" else "Hide",
                                        accentColor = if (cat.isHidden) NexTVConnectedGreen else NexTVLiveRed,
                                        onClick = { onToggleCategoryHidden(cat.id, !cat.isHidden) },
                                    )
                                }
                            }
                        }
                    }

                    // Right: Channels
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(12.dp))
                            .background(NexTVBackground)
                            .border(1.dp, NexTVBorder, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Channels (${editorState.channels.size})",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = NexTVTextSecondary,
                        )
                        if (editorState.channels.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "No channels in this selection.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = NexTVTextMuted,
                                )
                            }
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(editorState.channels, key = { it.id }) { channel ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(NexTVSurface)
                                            .border(1.dp, NexTVBorder, RoundedCornerShape(8.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = channel.effectiveChannelNumber?.toString()?.padStart(3, '0') ?: "---",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = NexTVAmber,
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = channel.effectiveName,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (channel.isHidden) NexTVTextMuted else NexTVTextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            val epgLabel = channel.effectiveEpgChannelId ?: "No EPG ID"
                                            Text(
                                                text = epgLabel + if (channel.isHidden) " • Hidden" else "",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = NexTVTextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        EditorPillButton(
                                            label = "Edit",
                                            accentColor = NexTVAmber,
                                            onClick = { editingChannel = channel },
                                        )
                                        EditorPillButton(
                                            label = if (channel.isHidden) "Show" else "Hide",
                                            accentColor = if (channel.isHidden) NexTVConnectedGreen else NexTVLiveRed,
                                            onClick = { onToggleChannelHidden(channel.id, !channel.isHidden) },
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

    editingChannel?.let { target ->
        ChannelEditSubDialog(
            channel = target,
            onSave = { name, num, epgId ->
                onSaveChannelEdit(target.id, name, num, epgId, target.isHidden)
                editingChannel = null
            },
            onDismiss = { editingChannel = null },
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ChannelEditSubDialog(
    channel: ChannelEntity,
    onSave: (customName: String?, customNumber: Int?, customEpgChannelId: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(channel.id) { mutableStateOf(channel.customName ?: channel.name) }
    var number by remember(channel.id) { mutableStateOf((channel.customNumber ?: channel.channelNumber)?.toString().orEmpty()) }
    var epgId by remember(channel.id) { mutableStateOf(channel.customEpgChannelId ?: channel.epgChannelId.orEmpty()) }
    val firstFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { firstFocus.requestFocus() }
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
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Edit Channel",
                style = MaterialTheme.typography.titleLarge,
                color = NexTVTextPrimary,
            )
            EditorTextField(
                label = "Display Name",
                value = name,
                placeholder = channel.name,
                onValueChange = { name = it },
                modifier = Modifier.focusRequester(firstFocus),
            )
            EditorTextField(
                label = "Channel Number",
                value = number,
                placeholder = "Optional integer",
                onValueChange = { number = it.filter { ch -> ch.isDigit() } },
            )
            EditorTextField(
                label = "Custom EPG Channel ID (tvg-id)",
                value = epgId,
                placeholder = channel.epgChannelId ?: "e.g., news.hd.us",
                onValueChange = { epgId = it },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                EditorPillButton(label = "Cancel", accentColor = NexTVTextSecondary, onClick = onDismiss)
                EditorPillButton(
                    label = "Save",
                    accentColor = NexTVAmber,
                    isSelected = true,
                    onClick = {
                        onSave(
                            name.trim().takeIf { it.isNotEmpty() && it != channel.name },
                            number.trim().toIntOrNull(),
                            epgId.trim().takeIf { it.isNotEmpty() && it != channel.epgChannelId },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun EditorTextField(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = NexTVTextSecondary,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(NexTVBackground)
                .border(
                    width = if (isFocused) 2.dp else 1.dp,
                    color = if (isFocused) NexTVFocusRing else NexTVBorder,
                    shape = RoundedCornerShape(8.dp),
                )
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodySmall,
                    color = NexTVTextMuted,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = NexTVTextPrimary),
                cursorBrush = SolidColor(NexTVAmber),
                modifier = modifier
                    .fillMaxWidth()
                    .onFocusChanged { isFocused = it.isFocused },
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EditorPillButton(
    label: String,
    accentColor: Color,
    isSelected: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(34.dp),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) NexTVAmber.copy(alpha = 0.18f) else NexTVSurface,
            contentColor = accentColor,
            focusedContainerColor = NexTVSurfaceElevated,
            focusedContentColor = NexTVTextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, if (isSelected) NexTVAmber else NexTVBorder),
                shape = shape,
            ),
            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
        ),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal fun formatEpgOffset(offsetMinutes: Int): String {
    if (offsetMinutes == 0) return "0h"
    val sign = if (offsetMinutes > 0) "+" else "-"
    val absMins = kotlin.math.abs(offsetMinutes)
    val hrs = absMins / 60
    val mins = absMins % 60
    return if (mins == 0) "$sign${hrs}h" else "$sign${hrs}h ${mins}m"
}

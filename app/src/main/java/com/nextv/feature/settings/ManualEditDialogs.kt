package com.nextv.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.core.crypto.IptvMode
import com.nextv.ui.theme.NexTVAmber
import com.nextv.ui.theme.NexTVBackground
import com.nextv.ui.theme.NexTVBorder
import com.nextv.ui.theme.NexTVFocusRing
import com.nextv.ui.theme.NexTVSurface
import com.nextv.ui.theme.NexTVSurfaceElevated
import com.nextv.ui.theme.NexTVTextMuted
import com.nextv.ui.theme.NexTVTextPrimary
import com.nextv.ui.theme.NexTVTextSecondary

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SingleInputDialog(
    title: String,
    subtitle: String,
    label: String,
    placeholder: String,
    isSecret: Boolean,
    initialValue: String = "",
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(initialValue) }
    val inputFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { inputFocusRequester.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .width(540.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(NexTVSurface)
                .border(1.5.dp, NexTVBorder, RoundedCornerShape(16.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = NexTVTextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = NexTVTextSecondary,
            )
            TvLabeledInput(
                label = label,
                value = value,
                placeholder = placeholder,
                isSecret = isSecret,
                onValueChange = { value = it },
                modifier = Modifier.focusRequester(inputFocusRequester),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            ) {
                DialogActionButton(label = "Cancel", isPrimary = false, onClick = onDismiss)
                DialogActionButton(
                    label = "Save",
                    isPrimary = true,
                    onClick = {
                        onSave(value)
                        onDismiss()
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ManualIptvDialog(
    initialMode: IptvMode,
    initialProfileName: String = "",
    initialServerUrl: String,
    initialUsername: String,
    onSaveProfile: (
        name: String,
        mode: IptvMode,
        serverUrl: String,
        username: String,
        password: String,
        m3uUrl: String,
        xmltvUrl: String,
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    var mode by remember {
        mutableStateOf(if (initialMode == IptvMode.M3U) IptvMode.M3U else IptvMode.XTREAM)
    }
    var profileName by remember { mutableStateOf(initialProfileName) }
    var serverUrl by remember { mutableStateOf(initialServerUrl) }
    var username by remember { mutableStateOf(initialUsername) }
    var password by remember { mutableStateOf("") }
    var m3uUrl by remember { mutableStateOf("") }
    var xmltvUrl by remember { mutableStateOf("") }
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
                .width(580.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(NexTVSurface)
                .border(1.5.dp, NexTVBorder, RoundedCornerShape(16.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Text(
                text = "Add Live TV Profile",
                style = MaterialTheme.typography.headlineSmall,
                color = NexTVTextPrimary,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DialogActionButton(
                    label = "Xtream Codes",
                    isPrimary = mode == IptvMode.XTREAM,
                    onClick = { mode = IptvMode.XTREAM },
                    modifier = Modifier.focusRequester(firstFocus),
                )
                DialogActionButton(
                    label = "M3U / XMLTV",
                    isPrimary = mode == IptvMode.M3U,
                    onClick = { mode = IptvMode.M3U },
                )
            }

            TvLabeledInput(
                label = "Profile Name",
                value = profileName,
                placeholder = if (mode == IptvMode.XTREAM) "e.g., Main Xtream" else "e.g., Backup M3U",
                isSecret = false,
                onValueChange = { profileName = it },
            )

            if (mode == IptvMode.XTREAM) {
                TvLabeledInput(
                    label = "Server URL",
                    value = serverUrl,
                    placeholder = "http://portal.example:8080",
                    isSecret = false,
                    onValueChange = { serverUrl = it },
                )
                TvLabeledInput(
                    label = "Username",
                    value = username,
                    placeholder = "Username",
                    isSecret = false,
                    onValueChange = { username = it },
                )
                TvLabeledInput(
                    label = "Password",
                    value = password,
                    placeholder = "Xtream password",
                    isSecret = true,
                    onValueChange = { password = it },
                )
            } else {
                TvLabeledInput(
                    label = "M3U Playlist URL",
                    value = m3uUrl,
                    placeholder = "https://provider.example/playlist.m3u",
                    isSecret = false,
                    onValueChange = { m3uUrl = it },
                )
                TvLabeledInput(
                    label = "XMLTV EPG URL (Optional)",
                    value = xmltvUrl,
                    placeholder = "https://provider.example/epg.xml",
                    isSecret = false,
                    onValueChange = { xmltvUrl = it },
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            ) {
                DialogActionButton(label = "Cancel", isPrimary = false, onClick = onDismiss)
                DialogActionButton(
                    label = "Save",
                    isPrimary = true,
                    onClick = {
                        onSaveProfile(profileName, mode, serverUrl, username, password, m3uUrl, xmltvUrl)
                        onDismiss()
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvLabeledInput(
    label: String,
    value: String,
    placeholder: String,
    isSecret: Boolean,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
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
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = NexTVTextMuted,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = NexTVTextPrimary),
                cursorBrush = SolidColor(NexTVAmber),
                visualTransformation = if (isSecret) PasswordVisualTransformation() else VisualTransformation.None,
                modifier = modifier
                    .fillMaxWidth()
                    .onFocusChanged { isFocused = it.isFocused },
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DialogActionButton(
    label: String,
    isPrimary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(8.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(40.dp),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isPrimary) NexTVAmber.copy(alpha = 0.22f) else NexTVSurfaceElevated,
            contentColor = if (isPrimary) NexTVAmber else NexTVTextPrimary,
            focusedContainerColor = NexTVAmber,
            focusedContentColor = NexTVBackground,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, if (isPrimary) NexTVAmber else NexTVBorder),
                shape = shape,
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, NexTVFocusRing),
                shape = shape,
            ),
        ),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

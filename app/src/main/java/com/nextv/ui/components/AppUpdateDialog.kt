package com.nextv.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.core.update.ApkInstaller
import com.nextv.core.update.AppUpdateRelease
import com.nextv.core.update.AppUpdateState
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.NexTVLiveRed
import com.nextv.ui.theme.appleTvFocusBloom
import java.util.Locale

/**
 * Full-window neutral obsidian dialog driving GitHub Releases OTA updates:
 * release notes review, streaming download progress, SHA-256 verification status,
 * Unknown Apps permission handoff, and in-place Android package installation.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AppUpdateDialog(
    state: AppUpdateState,
    currentVersion: String,
    onStartDownload: (AppUpdateRelease) -> Unit,
    onCancelDownload: () -> Unit,
    onDismiss: (snoozeCurrentVersion: Boolean) -> Unit,
    onRefreshInstallPermission: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val primaryFocusRequester = remember { FocusRequester() }
    var autoLaunchedApkPath by remember { mutableStateOf<String?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshInstallPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state::class) {
        withFrameNanos { }
        runCatching { primaryFocusRequester.requestFocus() }
    }

    LaunchedEffect(state) {
        if (state is AppUpdateState.ReadyToInstall &&
            !state.needsInstallPermission &&
            autoLaunchedApkPath != state.apkFile.absolutePath
        ) {
            autoLaunchedApkPath = state.apkFile.absolutePath
            ApkInstaller.launchApkInstall(context, state.apkFile)
        }
    }

    val handleBack = {
        when (state) {
            is AppUpdateState.Downloading, is AppUpdateState.Verifying -> {
                onDismiss(false)
            }
            is AppUpdateState.Available -> onDismiss(true)
            else -> onDismiss(false)
        }
    }

    Dialog(
        onDismissRequest = handleBack,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler(enabled = true) { handleBack() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.68f))
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        (keyEvent.key == Key.Back || keyEvent.key == Key.Escape)
                    ) {
                        handleBack()
                        true
                    } else {
                        false
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = handleBack,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .width(520.dp)
                    .heightIn(max = 520.dp)
                    .clip(CinematicGlass.DialogShape)
                    .background(Color(0xF5101216))
                    .border(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                        CinematicGlass.DialogShape,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(horizontal = 24.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (state) {
                    is AppUpdateState.Available -> {
                        UpdateHeader(
                            eyebrow = "UPDATE AVAILABLE",
                            title = state.release.title.ifBlank { "Vigil v${state.release.versionName}" },
                            subtitle = buildString {
                                append("v$currentVersion  →  v${state.release.versionName}")
                                if (state.release.apkSizeBytes > 0L) {
                                    append("  •  ${formatUpdateBytes(state.release.apkSizeBytes)}")
                                }
                            },
                        )

                        ReleaseNotesBox(state.release.releaseNotes)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                        ) {
                            UpdateActionButton(
                                label = "Later",
                                isPrimary = false,
                                onClick = { onDismiss(true) },
                            )
                            UpdateActionButton(
                                label = "Download & Install",
                                isPrimary = true,
                                modifier = Modifier.focusRequester(primaryFocusRequester),
                                onClick = { onStartDownload(state.release) },
                            )
                        }
                    }

                    is AppUpdateState.Downloading -> {
                        val pct = (state.progressFraction * 100f).toInt().coerceIn(0, 100)
                        UpdateHeader(
                            eyebrow = "DOWNLOADING UPDATE",
                            title = "Vigil v${state.release.versionName}",
                            subtitle = if (state.totalBytes > 0L) {
                                "${formatUpdateBytes(state.bytesDownloaded)} / ${formatUpdateBytes(state.totalBytes)}  ($pct%)"
                            } else {
                                "${formatUpdateBytes(state.bytesDownloaded)} downloaded..."
                            },
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(0x1FFFFFFF)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(
                                        fraction = if (state.totalBytes > 0L) state.progressFraction else 0.3f,
                                    )
                                    .background(Color(0xFFE5A93C)),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                        ) {
                            UpdateActionButton(
                                label = "Cancel",
                                isPrimary = false,
                                modifier = Modifier.focusRequester(primaryFocusRequester),
                                onClick = onCancelDownload,
                            )
                        }
                    }

                    is AppUpdateState.Verifying -> {
                        UpdateHeader(
                            eyebrow = "VERIFYING INTEGRITY",
                            title = "Vigil v${state.release.versionName}",
                            subtitle = "Checking SHA-256 signature before installing...",
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(0xFFE5A93C)),
                        )
                    }

                    is AppUpdateState.ReadyToInstall -> {
                        UpdateHeader(
                            eyebrow = if (state.needsInstallPermission) "PERMISSION REQUIRED" else "READY TO INSTALL",
                            title = "Vigil v${state.release.versionName}",
                            subtitle = if (state.needsInstallPermission) {
                                "Allow Vigil to install unknown apps once on this TV, then press Install Update."
                            } else {
                                "Download verified. Tap Install Update to finish updating in place."
                            },
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                        ) {
                            UpdateActionButton(
                                label = "Close",
                                isPrimary = false,
                                onClick = { onDismiss(false) },
                            )
                            if (state.needsInstallPermission) {
                                UpdateActionButton(
                                    label = "Allow Unknown Apps",
                                    isPrimary = true,
                                    modifier = Modifier.focusRequester(primaryFocusRequester),
                                    onClick = { ApkInstaller.openInstallPermissionSettings(context) },
                                )
                            }
                            UpdateActionButton(
                                label = "Install Update",
                                isPrimary = !state.needsInstallPermission,
                                modifier = if (!state.needsInstallPermission) {
                                    Modifier.focusRequester(primaryFocusRequester)
                                } else {
                                    Modifier
                                },
                                onClick = {
                                    onRefreshInstallPermission()
                                    if (ApkInstaller.canRequestPackageInstalls(context)) {
                                        ApkInstaller.launchApkInstall(context, state.apkFile)
                                    } else {
                                        ApkInstaller.openInstallPermissionSettings(context)
                                    }
                                },
                            )
                        }
                    }

                    is AppUpdateState.Error -> {
                        UpdateHeader(
                            eyebrow = "UPDATE ERROR",
                            title = state.release?.let { "Could not update to v${it.versionName}" } ?: "Update Check Failed",
                            subtitle = state.message,
                            eyebrowColor = NexTVLiveRed,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                        ) {
                            UpdateActionButton(
                                label = "Close",
                                isPrimary = state.release == null,
                                modifier = if (state.release == null) {
                                    Modifier.focusRequester(primaryFocusRequester)
                                } else {
                                    Modifier
                                },
                                onClick = { onDismiss(false) },
                            )
                            state.release?.let { rel ->
                                UpdateActionButton(
                                    label = "Retry",
                                    isPrimary = true,
                                    modifier = Modifier.focusRequester(primaryFocusRequester),
                                    onClick = { onStartDownload(rel) },
                                )
                            }
                        }
                    }

                    else -> {
                        UpdateHeader(
                            eyebrow = "SOFTWARE UPDATE",
                            title = "Vigil v$currentVersion",
                            subtitle = "Checking release status...",
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            UpdateActionButton(
                                label = "Close",
                                isPrimary = true,
                                modifier = Modifier.focusRequester(primaryFocusRequester),
                                onClick = { onDismiss(false) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateHeader(
    eyebrow: String,
    title: String,
    subtitle: String,
    eyebrowColor: Color = Color(0xFFE5A93C),
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = eyebrow,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                letterSpacing = 1.4.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = eyebrowColor,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = Color(0xFFF2F4F7),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 13.sp,
            ),
            color = CinematicGlass.MutedMeta,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ReleaseNotesBox(rawNotes: String) {
    val cleanNotes = rawNotes.trim().ifBlank { "Bug fixes and improvements." }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp, max = 210.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF14161B))
            .border(
                CinematicGlass.TopLitGlassStrokeWidth,
                CinematicGlass.TopLitGlassBorderBrush,
                RoundedCornerShape(10.dp),
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(
            text = cleanNotes,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
            ),
            color = Color(0xFFD6DAE2),
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun UpdateActionButton(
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
            .appleTvFocusBloom(
                isFocused = isFocused,
                cornerRadius = 10.dp,
                focusedScale = 1.03f,
                maxAlpha = 0.24f,
                spread = 8.dp,
            )
            .height(38.dp)
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isPrimary) Color(0xFFFFFFFF) else CinematicGlass.GlassButtonFill,
            contentColor = if (isPrimary) CinematicGlass.ObsidianGround else Color(0xFFF2F4F7),
            focusedContainerColor = if (isPrimary) Color(0xFFFFFFFF) else CinematicGlass.PrimaryCtaFill,
            focusedContentColor = CinematicGlass.ObsidianGround,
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
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 13.sp,
                    letterSpacing = 0.1.sp,
                ),
                fontWeight = if (isPrimary) FontWeight.SemiBold else FontWeight.Medium,
            )
        }
    }
}

private fun formatUpdateBytes(bytes: Long): String = when {
    bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1_024L -> "${bytes / 1_024L} KB"
    else -> "$bytes B"
}

package com.nextv.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.nextv.core.crypto.LiveStreamFormat
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.SecretMasker
import com.nextv.core.crypto.VodBrowseRowsConfig
import com.nextv.core.pairing.PairingFocusSection
import com.nextv.core.pairing.PairingServerState
import com.nextv.core.pairing.PairingSession
import com.nextv.data.db.entity.AddonEntity
import com.nextv.ui.components.MinimalFilterMenuOption
import com.nextv.ui.components.ObsidianSettingsTokens
import com.nextv.ui.components.QrCodeCanvas
import com.nextv.ui.components.SettingsHairlineActionRow
import com.nextv.ui.components.SettingsHairlineSelectRow
import com.nextv.ui.components.SettingsHairlineToggleRow
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.NexTVConnectedGreen
import com.nextv.ui.theme.appleTvFocusBloom
import java.text.NumberFormat
import java.util.Locale

@Composable
private fun ObsidianSettingsSecondaryShell(
    title: String,
    subtitle: String,
    width: Dp = 600.dp,
    maxHeight: Dp = 540.dp,
    headerActionLabel: String? = null,
    headerActionRequester: FocusRequester? = null,
    onHeaderAction: (() -> Unit)? = null,
    closeRequester: FocusRequester,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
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
                .background(Color.Black.copy(alpha = 0.68f))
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
                    .width(width)
                    .heightIn(min = 240.dp, max = maxHeight)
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
                    .padding(vertical = 16.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp),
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
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = ObsidianSettingsTokens.TitlePrimary,
                            maxLines = 1,
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianSettingsTokens.HelperText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (headerActionLabel != null && onHeaderAction != null) {
                            SecondaryDialogButton(
                                label = headerActionLabel,
                                isPrimary = true,
                                modifier = if (headerActionRequester != null) {
                                    Modifier.focusRequester(headerActionRequester)
                                } else {
                                    Modifier
                                },
                                onClick = onHeaderAction,
                            )
                        }
                        SecondaryDialogButton(
                            label = "Done",
                            isPrimary = headerActionLabel == null,
                            modifier = Modifier.focusRequester(closeRequester),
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

                content()
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SecondaryDialogButton(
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
            .height(36.dp)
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
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun WebQrCompanionDialog(
    pairingState: PairingServerState,
    focusSection: PairingFocusSection,
    onStartServer: (PairingFocusSection) -> Unit,
    onStopServer: () -> Unit,
    onDismiss: () -> Unit,
) {
    val closeRequester = remember { FocusRequester() }
    val restartRequester = remember { FocusRequester() }

    LaunchedEffect(focusSection) {
        onStartServer(focusSection)
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        runCatching { restartRequester.requestFocus() }
    }
    DisposableEffect(Unit) {
        onDispose { onStopServer() }
    }

    val session: PairingSession? = when (pairingState) {
        is PairingServerState.WaitingForPhone -> pairingState.session
        is PairingServerState.Received -> pairingState.session
        PairingServerState.Idle -> null
    }
    val waiting = pairingState as? PairingServerState.WaitingForPhone
    val received = pairingState as? PairingServerState.Received
    val hasChanges = waiting != null && waiting.changeCount > 0
    val isLive = session != null

    val statusColor = when {
        received != null || hasChanges -> NexTVConnectedGreen
        isLive -> ObsidianSettingsTokens.SwitchAmber
        else -> ObsidianSettingsTokens.SectionLabel
    }
    val statusText = when {
        received != null -> received.summary ?: "Settings received"
        hasChanges -> "${waiting.lastEvent?.ifBlank { "Update synced" } ?: "Update synced"} (${waiting.changeCount})"
        isLive -> "Waiting for browser connection…"
        else -> "Server stopped"
    }
    val subtitle = when (focusSection) {
        PairingFocusSection.ADDONS -> "Import Stremio add-ons from your phone or laptop (credentials stay ephemeral)."
        PairingFocusSection.BACKUP -> "Export or restore a JSON backup from a browser on the same Wi-Fi."
        else -> "Scan this QR code or open the address below on the same Wi-Fi network."
    }

    ObsidianSettingsSecondaryShell(
        title = "Web & QR Companion",
        subtitle = subtitle,
        width = 640.dp,
        maxHeight = 520.dp,
        closeRequester = closeRequester,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CinematicGlass.DialogShape)
                    .background(ObsidianSettingsTokens.Surface)
                    .border(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                        CinematicGlass.DialogShape,
                    )
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (session != null) {
                        QrCodeCanvas(
                            content = session.url,
                            modifier = Modifier.size(152.dp),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(152.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(ObsidianSettingsTokens.Ground)
                                .border(1.dp, ObsidianSettingsTokens.Hairline, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Offline",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ObsidianSettingsTokens.SectionLabel,
                            )
                        }
                    }
                    Text(
                        text = "Scan with Phone",
                        style = MaterialTheme.typography.labelSmall,
                        color = ObsidianSettingsTokens.HelperText,
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "LOCAL ADDRESS",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                letterSpacing = 1.2.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = ObsidianSettingsTokens.SectionLabel,
                        )
                        Text(
                            text = session?.baseUrl ?: "Not running",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = ObsidianSettingsTokens.TitlePrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.75.dp)
                            .background(ObsidianSettingsTokens.Hairline),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "PAIRING PIN",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                letterSpacing = 1.2.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = ObsidianSettingsTokens.SectionLabel,
                        )
                        Text(
                            text = session?.pin ?: "------",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 4.sp,
                            ),
                            color = ObsidianSettingsTokens.TitlePrimary,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor),
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = statusColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Column {
                SettingsHairlineActionRow(
                    title = if (isLive) "Restart Pairing Session" else "Start Pairing Server",
                    statusText = if (isLive) "New PIN" else "Offline",
                    showChevron = false,
                    focusRequester = restartRequester,
                    onClick = { onStartServer(focusSection) },
                    showBottomDivider = isLive,
                )
                if (isLive) {
                    SettingsHairlineActionRow(
                        title = "Stop Pairing Server",
                        statusText = "Active",
                        showChevron = false,
                        onClick = onStopServer,
                        showBottomDivider = false,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ManageAddonsDialog(
    addons: List<AddonEntity>,
    addonErrors: Map<String, String>,
    busyAddonIds: Set<String>,
    addonRefreshState: AddonRefreshState,
    onImportFromStremio: () -> Unit,
    onAddAddonUrl: () -> Unit,
    onRefreshAllAddons: () -> Unit,
    onOpenAddonSheet: (AddonEntity, Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val closeRequester = remember { FocusRequester() }
    val firstRowRequester = remember { FocusRequester() }
    val isRefreshing = addonRefreshState is AddonRefreshState.Refreshing
    val refreshRightText = when (addonRefreshState) {
        is AddonRefreshState.Refreshing -> "Refreshing…"
        is AddonRefreshState.Done -> if (addonRefreshState.failedCount == 0) {
            "${addonRefreshState.updatedCount} synced"
        } else {
            "${addonRefreshState.updatedCount} ok • ${addonRefreshState.failedCount} err"
        }
        AddonRefreshState.Idle -> "${addons.size} installed"
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        runCatching { firstRowRequester.requestFocus() }
    }

    ObsidianSettingsSecondaryShell(
        title = "Stremio Add-ons",
        subtitle = "Manage installed BYO manifests, check health, or import from your account.",
        width = 620.dp,
        maxHeight = 540.dp,
        closeRequester = closeRequester,
        onDismiss = onDismiss,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            item {
                SettingsHairlineActionRow(
                    title = "Import from Stremio Account",
                    statusText = "Web Companion",
                    focusRequester = firstRowRequester,
                    onClick = onImportFromStremio,
                )
            }
            item {
                SettingsHairlineActionRow(
                    title = "+ Add Manifest URL",
                    statusText = "Manual",
                    enabled = !isRefreshing,
                    onClick = onAddAddonUrl,
                )
            }
            if (addons.isNotEmpty()) {
                item {
                    SettingsHairlineActionRow(
                        title = if (isRefreshing) "Refreshing Manifests…" else "Refresh All Manifests",
                        statusText = refreshRightText,
                        showChevron = false,
                        enabled = !isRefreshing,
                        onClick = onRefreshAllAddons,
                    )
                }
                itemsIndexed(addons, key = { _, addon -> addon.id }) { index, addon ->
                    val isBusy = addon.id in busyAddonIds
                    val hasError = addonErrors[addon.id] != null
                    val isPending = addon.version.isBlank() || addon.version.equals("pending", ignoreCase = true)
                    val status = when {
                        isBusy -> "Checking…"
                        !addon.isEnabled -> "Disabled"
                        hasError -> "Error"
                        isPending -> "Pending"
                        else -> "v${addon.version}"
                    }
                    SettingsHairlineActionRow(
                        title = "#${index + 1}  ${addon.name}",
                        statusText = status,
                        onClick = { onOpenAddonSheet(addon, index, addons.size) },
                        showBottomDivider = index < addons.lastIndex,
                    )
                }
            }
        }
    }
}

@Composable
internal fun PinnedCategoriesDialog(
    pinnedCategories: List<String>,
    onUnpinCategory: (String) -> Unit,
    onUnpinAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val closeRequester = remember { FocusRequester() }
    val unpinAllRequester = remember { FocusRequester() }
    val rowRequesters = remember { mutableMapOf<String, FocusRequester>() }
    var pendingRemovedKey by remember { mutableStateOf<Pair<String, String?>?>(null) }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        val initial = if (pinnedCategories.isNotEmpty()) unpinAllRequester else closeRequester
        runCatching { initial.requestFocus() }
    }

    LaunchedEffect(pinnedCategories) {
        val liveKeys = pinnedCategories.toSet()
        rowRequesters.keys.retainAll(liveKeys)
    }

    val stillPresent = pendingRemovedKey?.let { (removed, _) ->
        pinnedCategories.any { it.equals(removed, ignoreCase = true) }
    } ?: false

    LaunchedEffect(pendingRemovedKey, stillPresent) {
        val (_, nextCandidate) = pendingRemovedKey ?: return@LaunchedEffect
        if (stillPresent) return@LaunchedEffect
        val target = when {
            nextCandidate != null -> rowRequesters[nextCandidate] ?: pinnedCategories.firstOrNull()?.let { rowRequesters[it] } ?: closeRequester
            pinnedCategories.isEmpty() -> closeRequester
            else -> unpinAllRequester
        }
        for (attempt in 0 until 5) {
            withFrameNanos { }
            if (runCatching { target.requestFocus() }.getOrElse { false }) break
        }
        pendingRemovedKey = null
    }

    ObsidianSettingsSecondaryShell(
        title = "Pinned Live Categories",
        subtitle = if (pinnedCategories.isEmpty()) {
            "No categories pinned yet."
        } else {
            "${pinnedCategories.size} category(s) float near the top of Live TV."
        },
        width = 560.dp,
        maxHeight = 480.dp,
        headerActionLabel = if (pinnedCategories.isNotEmpty()) "Unpin All" else null,
        headerActionRequester = unpinAllRequester,
        onHeaderAction = {
            onUnpinAll()
            runCatching { closeRequester.requestFocus() }
        },
        closeRequester = closeRequester,
        onDismiss = onDismiss,
    ) {
        if (pinnedCategories.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Long-press OK on any category in Live TV to pin it for quick access.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianSettingsTokens.HelperText,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                itemsIndexed(pinnedCategories, key = { _, name -> name }) { index, name ->
                    val requester = rowRequesters.getOrPut(name) { FocusRequester() }
                    SettingsHairlineActionRow(
                        title = name,
                        statusText = "Unpin",
                        showChevron = false,
                        focusRequester = requester,
                        showBottomDivider = index < pinnedCategories.lastIndex,
                        onClick = {
                            val surviving = pinnedCategories.getOrNull(index + 1)
                                ?: pinnedCategories.getOrNull(index - 1)
                            pendingRemovedKey = name to surviving
                            onUnpinCategory(name)
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun BrowseRowsDialog(
    config: VodBrowseRowsConfig,
    onUpdateConfig: ((VodBrowseRowsConfig) -> VodBrowseRowsConfig) -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit,
) {
    val closeRequester = remember { FocusRequester() }
    val firstRowRequester = remember { FocusRequester() }
    val isDefault = config == VodBrowseRowsConfig()

    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        runCatching { firstRowRequester.requestFocus() }
    }

    ObsidianSettingsSecondaryShell(
        title = "Browse Rows",
        subtitle = "Choose which shelves appear in Movies and TV Series. Empty rows hide automatically.",
        width = 560.dp,
        maxHeight = 460.dp,
        headerActionLabel = if (!isDefault) "Reset" else null,
        onHeaderAction = if (!isDefault) onResetDefaults else null,
        closeRequester = closeRequester,
        onDismiss = onDismiss,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            item {
                SettingsHairlineToggleRow(
                    title = "Trending Today",
                    checked = config.showTrendingToday,
                    onCheckedChange = { checked ->
                        onUpdateConfig { it.copy(showTrendingToday = checked) }
                    },
                    focusRequester = firstRowRequester,
                )
            }
            item {
                SettingsHairlineToggleRow(
                    title = "Continue Watching",
                    checked = config.showContinueWatching,
                    onCheckedChange = { checked ->
                        onUpdateConfig { it.copy(showContinueWatching = checked) }
                    },
                )
            }
            item {
                SettingsHairlineToggleRow(
                    title = "Streaming Providers",
                    checked = config.showStreamingProviders,
                    onCheckedChange = { checked ->
                        onUpdateConfig { it.copy(showStreamingProviders = checked) }
                    },
                )
            }
            item {
                SettingsHairlineToggleRow(
                    title = "Genres & Categories",
                    checked = config.showGenresAndCategories,
                    onCheckedChange = { checked ->
                        onUpdateConfig { it.copy(showGenresAndCategories = checked) }
                    },
                    showBottomDivider = false,
                )
            }
        }
    }
}

@Composable
internal fun AdvancedPlaybackDialog(
    prefs: PlaybackPrefs,
    onMaxFileSizeGbSelected: (Int) -> Unit,
    onExcludeCamRipsChanged: (Boolean) -> Unit,
    onFormatSelected: (LiveStreamFormat) -> Unit,
    onDismiss: () -> Unit,
) {
    val closeRequester = remember { FocusRequester() }
    val firstRowRequester = remember { FocusRequester() }
    val sizeCapOptions = remember {
        listOf(
            MinimalFilterMenuOption(15, "15 GB", "Balanced for fast start and Wi-Fi"),
            MinimalFilterMenuOption(25, "25 GB", "High bitrate movies & episodes"),
            MinimalFilterMenuOption(50, "50 GB", "Large remuxes allowed"),
            MinimalFilterMenuOption(0, "Unlimited", "No file size ceiling"),
        )
    }
    val liveFormatOptions = remember {
        listOf(
            MinimalFilterMenuOption(LiveStreamFormat.TS, "MPEG-TS", "Fastest channel zapping"),
            MinimalFilterMenuOption(LiveStreamFormat.HLS, "HLS", "Adaptive bitrate buffering"),
        )
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        runCatching { firstRowRequester.requestFocus() }
    }

    ObsidianSettingsSecondaryShell(
        title = "Advanced Audio & Subtitle Timing",
        subtitle = "Power-user stream rules. Per-video subtitle delay (-10s..+10s) and audio delay (0–500ms) live in the player Tracks sheet.",
        width = 600.dp,
        maxHeight = 500.dp,
        closeRequester = closeRequester,
        onDismiss = onDismiss,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            item {
                SettingsHairlineSelectRow(
                    title = "Max File Size Cap",
                    valueLabel = if (prefs.maxFileSizeGb <= 0) "Unlimited" else "${prefs.maxFileSizeGb} GB",
                    options = sizeCapOptions,
                    selectedValue = prefs.maxFileSizeGb,
                    onSelect = onMaxFileSizeGbSelected,
                    dialogSubtitle = "Skip oversized streams when selecting automatically",
                    focusRequester = firstRowRequester,
                )
            }
            item {
                SettingsHairlineToggleRow(
                    title = "Exclude CAM / TS Rips",
                    checked = prefs.excludeCamRips,
                    onCheckedChange = onExcludeCamRipsChanged,
                )
            }
            item {
                SettingsHairlineSelectRow(
                    title = "Live Stream Format",
                    valueLabel = when (prefs.liveStreamFormat) {
                        LiveStreamFormat.TS -> "MPEG-TS"
                        LiveStreamFormat.HLS -> "HLS"
                    },
                    options = liveFormatOptions,
                    selectedValue = prefs.liveStreamFormat,
                    onSelect = onFormatSelected,
                    dialogSubtitle = "Container format requested from Xtream portals",
                    showBottomDivider = false,
                )
            }
        }
    }
}

@Composable
internal fun AdvancedDiagnosticsDialog(
    storageSummary: String,
    syncedChannelCount: Int,
    syncedProgramCount: Int,
    maintenanceStatus: String?,
    onRequestResetProgress: () -> Unit,
    onRequestClearEpg: () -> Unit,
    onDismiss: () -> Unit,
) {
    val closeRequester = remember { FocusRequester() }
    val firstRowRequester = remember { FocusRequester() }
    val numFmt = remember { NumberFormat.getIntegerInstance(Locale.US) }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        runCatching { firstRowRequester.requestFocus() }
    }

    ObsidianSettingsSecondaryShell(
        title = "Advanced / Diagnostics",
        subtitle = "Storage footprint, cached guide counts, and maintenance tools.",
        width = 580.dp,
        maxHeight = 500.dp,
        closeRequester = closeRequester,
        onDismiss = onDismiss,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            item {
                SettingsHairlineActionRow(
                    title = "Reset Watch Progress",
                    statusText = maintenanceStatus?.takeIf { it.contains("progress", ignoreCase = true) } ?: "Clear resume list",
                    focusRequester = firstRowRequester,
                    onClick = onRequestResetProgress,
                )
            }
            item {
                SettingsHairlineActionRow(
                    title = "Clear EPG Cache",
                    statusText = if (syncedProgramCount > 0) "${numFmt.format(syncedProgramCount)} programs" else "Empty",
                    onClick = onRequestClearEpg,
                )
            }
            item {
                SettingsHairlineActionRow(
                    title = "Synced Channels",
                    statusText = "${numFmt.format(syncedChannelCount)} channels",
                    showChevron = false,
                    onClick = {},
                )
            }
            item {
                SettingsHairlineActionRow(
                    title = "Storage & Cache",
                    statusText = storageSummary,
                    showChevron = false,
                    onClick = {},
                    showBottomDivider = false,
                )
            }
        }
    }
}

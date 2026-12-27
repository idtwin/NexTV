package com.nextv.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.appleTvFocusBloom
import com.nextv.core.crypto.AutoPlayNextMode
import com.nextv.core.crypto.IptvMode
import com.nextv.core.crypto.LiveStreamFormat
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.SecretMasker
import com.nextv.core.crypto.SkipIntroMode
import com.nextv.core.crypto.SmartQualityPref
import com.nextv.core.crypto.SubtitleScale
import com.nextv.core.crypto.VaultSecrets
import com.nextv.core.pairing.PairingFocusSection
import com.nextv.core.pairing.PairingServerState
import com.nextv.core.pairing.PairingSession
import com.nextv.core.update.AppUpdateState
import com.nextv.data.db.entity.AddonEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.debrid.RealDebridAccountState
import com.nextv.data.iptv.IptvSyncState
import com.nextv.ui.components.MinimalFilterMenuOption
import com.nextv.ui.components.ObsidianActionSheetDialog
import com.nextv.ui.components.ObsidianActionSheetOption
import com.nextv.ui.components.ObsidianConfirmDialog
import com.nextv.ui.components.ObsidianSettingsTokens
import com.nextv.ui.components.QrCodeCanvas
import com.nextv.ui.components.SettingsHairlineActionRow
import com.nextv.ui.components.SettingsHairlineSelectRow
import com.nextv.ui.components.SettingsHairlineToggleRow
import com.nextv.ui.components.SettingsSectionHeader
import com.nextv.ui.theme.NexTVConnectedGreen
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class SettingsCategory(
    val label: String,
    val icon: ImageVector,
    val defaultHelper: String,
) {
    PLAYBACK(
        label = "Playback",
        icon = Icons.Outlined.PlayCircle,
        defaultHelper = "Configure Smart 1-Click Play, intro skipping, and stream preferences.",
    ),
    LIVE_TV_EPG(
        label = "Live TV & EPG",
        icon = Icons.Outlined.Tv,
        defaultHelper = "Manage Xtream and M3U playlists, guide sync, and channel overrides.",
    ),
    ACCOUNTS_ADDONS(
        label = "Accounts & Add-ons",
        icon = Icons.Outlined.AccountCircle,
        defaultHelper = "Connect Real-Debrid, TMDB metadata, and BYO Stremio add-ons.",
    ),
    WEB_QR(
        label = "Web & QR Setup",
        icon = Icons.Outlined.Language,
        defaultHelper = "Pair a laptop or phone on the same Wi-Fi to configure Vigil and manage backups.",
    ),
    BACKUP_ABOUT(
        label = "Backup & About",
        icon = Icons.Outlined.History,
        defaultHelper = "Back up your configuration, clear caches, and view version information.",
    ),
}

private enum class SettingsModal {
    MANUAL_IPTV,
    EPG_EDITOR,
    HIDDEN_CHANNELS,
    BACKUP_EPG_URLS,
    EDIT_DEBRID,
    EDIT_TMDB,
    ADD_ADDON,
}

private sealed interface ActiveActionSheet {
    data class Profile(val item: IptvProfileUiItem) : ActiveActionSheet
    data object RealDebrid : ActiveActionSheet
    data object Tmdb : ActiveActionSheet
    data class Addon(val addon: AddonEntity, val index: Int, val total: Int) : ActiveActionSheet
}

private sealed interface ActiveConfirmDialog {
    data object ClearAllProfiles : ActiveConfirmDialog
    data class DeleteProfile(val profileId: String, val profileName: String) : ActiveConfirmDialog
    data object ClearRealDebrid : ActiveConfirmDialog
    data object ClearTmdb : ActiveConfirmDialog
    data class RemoveAddon(val addonId: String, val name: String, val manifestUrl: String) : ActiveConfirmDialog
    data object ResetWatchProgress : ActiveConfirmDialog
    data object ClearEpgCache : ActiveConfirmDialog
}

private val SyncTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, HH:mm")
private val ExpiryDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")

@Composable
fun SettingsScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    var selectedCategory by remember { mutableStateOf(SettingsCategory.PLAYBACK) }
    var helperText by remember { mutableStateOf(SettingsCategory.PLAYBACK.defaultHelper) }
    var pendingPairingFocus by remember { mutableStateOf(PairingFocusSection.ALL) }
    var activeModal by remember { mutableStateOf<SettingsModal?>(null) }
    var activeSheet by remember { mutableStateOf<ActiveActionSheet?>(null) }
    var activeConfirm by remember { mutableStateOf<ActiveConfirmDialog?>(null) }
    var webQrFocusTrigger by remember { mutableIntStateOf(0) }

    val categoryFocusRequesters = remember {
        SettingsCategory.entries.associateWith { FocusRequester() }
    }
    val paneEntryFocusRequester = remember(selectedCategory) { FocusRequester() }

    LaunchedEffect(selectedCategory) {
        helperText = selectedCategory.defaultHelper
    }

    LaunchedEffect(webQrFocusTrigger) {
        if (webQrFocusTrigger > 0) {
            withFrameNanos { }
            runCatching { categoryFocusRequesters.getValue(SettingsCategory.WEB_QR).requestFocus() }
        }
    }

    val openWebCompanion: (PairingFocusSection) -> Unit = { focus ->
        pendingPairingFocus = focus
        selectedCategory = SettingsCategory.WEB_QR
        webQrFocusTrigger++
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianSettingsTokens.Ground),
    ) {
        // Left Category Column (236.dp)
        Column(
            modifier = Modifier
                .width(236.dp)
                .fillMaxHeight()
                .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 18.dp),
        ) {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp,
                ),
                color = ObsidianSettingsTokens.TitlePrimary,
                modifier = Modifier.padding(start = 12.dp, bottom = 20.dp),
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingsCategory.entries.forEach { category ->
                    val isSelected = category == selectedCategory
                    val baseModifier = if (isSelected) {
                        Modifier.focusRequester(contentFocusRequester)
                    } else {
                        Modifier
                    }
                    CategoryNavRow(
                        category = category,
                        isSelected = isSelected,
                        railFocusRequester = railFocusRequester,
                        rightFocusRequester = if (isSelected) paneEntryFocusRequester else null,
                        focusRequester = categoryFocusRequesters.getValue(category),
                        blockDownEscape = category == SettingsCategory.BACKUP_ABOUT,
                        onSelect = {
                            if (category != selectedCategory) {
                                if (category != SettingsCategory.WEB_QR) {
                                    pendingPairingFocus = PairingFocusSection.ALL
                                }
                                selectedCategory = category
                            }
                        },
                        modifier = baseModifier,
                    )
                }
            }
        }

        // Single vertical hairline divider
        Box(
            modifier = Modifier
                .width(0.75.dp)
                .fillMaxHeight()
                .background(ObsidianSettingsTokens.VerticalDivider),
        )

        // Right Content Pane + Pinned Bottom Helper Line
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 16.dp),
        ) {
            val activeCategoryRequester = categoryFocusRequesters.getValue(selectedCategory)

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when (selectedCategory) {
                    SettingsCategory.PLAYBACK -> PlaybackPane(
                        prefs = uiState.playbackPrefs,
                        categoryFocusRequester = activeCategoryRequester,
                        entryFocusRequester = paneEntryFocusRequester,
                        onHelperChange = { helperText = it },
                        onSmartPlayEnabledChanged = viewModel::setSmartPlayEnabled,
                        onPreferredQualitySelected = viewModel::setPreferredQuality,
                        onMaxFileSizeGbSelected = viewModel::setMaxFileSizeGb,
                        onExcludeCamRipsChanged = viewModel::setExcludeCamRips,
                        onSkipIntroModeSelected = viewModel::setSkipIntroMode,
                        onAutoPlayNextModeSelected = viewModel::setAutoPlayNextMode,
                        onAutoReconnectChanged = viewModel::setAutoReconnect,
                        onFormatSelected = viewModel::setLiveStreamFormat,
                        onSubtitleScaleSelected = viewModel::setSubtitleScale,
                    )

                    SettingsCategory.LIVE_TV_EPG -> LiveTvSettingsPane(
                        profiles = uiState.iptvProfiles,
                        syncState = uiState.iptvSyncState,
                        syncedChannelCount = uiState.syncedChannelCount,
                        lastSyncedEpoch = uiState.lastSyncedEpoch,
                        autoEpgFallbackEnabled = uiState.playbackPrefs.autoEpgFallbackEnabled,
                        customBackupEpgUrlsCount = uiState.playbackPrefs.customBackupEpgUrls.size,
                        hiddenChannelCount = uiState.hiddenChannels.size,
                        categoryFocusRequester = activeCategoryRequester,
                        entryFocusRequester = paneEntryFocusRequester,
                        onHelperChange = { helperText = it },
                        onAddPlaylist = { activeModal = SettingsModal.MANUAL_IPTV },
                        onSyncAll = viewModel::syncIptvNow,
                        onAutoEpgFallbackChanged = viewModel::setAutoEpgFallbackEnabled,
                        onOpenBackupEpgUrls = { activeModal = SettingsModal.BACKUP_EPG_URLS },
                        onOpenHiddenChannels = { activeModal = SettingsModal.HIDDEN_CHANNELS },
                        onOpenProfileSheet = { item ->
                            activeSheet = ActiveActionSheet.Profile(item)
                        },
                        onClearAllProfiles = {
                            activeConfirm = ActiveConfirmDialog.ClearAllProfiles
                        },
                    )

                    SettingsCategory.ACCOUNTS_ADDONS -> AccountsAndAddonsPane(
                        secrets = uiState.secrets,
                        addons = uiState.addons,
                        addonErrors = uiState.addonErrors,
                        busyAddonIds = uiState.busyAddonIds,
                        realDebridState = uiState.realDebridState,
                        tmdbVerifyState = uiState.tmdbVerifyState,
                        addonRefreshState = uiState.addonRefreshState,
                        categoryFocusRequester = activeCategoryRequester,
                        entryFocusRequester = paneEntryFocusRequester,
                        onHelperChange = { helperText = it },
                        onOpenRealDebridSheet = { activeSheet = ActiveActionSheet.RealDebrid },
                        onOpenTmdbSheet = { activeSheet = ActiveActionSheet.Tmdb },
                        onImportFromStremio = { openWebCompanion(PairingFocusSection.ADDONS) },
                        onAddAddonUrl = { activeModal = SettingsModal.ADD_ADDON },
                        onRefreshAllAddons = viewModel::refreshAddonManifests,
                        onOpenAddonSheet = { addon, index, total ->
                            activeSheet = ActiveActionSheet.Addon(addon, index, total)
                        },
                    )

                    SettingsCategory.WEB_QR -> WebQrSetupPane(
                        pairingState = uiState.pairingState,
                        focusSection = pendingPairingFocus,
                        categoryFocusRequester = activeCategoryRequester,
                        entryFocusRequester = paneEntryFocusRequester,
                        onHelperChange = { helperText = it },
                        onStartServer = viewModel::startPairingSession,
                        onStopServer = viewModel::stopPairingSession,
                    )

                    SettingsCategory.BACKUP_ABOUT -> BackupAndAboutPane(
                        appVersionLabel = uiState.appVersionLabel,
                        updateState = updateState,
                        storageSummary = uiState.storageSummary,
                        syncedProgramCount = uiState.syncedProgramCount,
                        maintenanceStatus = uiState.maintenanceStatus,
                        categoryFocusRequester = activeCategoryRequester,
                        entryFocusRequester = paneEntryFocusRequester,
                        onHelperChange = { helperText = it },
                        onOpenBackupCompanion = { openWebCompanion(PairingFocusSection.BACKUP) },
                        onRequestResetProgress = { activeConfirm = ActiveConfirmDialog.ResetWatchProgress },
                        onRequestClearEpg = { activeConfirm = ActiveConfirmDialog.ClearEpgCache },
                        onCheckForUpdates = {
                            when (updateState) {
                                is AppUpdateState.Available,
                                is AppUpdateState.Downloading,
                                is AppUpdateState.Verifying,
                                is AppUpdateState.ReadyToInstall -> viewModel.openUpdateDialog()
                                else -> viewModel.checkForUpdates()
                            }
                        },
                    )
                }
            }

            // Pinned single bottom helper line
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, start = 12.dp, end = 12.dp),
            ) {
                Text(
                    text = helperText,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.sp,
                        letterSpacing = 0.1.sp,
                    ),
                    color = ObsidianSettingsTokens.HelperText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    // Action Sheets
    when (val sheet = activeSheet) {
        is ActiveActionSheet.Profile -> {
            val item = sheet.item
            val profile = item.profile
            val isSyncing = uiState.iptvSyncState is IptvSyncState.SyncingChannels ||
                uiState.iptvSyncState is IptvSyncState.SyncingEpg
            val hostPreview = when (profile.mode) {
                IptvMode.XTREAM -> SecretMasker.maskUrlForDisplay(profile.serverUrl)
                IptvMode.M3U -> if (profile.hasLocalM3u) {
                    "Uploaded: ${profile.localM3uFilename.ifBlank { "playlist.m3u" }}"
                } else {
                    SecretMasker.maskUrlForDisplay(profile.m3uUrl)
                }
                IptvMode.NONE -> "Not configured"
            }
            val options = buildList {
                add(
                    ObsidianActionSheetOption(
                        label = if (item.isActive) "Use All Enabled Profiles" else "Set Active",
                        subtitle = if (item.isActive) {
                            "Show channels from every enabled playlist"
                        } else {
                            "Focus Live TV & EPG on ${profile.name}"
                        },
                        onClick = {
                            viewModel.setActiveIptvProfile(if (item.isActive) null else profile.id)
                        },
                    ),
                )
                add(
                    ObsidianActionSheetOption(
                        label = if (item.isSyncing) "Syncing..." else "Sync Now",
                        subtitle = "Refresh channels and XMLTV program guide",
                        enabled = !isSyncing && profile.isConfigured,
                        onClick = { viewModel.syncIptvProfile(profile.id) },
                    ),
                )
                add(
                    ObsidianActionSheetOption(
                        label = "Edit Channels & EPG",
                        subtitle = "Hide categories, rename channels, or shift EPG offset",
                        onClick = {
                            viewModel.selectEditorProfile(profile.id)
                            activeModal = SettingsModal.EPG_EDITOR
                        },
                    ),
                )
                add(
                    ObsidianActionSheetOption(
                        label = if (profile.enabled) "Disable" else "Enable",
                        subtitle = if (profile.enabled) "Exclude from Live TV without deleting" else "Include in Live TV and sync",
                        onClick = { viewModel.setIptvProfileEnabled(profile.id, !profile.enabled) },
                    ),
                )
                add(
                    ObsidianActionSheetOption(
                        label = "Delete",
                        subtitle = "Remove this profile and its synced channels",
                        isDestructive = true,
                        enabled = !isSyncing,
                        onClick = {
                            activeConfirm = ActiveConfirmDialog.DeleteProfile(profile.id, profile.name)
                        },
                    ),
                )
            }
            ObsidianActionSheetDialog(
                title = profile.name,
                subtitle = "${profile.mode.name} • $hostPreview • EPG ${formatEpgOffset(profile.epgTimeOffsetMinutes)}",
                options = options,
                onDismiss = { activeSheet = null },
            )
        }

        ActiveActionSheet.RealDebrid -> {
            val hasToken = uiState.secrets.hasRealDebridToken
            val isChecking = uiState.realDebridState is RealDebridAccountState.Checking
            ObsidianActionSheetDialog(
                title = "Real-Debrid",
                subtitle = buildRealDebridSubtitle(uiState.secrets, uiState.realDebridState),
                options = listOf(
                    ObsidianActionSheetOption(
                        label = if (hasToken) "Replace API Token" else "Enter API Token",
                        subtitle = "Stored encrypted locally with Tink AEAD",
                        enabled = !isChecking,
                        onClick = { activeModal = SettingsModal.EDIT_DEBRID },
                    ),
                    ObsidianActionSheetOption(
                        label = if (isChecking) "Testing..." else "Test Connection",
                        subtitle = "Check account tier and expiration status",
                        enabled = hasToken && !isChecking,
                        onClick = viewModel::testRealDebridConnection,
                    ),
                    ObsidianActionSheetOption(
                        label = "Clear Token",
                        subtitle = "Remove saved Real-Debrid credential from device",
                        isDestructive = true,
                        enabled = hasToken && !isChecking,
                        onClick = { activeConfirm = ActiveConfirmDialog.ClearRealDebrid },
                    ),
                ),
                onDismiss = { activeSheet = null },
            )
        }

        ActiveActionSheet.Tmdb -> {
            val hasKey = uiState.secrets.hasTmdbApiKey
            val isChecking = uiState.tmdbVerifyState is TmdbVerifyState.Checking
            ObsidianActionSheetDialog(
                title = "TMDB Metadata",
                subtitle = buildTmdbSubtitle(uiState.secrets, uiState.tmdbVerifyState),
                options = listOf(
                    ObsidianActionSheetOption(
                        label = if (hasKey) "Replace API Key" else "Enter API Key",
                        subtitle = "Used for posters, clearlogos, ratings, and discovery",
                        enabled = !isChecking,
                        onClick = { activeModal = SettingsModal.EDIT_TMDB },
                    ),
                    ObsidianActionSheetOption(
                        label = if (isChecking) "Verifying..." else "Verify Key",
                        subtitle = "Validate key against TMDB API",
                        enabled = hasKey && !isChecking,
                        onClick = viewModel::verifyTmdbKey,
                    ),
                    ObsidianActionSheetOption(
                        label = "Clear Key",
                        subtitle = "Remove saved TMDB credential from device",
                        isDestructive = true,
                        enabled = hasKey && !isChecking,
                        onClick = { activeConfirm = ActiveConfirmDialog.ClearTmdb },
                    ),
                ),
                onDismiss = { activeSheet = null },
            )
        }

        is ActiveActionSheet.Addon -> {
            val addon = sheet.addon
            val isBusy = addon.id in uiState.busyAddonIds
            val displayHost = SecretMasker.maskUrlForDisplay(addon.manifestUrl)
            ObsidianActionSheetDialog(
                title = addon.name,
                subtitle = "$displayHost • #${sheet.index + 1} of ${sheet.total}",
                options = listOf(
                    ObsidianActionSheetOption(
                        label = "Move Up",
                        subtitle = "Raise priority when resolving streams",
                        enabled = sheet.index > 0,
                        onClick = { viewModel.moveAddonUp(addon.id) },
                    ),
                    ObsidianActionSheetOption(
                        label = "Move Down",
                        subtitle = "Lower priority when resolving streams",
                        enabled = sheet.index < sheet.total - 1,
                        onClick = { viewModel.moveAddonDown(addon.id) },
                    ),
                    ObsidianActionSheetOption(
                        label = if (isBusy) "Checking..." else "Check Manifest",
                        subtitle = "Refresh add-on metadata and catalog definitions",
                        enabled = !isBusy,
                        onClick = { viewModel.refreshSingleAddon(addon.id) },
                    ),
                    ObsidianActionSheetOption(
                        label = if (addon.isEnabled) "Disable" else "Enable",
                        subtitle = if (addon.isEnabled) "Skip this add-on without removing it" else "Include this add-on in search and catalogs",
                        onClick = { viewModel.toggleAddon(addon.id, !addon.isEnabled) },
                    ),
                    ObsidianActionSheetOption(
                        label = "Remove",
                        subtitle = "Delete this add-on from Vigil",
                        isDestructive = true,
                        onClick = {
                            activeConfirm = ActiveConfirmDialog.RemoveAddon(addon.id, addon.name, addon.manifestUrl)
                        },
                    ),
                ),
                onDismiss = { activeSheet = null },
            )
        }

        null -> Unit
    }

    // Confirmation Dialogs
    when (val confirm = activeConfirm) {
        ActiveConfirmDialog.ClearAllProfiles -> ObsidianConfirmDialog(
            title = "Clear All Profiles?",
            message = "This removes every saved Xtream and M3U playlist along with cached channels and EPG data.",
            confirmLabel = "Clear All",
            onConfirm = viewModel::clearIptvConfig,
            onDismiss = { activeConfirm = null },
        )

        is ActiveConfirmDialog.DeleteProfile -> ObsidianConfirmDialog(
            title = "Delete ${confirm.profileName}?",
            message = "This permanently removes the playlist profile and its synced channels from Vigil.",
            confirmLabel = "Delete",
            onConfirm = { viewModel.deleteIptvProfile(confirm.profileId) },
            onDismiss = { activeConfirm = null },
        )

        ActiveConfirmDialog.ClearRealDebrid -> ObsidianConfirmDialog(
            title = "Clear Real-Debrid Token?",
            message = "Your encrypted Real-Debrid API token will be removed from this device.",
            confirmLabel = "Clear Token",
            onConfirm = viewModel::clearRealDebridToken,
            onDismiss = { activeConfirm = null },
        )

        ActiveConfirmDialog.ClearTmdb -> ObsidianConfirmDialog(
            title = "Clear TMDB API Key?",
            message = "Movie and series discovery metadata will stop loading until a key is added again.",
            confirmLabel = "Clear Key",
            onConfirm = viewModel::clearTmdbApiKey,
            onDismiss = { activeConfirm = null },
        )

        is ActiveConfirmDialog.RemoveAddon -> ObsidianConfirmDialog(
            title = "Remove ${confirm.name}?",
            message = "This add-on manifest will be removed from Vigil.",
            confirmLabel = "Remove",
            onConfirm = { viewModel.removeAddon(confirm.addonId, confirm.manifestUrl) },
            onDismiss = { activeConfirm = null },
        )

        ActiveConfirmDialog.ResetWatchProgress -> ObsidianConfirmDialog(
            title = "Reset Watch Progress?",
            message = "This clears the Continue Watching resume positions. Your watched badges and watchlist remain intact.",
            confirmLabel = "Reset Progress",
            onConfirm = {
                viewModel.resetWatchProgress()
                helperText = "Watch progress cleared."
            },
            onDismiss = { activeConfirm = null },
        )

        ActiveConfirmDialog.ClearEpgCache -> ObsidianConfirmDialog(
            title = "Clear EPG Cache?",
            message = "This removes all locally stored TV guide programs. Re-sync your playlists to repopulate the guide.",
            confirmLabel = "Clear EPG",
            onConfirm = {
                viewModel.clearEpgCache()
                helperText = "EPG cache cleared."
            },
            onDismiss = { activeConfirm = null },
        )

        null -> Unit
    }

    // Existing Functional Modals
    when (activeModal) {
        SettingsModal.MANUAL_IPTV -> ManualIptvDialog(
            initialMode = IptvMode.XTREAM,
            initialProfileName = "",
            initialServerUrl = "",
            initialUsername = "",
            onSaveProfile = { name, mode, serverUrl, username, password, m3uUrl, xmltvUrl ->
                viewModel.saveIptvProfile(
                    id = null,
                    name = name,
                    mode = mode,
                    serverUrl = serverUrl,
                    username = username,
                    password = password,
                    m3uUrl = m3uUrl,
                    xmltvUrl = xmltvUrl,
                )
            },
            onDismiss = { activeModal = null },
        )

        SettingsModal.EPG_EDITOR -> EpgChannelEditorDialog(
            profiles = uiState.iptvProfiles,
            editorState = uiState.editorState,
            onSelectProfile = viewModel::selectEditorProfile,
            onSelectCategory = viewModel::selectEditorCategory,
            onAdjustOffset = viewModel::adjustProfileEpgOffset,
            onResetOffset = viewModel::resetProfileEpgOffset,
            onToggleCategoryHidden = viewModel::toggleCategoryHidden,
            onToggleChannelHidden = viewModel::toggleChannelHidden,
            onSaveChannelEdit = viewModel::saveChannelEdit,
            onDismiss = { activeModal = null },
        )

        SettingsModal.HIDDEN_CHANNELS -> HiddenChannelsDialog(
            hiddenChannels = uiState.hiddenChannels,
            onRestoreChannel = viewModel::restoreHiddenChannel,
            onRestoreAll = viewModel::restoreAllHiddenChannels,
            onDismiss = { activeModal = null },
        )

        SettingsModal.BACKUP_EPG_URLS -> BackupEpgUrlsDialog(
            initialUrls = uiState.playbackPrefs.customBackupEpgUrls,
            onSave = viewModel::setCustomBackupEpgUrls,
            onDismiss = { activeModal = null },
        )

        SettingsModal.EDIT_DEBRID -> SingleInputDialog(
            title = "Real-Debrid API Token",
            subtitle = "Encrypted locally with Android Keystore + Tink AEAD. Use one public IP at a time.",
            label = "Private API Token",
            placeholder = "Paste Real-Debrid token",
            isSecret = true,
            onSave = viewModel::saveRealDebridToken,
            onDismiss = { activeModal = null },
        )

        SettingsModal.EDIT_TMDB -> SingleInputDialog(
            title = "TMDB API Key",
            subtitle = "Used for movie & series metadata enrichment.",
            label = "API Key / Read Access Token",
            placeholder = "Paste TMDB API key",
            isSecret = true,
            onSave = viewModel::saveTmdbApiKey,
            onDismiss = { activeModal = null },
        )

        SettingsModal.ADD_ADDON -> SingleInputDialog(
            title = "Add BYO Stremio Add-on",
            subtitle = "Supports https://, stremio://, Stremio Web share links, or configured URLs.",
            label = "Manifest or Share URL",
            placeholder = "https://addon.example/manifest.json",
            isSecret = false,
            onSave = viewModel::addAddon,
            onDismiss = { activeModal = null },
        )

        null -> Unit
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CategoryNavRow(
    category: SettingsCategory,
    isSelected: Boolean,
    railFocusRequester: FocusRequester,
    rightFocusRequester: FocusRequester?,
    focusRequester: FocusRequester,
    blockDownEscape: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onSelect,
        modifier = modifier
            .fillMaxWidth()
            .appleTvFocusBloom(
                isFocused = isFocused,
                cornerRadius = 10.dp,
                focusedScale = 1.03f,
                maxAlpha = 0.20f,
                spread = 8.dp,
            )
            .height(42.dp)
            .focusRequester(focusRequester)
            .focusProperties {
                left = railFocusRequester
                if (rightFocusRequester != null) {
                    right = rightFocusRequester
                }
                if (blockDownEscape) {
                    down = FocusRequester.Cancel
                }
            }
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.DirectionLeft) {
                    runCatching { railFocusRequester.requestFocus() }
                    true
                } else {
                    false
                }
            }
            .onFocusChanged { state ->
                isFocused = state.isFocused
                if (state.isFocused) onSelect()
            },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) ObsidianSettingsTokens.CategoryActive else Color.Transparent,
            contentColor = if (isSelected) Color.White else ObsidianSettingsTokens.ValueMuted,
            focusedContainerColor = ObsidianSettingsTokens.CategoryFocused,
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(0.dp, Color.Transparent), shape = shape),
            focusedBorder = Border(
                border = BorderStroke(CinematicGlass.FocusRimWidth, Color.White),
                shape = shape,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = category.icon,
                contentDescription = null,
                tint = if (isSelected || isFocused) Color.White else ObsidianSettingsTokens.SectionLabel,
                modifier = Modifier.size(17.dp),
            )
            Text(
                text = category.label,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PlaybackPane(
    prefs: PlaybackPrefs,
    categoryFocusRequester: FocusRequester,
    entryFocusRequester: FocusRequester,
    onHelperChange: (String) -> Unit,
    onSmartPlayEnabledChanged: (Boolean) -> Unit,
    onPreferredQualitySelected: (SmartQualityPref) -> Unit,
    onMaxFileSizeGbSelected: (Int) -> Unit,
    onExcludeCamRipsChanged: (Boolean) -> Unit,
    onSkipIntroModeSelected: (SkipIntroMode) -> Unit,
    onAutoPlayNextModeSelected: (AutoPlayNextMode) -> Unit,
    onAutoReconnectChanged: (Boolean) -> Unit,
    onFormatSelected: (LiveStreamFormat) -> Unit,
    onSubtitleScaleSelected: (SubtitleScale) -> Unit,
) {
    val qualityOptions = remember {
        listOf(
            MinimalFilterMenuOption(SmartQualityPref.UHD_4K_HDR, "4K / HDR", "Prefer UHD & HDR streams first"),
            MinimalFilterMenuOption(SmartQualityPref.FHD_1080P, "1080p", "Prefer fast Full HD streams"),
        )
    }
    val sizeCapOptions = remember {
        listOf(
            MinimalFilterMenuOption(15, "15 GB", "Balanced for fast start and Wi-Fi"),
            MinimalFilterMenuOption(25, "25 GB", "High bitrate movies & episodes"),
            MinimalFilterMenuOption(50, "50 GB", "Large remuxes allowed"),
            MinimalFilterMenuOption(0, "Unlimited", "No file size ceiling"),
        )
    }
    val skipIntroOptions = remember {
        listOf(
            MinimalFilterMenuOption(SkipIntroMode.BUTTON, "Skip Button", "Show prompt during intros & recaps"),
            MinimalFilterMenuOption(SkipIntroMode.AUTO_SKIP, "Auto-Skip", "Jump past intros automatically"),
            MinimalFilterMenuOption(SkipIntroMode.OFF, "Off", "Play intros normally"),
        )
    }
    val autoPlayNextOptions = remember {
        listOf(
            MinimalFilterMenuOption(AutoPlayNextMode.AUTO_COUNTDOWN, "Auto Countdown", "10s countdown into next episode"),
            MinimalFilterMenuOption(AutoPlayNextMode.POPUP_ONLY, "Popup Only", "Prompt without automatic start"),
            MinimalFilterMenuOption(AutoPlayNextMode.OFF, "Off", "Stop after episode ends"),
        )
    }
    val liveFormatOptions = remember {
        listOf(
            MinimalFilterMenuOption(LiveStreamFormat.TS, "MPEG-TS", "Fastest channel zapping"),
            MinimalFilterMenuOption(LiveStreamFormat.HLS, "HLS", "Adaptive bitrate buffering"),
        )
    }
    val subtitleOptions = remember {
        listOf(
            MinimalFilterMenuOption(SubtitleScale.SMALL, "Small"),
            MinimalFilterMenuOption(SubtitleScale.MEDIUM, "Medium"),
            MinimalFilterMenuOption(SubtitleScale.LARGE, "Large"),
            MinimalFilterMenuOption(SubtitleScale.EXTRA_LARGE, "Extra Large"),
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        item {
            SettingsSectionHeader(title = "SMART PLAY", topPadding = 0.dp)
        }
        item {
            SettingsHairlineToggleRow(
                title = "Smart 1-Click Play",
                checked = prefs.smartPlayEnabled,
                onCheckedChange = onSmartPlayEnabledChanged,
                focusRequester = entryFocusRequester,
                leftFocusRequester = categoryFocusRequester,
                onFocused = { onHelperChange("Automatically picks the best cached stream with fallback candidates.") },
            )
        }
        item {
            SettingsHairlineSelectRow(
                title = "Preferred Quality",
                valueLabel = when (prefs.preferredQuality) {
                    SmartQualityPref.UHD_4K_HDR -> "4K / HDR"
                    SmartQualityPref.FHD_1080P -> "1080p"
                },
                options = qualityOptions,
                selectedValue = prefs.preferredQuality,
                onSelect = onPreferredQualitySelected,
                dialogSubtitle = "Target stream resolution for Smart Play",
                leftFocusRequester = categoryFocusRequester,
                onFocused = { onHelperChange("Prioritizes cached 4K HDR streams first, falling back cleanly to 1080p.") },
            )
        }
        item {
            SettingsHairlineSelectRow(
                title = "Max File Size Cap",
                valueLabel = if (prefs.maxFileSizeGb <= 0) "Unlimited" else "${prefs.maxFileSizeGb} GB",
                options = sizeCapOptions,
                selectedValue = prefs.maxFileSizeGb,
                onSelect = onMaxFileSizeGbSelected,
                dialogSubtitle = "Skip oversized streams when selecting automatically",
                leftFocusRequester = categoryFocusRequester,
                onFocused = { onHelperChange("Caps automatic stream selection to match your network bandwidth.") },
            )
        }
        item {
            SettingsHairlineToggleRow(
                title = "Exclude CAM / TS Rips",
                checked = prefs.excludeCamRips,
                onCheckedChange = onExcludeCamRipsChanged,
                leftFocusRequester = categoryFocusRequester,
                onFocused = { onHelperChange("Filters out low-quality camera and telesync recordings during Smart Play.") },
            )
        }

        item {
            SettingsSectionHeader(title = "VIEWING", topPadding = 24.dp)
        }
        item {
            SettingsHairlineSelectRow(
                title = "Skip Intro / Recap",
                valueLabel = when (prefs.skipIntroMode) {
                    SkipIntroMode.BUTTON -> "Skip Button"
                    SkipIntroMode.AUTO_SKIP -> "Auto-Skip"
                    SkipIntroMode.OFF -> "Off"
                },
                options = skipIntroOptions,
                selectedValue = prefs.skipIntroMode,
                onSelect = onSkipIntroModeSelected,
                dialogSubtitle = "Uses IntroDB with automatic TheIntroDB fallback",
                leftFocusRequester = categoryFocusRequester,
                onFocused = { onHelperChange("Displays a skip prompt or jumps past TV intros and recaps automatically.") },
            )
        }
        item {
            SettingsHairlineSelectRow(
                title = "Auto-Play Next Episode",
                valueLabel = when (prefs.autoPlayNextMode) {
                    AutoPlayNextMode.AUTO_COUNTDOWN -> "Auto Countdown"
                    AutoPlayNextMode.POPUP_ONLY -> "Popup Only"
                    AutoPlayNextMode.OFF -> "Off"
                },
                options = autoPlayNextOptions,
                selectedValue = prefs.autoPlayNextMode,
                onSelect = onAutoPlayNextModeSelected,
                dialogSubtitle = "Pre-resolves the next episode stream in the background",
                leftFocusRequester = categoryFocusRequester,
                onFocused = { onHelperChange("Queues the next episode automatically before credits finish.") },
            )
        }
        item {
            SettingsHairlineToggleRow(
                title = "Auto-Reconnect Live TV",
                checked = prefs.autoReconnectLive,
                onCheckedChange = onAutoReconnectChanged,
                leftFocusRequester = categoryFocusRequester,
                onFocused = { onHelperChange("Automatically retries live IPTV streams after brief network drops.") },
            )
        }

        item {
            SettingsSectionHeader(title = "STREAMS & SUBTITLES", topPadding = 24.dp)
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
                leftFocusRequester = categoryFocusRequester,
                onFocused = { onHelperChange("Choose MPEG-TS for fast channel switching or HLS for adaptive buffering.") },
            )
        }
        item {
            SettingsHairlineSelectRow(
                title = "Subtitle Size",
                valueLabel = when (prefs.subtitleScale) {
                    SubtitleScale.SMALL -> "Small"
                    SubtitleScale.MEDIUM -> "Medium"
                    SubtitleScale.LARGE -> "Large"
                    SubtitleScale.EXTRA_LARGE -> "Extra Large"
                },
                options = subtitleOptions,
                selectedValue = prefs.subtitleScale,
                onSelect = onSubtitleScaleSelected,
                leftFocusRequester = categoryFocusRequester,
                onFocused = { onHelperChange("Adjusts default subtitle text size during playback.") },
            )
        }
    }
}

@Composable
private fun LiveTvSettingsPane(
    profiles: List<IptvProfileUiItem>,
    syncState: IptvSyncState,
    syncedChannelCount: Int,
    lastSyncedEpoch: Long?,
    autoEpgFallbackEnabled: Boolean,
    customBackupEpgUrlsCount: Int,
    hiddenChannelCount: Int,
    categoryFocusRequester: FocusRequester,
    entryFocusRequester: FocusRequester,
    onHelperChange: (String) -> Unit,
    onAddPlaylist: () -> Unit,
    onSyncAll: () -> Unit,
    onAutoEpgFallbackChanged: (Boolean) -> Unit,
    onOpenBackupEpgUrls: () -> Unit,
    onOpenHiddenChannels: () -> Unit,
    onOpenProfileSheet: (IptvProfileUiItem) -> Unit,
    onClearAllProfiles: () -> Unit,
) {
    val isSyncing = syncState is IptvSyncState.SyncingChannels || syncState is IptvSyncState.SyncingEpg
    val hasEnabledProfile = profiles.any { it.profile.enabled && it.profile.isConfigured }
    val numFmt = remember { NumberFormat.getIntegerInstance(Locale.US) }

    val syncStatusText = when (syncState) {
        is IptvSyncState.SyncingChannels -> "Syncing channels…"
        is IptvSyncState.SyncingEpg -> "Syncing EPG…"
        is IptvSyncState.Error -> "Sync error"
        is IptvSyncState.Success -> {
            val timeStr = formatEpochMillis(syncState.syncedAtEpochMillis)
            if (syncState.warning != null) "Warning • $timeStr" else "Synced $timeStr"
        }
        is IptvSyncState.Idle -> when {
            lastSyncedEpoch != null && lastSyncedEpoch > 0L -> "Synced ${formatEpochMillis(lastSyncedEpoch)}"
            syncedChannelCount > 0 -> "${numFmt.format(syncedChannelCount)} ch"
            hasEnabledProfile -> "Ready"
            else -> "No profiles"
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        item {
            SettingsSectionHeader(title = "PLAYLISTS", topPadding = 0.dp)
        }
        item {
            SettingsHairlineActionRow(
                title = "+ Add Playlist",
                statusText = "Xtream / M3U",
                enabled = !isSyncing,
                focusRequester = entryFocusRequester,
                leftFocusRequester = categoryFocusRequester,
                onClick = onAddPlaylist,
                onFocused = { onHelperChange("Add a named Xtream Codes portal or M3U playlist with optional XMLTV guide.") },
            )
        }
        item {
            SettingsHairlineActionRow(
                title = if (isSyncing) "Syncing All Profiles…" else "Sync All Profiles",
                statusText = syncStatusText,
                showChevron = false,
                enabled = hasEnabledProfile && !isSyncing,
                leftFocusRequester = categoryFocusRequester,
                onClick = onSyncAll,
                onFocused = {
                    val detail = when (syncState) {
                        is IptvSyncState.Error -> syncState.message
                        is IptvSyncState.Success -> {
                            val matchPart = syncState.epgMatchSummary?.let { " • $it" }.orEmpty()
                            syncState.warning?.let { "$it$matchPart" }
                                ?: "Last sync loaded ${numFmt.format(syncState.channelCount)} channels and ${numFmt.format(syncState.programCount)} programs$matchPart."
                        }
                        else -> "Streams channels, categories, and XMLTV EPG updates while preserving edits."
                    }
                    onHelperChange(detail)
                },
            )
        }

        if (profiles.isNotEmpty()) {
            itemsIndexed(profiles, key = { _, item -> item.profile.id }) { _, item ->
                val profile = item.profile
                val rightStatus = when {
                    item.isSyncing -> "Syncing…"
                    !profile.enabled -> "Disabled"
                    item.status == "ERROR" -> "Sync Error"
                    item.isActive -> "${numFmt.format(item.channelCount)} ch • Active"
                    else -> "${numFmt.format(item.channelCount)} ch"
                }
                SettingsHairlineActionRow(
                    title = profile.name,
                    statusText = rightStatus,
                    leftFocusRequester = categoryFocusRequester,
                    onClick = { onOpenProfileSheet(item) },
                    onFocused = {
                        val host = when (profile.mode) {
                            IptvMode.XTREAM -> SecretMasker.maskUrlForDisplay(profile.serverUrl)
                            IptvMode.M3U -> if (profile.hasLocalM3u) {
                                "Uploaded: ${profile.localM3uFilename.ifBlank { "playlist.m3u" }}"
                            } else {
                                SecretMasker.maskUrlForDisplay(profile.m3uUrl)
                            }
                            IptvMode.NONE -> "Not configured"
                        }
                        onHelperChange("${profile.mode.name} • $host • EPG offset ${formatEpgOffset(profile.epgTimeOffsetMinutes)} — press OK for actions.")
                    },
                )
            }
        }

        item {
            SettingsSectionHeader(title = "PROGRAM GUIDE (EPG)", topPadding = 24.dp)
        }
        item {
            SettingsHairlineToggleRow(
                title = "Auto-EPG Fallback",
                checked = autoEpgFallbackEnabled,
                onCheckedChange = onAutoEpgFallbackChanged,
                leftFocusRequester = categoryFocusRequester,
                onFocused = {
                    onHelperChange("Automatically fetches compact regional XMLTV feeds for unmatched channels.")
                },
            )
        }
        item {
            SettingsHairlineActionRow(
                title = "Custom Backup EPG URLs",
                statusText = if (customBackupEpgUrlsCount == 0) "None" else "$customBackupEpgUrlsCount URL(s)",
                leftFocusRequester = categoryFocusRequester,
                onClick = onOpenBackupEpgUrls,
                onFocused = {
                    onHelperChange("Optional XMLTV fallback feeds checked after provider EPG and before auto-detected regions.")
                },
            )
        }
        item {
            SettingsHairlineActionRow(
                title = "Hidden Channels",
                statusText = if (hiddenChannelCount == 0) "None" else "$hiddenChannelCount removed",
                leftFocusRequester = categoryFocusRequester,
                onClick = onOpenHiddenChannels,
                onFocused = {
                    onHelperChange("Restore channels removed from Live TV or TV Guide.")
                },
            )
        }

        if (profiles.isNotEmpty()) {
            item {
                SettingsSectionHeader(title = "DANGER ZONE", topPadding = 24.dp)
            }
            item {
                SettingsHairlineActionRow(
                    title = "Clear All Profiles",
                    statusText = "${profiles.size} saved",
                    isDestructive = true,
                    enabled = !isSyncing,
                    leftFocusRequester = categoryFocusRequester,
                    onClick = onClearAllProfiles,
                    onFocused = { onHelperChange("Removes all saved IPTV playlists, channels, and cached EPG data.") },
                )
            }
        }
    }
}

@Composable
private fun AccountsAndAddonsPane(
    secrets: VaultSecrets,
    addons: List<AddonEntity>,
    addonErrors: Map<String, String>,
    busyAddonIds: Set<String>,
    realDebridState: RealDebridAccountState,
    tmdbVerifyState: TmdbVerifyState,
    addonRefreshState: AddonRefreshState,
    categoryFocusRequester: FocusRequester,
    entryFocusRequester: FocusRequester,
    onHelperChange: (String) -> Unit,
    onOpenRealDebridSheet: () -> Unit,
    onOpenTmdbSheet: () -> Unit,
    onImportFromStremio: () -> Unit,
    onAddAddonUrl: () -> Unit,
    onRefreshAllAddons: () -> Unit,
    onOpenAddonSheet: (AddonEntity, Int, Int) -> Unit,
) {
    val isRefreshing = addonRefreshState is AddonRefreshState.Refreshing
    val rdStatus = when (realDebridState) {
        is RealDebridAccountState.Checking -> "Checking…"
        is RealDebridAccountState.Premium -> "Connected"
        is RealDebridAccountState.Free -> "Free Tier"
        is RealDebridAccountState.Error -> "Error"
        is RealDebridAccountState.NotConfigured -> if (secrets.hasRealDebridToken) "Connected" else "Not Configured"
    }
    val tmdbStatus = when (tmdbVerifyState) {
        is TmdbVerifyState.Checking -> "Checking…"
        is TmdbVerifyState.Valid -> "Connected"
        is TmdbVerifyState.Error -> "Error"
        is TmdbVerifyState.Idle -> if (secrets.hasTmdbApiKey) "Connected" else "Not Configured"
    }
    val refreshRightText = when (addonRefreshState) {
        is AddonRefreshState.Refreshing -> "Refreshing…"
        is AddonRefreshState.Done -> if (addonRefreshState.failedCount == 0) {
            "${addonRefreshState.updatedCount} synced"
        } else {
            "${addonRefreshState.updatedCount} ok • ${addonRefreshState.failedCount} err"
        }
        AddonRefreshState.Idle -> "${addons.size} installed"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        item {
            SettingsSectionHeader(title = "ACCOUNTS", topPadding = 0.dp)
        }
        item {
            SettingsHairlineActionRow(
                title = "Real-Debrid",
                statusText = rdStatus,
                focusRequester = entryFocusRequester,
                leftFocusRequester = categoryFocusRequester,
                onClick = onOpenRealDebridSheet,
                onFocused = { onHelperChange(buildRealDebridSubtitle(secrets, realDebridState)) },
            )
        }
        item {
            SettingsHairlineActionRow(
                title = "TMDB Metadata",
                statusText = tmdbStatus,
                leftFocusRequester = categoryFocusRequester,
                onClick = onOpenTmdbSheet,
                onFocused = { onHelperChange(buildTmdbSubtitle(secrets, tmdbVerifyState)) },
            )
        }

        item {
            SettingsSectionHeader(title = "STREMIO ADD-ONS", topPadding = 24.dp)
        }
        item {
            SettingsHairlineActionRow(
                title = "Import from Stremio Account",
                statusText = "Web Companion",
                leftFocusRequester = categoryFocusRequester,
                onClick = onImportFromStremio,
                onFocused = { onHelperChange("Opens Web & QR Setup on the add-ons tab (credentials stay strictly ephemeral).") },
            )
        }
        item {
            SettingsHairlineActionRow(
                title = "+ Add Manifest URL",
                statusText = "Manual",
                enabled = !isRefreshing,
                leftFocusRequester = categoryFocusRequester,
                onClick = onAddAddonUrl,
                onFocused = { onHelperChange("Paste an https://, stremio://, or share manifest URL directly on TV.") },
            )
        }
        if (addons.isNotEmpty()) {
            item {
                SettingsHairlineActionRow(
                    title = if (isRefreshing) "Refreshing Manifests…" else "Refresh All Manifests",
                    statusText = refreshRightText,
                    showChevron = false,
                    enabled = !isRefreshing,
                    leftFocusRequester = categoryFocusRequester,
                    onClick = onRefreshAllAddons,
                    onFocused = { onHelperChange("Re-fetches manifest metadata and catalog definitions for every installed add-on.") },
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
                    leftFocusRequester = categoryFocusRequester,
                    onClick = { onOpenAddonSheet(addon, index, addons.size) },
                    onFocused = {
                        val err = addonErrors[addon.id]
                        onHelperChange(
                            err ?: "${SecretMasker.maskUrlForDisplay(addon.manifestUrl)} — press OK to reorder, disable, or remove.",
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun WebQrSetupPane(
    pairingState: PairingServerState,
    focusSection: PairingFocusSection,
    categoryFocusRequester: FocusRequester,
    entryFocusRequester: FocusRequester,
    onHelperChange: (String) -> Unit,
    onStartServer: (PairingFocusSection) -> Unit,
    onStopServer: () -> Unit,
) {
    LaunchedEffect(focusSection) {
        onStartServer(focusSection)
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        item {
            SettingsSectionHeader(title = "WEB & QR COMPANION", topPadding = 0.dp)
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = 20.dp)
                    .clip(CinematicGlass.DialogShape)
                    .background(ObsidianSettingsTokens.Surface)
                    .border(
                        CinematicGlass.TopLitGlassStrokeWidth,
                        CinematicGlass.TopLitGlassBorderBrush,
                        CinematicGlass.DialogShape,
                    )
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (session != null) {
                        QrCodeCanvas(
                            content = session.url,
                            modifier = Modifier.size(168.dp),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(168.dp)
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
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "COMPUTER / LAPTOP ADDRESS",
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
                            .height(1.dp)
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
                                letterSpacing = 5.sp,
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
        }
        item {
            SettingsHairlineActionRow(
                title = if (isLive) "Restart Pairing Session" else "Start Pairing Server",
                statusText = if (isLive) "New PIN" else "Offline",
                showChevron = false,
                focusRequester = entryFocusRequester,
                leftFocusRequester = categoryFocusRequester,
                onClick = { onStartServer(focusSection) },
                onFocused = { onHelperChange("Generates a fresh LAN pairing PIN and QR code for this TV.") },
            )
        }
        if (isLive) {
            item {
                SettingsHairlineActionRow(
                    title = "Stop Pairing Server",
                    statusText = "Active",
                    showChevron = false,
                    leftFocusRequester = categoryFocusRequester,
                    onClick = onStopServer,
                    onFocused = { onHelperChange("Immediately closes the temporary local Wi-Fi companion server.") },
                )
            }
        }
    }
}

@Composable
private fun BackupAndAboutPane(
    appVersionLabel: String,
    updateState: AppUpdateState,
    storageSummary: String,
    syncedProgramCount: Int,
    maintenanceStatus: String?,
    categoryFocusRequester: FocusRequester,
    entryFocusRequester: FocusRequester,
    onHelperChange: (String) -> Unit,
    onOpenBackupCompanion: () -> Unit,
    onRequestResetProgress: () -> Unit,
    onRequestClearEpg: () -> Unit,
    onCheckForUpdates: () -> Unit,
) {
    val numFmt = remember { NumberFormat.getIntegerInstance(Locale.US) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        item {
            SettingsSectionHeader(title = "BACKUP & MIGRATION", topPadding = 0.dp)
        }
        item {
            SettingsHairlineActionRow(
                title = "Backup via Web Companion",
                statusText = "Export / Restore JSON",
                focusRequester = entryFocusRequester,
                leftFocusRequester = categoryFocusRequester,
                onClick = onOpenBackupCompanion,
                onFocused = { onHelperChange("Opens Web & QR Setup directly on the 1-click JSON Backup & Restore tab.") },
            )
        }

        item {
            SettingsSectionHeader(title = "MAINTENANCE", topPadding = 24.dp)
        }
        item {
            SettingsHairlineActionRow(
                title = "Reset Watch Progress",
                statusText = maintenanceStatus?.takeIf { it.contains("progress", ignoreCase = true) } ?: "Clear resume list",
                leftFocusRequester = categoryFocusRequester,
                onClick = onRequestResetProgress,
                onFocused = { onHelperChange("Clears Continue Watching resume points while keeping watched badges intact.") },
            )
        }
        item {
            SettingsHairlineActionRow(
                title = "Clear EPG Cache",
                statusText = if (syncedProgramCount > 0) "${numFmt.format(syncedProgramCount)} programs" else "Empty",
                leftFocusRequester = categoryFocusRequester,
                onClick = onRequestClearEpg,
                onFocused = { onHelperChange("Deletes cached TV guide programs without touching saved playlists or edits.") },
            )
        }

        item {
            SettingsSectionHeader(title = "ABOUT", topPadding = 24.dp)
        }
        item {
            val updateStatusText = when (updateState) {
                is AppUpdateState.NotConfigured -> "Repo not configured"
                is AppUpdateState.Idle -> "Check for updates"
                is AppUpdateState.Checking -> "Checking…"
                is AppUpdateState.UpToDate -> "Up to date"
                is AppUpdateState.Available -> "Update v${updateState.release.versionName} available"
                is AppUpdateState.Downloading -> {
                    val pct = (updateState.progressFraction * 100f).toInt().coerceIn(0, 100)
                    if (updateState.totalBytes > 0L) "Downloading $pct%…" else "Downloading…"
                }
                is AppUpdateState.Verifying -> "Verifying…"
                is AppUpdateState.ReadyToInstall -> "Ready to install v${updateState.release.versionName}"
                is AppUpdateState.Error -> "Check failed — Retry"
            }
            val updateHelperText = when (updateState) {
                is AppUpdateState.NotConfigured -> "Set NEXTV_UPDATE_GITHUB_REPO=owner/repo in gradle.properties or publish via GitHub Actions."
                is AppUpdateState.Available -> "Press OK to view release notes and install Vigil v${updateState.release.versionName}."
                is AppUpdateState.ReadyToInstall -> "Download verified. Press OK to launch the Android installer."
                is AppUpdateState.Error -> updateState.message
                else -> "Checks your public GitHub Releases feed for newer Vigil APKs and installs in place."
            }
            SettingsHairlineActionRow(
                title = "Software Update",
                statusText = updateStatusText,
                leftFocusRequester = categoryFocusRequester,
                onClick = onCheckForUpdates,
                onFocused = { onHelperChange(updateHelperText) },
            )
        }
        item {
            SettingsHairlineActionRow(
                title = "App Version",
                statusText = "Vigil v$appVersionLabel",
                showChevron = false,
                leftFocusRequester = categoryFocusRequester,
                onClick = {},
                onFocused = { onHelperChange("Vigil for Android TV & Google TV — strictly bring-your-own sources.") },
            )
        }
        item {
            SettingsHairlineActionRow(
                title = "Storage & Cache",
                statusText = storageSummary,
                showChevron = false,
                leftFocusRequester = categoryFocusRequester,
                onClick = {},
                onFocused = { onHelperChange("Approximate cache and Room database footprint stored on this TV.") },
            )
        }
    }
}

private fun buildRealDebridSubtitle(
    secrets: VaultSecrets,
    state: RealDebridAccountState,
): String = when (state) {
    is RealDebridAccountState.Checking -> "Checking Real-Debrid account status..."
    is RealDebridAccountState.Premium -> {
        val expiry = state.expirationEpochMillis
            ?.takeIf { it > 0L }
            ?.let { formatExpiryMillis(it) }
        if (expiry != null) {
            "Premium • ${state.username} • Expires $expiry"
        } else {
            "Premium • ${state.username}"
        }
    }
    is RealDebridAccountState.Free -> "Free tier • ${state.username} (no premium streaming)"
    is RealDebridAccountState.Error -> state.message
    is RealDebridAccountState.NotConfigured -> if (secrets.hasRealDebridToken) {
        "Token saved (${SecretMasker.maskSecret(secrets.realDebridToken)}) — press OK for actions."
    } else {
        "Not configured — add your private Real-Debrid API token."
    }
}

private fun buildTmdbSubtitle(
    secrets: VaultSecrets,
    state: TmdbVerifyState,
): String = when (state) {
    is TmdbVerifyState.Checking -> "Verifying TMDB API key..."
    is TmdbVerifyState.Valid -> "Verified (${SecretMasker.maskSecret(secrets.tmdbApiKey)}) — posters & metadata enabled."
    is TmdbVerifyState.Error -> state.message
    is TmdbVerifyState.Idle -> if (secrets.hasTmdbApiKey) {
        "Key saved (${SecretMasker.maskSecret(secrets.tmdbApiKey)}) — press OK for actions."
    } else {
        "Not configured — add a TMDB v3 API key or v4 token."
    }
}

private fun formatEpochMillis(epochMillis: Long): String =
    runCatching {
        Instant.ofEpochMilli(epochMillis)
            .atZone(ZoneId.systemDefault())
            .format(SyncTimeFormatter)
    }.getOrDefault("")

private fun formatExpiryMillis(epochMillis: Long): String =
    runCatching {
        Instant.ofEpochMilli(epochMillis)
            .atZone(ZoneId.systemDefault())
            .format(ExpiryDateFormatter)
    }.getOrDefault("")

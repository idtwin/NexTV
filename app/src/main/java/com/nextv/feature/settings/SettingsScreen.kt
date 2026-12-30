package com.nextv.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Tv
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
import com.nextv.core.crypto.AutoPlayNextMode
import com.nextv.core.crypto.IptvMode
import com.nextv.core.crypto.LiveGuideLayout
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.SecretMasker
import com.nextv.core.crypto.SkipIntroMode
import com.nextv.core.crypto.SmartQualityPref
import com.nextv.core.crypto.SubtitleColorPreset
import com.nextv.core.crypto.SubtitleEdgeStyle
import com.nextv.core.crypto.SubtitleScale
import com.nextv.core.crypto.VaultSecrets
import com.nextv.core.crypto.VideoAspectRatioMode
import com.nextv.core.pairing.PairingFocusSection
import com.nextv.core.update.AppUpdateState
import com.nextv.data.db.entity.AddonEntity
import com.nextv.data.debrid.RealDebridAccountState
import com.nextv.data.iptv.IptvSyncProgress
import com.nextv.data.iptv.IptvSyncState
import com.nextv.ui.components.MinimalFilterMenuOption
import com.nextv.ui.components.ObsidianActionSheetDialog
import com.nextv.ui.components.ObsidianActionSheetOption
import com.nextv.ui.components.ObsidianConfirmDialog
import com.nextv.ui.components.ObsidianSettingsTokens
import com.nextv.ui.components.SettingsHairlineActionRow
import com.nextv.ui.components.SettingsHairlineSelectRow
import com.nextv.ui.components.SettingsHairlineToggleRow
import com.nextv.ui.components.SettingsSectionHeader
import com.nextv.ui.theme.CinematicGlass
import com.nextv.ui.theme.appleTvFocusBloom
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class SettingsModal {
    MANUAL_IPTV,
    EPG_EDITOR,
    HIDDEN_CHANNELS,
    PINNED_CATEGORIES,
    BACKUP_EPG_URLS,
    MANAGE_ADDONS,
    WEB_QR_COMPANION,
    BROWSE_ROWS,
    ADVANCED_PLAYBACK,
    ADVANCED_DIAGNOSTICS,
    EDIT_DEBRID,
    EDIT_TMDB,
    ADD_ADDON,
}

private sealed interface ActiveActionSheet {
    data class Profile(val item: IptvProfileUiItem) : ActiveActionSheet
    data object RealDebrid : ActiveActionSheet
    data object Tmdb : ActiveActionSheet
    data object AdvancedGuide : ActiveActionSheet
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

private fun SettingsCategory.icon(): ImageVector = when (this) {
    SettingsCategory.SETUP_ACCOUNTS -> Icons.Outlined.AccountCircle
    SettingsCategory.LIVE_TV_GUIDE -> Icons.Outlined.Tv
    SettingsCategory.PLAYBACK -> Icons.Outlined.PlayCircle
    SettingsCategory.APPEARANCE -> Icons.Outlined.Palette
    SettingsCategory.BACKUP_UPDATES -> Icons.Outlined.History
}

@Composable
fun SettingsScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    var selectedCategory by remember { mutableStateOf(SettingsCategory.SETUP_ACCOUNTS) }
    var helperText by remember { mutableStateOf(SettingsCategory.SETUP_ACCOUNTS.defaultHelper) }
    var pendingPairingFocus by remember { mutableStateOf(PairingFocusSection.ALL) }
    var activeModal by remember { mutableStateOf<SettingsModal?>(null) }
    var activeSheet by remember { mutableStateOf<ActiveActionSheet?>(null) }
    var activeConfirm by remember { mutableStateOf<ActiveConfirmDialog?>(null) }
    var lastOverlayTriggerRequester by remember { mutableStateOf<FocusRequester?>(null) }
    var wasAnyOverlayOpen by remember { mutableStateOf(false) }

    val categoryFocusRequesters = remember {
        SettingsCategory.entries.associateWith { FocusRequester() }
    }
    val paneEntryFocusRequester = remember(selectedCategory) { FocusRequester() }
    val isAnyOverlayOpen = activeModal != null || activeSheet != null || activeConfirm != null
    val latestPaneEntryRequester by rememberUpdatedState(paneEntryFocusRequester)
    val latestCategoryRequester by rememberUpdatedState(categoryFocusRequesters.getValue(selectedCategory))

    LaunchedEffect(selectedCategory) {
        helperText = selectedCategory.defaultHelper
    }

    LaunchedEffect(isAnyOverlayOpen) {
        if (wasAnyOverlayOpen && !isAnyOverlayOpen) {
            withFrameNanos { }
            withFrameNanos { }
            val candidates = listOfNotNull(
                lastOverlayTriggerRequester,
                latestPaneEntryRequester,
                latestCategoryRequester,
            )
            for (target in candidates) {
                if (runCatching { target.requestFocus() }.getOrElse { false }) break
            }
        }
        wasAnyOverlayOpen = isAnyOverlayOpen
    }

    val openWebCompanion: (PairingFocusSection, FocusRequester?) -> Unit = { focus, trigger ->
        if (trigger != null) lastOverlayTriggerRequester = trigger
        pendingPairingFocus = focus
        activeSheet = null
        activeModal = SettingsModal.WEB_QR_COMPANION
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianSettingsTokens.Ground)
            .focusProperties { canFocus = !isAnyOverlayOpen },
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
                        blockDownEscape = category == SettingsCategory.BACKUP_UPDATES,
                        onSelect = {
                            if (category != selectedCategory) {
                                lastOverlayTriggerRequester = null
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
                    SettingsCategory.SETUP_ACCOUNTS -> SetupAndAccountsPane(
                        secrets = uiState.secrets,
                        profiles = uiState.iptvProfiles,
                        addons = uiState.addons,
                        syncState = uiState.iptvSyncState,
                        realDebridState = uiState.realDebridState,
                        tmdbVerifyState = uiState.tmdbVerifyState,
                        categoryFocusRequester = activeCategoryRequester,
                        entryFocusRequester = paneEntryFocusRequester,
                        onHelperChange = { helperText = it },
                        onOpenWebQr = { trigger ->
                            openWebCompanion(PairingFocusSection.ALL, trigger)
                        },
                        onAddPlaylist = { trigger ->
                            lastOverlayTriggerRequester = trigger
                            activeModal = SettingsModal.MANUAL_IPTV
                        },
                        onOpenProfileSheet = { item, trigger ->
                            lastOverlayTriggerRequester = trigger
                            activeSheet = ActiveActionSheet.Profile(item)
                        },
                        onOpenTmdbSheet = { trigger ->
                            lastOverlayTriggerRequester = trigger
                            activeSheet = ActiveActionSheet.Tmdb
                        },
                        onOpenRealDebridSheet = { trigger ->
                            lastOverlayTriggerRequester = trigger
                            activeSheet = ActiveActionSheet.RealDebrid
                        },
                        onOpenManageAddons = { trigger ->
                            lastOverlayTriggerRequester = trigger
                            activeModal = SettingsModal.MANAGE_ADDONS
                        },
                    )

                    SettingsCategory.LIVE_TV_GUIDE -> LiveTvGuidePane(
                        profiles = uiState.iptvProfiles,
                        syncState = uiState.iptvSyncState,
                        syncProgress = uiState.iptvSyncProgress,
                        syncedChannelCount = uiState.syncedChannelCount,
                        lastSyncedEpoch = uiState.lastSyncedEpoch,
                        liveGuideLayout = uiState.playbackPrefs.liveGuideLayout,
                        autoEpgFallbackEnabled = uiState.playbackPrefs.autoEpgFallbackEnabled,
                        hiddenChannelCount = uiState.hiddenChannels.size,
                        pinnedCategoryCount = uiState.playbackPrefs.pinnedLiveCategories.size,
                        customBackupEpgUrlsCount = uiState.playbackPrefs.customBackupEpgUrls.size,
                        categoryFocusRequester = activeCategoryRequester,
                        entryFocusRequester = paneEntryFocusRequester,
                        onHelperChange = { helperText = it },
                        onSyncNow = viewModel::syncIptvNow,
                        onLiveGuideLayoutSelected = viewModel::setLiveGuideLayout,
                        onAutoEpgFallbackChanged = viewModel::setAutoEpgFallbackEnabled,
                        onOpenHiddenChannels = { trigger ->
                            lastOverlayTriggerRequester = trigger
                            activeModal = SettingsModal.HIDDEN_CHANNELS
                        },
                        onOpenPinnedCategories = { trigger ->
                            lastOverlayTriggerRequester = trigger
                            activeModal = SettingsModal.PINNED_CATEGORIES
                        },
                        onOpenAdvancedGuide = { trigger ->
                            lastOverlayTriggerRequester = trigger
                            activeSheet = ActiveActionSheet.AdvancedGuide
                        },
                    )

                    SettingsCategory.PLAYBACK -> PlaybackPane(
                        prefs = uiState.playbackPrefs,
                        categoryFocusRequester = activeCategoryRequester,
                        entryFocusRequester = paneEntryFocusRequester,
                        onHelperChange = { helperText = it },
                        onSmartPlayEnabledChanged = viewModel::setSmartPlayEnabled,
                        onPreferredQualitySelected = viewModel::setPreferredQuality,
                        onSkipIntroModeSelected = viewModel::setSkipIntroMode,
                        onAutoPlayNextModeSelected = viewModel::setAutoPlayNextMode,
                        onSubtitleScaleSelected = viewModel::setSubtitleScale,
                        onAutoReconnectChanged = viewModel::setAutoReconnect,
                        onOpenAdvancedPlayback = { trigger ->
                            lastOverlayTriggerRequester = trigger
                            activeModal = SettingsModal.ADVANCED_PLAYBACK
                        },
                    )

                    SettingsCategory.APPEARANCE -> AppearancePane(
                        prefs = uiState.playbackPrefs,
                        categoryFocusRequester = activeCategoryRequester,
                        entryFocusRequester = paneEntryFocusRequester,
                        onHelperChange = { helperText = it },
                        onOpenBrowseRows = { trigger ->
                            lastOverlayTriggerRequester = trigger
                            activeModal = SettingsModal.BROWSE_ROWS
                        },
                        onAspectRatioSelected = viewModel::setDefaultAspectRatio,
                        onSubtitleColorSelected = viewModel::setSubtitleColor,
                        onSubtitleEdgeStyleSelected = viewModel::setSubtitleEdgeStyle,
                        onSubtitleBackgroundOpacitySelected = viewModel::setSubtitleBackgroundOpacity,
                        onSubtitleBottomPaddingSelected = viewModel::setSubtitleBottomPaddingFraction,
                    )

                    SettingsCategory.BACKUP_UPDATES -> BackupAndUpdatesPane(
                        appVersionLabel = uiState.appVersionLabel,
                        updateState = updateState,
                        storageSummary = uiState.storageSummary,
                        categoryFocusRequester = activeCategoryRequester,
                        entryFocusRequester = paneEntryFocusRequester,
                        onHelperChange = { helperText = it },
                        onCheckForUpdates = {
                            when (updateState) {
                                is AppUpdateState.Available,
                                is AppUpdateState.Downloading,
                                is AppUpdateState.Verifying,
                                is AppUpdateState.ReadyToInstall -> viewModel.openUpdateDialog()
                                else -> viewModel.checkForUpdates()
                            }
                        },
                        onOpenBackupCompanion = { trigger ->
                            openWebCompanion(PairingFocusSection.BACKUP, trigger)
                        },
                        onOpenDiagnostics = { trigger ->
                            lastOverlayTriggerRequester = trigger
                            activeModal = SettingsModal.ADVANCED_DIAGNOSTICS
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

        ActiveActionSheet.AdvancedGuide -> {
            val backupCount = uiState.playbackPrefs.customBackupEpgUrls.size
            val isSyncing = uiState.iptvSyncState is IptvSyncState.SyncingChannels ||
                uiState.iptvSyncState is IptvSyncState.SyncingEpg
            val options = buildList {
                add(
                    ObsidianActionSheetOption(
                        label = "Custom Backup EPG URLs",
                        subtitle = if (backupCount == 0) {
                            "Optional XMLTV fallback feeds"
                        } else {
                            "$backupCount custom URL(s) configured"
                        },
                        onClick = { activeModal = SettingsModal.BACKUP_EPG_URLS },
                    ),
                )
                if (uiState.iptvProfiles.isNotEmpty()) {
                    add(
                        ObsidianActionSheetOption(
                            label = "Channel & EPG Editor",
                            subtitle = "Hide categories, rename channels, or shift EPG offset",
                            onClick = { activeModal = SettingsModal.EPG_EDITOR },
                        ),
                    )
                    add(
                        ObsidianActionSheetOption(
                            label = "Clear All Playlists",
                            subtitle = "Remove all saved IPTV playlists, channels, and EPG data",
                            isDestructive = true,
                            enabled = !isSyncing,
                            onClick = { activeConfirm = ActiveConfirmDialog.ClearAllProfiles },
                        ),
                    )
                }
            }
            ObsidianActionSheetDialog(
                title = "Advanced Guide Options",
                subtitle = "Extra XMLTV feeds, manual channel overrides, and playlist cleanup.",
                options = options,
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
            title = "Clear All Playlists?",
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

    // Secondary & Input Modals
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

        SettingsModal.PINNED_CATEGORIES -> PinnedCategoriesDialog(
            pinnedCategories = uiState.playbackPrefs.pinnedLiveCategories,
            onUnpinCategory = viewModel::unpinLiveCategory,
            onUnpinAll = viewModel::clearPinnedLiveCategories,
            onDismiss = { activeModal = null },
        )

        SettingsModal.BACKUP_EPG_URLS -> BackupEpgUrlsDialog(
            initialUrls = uiState.playbackPrefs.customBackupEpgUrls,
            onSave = viewModel::setCustomBackupEpgUrls,
            onDismiss = { activeModal = null },
        )

        SettingsModal.MANAGE_ADDONS -> ManageAddonsDialog(
            addons = uiState.addons,
            addonErrors = uiState.addonErrors,
            busyAddonIds = uiState.busyAddonIds,
            addonRefreshState = uiState.addonRefreshState,
            onImportFromStremio = { openWebCompanion(PairingFocusSection.ADDONS, lastOverlayTriggerRequester) },
            onAddAddonUrl = { activeModal = SettingsModal.ADD_ADDON },
            onRefreshAllAddons = viewModel::refreshAddonManifests,
            onOpenAddonSheet = { addon, index, total ->
                activeSheet = ActiveActionSheet.Addon(addon, index, total)
            },
            onDismiss = { activeModal = null },
        )

        SettingsModal.WEB_QR_COMPANION -> WebQrCompanionDialog(
            pairingState = uiState.pairingState,
            focusSection = pendingPairingFocus,
            onStartServer = viewModel::startPairingSession,
            onStopServer = viewModel::stopPairingSession,
            onDismiss = { activeModal = null },
        )

        SettingsModal.BROWSE_ROWS -> BrowseRowsDialog(
            config = uiState.playbackPrefs.vodBrowseRows,
            onUpdateConfig = viewModel::updateVodBrowseRows,
            onResetDefaults = viewModel::resetVodBrowseRows,
            onDismiss = { activeModal = null },
        )

        SettingsModal.ADVANCED_PLAYBACK -> AdvancedPlaybackDialog(
            prefs = uiState.playbackPrefs,
            onMaxFileSizeGbSelected = viewModel::setMaxFileSizeGb,
            onExcludeCamRipsChanged = viewModel::setExcludeCamRips,
            onFormatSelected = viewModel::setLiveStreamFormat,
            onDismiss = { activeModal = null },
        )

        SettingsModal.ADVANCED_DIAGNOSTICS -> AdvancedDiagnosticsDialog(
            storageSummary = uiState.storageSummary,
            syncedChannelCount = uiState.syncedChannelCount,
            syncedProgramCount = uiState.syncedProgramCount,
            maintenanceStatus = uiState.maintenanceStatus,
            onRequestResetProgress = { activeConfirm = ActiveConfirmDialog.ResetWatchProgress },
            onRequestClearEpg = { activeConfirm = ActiveConfirmDialog.ClearEpgCache },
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
                imageVector = category.icon(),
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
private fun SetupAndAccountsPane(
    secrets: VaultSecrets,
    profiles: List<IptvProfileUiItem>,
    addons: List<AddonEntity>,
    syncState: IptvSyncState,
    realDebridState: RealDebridAccountState,
    tmdbVerifyState: TmdbVerifyState,
    categoryFocusRequester: FocusRequester,
    entryFocusRequester: FocusRequester,
    onHelperChange: (String) -> Unit,
    onOpenWebQr: (FocusRequester) -> Unit,
    onAddPlaylist: (FocusRequester) -> Unit,
    onOpenProfileSheet: (IptvProfileUiItem, FocusRequester) -> Unit,
    onOpenTmdbSheet: (FocusRequester) -> Unit,
    onOpenRealDebridSheet: (FocusRequester) -> Unit,
    onOpenManageAddons: (FocusRequester) -> Unit,
) {
    val isSyncing = syncState is IptvSyncState.SyncingChannels || syncState is IptvSyncState.SyncingEpg
    val numFmt = remember { NumberFormat.getIntegerInstance(Locale.US) }
    val addPlaylistRequester = remember { FocusRequester() }
    val tmdbRequester = remember { FocusRequester() }
    val rdRequester = remember { FocusRequester() }
    val addonsRequester = remember { FocusRequester() }
    val profileRequesters = remember { mutableMapOf<String, FocusRequester>() }

    val rdStatus = when (realDebridState) {
        is RealDebridAccountState.Checking -> "Checking…"
        is RealDebridAccountState.Premium -> "Connected"
        is RealDebridAccountState.Free -> "Free Tier"
        is RealDebridAccountState.Error -> "Error"
        is RealDebridAccountState.NotConfigured -> if (secrets.hasRealDebridToken) "Connected" else "Not set"
    }
    val tmdbStatus = when (tmdbVerifyState) {
        is TmdbVerifyState.Checking -> "Checking…"
        is TmdbVerifyState.Valid -> "Connected"
        is TmdbVerifyState.Error -> "Error"
        is TmdbVerifyState.Idle -> if (secrets.hasTmdbApiKey) "Connected" else "Not set"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        item {
            SettingsSectionHeader(title = "QUICK SETUP", topPadding = 0.dp)
        }
        item {
            SettingsHairlineActionRow(
                title = "Web Companion (QR Pairing)",
                statusText = "Phone / Laptop",
                focusRequester = entryFocusRequester,
                leftFocusRequester = categoryFocusRequester,
                onClick = { onOpenWebQr(entryFocusRequester) },
                onFocused = { onHelperChange("Pair a phone or computer on the same Wi-Fi to paste URLs, keys, or upload M3U files.") },
            )
        }

        item {
            SettingsSectionHeader(title = "PLAYLISTS", topPadding = 22.dp)
        }
        item {
            SettingsHairlineActionRow(
                title = "+ Add Playlist",
                statusText = "Xtream / M3U",
                enabled = !isSyncing,
                focusRequester = addPlaylistRequester,
                leftFocusRequester = categoryFocusRequester,
                onClick = { onAddPlaylist(addPlaylistRequester) },
                onFocused = { onHelperChange("Add an Xtream Codes login or M3U playlist URL.") },
            )
        }
        itemsIndexed(profiles, key = { _, item -> item.profile.id }) { _, item ->
            val profile = item.profile
            val rowRequester = profileRequesters.getOrPut(profile.id) { FocusRequester() }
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
                focusRequester = rowRequester,
                leftFocusRequester = categoryFocusRequester,
                onClick = { onOpenProfileSheet(item, rowRequester) },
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
                    onHelperChange("${profile.mode.name} • $host — press OK to sync, edit, or remove.")
                },
            )
        }

        item {
            SettingsSectionHeader(title = "ACCOUNTS & ADD-ONS", topPadding = 22.dp)
        }
        item {
            SettingsHairlineActionRow(
                title = "TMDB Metadata",
                statusText = tmdbStatus,
                focusRequester = tmdbRequester,
                leftFocusRequester = categoryFocusRequester,
                onClick = { onOpenTmdbSheet(tmdbRequester) },
                onFocused = { onHelperChange(buildTmdbSubtitle(secrets, tmdbVerifyState)) },
            )
        }
        item {
            SettingsHairlineActionRow(
                title = "Real-Debrid",
                statusText = rdStatus,
                focusRequester = rdRequester,
                leftFocusRequester = categoryFocusRequester,
                onClick = { onOpenRealDebridSheet(rdRequester) },
                onFocused = { onHelperChange(buildRealDebridSubtitle(secrets, realDebridState)) },
            )
        }
        item {
            SettingsHairlineActionRow(
                title = "Stremio Add-ons",
                statusText = if (addons.isEmpty()) "None" else "${addons.size} installed",
                focusRequester = addonsRequester,
                leftFocusRequester = categoryFocusRequester,
                showBottomDivider = false,
                onClick = { onOpenManageAddons(addonsRequester) },
                onFocused = { onHelperChange("Import, add, reorder, or check health for your BYO Stremio add-ons.") },
            )
        }
    }
}

@Composable
private fun LiveTvGuidePane(
    profiles: List<IptvProfileUiItem>,
    syncState: IptvSyncState,
    syncProgress: IptvSyncProgress?,
    syncedChannelCount: Int,
    lastSyncedEpoch: Long?,
    liveGuideLayout: LiveGuideLayout,
    autoEpgFallbackEnabled: Boolean,
    hiddenChannelCount: Int,
    pinnedCategoryCount: Int,
    customBackupEpgUrlsCount: Int,
    categoryFocusRequester: FocusRequester,
    entryFocusRequester: FocusRequester,
    onHelperChange: (String) -> Unit,
    onSyncNow: () -> Unit,
    onLiveGuideLayoutSelected: (LiveGuideLayout) -> Unit,
    onAutoEpgFallbackChanged: (Boolean) -> Unit,
    onOpenHiddenChannels: (FocusRequester) -> Unit,
    onOpenPinnedCategories: (FocusRequester) -> Unit,
    onOpenAdvancedGuide: (FocusRequester) -> Unit,
) {
    val isSyncing = syncState is IptvSyncState.SyncingChannels || syncState is IptvSyncState.SyncingEpg
    val hasEnabledProfile = profiles.any { it.profile.enabled && it.profile.isConfigured }
    val numFmt = remember { NumberFormat.getIntegerInstance(Locale.US) }
    val hiddenRequester = remember { FocusRequester() }
    val pinnedRequester = remember { FocusRequester() }
    val advancedRequester = remember { FocusRequester() }
    var isSyncRowFocused by remember { mutableStateOf(false) }

    val syncStatusText = when (syncState) {
        is IptvSyncState.SyncingChannels ->
            syncProgress?.detail?.takeIf { it.isNotBlank() } ?: "Syncing channels…"
        is IptvSyncState.SyncingEpg ->
            syncProgress?.detail?.takeIf { it.isNotBlank() } ?: "Syncing guide…"
        is IptvSyncState.Error -> "Sync error"
        is IptvSyncState.Success -> {
            val timeStr = formatEpochMillis(syncState.syncedAtEpochMillis)
            if (syncState.warning != null) "Warning • $timeStr" else "Synced $timeStr"
        }
        is IptvSyncState.Idle -> when {
            lastSyncedEpoch != null && lastSyncedEpoch > 0L -> "Synced ${formatEpochMillis(lastSyncedEpoch)}"
            syncedChannelCount > 0 -> "${numFmt.format(syncedChannelCount)} ch"
            hasEnabledProfile -> "Ready"
            else -> "No playlists"
        }
    }

    val formatSyncDetail: () -> String = {
        when (syncState) {
            is IptvSyncState.SyncingChannels,
            is IptvSyncState.SyncingEpg,
            -> {
                val p = syncProgress
                if (p != null) {
                    val prefix = p.profileName.takeIf { it.isNotBlank() }?.let { "$it • " }.orEmpty()
                    val body = listOf(p.stage, p.detail).filter { it.isNotBlank() }.joinToString(": ")
                    "$prefix$body".ifBlank { "Syncing live channels and TV guide data…" }
                } else {
                    "Syncing live channels and TV guide data…"
                }
            }
            is IptvSyncState.Error -> syncState.message
            is IptvSyncState.Success -> {
                val matchPart = syncState.epgMatchSummary?.let { " • $it" }.orEmpty()
                syncState.warning?.let { "$it$matchPart" }
                    ?: "Loaded ${numFmt.format(syncState.channelCount)} channels and ${numFmt.format(syncState.programCount)} programs$matchPart."
            }
            else -> "Refreshes live channels and TV guide data while keeping your favorites and edits."
        }
    }

    LaunchedEffect(isSyncRowFocused, syncState, syncProgress) {
        if (isSyncRowFocused) {
            onHelperChange(formatSyncDetail())
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        item {
            SettingsSectionHeader(title = "TV GUIDE & CHANNELS", topPadding = 0.dp)
        }
        item {
            SettingsHairlineActionRow(
                title = if (isSyncing) "Syncing Guide…" else "Sync Guide Now",
                statusText = syncStatusText,
                showChevron = false,
                enabled = hasEnabledProfile && !isSyncing,
                focusRequester = entryFocusRequester,
                leftFocusRequester = categoryFocusRequester,
                onClick = onSyncNow,
                onFocused = {
                    isSyncRowFocused = true
                    onHelperChange(formatSyncDetail())
                },
            )
        }
        item {
            SettingsGuideLayoutRow(
                selectedLayout = liveGuideLayout,
                onSelect = onLiveGuideLayoutSelected,
                leftFocusRequester = categoryFocusRequester,
                onFocused = {
                    isSyncRowFocused = false
                    onHelperChange("Choose between the scrollable time-ruler guide or compact Now & Next rows.")
                },
            )
        }
        item {
            SettingsHairlineToggleRow(
                title = "Smart Auto-EPG",
                checked = autoEpgFallbackEnabled,
                onCheckedChange = onAutoEpgFallbackChanged,
                leftFocusRequester = categoryFocusRequester,
                onFocused = {
                    isSyncRowFocused = false
                    onHelperChange("Fills missing TV guide listings automatically using regional feeds.")
                },
            )
        }
        item {
            SettingsHairlineActionRow(
                title = "Hidden Channels",
                statusText = if (hiddenChannelCount == 0) "None" else "$hiddenChannelCount hidden",
                focusRequester = hiddenRequester,
                leftFocusRequester = categoryFocusRequester,
                onClick = { onOpenHiddenChannels(hiddenRequester) },
                onFocused = {
                    isSyncRowFocused = false
                    onHelperChange("Bring back channels you removed from Live TV or the TV Guide.")
                },
            )
        }
        item {
            SettingsHairlineActionRow(
                title = "Pinned Categories",
                statusText = if (pinnedCategoryCount == 0) "None" else "$pinnedCategoryCount pinned",
                focusRequester = pinnedRequester,
                leftFocusRequester = categoryFocusRequester,
                onClick = { onOpenPinnedCategories(pinnedRequester) },
                onFocused = {
                    isSyncRowFocused = false
                    onHelperChange("Manage Live TV categories pinned near the top of your list.")
                },
            )
        }

        item {
            SettingsSectionHeader(title = "MORE", topPadding = 22.dp)
        }
        item {
            SettingsHairlineActionRow(
                title = "Advanced Guide Options",
                statusText = if (customBackupEpgUrlsCount > 0) "$customBackupEpgUrlsCount backup URL(s)" else "Backup EPG & Editor",
                focusRequester = advancedRequester,
                leftFocusRequester = categoryFocusRequester,
                showBottomDivider = false,
                onClick = { onOpenAdvancedGuide(advancedRequester) },
                onFocused = {
                    isSyncRowFocused = false
                    onHelperChange("Custom backup XMLTV URLs, manual channel/EPG editor, and playlist cleanup.")
                },
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SettingsGuideLayoutRow(
    selectedLayout: LiveGuideLayout,
    onSelect: (LiveGuideLayout) -> Unit,
    leftFocusRequester: FocusRequester,
    onFocused: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    val pillShape = RoundedCornerShape(8.dp)
    val segmentShape = RoundedCornerShape(6.dp)
    var isFocused by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Surface(
            onClick = {
                val next = if (selectedLayout == LiveGuideLayout.TIMELINE) {
                    LiveGuideLayout.COMPACT
                } else {
                    LiveGuideLayout.TIMELINE
                }
                onSelect(next)
            },
            modifier = Modifier
                .fillMaxWidth()
                .appleTvFocusBloom(
                    isFocused = isFocused,
                    cornerRadius = 10.dp,
                    focusedScale = 1.015f,
                    maxAlpha = 0.18f,
                    spread = 7.dp,
                )
                .height(60.dp)
                .focusProperties {
                    left = leftFocusRequester
                    right = FocusRequester.Cancel
                }
                .onFocusChanged { state ->
                    isFocused = state.isFocused
                    if (state.isFocused) onFocused()
                },
            shape = ClickableSurfaceDefaults.shape(shape = shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = ObsidianSettingsTokens.TitlePrimary,
                focusedContainerColor = ObsidianSettingsTokens.RowFocused,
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
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Guide Layout",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 14.sp,
                            fontWeight = if (isFocused) FontWeight.Medium else FontWeight.Normal,
                        ),
                        color = ObsidianSettingsTokens.TitlePrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Choose between the scrollable time-ruler guide or compact Now & Next rows.",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                        color = ObsidianSettingsTokens.HelperText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(pillShape)
                        .background(Color(0xFF14161B))
                        .border(1.dp, Color.White.copy(alpha = 0.09f), pillShape)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf(
                        LiveGuideLayout.TIMELINE to "Timeline",
                        LiveGuideLayout.COMPACT to "Compact",
                    ).forEach { (layout, label) ->
                        val active = layout == selectedLayout
                        Box(
                            modifier = Modifier
                                .clip(segmentShape)
                                .background(if (active) Color(0x26E5A93C) else Color.Transparent)
                                .border(
                                    width = if (active) 1.dp else 0.dp,
                                    color = if (active) ObsidianSettingsTokens.SwitchAmber else Color.Transparent,
                                    shape = segmentShape,
                                )
                                .padding(horizontal = 11.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = if (active) ObsidianSettingsTokens.SwitchAmber else ObsidianSettingsTokens.ValueMuted,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.75.dp)
                .background(if (isFocused) Color.Transparent else ObsidianSettingsTokens.Hairline),
        )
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
    onSkipIntroModeSelected: (SkipIntroMode) -> Unit,
    onAutoPlayNextModeSelected: (AutoPlayNextMode) -> Unit,
    onSubtitleScaleSelected: (SubtitleScale) -> Unit,
    onAutoReconnectChanged: (Boolean) -> Unit,
    onOpenAdvancedPlayback: (FocusRequester) -> Unit,
) {
    val advancedRequester = remember { FocusRequester() }
    val qualityOptions = remember {
        listOf(
            MinimalFilterMenuOption(SmartQualityPref.UHD_4K_HDR, "4K / HDR", "Prefer UHD & HDR streams first"),
            MinimalFilterMenuOption(SmartQualityPref.FHD_1080P, "1080p", "Prefer fast Full HD streams"),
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
            SettingsSectionHeader(title = "PLAYBACK", topPadding = 0.dp)
        }
        item {
            SettingsHairlineToggleRow(
                title = "Smart 1-Click Play",
                checked = prefs.smartPlayEnabled,
                onCheckedChange = onSmartPlayEnabledChanged,
                focusRequester = entryFocusRequester,
                leftFocusRequester = categoryFocusRequester,
                onFocused = { onHelperChange("Picks the best stream automatically with seamless fallback.") },
            )
        }
        if (prefs.smartPlayEnabled) {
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
                    dialogSubtitle = "Target resolution for Smart Play",
                    leftFocusRequester = categoryFocusRequester,
                    onFocused = { onHelperChange("Prioritizes 4K HDR or fast 1080p streams.") },
                )
            }
        }
        item {
            SettingsHairlineSelectRow(
                title = "Skip Intro",
                valueLabel = when (prefs.skipIntroMode) {
                    SkipIntroMode.BUTTON -> "Skip Button"
                    SkipIntroMode.AUTO_SKIP -> "Auto-Skip"
                    SkipIntroMode.OFF -> "Off"
                },
                options = skipIntroOptions,
                selectedValue = prefs.skipIntroMode,
                onSelect = onSkipIntroModeSelected,
                leftFocusRequester = categoryFocusRequester,
                onFocused = { onHelperChange("Shows a Skip prompt or skips intros automatically.") },
            )
        }
        item {
            SettingsHairlineSelectRow(
                title = "Auto-Play Next",
                valueLabel = when (prefs.autoPlayNextMode) {
                    AutoPlayNextMode.AUTO_COUNTDOWN -> "Auto Countdown"
                    AutoPlayNextMode.POPUP_ONLY -> "Popup Only"
                    AutoPlayNextMode.OFF -> "Off"
                },
                options = autoPlayNextOptions,
                selectedValue = prefs.autoPlayNextMode,
                onSelect = onAutoPlayNextModeSelected,
                leftFocusRequester = categoryFocusRequester,
                onFocused = { onHelperChange("Queues the next episode as credits begin.") },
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
                onFocused = { onHelperChange("Default text size for subtitles during playback.") },
            )
        }
        item {
            SettingsHairlineToggleRow(
                title = "Auto-Reconnect Live TV",
                checked = prefs.autoReconnectLive,
                onCheckedChange = onAutoReconnectChanged,
                leftFocusRequester = categoryFocusRequester,
                onFocused = { onHelperChange("Retries live channels automatically after short network drops.") },
            )
        }

        item {
            SettingsSectionHeader(title = "ADVANCED", topPadding = 22.dp)
        }
        item {
            SettingsHairlineActionRow(
                title = "Advanced Audio & Subtitle Timing",
                statusText = "Stream rules & offsets",
                focusRequester = advancedRequester,
                leftFocusRequester = categoryFocusRequester,
                showBottomDivider = false,
                onClick = { onOpenAdvancedPlayback(advancedRequester) },
                onFocused = { onHelperChange("File size cap, CAM rip filtering, live format, and timing offset info.") },
            )
        }
    }
}

@Composable
private fun AppearancePane(
    prefs: PlaybackPrefs,
    categoryFocusRequester: FocusRequester,
    entryFocusRequester: FocusRequester,
    onHelperChange: (String) -> Unit,
    onOpenBrowseRows: (FocusRequester) -> Unit,
    onAspectRatioSelected: (VideoAspectRatioMode) -> Unit,
    onSubtitleColorSelected: (SubtitleColorPreset) -> Unit,
    onSubtitleEdgeStyleSelected: (SubtitleEdgeStyle) -> Unit,
    onSubtitleBackgroundOpacitySelected: (Int) -> Unit,
    onSubtitleBottomPaddingSelected: (Float) -> Unit,
) {
    val aspectOptions = remember {
        listOf(
            MinimalFilterMenuOption(VideoAspectRatioMode.FIT, "Fit", "Original aspect ratio with no cropping"),
            MinimalFilterMenuOption(VideoAspectRatioMode.ZOOM, "Zoom", "Fill screen while preserving proportions"),
            MinimalFilterMenuOption(VideoAspectRatioMode.FILL, "Fill", "Stretch to fill the full 16:9 frame"),
        )
    }
    val colorOptions = remember {
        listOf(
            MinimalFilterMenuOption(SubtitleColorPreset.WHITE, "White"),
            MinimalFilterMenuOption(SubtitleColorPreset.SOFT_YELLOW, "Soft Yellow"),
        )
    }
    val edgeOptions = remember {
        listOf(
            MinimalFilterMenuOption(SubtitleEdgeStyle.DROP_SHADOW, "Drop Shadow"),
            MinimalFilterMenuOption(SubtitleEdgeStyle.OUTLINE, "Outline"),
            MinimalFilterMenuOption(SubtitleEdgeStyle.NONE, "None"),
        )
    }
    val bgOptions = remember {
        listOf(
            MinimalFilterMenuOption(0, "None (0%)"),
            MinimalFilterMenuOption(40, "Light (40%)"),
            MinimalFilterMenuOption(70, "Medium (70%)"),
            MinimalFilterMenuOption(100, "Solid (100%)"),
        )
    }
    val positionOptions = remember {
        listOf(
            MinimalFilterMenuOption(0.04f, "Low"),
            MinimalFilterMenuOption(0.08f, "Standard"),
            MinimalFilterMenuOption(0.14f, "Raised"),
        )
    }
    val currentPositionLabel = when {
        prefs.subtitleBottomPaddingFraction <= 0.055f -> "Low"
        prefs.subtitleBottomPaddingFraction >= 0.115f -> "Raised"
        else -> "Standard"
    }
    val currentPositionValue = when (currentPositionLabel) {
        "Low" -> 0.04f
        "Raised" -> 0.14f
        else -> 0.08f
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        item {
            SettingsSectionHeader(title = "BROWSE", topPadding = 0.dp)
        }
        item {
            SettingsHairlineActionRow(
                title = "Browse Rows",
                statusText = "${prefs.vodBrowseRows.enabledCount} of 4 enabled",
                focusRequester = entryFocusRequester,
                leftFocusRequester = categoryFocusRequester,
                showBottomDivider = false,
                onClick = { onOpenBrowseRows(entryFocusRequester) },
                onFocused = { onHelperChange("Toggle Trending Today, Continue Watching, Streaming Providers, and Genres & Categories.") },
            )
        }
        item {
            SettingsSectionHeader(title = "VIDEO & SUBTITLES", topPadding = 22.dp)
        }
        item {
            SettingsHairlineSelectRow(
                title = "Default Aspect Ratio",
                valueLabel = when (prefs.defaultAspectRatio) {
                    VideoAspectRatioMode.FIT -> "Fit"
                    VideoAspectRatioMode.ZOOM -> "Zoom"
                    VideoAspectRatioMode.FILL -> "Fill"
                },
                options = aspectOptions,
                selectedValue = prefs.defaultAspectRatio,
                onSelect = onAspectRatioSelected,
                leftFocusRequester = categoryFocusRequester,
                onFocused = { onHelperChange("Starting screen fit when launching playback.") },
            )
        }
        item {
            SettingsHairlineSelectRow(
                title = "Subtitle Color",
                valueLabel = when (prefs.subtitleColor) {
                    SubtitleColorPreset.WHITE -> "White"
                    SubtitleColorPreset.SOFT_YELLOW -> "Soft Yellow"
                },
                options = colorOptions,
                selectedValue = prefs.subtitleColor,
                onSelect = onSubtitleColorSelected,
                leftFocusRequester = categoryFocusRequester,
                onFocused = { onHelperChange("Choose crisp white or gentle cinema yellow subtitle text.") },
            )
        }
        item {
            SettingsHairlineSelectRow(
                title = "Subtitle Edge Style",
                valueLabel = when (prefs.subtitleEdgeStyle) {
                    SubtitleEdgeStyle.DROP_SHADOW -> "Drop Shadow"
                    SubtitleEdgeStyle.OUTLINE -> "Outline"
                    SubtitleEdgeStyle.NONE -> "None"
                },
                options = edgeOptions,
                selectedValue = prefs.subtitleEdgeStyle,
                onSelect = onSubtitleEdgeStyleSelected,
                leftFocusRequester = categoryFocusRequester,
                onFocused = { onHelperChange("Improves subtitle readability on bright scenes.") },
            )
        }
        item {
            SettingsHairlineSelectRow(
                title = "Subtitle Background",
                valueLabel = "${prefs.subtitleBackgroundOpacity}%",
                options = bgOptions,
                selectedValue = prefs.subtitleBackgroundOpacity,
                onSelect = onSubtitleBackgroundOpacitySelected,
                leftFocusRequester = categoryFocusRequester,
                onFocused = { onHelperChange("Controls how dark the box behind subtitles appears.") },
            )
        }
        item {
            SettingsHairlineSelectRow(
                title = "Subtitle Position",
                valueLabel = currentPositionLabel,
                options = positionOptions,
                selectedValue = currentPositionValue,
                onSelect = onSubtitleBottomPaddingSelected,
                leftFocusRequester = categoryFocusRequester,
                showBottomDivider = false,
                onFocused = { onHelperChange("Raises or lowers subtitles from the bottom edge of the TV.") },
            )
        }
    }
}

@Composable
private fun BackupAndUpdatesPane(
    appVersionLabel: String,
    updateState: AppUpdateState,
    storageSummary: String,
    categoryFocusRequester: FocusRequester,
    entryFocusRequester: FocusRequester,
    onHelperChange: (String) -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenBackupCompanion: (FocusRequester) -> Unit,
    onOpenDiagnostics: (FocusRequester) -> Unit,
) {
    val backupRequester = remember { FocusRequester() }
    val diagnosticsRequester = remember { FocusRequester() }

    val updateStatusText = when (updateState) {
        is AppUpdateState.NotConfigured -> "Not configured"
        is AppUpdateState.Idle -> "Check now"
        is AppUpdateState.Checking -> "Checking…"
        is AppUpdateState.UpToDate -> "Up to date"
        is AppUpdateState.Available -> "v${updateState.release.versionName} available"
        is AppUpdateState.Downloading -> {
            val pct = (updateState.progressFraction * 100f).toInt().coerceIn(0, 100)
            if (updateState.totalBytes > 0L) "Downloading $pct%…" else "Downloading…"
        }
        is AppUpdateState.Verifying -> "Verifying…"
        is AppUpdateState.ReadyToInstall -> "Install v${updateState.release.versionName}"
        is AppUpdateState.Error -> "Retry"
    }
    val updateHelperText = when (updateState) {
        is AppUpdateState.NotConfigured -> "Updates aren't configured for this local build."
        is AppUpdateState.Available -> "Press OK to read release notes and install Vigil v${updateState.release.versionName}."
        is AppUpdateState.ReadyToInstall -> "Verified and ready. Press OK to launch the installer."
        is AppUpdateState.Error -> updateState.message
        else -> "Checks GitHub Releases for newer Vigil versions."
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        item {
            SettingsSectionHeader(title = "UPDATES & BACKUP", topPadding = 0.dp)
        }
        item {
            SettingsHairlineActionRow(
                title = "Software Update",
                statusText = updateStatusText,
                focusRequester = entryFocusRequester,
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
                onFocused = { onHelperChange("Vigil for Android TV & Google TV — bring your own sources.") },
            )
        }
        item {
            SettingsHairlineActionRow(
                title = "Backup & Restore",
                statusText = "Web Companion",
                focusRequester = backupRequester,
                leftFocusRequester = categoryFocusRequester,
                onClick = { onOpenBackupCompanion(backupRequester) },
                onFocused = { onHelperChange("Export or restore a JSON backup from a browser on the same Wi-Fi.") },
            )
        }

        item {
            SettingsSectionHeader(title = "DIAGNOSTICS", topPadding = 22.dp)
        }
        item {
            SettingsHairlineActionRow(
                title = "Advanced / Diagnostics",
                statusText = storageSummary.ifBlank { "Storage & cache" },
                focusRequester = diagnosticsRequester,
                leftFocusRequester = categoryFocusRequester,
                showBottomDivider = false,
                onClick = { onOpenDiagnostics(diagnosticsRequester) },
                onFocused = { onHelperChange("View storage usage, channel counts, clear EPG cache, or reset watch progress.") },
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

package com.nextv.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextv.R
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
import com.nextv.data.db.entity.AddonEntity
import com.nextv.data.debrid.RealDebridAccountState
import com.nextv.data.iptv.IptvSyncState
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
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class SettingsCategory(
    val label: String,
    val icon: ImageVector,
) {
    IPTV("IPTV Sources", Icons.Rounded.SettingsInputAntenna),
    REAL_DEBRID("Real-Debrid", Icons.Rounded.Key),
    METADATA_ADDONS("Metadata & Add-ons", Icons.Rounded.Extension),
    PLAYBACK("Playback", Icons.Rounded.Tune),
}

private enum class SettingsModal {
    PAIR_QR,
    MANUAL_IPTV,
    EPG_EDITOR,
    EDIT_DEBRID,
    EDIT_TMDB,
    ADD_ADDON,
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SettingsScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedCategory by remember { mutableStateOf(SettingsCategory.IPTV) }
    var activeModal by remember { mutableStateOf<SettingsModal?>(null) }
    var pairingTitle by remember { mutableStateOf("Setup via Computer or Phone") }
    val categoryFocusRequesters = remember {
        SettingsCategory.entries.associateWith { FocusRequester() }
    }
    val paneEntryFocusRequester = remember(selectedCategory) { FocusRequester() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NexTVBackground)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = NexTVTextPrimary,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.vigil_emblem),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "VIGIL",
                    style = MaterialTheme.typography.labelMedium.copy(
                        letterSpacing = 2.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = NexTVTextSecondary,
                )
            }
        }

        QuickSetupCard(
            secrets = uiState.secrets,
            onPairClick = {
                pairingTitle = "Setup via Computer or Phone"
                viewModel.startPairingSession(PairingFocusSection.ALL)
                activeModal = SettingsModal.PAIR_QR
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
                .focusRequester(contentFocusRequester)
                .focusProperties {
                    left = railFocusRequester
                    down = categoryFocusRequesters.getValue(selectedCategory)
                },
        )

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(
                modifier = Modifier
                    .width(196.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SettingsCategory.entries.forEach { category ->
                    CategoryTabButton(
                        category = category,
                        isSelected = category == selectedCategory,
                        railFocusRequester = railFocusRequester,
                        rightFocusRequester = if (category == selectedCategory) paneEntryFocusRequester else null,
                        focusRequester = categoryFocusRequesters.getValue(category),
                        blockDownEscape = category == SettingsCategory.PLAYBACK,
                        onSelect = { selectedCategory = category },
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 4.dp),
            ) {
                val activeCategoryFocusRequester = categoryFocusRequesters.getValue(selectedCategory)
                when (selectedCategory) {
                    SettingsCategory.IPTV -> IptvSettingsPane(
                        profiles = uiState.iptvProfiles,
                        activeProfileId = uiState.activeIptvProfileId,
                        syncState = uiState.iptvSyncState,
                        syncedChannelCount = uiState.syncedChannelCount,
                        syncedProgramCount = uiState.syncedProgramCount,
                        lastSyncedEpoch = uiState.lastSyncedEpoch,
                        categoryFocusRequester = activeCategoryFocusRequester,
                        entryFocusRequester = paneEntryFocusRequester,
                        onAddSource = { activeModal = SettingsModal.MANUAL_IPTV },
                        onSyncAll = viewModel::syncIptvNow,
                        onSetAllActive = { viewModel.setActiveIptvProfile(null) },
                        onSetProfileActive = { pid -> viewModel.setActiveIptvProfile(pid) },
                        onSyncProfile = viewModel::syncIptvProfile,
                        onToggleProfileEnabled = viewModel::setIptvProfileEnabled,
                        onDeleteProfile = viewModel::deleteIptvProfile,
                        onOpenEditor = { pid ->
                            if (pid != null) {
                                viewModel.selectEditorProfile(pid)
                            }
                            activeModal = SettingsModal.EPG_EDITOR
                        },
                        onClearAll = viewModel::clearIptvConfig,
                    )

                    SettingsCategory.REAL_DEBRID -> RealDebridSettingsPane(
                        secrets = uiState.secrets,
                        accountState = uiState.realDebridState,
                        categoryFocusRequester = activeCategoryFocusRequester,
                        entryFocusRequester = paneEntryFocusRequester,
                        onEditToken = { activeModal = SettingsModal.EDIT_DEBRID },
                        onTestConnection = viewModel::testRealDebridConnection,
                        onClearToken = viewModel::clearRealDebridToken,
                    )

                    SettingsCategory.METADATA_ADDONS -> MetadataAddonsPane(
                        secrets = uiState.secrets,
                        addons = uiState.addons,
                        addonResources = uiState.addonResources,
                        addonErrors = uiState.addonErrors,
                        busyAddonIds = uiState.busyAddonIds,
                        tmdbVerifyState = uiState.tmdbVerifyState,
                        addonRefreshState = uiState.addonRefreshState,
                        categoryFocusRequester = activeCategoryFocusRequester,
                        entryFocusRequester = paneEntryFocusRequester,
                        onEditTmdb = { activeModal = SettingsModal.EDIT_TMDB },
                        onVerifyTmdb = viewModel::verifyTmdbKey,
                        onClearTmdb = viewModel::clearTmdbApiKey,
                        onAddAddon = { activeModal = SettingsModal.ADD_ADDON },
                        onPairAddons = {
                            pairingTitle = "Pair Stremio Add-ons"
                            viewModel.startPairingSession(PairingFocusSection.ADDONS)
                            activeModal = SettingsModal.PAIR_QR
                        },
                        onRefreshManifests = viewModel::refreshAddonManifests,
                        onRefreshSingleAddon = viewModel::refreshSingleAddon,
                        onMoveAddonUp = viewModel::moveAddonUp,
                        onMoveAddonDown = viewModel::moveAddonDown,
                        onToggleAddon = viewModel::toggleAddon,
                        onRemoveAddon = viewModel::removeAddon,
                    )

                    SettingsCategory.PLAYBACK -> PlaybackSettingsPane(
                        prefs = uiState.playbackPrefs,
                        categoryFocusRequester = activeCategoryFocusRequester,
                        entryFocusRequester = paneEntryFocusRequester,
                        onFormatSelected = viewModel::setLiveStreamFormat,
                        onAutoReconnectChanged = viewModel::setAutoReconnect,
                        onSubtitleScaleSelected = viewModel::setSubtitleScale,
                        onSkipIntroModeSelected = viewModel::setSkipIntroMode,
                        onAutoPlayNextModeSelected = viewModel::setAutoPlayNextMode,
                        onSmartPlayEnabledChanged = viewModel::setSmartPlayEnabled,
                        onPreferredQualitySelected = viewModel::setPreferredQuality,
                        onMaxFileSizeGbSelected = viewModel::setMaxFileSizeGb,
                        onExcludeCamRipsChanged = viewModel::setExcludeCamRips,
                    )
                }
            }
        }
    }

    when (activeModal) {
        SettingsModal.PAIR_QR -> PairingDialog(
            pairingState = uiState.pairingState,
            title = pairingTitle,
            onDismiss = {
                viewModel.stopPairingSession()
                activeModal = null
            },
        )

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

        SettingsModal.EDIT_DEBRID -> SingleInputDialog(
            title = "Real-Debrid API Token",
            subtitle = "Encrypted locally with Android Keystore + Tink AEAD.",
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
            subtitle = "Supports https://, stremio://, Stremio Web share links, or comma-containing configured URLs.",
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
private fun QuickSetupCard(
    secrets: VaultSecrets,
    onPairClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    val profileCount = secrets.effectiveIptvProfiles().size
    val summary = buildString {
        append(if (profileCount > 0) "$profileCount IPTV Profile(s)" else "IPTV Empty")
        append(" • ")
        append(if (secrets.hasRealDebridToken) "Debrid Key Saved" else "Debrid Offline")
        append(" • ")
        append("${secrets.addonManifestUrls.size} Add-on(s)")
    }

    Surface(
        onClick = onPairClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NexTVSurface,
            contentColor = NexTVTextPrimary,
            focusedContainerColor = NexTVSurfaceElevated,
            focusedContentColor = NexTVTextPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f),
        border = ClickableSurfaceDefaults.border(
            border = Border(border = BorderStroke(1.dp, NexTVAmber.copy(alpha = 0.55f)), shape = shape),
            focusedBorder = Border(border = BorderStroke(2.dp, NexTVFocusRing), shape = shape),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(NexTVAmber.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.QrCode2,
                    contentDescription = null,
                    tint = NexTVAmber,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Setup via Computer or Phone (Web & QR)",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = NexTVTextPrimary,
                )
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = NexTVTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(NexTVAmber)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(
                    text = "Open Setup",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = NexTVBackground,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CategoryTabButton(
    category: SettingsCategory,
    isSelected: Boolean,
    railFocusRequester: FocusRequester,
    rightFocusRequester: FocusRequester?,
    focusRequester: FocusRequester,
    blockDownEscape: Boolean,
    onSelect: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onSelect,
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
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
            .onFocusChanged { if (it.isFocused) onSelect() },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) Color(0xFF15181E) else Color.Transparent,
            contentColor = if (isSelected) Color.White else NexTVTextSecondary,
            focusedContainerColor = Color(0xFF1F232B),
            focusedContentColor = Color.White,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, if (isSelected) Color(0x26FFFFFF) else Color.Transparent),
                shape = shape,
            ),
            focusedBorder = Border(border = BorderStroke(2.dp, Color.White), shape = shape),
        ),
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
                tint = if (isSelected) NexTVAmber else NexTVTextSecondary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = category.label,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val SyncTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, HH:mm")
private val ExpiryDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun IptvSettingsPane(
    profiles: List<IptvProfileUiItem>,
    activeProfileId: String?,
    syncState: IptvSyncState,
    syncedChannelCount: Int,
    syncedProgramCount: Int,
    lastSyncedEpoch: Long?,
    categoryFocusRequester: FocusRequester,
    entryFocusRequester: FocusRequester,
    onAddSource: () -> Unit,
    onSyncAll: () -> Unit,
    onSetAllActive: () -> Unit,
    onSetProfileActive: (String) -> Unit,
    onSyncProfile: (String) -> Unit,
    onToggleProfileEnabled: (String, Boolean) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onOpenEditor: (String?) -> Unit,
    onClearAll: () -> Unit,
) {
    val isSyncing = syncState is IptvSyncState.SyncingChannels || syncState is IptvSyncState.SyncingEpg
    val hasEnabledProfile = profiles.any { it.profile.enabled && it.profile.isConfigured }
    val activeLabel = activeProfileId?.let { pid ->
        profiles.firstOrNull { it.profile.id == pid }?.profile?.name
    } ?: "All Enabled Profiles"

    val syncSuccess = syncState as? IptvSyncState.Success
    val syncWarning = syncSuccess?.warning
    val (syncLabel, syncAccent) = when (syncState) {
        is IptvSyncState.SyncingChannels -> "Sync Status: Syncing Channels" to NexTVAmber
        is IptvSyncState.SyncingEpg -> "Sync Status: Syncing EPG" to NexTVAmber
        is IptvSyncState.Error -> "Sync Status: Error" to NexTVLiveRed
        is IptvSyncState.Success -> if (syncWarning != null) {
            "Sync Status: Synced (EPG Warning)" to NexTVAmber
        } else {
            "Sync Status: Connected" to NexTVConnectedGreen
        }
        is IptvSyncState.Idle -> when {
            syncedChannelCount > 0 -> "Sync Status: Connected" to NexTVConnectedGreen
            hasEnabledProfile -> "Sync Status: Ready to Sync" to NexTVAmber
            else -> "Sync Status: Idle" to NexTVTextSecondary
        }
    }

    val syncDetail = when (syncState) {
        is IptvSyncState.SyncingChannels -> "Downloading channels and categories..."
        is IptvSyncState.SyncingEpg -> "Streaming XMLTV program guide..."
        is IptvSyncState.Error -> syncState.message
        else -> buildSyncSummaryText(
            channelCount = syncSuccess?.channelCount ?: syncedChannelCount,
            programCount = syncSuccess?.programCount ?: syncedProgramCount,
            lastSyncedEpoch = syncSuccess?.syncedAtEpochMillis ?: lastSyncedEpoch,
            accountStatus = syncSuccess?.accountStatus,
            accountExpiryEpochSeconds = syncSuccess?.accountExpiryEpochSeconds,
        )
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "IPTV Sources (${profiles.size})",
                    style = MaterialTheme.typography.titleLarge,
                    color = NexTVTextPrimary,
                )
                Text(
                    text = "Active: $activeLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = NexTVAmber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SettingsButton(
                    label = "Add Source",
                    accentColor = NexTVAmber,
                    enabled = !isSyncing,
                    modifier = Modifier
                        .focusRequester(entryFocusRequester)
                        .focusProperties { left = categoryFocusRequester },
                    onClick = onAddSource,
                )
                SettingsButton(
                    label = "All Profiles",
                    accentColor = if (activeProfileId == null) NexTVConnectedGreen else NexTVTextPrimary,
                    enabled = profiles.isNotEmpty(),
                    onClick = onSetAllActive,
                )
                SettingsButton(
                    label = if (isSyncing) "Syncing..." else "Sync All",
                    accentColor = if (hasEnabledProfile) NexTVConnectedGreen else NexTVTextMuted,
                    enabled = hasEnabledProfile && !isSyncing,
                    onClick = onSyncAll,
                )
                SettingsButton(
                    label = "Manage EPG & Channels",
                    accentColor = if (profiles.isNotEmpty()) NexTVTextPrimary else NexTVTextMuted,
                    enabled = profiles.isNotEmpty(),
                    onClick = { onOpenEditor(activeProfileId ?: profiles.firstOrNull()?.profile?.id) },
                )
                if (profiles.isNotEmpty()) {
                    SettingsButton(
                        label = "Clear All",
                        accentColor = NexTVLiveRed,
                        enabled = !isSyncing,
                        onClick = onClearAll,
                    )
                }
            }
        }
        item {
            InfoBlock(
                label = syncLabel,
                value = syncDetail,
                accentColor = syncAccent,
            )
        }
        if (!syncWarning.isNullOrBlank()) {
            item {
                InfoBlock(
                    label = "EPG Notice",
                    value = syncWarning,
                    accentColor = NexTVAmber,
                )
            }
        }
        if (profiles.isEmpty()) {
            item {
                InfoBlock(
                    label = "No Live TV Profiles Yet",
                    value = "Use Setup via Computer or Phone (Web & QR) or click Add Source to configure named Xtream or M3U playlists.",
                    accentColor = NexTVTextSecondary,
                )
            }
        } else {
            itemsIndexed(profiles, key = { _, item -> item.profile.id }) { _, item ->
                val profile = item.profile
                val modeLabel = when (profile.mode) {
                    IptvMode.XTREAM -> "XTREAM"
                    IptvMode.M3U -> "M3U"
                    IptvMode.NONE -> "NONE"
                }
                val hostDisplay = when (profile.mode) {
                    IptvMode.XTREAM -> SecretMasker.maskUrlForDisplay(profile.serverUrl)
                    IptvMode.M3U -> SecretMasker.maskUrlForDisplay(profile.m3uUrl)
                    IptvMode.NONE -> "Not configured"
                }
                val offsetText = formatEpgOffset(profile.epgTimeOffsetMinutes)
                val statusColor = when {
                    item.isSyncing -> NexTVAmber
                    item.status == IptvSyncManagerStatus.ERROR -> NexTVLiveRed
                    item.channelCount > 0 -> NexTVConnectedGreen
                    else -> NexTVTextSecondary
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(NexTVBackground)
                        .border(
                            width = if (item.isActive) 1.5.dp else 1.dp,
                            color = if (item.isActive) NexTVConnectedGreen.copy(alpha = 0.7f) else NexTVBorder,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(NexTVAmber.copy(alpha = 0.16f))
                                .border(1.dp, NexTVAmber.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = modeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = NexTVAmber,
                            )
                        }
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (profile.enabled) NexTVTextPrimary else NexTVTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (item.isActive) {
                            Text(
                                text = "ACTIVE",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = NexTVConnectedGreen,
                            )
                        }
                        Text(
                            text = "${item.channelCount} ch • EPG $offsetText",
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                        )
                    }

                    val metaLine = buildString {
                        append(hostDisplay)
                        if (profile.mode == IptvMode.XTREAM && profile.username.isNotBlank()) {
                            append(" • User: ${profile.username}")
                        }
                        if (profile.extraXmltvUrls.isNotEmpty()) {
                            append(" • +${profile.extraXmltvUrls.size} extra EPG")
                        }
                        if (!profile.enabled) {
                            append(" • Disabled")
                        }
                    }
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.labelMedium,
                        color = NexTVTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SettingsButton(
                            label = if (item.isActive) "Active" else "Set Active",
                            accentColor = if (item.isActive) NexTVConnectedGreen else NexTVTextPrimary,
                            modifier = Modifier.focusProperties { left = categoryFocusRequester },
                            onClick = { onSetProfileActive(profile.id) },
                        )
                        SettingsButton(
                            label = if (item.isSyncing) "Syncing..." else "Sync",
                            accentColor = NexTVAmber,
                            enabled = !isSyncing && profile.isConfigured,
                            onClick = { onSyncProfile(profile.id) },
                        )
                        SettingsButton(
                            label = if (profile.enabled) "Disable" else "Enable",
                            accentColor = if (profile.enabled) NexTVConnectedGreen else NexTVTextSecondary,
                            onClick = { onToggleProfileEnabled(profile.id, !profile.enabled) },
                        )
                        SettingsButton(
                            label = "EPG & Channels",
                            accentColor = NexTVTextPrimary,
                            onClick = { onOpenEditor(profile.id) },
                        )
                        SettingsButton(
                            label = "Delete",
                            accentColor = NexTVLiveRed,
                            enabled = !isSyncing,
                            onClick = { onDeleteProfile(profile.id) },
                        )
                    }
                }
            }
        }
    }
}

private object IptvSyncManagerStatus {
    const val ERROR = "ERROR"
}

private fun buildSyncSummaryText(
    channelCount: Int,
    programCount: Int,
    lastSyncedEpoch: Long?,
    accountStatus: String?,
    accountExpiryEpochSeconds: Long?,
): String = buildString {
    append("$channelCount channels • $programCount EPG programs")
    if (lastSyncedEpoch != null && lastSyncedEpoch > 0L) {
        val formattedTime = runCatching {
            Instant.ofEpochMilli(lastSyncedEpoch)
                .atZone(ZoneId.systemDefault())
                .format(SyncTimeFormatter)
        }.getOrNull()
        if (formattedTime != null) {
            append(" • Synced $formattedTime")
        }
    }
    if (!accountStatus.isNullOrBlank()) {
        append("\nXtream: $accountStatus")
        if (accountExpiryEpochSeconds != null && accountExpiryEpochSeconds > 0L) {
            val formattedExpiry = runCatching {
                Instant.ofEpochSecond(accountExpiryEpochSeconds)
                    .atZone(ZoneId.systemDefault())
                    .format(ExpiryDateFormatter)
            }.getOrNull()
            if (formattedExpiry != null) {
                append(" • Expires $formattedExpiry")
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun RealDebridSettingsPane(
    secrets: VaultSecrets,
    accountState: RealDebridAccountState,
    categoryFocusRequester: FocusRequester,
    entryFocusRequester: FocusRequester,
    onEditToken: () -> Unit,
    onTestConnection: () -> Unit,
    onClearToken: () -> Unit,
) {
    val isTesting = accountState is RealDebridAccountState.Checking
    val (statusLabel, statusAccent, statusDetail) = when (accountState) {
        is RealDebridAccountState.NotConfigured -> Triple(
            "Stored Private API Token",
            if (secrets.hasRealDebridToken) NexTVAmber else NexTVTextSecondary,
            null,
        )
        is RealDebridAccountState.Checking -> Triple(
            "Account: Checking Connection...",
            NexTVAmber,
            "Verifying Real-Debrid credentials...",
        )
        is RealDebridAccountState.Premium -> {
            val formattedExpiry = accountState.expirationEpochMillis
                ?.takeIf { it > 0L }
                ?.let { millis ->
                    runCatching {
                        Instant.ofEpochMilli(millis)
                            .atZone(ZoneId.systemDefault())
                            .format(ExpiryDateFormatter)
                    }.getOrNull()
                }
            val detail = if (formattedExpiry != null) {
                "Premium • ${accountState.username} • Expires $formattedExpiry"
            } else {
                "Premium • ${accountState.username}"
            }
            Triple("Account: Premium Online", NexTVConnectedGreen, detail)
        }
        is RealDebridAccountState.Free -> Triple(
            "Account: Free Online",
            NexTVAmber,
            "Free tier • ${accountState.username} (no premium debrid streaming)",
        )
        is RealDebridAccountState.Error -> Triple(
            "Account: Connection Error",
            NexTVLiveRed,
            accountState.message,
        )
    }

    val tokenSummary = SecretMasker.maskSecret(secrets.realDebridToken)
    val infoValue = if (statusDetail != null) "$tokenSummary\n$statusDetail" else tokenSummary

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(
                text = "Real-Debrid Account",
                style = MaterialTheme.typography.titleLarge,
                color = NexTVTextPrimary,
            )
        }
        item {
            InfoBlock(
                label = statusLabel,
                value = infoValue,
                accentColor = statusAccent,
            )
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(NexTVAmber.copy(alpha = 0.12f))
                    .border(1.dp, NexTVAmber.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = NexTVAmber,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "One IP address at a time: Real-Debrid strictly enforces a single public IP per active session. Avoid streaming on another network or VPN simultaneously.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = NexTVTextPrimary,
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsButton(
                    label = "Edit Token",
                    accentColor = NexTVAmber,
                    enabled = !isTesting,
                    modifier = Modifier
                        .focusRequester(entryFocusRequester)
                        .focusProperties { left = categoryFocusRequester },
                    onClick = onEditToken,
                )
                SettingsButton(
                    label = if (isTesting) "Testing..." else "Test Connection",
                    accentColor = if (secrets.hasRealDebridToken) NexTVConnectedGreen else NexTVTextMuted,
                    enabled = secrets.hasRealDebridToken && !isTesting,
                    onClick = onTestConnection,
                )
                SettingsButton(
                    label = "Clear Token",
                    accentColor = NexTVLiveRed,
                    enabled = secrets.hasRealDebridToken && !isTesting,
                    onClick = onClearToken,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MetadataAddonsPane(
    secrets: VaultSecrets,
    addons: List<AddonEntity>,
    addonResources: Map<String, List<String>>,
    addonErrors: Map<String, String>,
    busyAddonIds: Set<String>,
    tmdbVerifyState: TmdbVerifyState,
    addonRefreshState: AddonRefreshState,
    categoryFocusRequester: FocusRequester,
    entryFocusRequester: FocusRequester,
    onEditTmdb: () -> Unit,
    onVerifyTmdb: () -> Unit,
    onClearTmdb: () -> Unit,
    onAddAddon: () -> Unit,
    onPairAddons: () -> Unit,
    onRefreshManifests: () -> Unit,
    onRefreshSingleAddon: (String) -> Unit,
    onMoveAddonUp: (String) -> Unit,
    onMoveAddonDown: (String) -> Unit,
    onToggleAddon: (String, Boolean) -> Unit,
    onRemoveAddon: (String, String) -> Unit,
) {
    val isVerifyingTmdb = tmdbVerifyState is TmdbVerifyState.Checking
    val isRefreshingAddons = addonRefreshState is AddonRefreshState.Refreshing
    val maskedTmdb = SecretMasker.maskSecret(secrets.tmdbApiKey)

    val (tmdbLabel, tmdbAccent, tmdbValue) = when (tmdbVerifyState) {
        is TmdbVerifyState.Idle -> Triple(
            "TMDB API Key",
            if (secrets.hasTmdbApiKey) NexTVConnectedGreen else NexTVTextSecondary,
            maskedTmdb,
        )
        is TmdbVerifyState.Checking -> Triple(
            "TMDB API Key • Checking...",
            NexTVAmber,
            "$maskedTmdb • Verifying credentials...",
        )
        is TmdbVerifyState.Valid -> Triple(
            "TMDB API Key • Verified",
            NexTVConnectedGreen,
            "$maskedTmdb • Valid API credential",
        )
        is TmdbVerifyState.Error -> Triple(
            "TMDB API Key • Error",
            NexTVLiveRed,
            "$maskedTmdb\n${tmdbVerifyState.message}",
        )
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(
                text = "Metadata & BYO Add-ons",
                style = MaterialTheme.typography.titleLarge,
                color = NexTVTextPrimary,
            )
        }
        item {
            InfoBlock(
                label = tmdbLabel,
                value = tmdbValue,
                accentColor = tmdbAccent,
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsButton(
                    label = "Edit TMDB Key",
                    accentColor = NexTVAmber,
                    enabled = !isVerifyingTmdb,
                    modifier = Modifier
                        .focusRequester(entryFocusRequester)
                        .focusProperties { left = categoryFocusRequester },
                    onClick = onEditTmdb,
                )
                SettingsButton(
                    label = if (isVerifyingTmdb) "Verifying..." else "Verify TMDB",
                    accentColor = if (secrets.hasTmdbApiKey) NexTVConnectedGreen else NexTVTextMuted,
                    enabled = secrets.hasTmdbApiKey && !isVerifyingTmdb,
                    onClick = onVerifyTmdb,
                )
                SettingsButton(
                    label = "Clear Key",
                    accentColor = NexTVLiveRed,
                    enabled = secrets.hasTmdbApiKey && !isVerifyingTmdb,
                    onClick = onClearTmdb,
                )
            }
        }
        item {
            FlowRow(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SettingsButton(
                    label = "Add Manually",
                    accentColor = NexTVAmber,
                    enabled = !isRefreshingAddons,
                    modifier = Modifier.focusProperties {
                        left = categoryFocusRequester
                        if (addons.isEmpty()) down = FocusRequester.Cancel
                    },
                    onClick = onAddAddon,
                )
                SettingsButton(
                    label = "Pair via Phone (QR)",
                    accentColor = NexTVTextPrimary,
                    enabled = !isRefreshingAddons,
                    modifier = Modifier.focusProperties {
                        if (addons.isEmpty()) down = FocusRequester.Cancel
                    },
                    onClick = onPairAddons,
                )
                SettingsButton(
                    label = if (isRefreshingAddons) "Refreshing..." else "Refresh All",
                    accentColor = if (addons.isNotEmpty()) NexTVConnectedGreen else NexTVTextMuted,
                    enabled = addons.isNotEmpty() && !isRefreshingAddons,
                    modifier = Modifier.focusProperties {
                        if (addons.isEmpty()) down = FocusRequester.Cancel
                    },
                    onClick = onRefreshManifests,
                )
                if (addonRefreshState is AddonRefreshState.Done) {
                    val statusSummary = if (addonRefreshState.failedCount == 0) {
                        "${addonRefreshState.updatedCount} synced"
                    } else {
                        "${addonRefreshState.updatedCount} ok • ${addonRefreshState.failedCount} failed"
                    }
                    Text(
                        text = statusSummary,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (addonRefreshState.failedCount == 0) NexTVConnectedGreen else NexTVAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                }
            }
        }
        if (addons.isEmpty()) {
            item {
                InfoBlock(
                    label = "BYO Stremio Add-ons",
                    value = "No add-ons saved yet. Click Pair via Phone (QR) to manage add-ons from your phone browser or add a manifest URL manually.",
                    accentColor = NexTVTextSecondary,
                )
            }
        } else {
            itemsIndexed(addons, key = { _, addon -> addon.id }) { index, addon ->
                val resources = addonResources[addon.id].orEmpty()
                val displayHost = SecretMasker.maskUrlForDisplay(addon.manifestUrl)
                val isBusy = addon.id in busyAddonIds
                val errorNote = addonErrors[addon.id]
                val isPending = addon.version.isBlank() || addon.version.equals("pending", ignoreCase = true)
                val canMoveUp = index > 0
                val canMoveDown = index < addons.lastIndex

                val (healthText, healthColor) = when {
                    isBusy -> "Checking..." to NexTVAmber
                    errorNote != null -> "Error" to NexTVLiveRed
                    isPending -> "Pending" to NexTVAmber
                    else -> "Verified" to NexTVConnectedGreen
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(NexTVBackground)
                        .border(
                            width = 1.dp,
                            color = if (addon.isEnabled) NexTVBorder else NexTVBorder.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(NexTVAmber.copy(alpha = 0.16f))
                                .border(1.dp, NexTVAmber.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "#${index + 1}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = NexTVAmber,
                            )
                        }
                        Text(
                            text = addon.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (addon.isEnabled) NexTVTextPrimary else NexTVTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(NexTVSurfaceElevated)
                                .border(1.dp, NexTVBorder, RoundedCornerShape(999.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = if (isPending) "pending" else "v${addon.version}",
                                style = MaterialTheme.typography.labelSmall,
                                color = NexTVTextSecondary,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(healthColor.copy(alpha = 0.14f))
                                .border(1.dp, healthColor.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(healthColor),
                            )
                            Text(
                                text = healthText,
                                style = MaterialTheme.typography.labelSmall,
                                color = healthColor,
                            )
                        }
                    }

                    Text(
                        text = displayHost,
                        style = MaterialTheme.typography.labelMedium,
                        color = NexTVTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    val desc = addon.description?.trim().orEmpty()
                    if (desc.isNotEmpty() && !desc.contains("pending manifest refresh", ignoreCase = true)) {
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = NexTVTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (!errorNote.isNullOrBlank()) {
                        Text(
                            text = errorNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = NexTVLiveRed,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (resources.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            resources.forEach { resource ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(NexTVSurfaceElevated)
                                        .border(1.dp, NexTVBorder, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = resource,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NexTVAmber,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SettingsButton(
                            label = "Up",
                            accentColor = if (canMoveUp) NexTVTextPrimary else NexTVTextMuted,
                            enabled = canMoveUp,
                            modifier = if (canMoveUp) {
                                Modifier.focusProperties { left = categoryFocusRequester }
                            } else {
                                Modifier
                            },
                            onClick = { onMoveAddonUp(addon.id) },
                        )
                        SettingsButton(
                            label = "Down",
                            accentColor = if (canMoveDown) NexTVTextPrimary else NexTVTextMuted,
                            enabled = canMoveDown,
                            modifier = if (!canMoveUp && canMoveDown) {
                                Modifier.focusProperties { left = categoryFocusRequester }
                            } else {
                                Modifier
                            },
                            onClick = { onMoveAddonDown(addon.id) },
                        )
                        SettingsButton(
                            label = if (isBusy) "Testing..." else "Test",
                            accentColor = NexTVAmber,
                            enabled = !isBusy,
                            modifier = if (!canMoveUp && !canMoveDown) {
                                Modifier.focusProperties { left = categoryFocusRequester }
                            } else {
                                Modifier
                            },
                            onClick = { onRefreshSingleAddon(addon.id) },
                        )
                        SettingsButton(
                            label = if (addon.isEnabled) "Enabled" else "Disabled",
                            accentColor = if (addon.isEnabled) NexTVConnectedGreen else NexTVTextSecondary,
                            onClick = { onToggleAddon(addon.id, !addon.isEnabled) },
                        )
                        SettingsButton(
                            label = "Remove",
                            accentColor = NexTVLiveRed,
                            onClick = { onRemoveAddon(addon.id, addon.manifestUrl) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlaybackSettingsPane(
    prefs: PlaybackPrefs,
    categoryFocusRequester: FocusRequester,
    entryFocusRequester: FocusRequester,
    onFormatSelected: (LiveStreamFormat) -> Unit,
    onAutoReconnectChanged: (Boolean) -> Unit,
    onSubtitleScaleSelected: (SubtitleScale) -> Unit,
    onSkipIntroModeSelected: (SkipIntroMode) -> Unit,
    onAutoPlayNextModeSelected: (AutoPlayNextMode) -> Unit,
    onSmartPlayEnabledChanged: (Boolean) -> Unit,
    onPreferredQualitySelected: (SmartQualityPref) -> Unit,
    onMaxFileSizeGbSelected: (Int) -> Unit,
    onExcludeCamRipsChanged: (Boolean) -> Unit,
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Text(
                text = "Playback Preferences",
                style = MaterialTheme.typography.titleLarge,
                color = NexTVTextPrimary,
            )
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Live IPTV Stream Format",
                    style = MaterialTheme.typography.titleSmall,
                    color = NexTVTextSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChoiceChip(
                        label = "MPEG-TS",
                        selected = prefs.liveStreamFormat == LiveStreamFormat.TS,
                        modifier = Modifier
                            .focusRequester(entryFocusRequester)
                            .focusProperties { left = categoryFocusRequester },
                        onClick = { onFormatSelected(LiveStreamFormat.TS) },
                    )
                    ChoiceChip(
                        label = "HLS",
                        selected = prefs.liveStreamFormat == LiveStreamFormat.HLS,
                        onClick = { onFormatSelected(LiveStreamFormat.HLS) },
                    )
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Auto-Reconnect Live Streams",
                    style = MaterialTheme.typography.titleSmall,
                    color = NexTVTextSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChoiceChip(
                        label = "On",
                        selected = prefs.autoReconnectLive,
                        modifier = Modifier.focusProperties { left = categoryFocusRequester },
                        onClick = { onAutoReconnectChanged(true) },
                    )
                    ChoiceChip(
                        label = "Off",
                        selected = !prefs.autoReconnectLive,
                        onClick = { onAutoReconnectChanged(false) },
                    )
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Subtitle Size",
                    style = MaterialTheme.typography.titleSmall,
                    color = NexTVTextSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChoiceChip(
                        label = "Small",
                        selected = prefs.subtitleScale == SubtitleScale.SMALL,
                        modifier = Modifier.focusProperties { left = categoryFocusRequester },
                        onClick = { onSubtitleScaleSelected(SubtitleScale.SMALL) },
                    )
                    ChoiceChip(
                        label = "Medium",
                        selected = prefs.subtitleScale == SubtitleScale.MEDIUM,
                        onClick = { onSubtitleScaleSelected(SubtitleScale.MEDIUM) },
                    )
                    ChoiceChip(
                        label = "Large",
                        selected = prefs.subtitleScale == SubtitleScale.LARGE,
                        onClick = { onSubtitleScaleSelected(SubtitleScale.LARGE) },
                    )
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Skip Intro / Recap",
                    style = MaterialTheme.typography.titleSmall,
                    color = NexTVTextSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChoiceChip(
                        label = "Skip Button",
                        selected = prefs.skipIntroMode == SkipIntroMode.BUTTON,
                        modifier = Modifier.focusProperties { left = categoryFocusRequester },
                        onClick = { onSkipIntroModeSelected(SkipIntroMode.BUTTON) },
                    )
                    ChoiceChip(
                        label = "Auto-Skip",
                        selected = prefs.skipIntroMode == SkipIntroMode.AUTO_SKIP,
                        onClick = { onSkipIntroModeSelected(SkipIntroMode.AUTO_SKIP) },
                    )
                    ChoiceChip(
                        label = "Off",
                        selected = prefs.skipIntroMode == SkipIntroMode.OFF,
                        onClick = { onSkipIntroModeSelected(SkipIntroMode.OFF) },
                    )
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Auto-Play Next Episode",
                    style = MaterialTheme.typography.titleSmall,
                    color = NexTVTextSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChoiceChip(
                        label = "Auto Countdown",
                        selected = prefs.autoPlayNextMode == AutoPlayNextMode.AUTO_COUNTDOWN,
                        modifier = Modifier.focusProperties { left = categoryFocusRequester },
                        onClick = { onAutoPlayNextModeSelected(AutoPlayNextMode.AUTO_COUNTDOWN) },
                    )
                    ChoiceChip(
                        label = "Popup Only",
                        selected = prefs.autoPlayNextMode == AutoPlayNextMode.POPUP_ONLY,
                        onClick = { onAutoPlayNextModeSelected(AutoPlayNextMode.POPUP_ONLY) },
                    )
                    ChoiceChip(
                        label = "Off",
                        selected = prefs.autoPlayNextMode == AutoPlayNextMode.OFF,
                        onClick = { onAutoPlayNextModeSelected(AutoPlayNextMode.OFF) },
                    )
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Smart 1-Click Play",
                    style = MaterialTheme.typography.titleSmall,
                    color = NexTVTextSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChoiceChip(
                        label = "On",
                        selected = prefs.smartPlayEnabled,
                        modifier = Modifier.focusProperties { left = categoryFocusRequester },
                        onClick = { onSmartPlayEnabledChanged(true) },
                    )
                    ChoiceChip(
                        label = "Off",
                        selected = !prefs.smartPlayEnabled,
                        onClick = { onSmartPlayEnabledChanged(false) },
                    )
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Preferred Stream Quality",
                    style = MaterialTheme.typography.titleSmall,
                    color = NexTVTextSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChoiceChip(
                        label = "4K / HDR",
                        selected = prefs.preferredQuality == SmartQualityPref.UHD_4K_HDR,
                        modifier = Modifier.focusProperties { left = categoryFocusRequester },
                        onClick = { onPreferredQualitySelected(SmartQualityPref.UHD_4K_HDR) },
                    )
                    ChoiceChip(
                        label = "1080p",
                        selected = prefs.preferredQuality == SmartQualityPref.FHD_1080P,
                        onClick = { onPreferredQualitySelected(SmartQualityPref.FHD_1080P) },
                    )
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Max File Size Cap",
                    style = MaterialTheme.typography.titleSmall,
                    color = NexTVTextSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChoiceChip(
                        label = "15 GB",
                        selected = prefs.maxFileSizeGb == 15,
                        modifier = Modifier.focusProperties { left = categoryFocusRequester },
                        onClick = { onMaxFileSizeGbSelected(15) },
                    )
                    ChoiceChip(
                        label = "25 GB",
                        selected = prefs.maxFileSizeGb == 25,
                        onClick = { onMaxFileSizeGbSelected(25) },
                    )
                    ChoiceChip(
                        label = "50 GB",
                        selected = prefs.maxFileSizeGb == 50,
                        onClick = { onMaxFileSizeGbSelected(50) },
                    )
                    ChoiceChip(
                        label = "Unlimited",
                        selected = prefs.maxFileSizeGb == 0,
                        onClick = { onMaxFileSizeGbSelected(0) },
                    )
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Exclude CAM / TS Rips",
                    style = MaterialTheme.typography.titleSmall,
                    color = NexTVTextSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChoiceChip(
                        label = "On",
                        selected = prefs.excludeCamRips,
                        modifier = Modifier.focusProperties { left = categoryFocusRequester },
                        onClick = { onExcludeCamRipsChanged(true) },
                    )
                    ChoiceChip(
                        label = "Off",
                        selected = !prefs.excludeCamRips,
                        onClick = { onExcludeCamRipsChanged(false) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun InfoBlock(
    label: String,
    value: String,
    accentColor: Color,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(NexTVBackground)
            .border(1.dp, NexTVBorder, RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = accentColor,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = NexTVTextPrimary,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SettingsButton(
    label: String,
    accentColor: Color,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(38.dp),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0x14FFFFFF),
            contentColor = Color(0xFFF2F4F7),
            focusedContainerColor = Color.White,
            focusedContentColor = Color(0xFF08090C),
            disabledContainerColor = Color(0x0AFFFFFF),
            disabledContentColor = NexTVTextMuted,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, if (enabled) Color(0x26FFFFFF) else Color(0x12FFFFFF)),
                shape = shape,
            ),
            focusedBorder = Border(border = BorderStroke(2.dp, Color.White), shape = shape),
        ),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(38.dp),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color(0x29FFFFFF) else Color(0x14FFFFFF),
            contentColor = if (selected) Color.White else NexTVTextSecondary,
            focusedContainerColor = Color.White,
            focusedContentColor = Color(0xFF08090C),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, if (selected) Color(0x66FFFFFF) else Color(0x1FFFFFFF)),
                shape = shape,
            ),
            focusedBorder = Border(border = BorderStroke(2.dp, Color.White), shape = shape),
        ),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
    }
}

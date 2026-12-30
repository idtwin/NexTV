package com.nextv.feature.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.core.crypto.AutoPlayNextMode
import com.nextv.core.crypto.IptvMode
import com.nextv.core.crypto.IptvProfileSecret
import com.nextv.core.crypto.LiveGuideLayout
import com.nextv.core.crypto.LiveStreamFormat
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.SecretMasker
import com.nextv.core.crypto.SkipIntroMode
import com.nextv.core.crypto.SmartQualityPref
import com.nextv.core.crypto.SubtitleColorPreset
import com.nextv.core.crypto.SubtitleEdgeStyle
import com.nextv.core.crypto.SubtitleScale
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VaultSecrets
import com.nextv.core.crypto.VideoAspectRatioMode
import com.nextv.core.crypto.VodBrowseRowsConfig
import com.nextv.core.network.SafeNetworkError
import com.nextv.core.pairing.LocalPairingServer
import com.nextv.core.pairing.PairingFocusSection
import com.nextv.core.pairing.PairingServerState
import com.nextv.core.update.AppUpdateManager
import com.nextv.core.update.AppUpdateState
import com.nextv.data.addons.AddonRepository
import com.nextv.data.db.dao.AddonDao
import com.nextv.data.db.dao.CategoryDao
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.dao.VodFavoriteDao
import com.nextv.data.db.dao.WatchProgressDao
import com.nextv.data.db.dao.WatchedItemDao
import com.nextv.data.db.entity.AddonEntity
import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.debrid.RealDebridAccountManager
import com.nextv.data.debrid.RealDebridAccountState
import com.nextv.data.iptv.IptvSyncManager
import com.nextv.data.iptv.IptvSyncProgress
import com.nextv.data.iptv.IptvSyncState
import com.nextv.data.metadata.TmdbApiClient
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import javax.inject.Inject

sealed interface TmdbVerifyState {
    data object Idle : TmdbVerifyState
    data object Checking : TmdbVerifyState
    data object Valid : TmdbVerifyState
    data class Error(val message: String) : TmdbVerifyState
}

sealed interface AddonRefreshState {
    data object Idle : AddonRefreshState
    data object Refreshing : AddonRefreshState
    data class Done(
        val updatedCount: Int,
        val failedCount: Int,
        val note: String? = null,
    ) : AddonRefreshState
}

data class IptvProfileUiItem(
    val profile: IptvProfileSecret,
    val sourceId: Long?,
    val channelCount: Int,
    val status: String,
    val lastSyncedEpoch: Long?,
    val isActive: Boolean,
    val isSyncing: Boolean,
)

data class EpgEditorUiState(
    val profileId: String? = null,
    val selectedCategoryId: Long? = null,
    val categories: List<CategoryEntity> = emptyList(),
    val categoryChannelCounts: Map<Long, Int> = emptyMap(),
    val channels: List<ChannelEntity> = emptyList(),
)

private data class EditorQueryResult(
    val profileId: String? = null,
    val selectedCategoryId: Long? = null,
    val categories: List<CategoryEntity> = emptyList(),
    val categoryChannelCounts: Map<Long, Int> = emptyMap(),
    val channels: List<ChannelEntity> = emptyList(),
)

private data class IptvSyncSummary(
    val syncState: IptvSyncState = IptvSyncState.Idle,
    val syncProgress: IptvSyncProgress? = null,
    val syncingProfileId: String? = null,
    val channelCount: Int = 0,
    val programCount: Int = 0,
    val lastSyncedEpoch: Long? = null,
    val sourceStatus: String? = null,
    val sources: List<com.nextv.data.db.entity.IptvSourceEntity> = emptyList(),
    val sourceChannelCounts: Map<Long, Int> = emptyMap(),
    val hiddenChannels: List<ChannelEntity> = emptyList(),
    val editorData: EditorQueryResult = EditorQueryResult(),
)

private data class AddonHealthSummary(
    val errors: Map<String, String> = emptyMap(),
    val busyIds: Set<String> = emptySet(),
)

private data class MaintenanceSummary(
    val cacheSizeBytes: Long = 0L,
    val statusMessage: String? = null,
)

private data class BackendStatusSummary(
    val iptv: IptvSyncSummary = IptvSyncSummary(),
    val realDebridState: RealDebridAccountState = RealDebridAccountState.NotConfigured,
    val tmdbVerifyState: TmdbVerifyState = TmdbVerifyState.Idle,
    val addonRefreshState: AddonRefreshState = AddonRefreshState.Idle,
    val addonHealth: AddonHealthSummary = AddonHealthSummary(),
    val editorSelection: Pair<String?, Long?> = null to null,
    val favoriteCount: Int = 0,
    val watchedCount: Int = 0,
    val maintenance: MaintenanceSummary = MaintenanceSummary(),
)

data class SettingsUiState(
    val secrets: VaultSecrets = VaultSecrets(),
    val playbackPrefs: PlaybackPrefs = PlaybackPrefs(),
    val addons: List<AddonEntity> = emptyList(),
    val addonResources: Map<String, List<String>> = emptyMap(),
    val addonErrors: Map<String, String> = emptyMap(),
    val busyAddonIds: Set<String> = emptySet(),
    val pairingState: PairingServerState = PairingServerState.Idle,
    val iptvSyncState: IptvSyncState = IptvSyncState.Idle,
    val iptvSyncProgress: IptvSyncProgress? = null,
    val iptvProfiles: List<IptvProfileUiItem> = emptyList(),
    val activeIptvProfileId: String? = null,
    val syncedChannelCount: Int = 0,
    val syncedProgramCount: Int = 0,
    val lastSyncedEpoch: Long? = null,
    val iptvSourceStatus: String? = null,
    val hiddenChannels: List<ChannelEntity> = emptyList(),
    val editorState: EpgEditorUiState = EpgEditorUiState(),
    val realDebridState: RealDebridAccountState = RealDebridAccountState.NotConfigured,
    val tmdbVerifyState: TmdbVerifyState = TmdbVerifyState.Idle,
    val addonRefreshState: AddonRefreshState = AddonRefreshState.Idle,
    val appVersionLabel: String = "0.1.0",
    val storageSummary: String = "",
    val maintenanceStatus: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val vaultRepository: VaultRepository,
    private val addonDao: AddonDao,
    private val localPairingServer: LocalPairingServer,
    private val iptvSyncManager: IptvSyncManager,
    private val realDebridAccountManager: RealDebridAccountManager,
    private val tmdbApiClient: TmdbApiClient,
    private val addonRepository: AddonRepository,
    iptvSourceDao: IptvSourceDao,
    private val categoryDao: CategoryDao,
    private val channelDao: ChannelDao,
    epgProgramDao: EpgProgramDao,
    private val watchProgressDao: WatchProgressDao,
    vodFavoriteDao: VodFavoriteDao,
    watchedItemDao: WatchedItemDao,
    private val appUpdateManager: AppUpdateManager,
) : ViewModel() {

    val updateState: StateFlow<AppUpdateState> = appUpdateManager.state
    val isUpdaterConfigured: Boolean
        get() = appUpdateManager.isConfigured

    fun checkForUpdates() {
        viewModelScope.launch {
            appUpdateManager.checkForUpdates(force = true)
        }
    }

    fun openUpdateDialog() {
        appUpdateManager.openPromptDialog()
    }

    private val _tmdbVerifyState = MutableStateFlow<TmdbVerifyState>(TmdbVerifyState.Idle)
    private val _addonRefreshState = MutableStateFlow<AddonRefreshState>(AddonRefreshState.Idle)
    private val _addonHealthState = MutableStateFlow(AddonHealthSummary())
    private val _editorSelection = MutableStateFlow<Pair<String?, Long?>>(null to null)
    private val _maintenanceState = MutableStateFlow(MaintenanceSummary())
    private val appVersionLabel: String = readAppVersionName(appContext)

    init {
        refreshStorageMetrics()
        viewModelScope.launch {
            var prevWasReceived = false
            localPairingServer.state.collect { state ->
                val isReceived = state is PairingServerState.Received
                if (isReceived && !prevWasReceived) {
                    val hasPending = addonDao.getAllOnce().any {
                        it.version.equals("pending", ignoreCase = true)
                    }
                    if (hasPending) {
                        refreshAddonManifests()
                    }
                }
                prevWasReceived = isReceived
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val editorDataFlow = combine(
        iptvSourceDao.getAll(),
        categoryDao.getAll(),
        vaultRepository.secrets.map { it.effectiveIptvProfiles() to it.activeIptvProfileId }.distinctUntilChanged(),
        _editorSelection,
    ) { sources, allCategories, (profiles, activeProfileId), selection ->
        val sourcesByPid = sources.associateBy { it.profileId }
        val resolvedEditorPid = selection.first?.takeIf { id -> profiles.any { it.id == id } }
            ?: activeProfileId?.takeIf { id -> profiles.any { it.id == id } }
            ?: profiles.firstOrNull()?.id
        val editorSourceId = resolvedEditorPid?.let { sourcesByPid[it]?.id }
        val editorCategories = if (editorSourceId != null) {
            allCategories.filter { it.sourceId == editorSourceId }
        } else {
            emptyList()
        }
        val validCatId = selection.second?.takeIf { cid -> editorCategories.any { it.id == cid } }
        Triple(resolvedEditorPid to editorSourceId, validCatId, editorCategories)
    }.flatMapLatest { (pidAndSource, validCatId, editorCategories) ->
        val (resolvedEditorPid, editorSourceId) = pidAndSource
        if (editorSourceId == null) {
            flowOf(EditorQueryResult(profileId = resolvedEditorPid))
        } else {
            combine(
                channelDao.observeCategoryCountsBySource(editorSourceId),
                channelDao.observeBySourceFilteredCapped(
                    sourceId = editorSourceId,
                    categoryId = validCatId,
                    limit = EDITOR_CHANNELS_CAP,
                ),
            ) { counts, channels ->
                EditorQueryResult(
                    profileId = resolvedEditorPid,
                    selectedCategoryId = validCatId,
                    categories = editorCategories,
                    categoryChannelCounts = counts.associate { it.categoryId to it.channelCount },
                    channels = channels,
                )
            }
        }
    }

    private val iptvCatalogFlow = combine(
        iptvSourceDao.getAll(),
        channelDao.countAll(),
        channelDao.observeSourceChannelCounts(),
        channelDao.getHiddenChannels(),
        editorDataFlow,
    ) { sources, visibleCount, sourceCounts, hiddenChannels, editorData ->
        IptvSyncSummary(
            channelCount = visibleCount,
            sources = sources,
            sourceChannelCounts = sourceCounts.associate { it.sourceId to it.channelCount },
            hiddenChannels = hiddenChannels,
            editorData = editorData,
        )
    }

    private val iptvSummaryFlow = combine(
        iptvSyncManager.syncState,
        iptvSyncManager.syncProgress,
        iptvSyncManager.syncingProfileId,
        epgProgramDao.observeCount(),
        iptvCatalogFlow,
    ) { syncState, syncProgress, syncingProfileId, programCount, catalog ->
        val primarySource = catalog.sources.firstOrNull()
        catalog.copy(
            syncState = syncState,
            syncProgress = syncProgress,
            syncingProfileId = syncingProfileId,
            programCount = programCount,
            lastSyncedEpoch = catalog.sources.mapNotNull { it.lastSyncedEpoch }.maxOrNull() ?: primarySource?.lastSyncedEpoch,
            sourceStatus = primarySource?.status,
        )
    }

    private val maintenanceStatsFlow = combine(
        vodFavoriteDao.getAll(),
        watchedItemDao.observeAllKeys(),
        _maintenanceState,
    ) { favorites, watchedKeys, maintenance ->
        Triple(favorites.size, watchedKeys.size, maintenance)
    }

    private val backendStatusFlow = combine(
        iptvSummaryFlow,
        realDebridAccountManager.accountState,
        _tmdbVerifyState,
        _addonRefreshState,
        combine(
            _addonHealthState,
            _editorSelection,
            maintenanceStatsFlow,
        ) { health, editor, stats ->
            Triple(health, editor, stats)
        },
    ) { iptvSummary, rdState, tmdbState, addonState, (addonHealth, editorSelection, stats) ->
        BackendStatusSummary(
            iptv = iptvSummary,
            realDebridState = rdState,
            tmdbVerifyState = tmdbState,
            addonRefreshState = addonState,
            addonHealth = addonHealth,
            editorSelection = editorSelection,
            favoriteCount = stats.first,
            watchedCount = stats.second,
            maintenance = stats.third,
        )
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        vaultRepository.secrets,
        vaultRepository.playbackPrefs,
        addonDao.getAll(),
        localPairingServer.state,
        backendStatusFlow,
    ) { secrets, prefs, addons, pairingState, backend ->
        val resourcesById = addons.associate { addon ->
            addon.id to addonRepository.parseResources(addon.resourcesJson)
        }
        val profiles = secrets.effectiveIptvProfiles()
        val sourcesByPid = backend.iptv.sources.associateBy { it.profileId }
        val channelCountsBySource = backend.iptv.sourceChannelCounts

        val profileItems = profiles.map { profile ->
            val src = sourcesByPid[profile.id]
            IptvProfileUiItem(
                profile = profile,
                sourceId = src?.id,
                channelCount = src?.let { channelCountsBySource[it.id] ?: 0 } ?: 0,
                status = src?.status ?: IptvSyncManager.STATUS_READY_TO_SYNC,
                lastSyncedEpoch = src?.lastSyncedEpoch,
                isActive = secrets.activeIptvProfileId == profile.id,
                isSyncing = backend.iptv.syncingProfileId == profile.id,
            )
        }

        val editorData = backend.iptv.editorData

        SettingsUiState(
            secrets = secrets,
            playbackPrefs = prefs,
            addons = addons,
            addonResources = resourcesById,
            addonErrors = backend.addonHealth.errors,
            busyAddonIds = backend.addonHealth.busyIds,
            pairingState = pairingState,
            iptvSyncState = backend.iptv.syncState,
            iptvSyncProgress = backend.iptv.syncProgress,
            iptvProfiles = profileItems,
            activeIptvProfileId = secrets.activeIptvProfileId,
            syncedChannelCount = backend.iptv.channelCount,
            syncedProgramCount = backend.iptv.programCount,
            lastSyncedEpoch = backend.iptv.lastSyncedEpoch,
            iptvSourceStatus = backend.iptv.sourceStatus,
            hiddenChannels = backend.iptv.hiddenChannels.sortedBy { it.effectiveName.lowercase() },
            editorState = EpgEditorUiState(
                profileId = editorData.profileId,
                selectedCategoryId = editorData.selectedCategoryId,
                categories = editorData.categories,
                categoryChannelCounts = editorData.categoryChannelCounts,
                channels = editorData.channels,
            ),
            realDebridState = backend.realDebridState,
            tmdbVerifyState = backend.tmdbVerifyState,
            addonRefreshState = backend.addonRefreshState,
            appVersionLabel = appVersionLabel,
            storageSummary = formatStorageSummary(
                bytes = backend.maintenance.cacheSizeBytes,
                favCount = backend.favoriteCount,
                watchedCount = backend.watchedCount,
            ),
            maintenanceStatus = backend.maintenance.statusMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SettingsUiState(),
    )

    fun startPairingSession(focusSection: PairingFocusSection = PairingFocusSection.ALL) {
        localPairingServer.start(viewModelScope, focusSection = focusSection)
    }

    fun stopPairingSession() {
        localPairingServer.stop()
    }

    fun syncIptvNow() {
        viewModelScope.launch {
            iptvSyncManager.syncAllEnabledProfiles()
        }
    }

    fun syncIptvProfile(profileId: String) {
        viewModelScope.launch {
            iptvSyncManager.syncProfile(profileId)
        }
    }

    fun setActiveIptvProfile(profileId: String?) {
        viewModelScope.launch {
            vaultRepository.setActiveIptvProfile(profileId)
        }
    }

    fun setIptvProfileEnabled(profileId: String, enabled: Boolean) {
        viewModelScope.launch {
            vaultRepository.setIptvProfileEnabled(profileId, enabled)
        }
    }

    fun deleteIptvProfile(profileId: String) {
        viewModelScope.launch {
            vaultRepository.deleteIptvProfile(profileId)
        }
    }

    fun saveIptvProfile(
        id: String?,
        name: String,
        mode: IptvMode,
        serverUrl: String,
        username: String,
        password: String,
        m3uUrl: String,
        xmltvUrl: String,
    ) {
        viewModelScope.launch {
            vaultRepository.upsertIptvProfile(
                IptvProfileSecret(
                    id = id.orEmpty(),
                    name = name,
                    mode = mode,
                    serverUrl = serverUrl,
                    username = username,
                    password = password,
                    m3uUrl = m3uUrl,
                    xmltvUrl = xmltvUrl,
                ),
                preserveBlankSecrets = true,
            )
        }
    }

    fun selectEditorProfile(profileId: String) {
        _editorSelection.value = profileId to null
    }

    fun selectEditorCategory(categoryId: Long?) {
        _editorSelection.value = _editorSelection.value.first to categoryId
    }

    fun adjustProfileEpgOffset(profileId: String, deltaMinutes: Int) {
        viewModelScope.launch {
            val current = vaultRepository.currentSecrets().effectiveIptvProfiles()
                .firstOrNull { it.id == profileId } ?: return@launch
            val next = (current.epgTimeOffsetMinutes + deltaMinutes).coerceIn(
                IptvProfileSecret.MIN_EPG_OFFSET_MINUTES,
                IptvProfileSecret.MAX_EPG_OFFSET_MINUTES,
            )
            vaultRepository.updateIptvProfileEpgOffset(profileId, next)
        }
    }

    fun resetProfileEpgOffset(profileId: String) {
        viewModelScope.launch {
            vaultRepository.updateIptvProfileEpgOffset(profileId, 0)
        }
    }

    fun toggleCategoryHidden(categoryId: Long, isHidden: Boolean) {
        viewModelScope.launch {
            categoryDao.setHidden(categoryId, isHidden)
        }
    }

    fun toggleChannelHidden(channelId: Long, isHidden: Boolean) {
        viewModelScope.launch {
            channelDao.setHidden(channelId, isHidden)
        }
    }

    fun restoreHiddenChannel(channelId: Long) {
        viewModelScope.launch {
            channelDao.setHidden(channelId, false)
        }
    }

    fun restoreAllHiddenChannels() {
        viewModelScope.launch {
            channelDao.restoreAllHidden()
        }
    }

    fun setLiveGuideLayout(layout: LiveGuideLayout) {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(liveGuideLayout = layout) }
        }
    }

    fun setAutoEpgFallbackEnabled(enabled: Boolean) {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(autoEpgFallbackEnabled = enabled) }
        }
    }

    fun setCustomBackupEpgUrls(urls: List<String>) {
        val clean = urls
            .map { it.trim() }
            .filter {
                it.startsWith("http://", ignoreCase = true) ||
                    it.startsWith("https://", ignoreCase = true)
            }
            .distinct()
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(customBackupEpgUrls = clean) }
        }
    }

    fun saveChannelEdit(
        channelId: Long,
        customName: String?,
        customNumber: Int?,
        customEpgChannelId: String?,
        isHidden: Boolean,
    ) {
        viewModelScope.launch {
            channelDao.updateEdits(
                channelId = channelId,
                customName = customName?.trim()?.takeIf { it.isNotEmpty() },
                customNumber = customNumber,
                customEpgChannelId = customEpgChannelId?.trim()?.takeIf { it.isNotEmpty() },
                isHidden = isHidden,
            )
        }
    }

    fun testRealDebridConnection() {
        viewModelScope.launch {
            realDebridAccountManager.refreshStatus()
        }
    }

    fun verifyTmdbKey() {
        viewModelScope.launch {
            val key = vaultRepository.currentSecrets().tmdbApiKey.trim()
            if (key.isEmpty()) {
                _tmdbVerifyState.value = TmdbVerifyState.Error("TMDB API key is not configured.")
                return@launch
            }
            _tmdbVerifyState.value = TmdbVerifyState.Checking
            _tmdbVerifyState.value = try {
                tmdbApiClient.verifyKey(key)
                TmdbVerifyState.Valid
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                TmdbVerifyState.Error(SafeNetworkError.summarize(t))
            }
        }
    }

    fun refreshAddonManifests() {
        viewModelScope.launch {
            _addonRefreshState.value = AddonRefreshState.Refreshing
            val summary = addonRepository.refreshAllManifests()
            val nextErrors = summary.items
                .filter { !it.succeeded }
                .associate { it.addonId to (it.errorMessage ?: "Manifest check failed.") }
            _addonHealthState.value = _addonHealthState.value.copy(errors = nextErrors)
            val firstNote = summary.items.firstOrNull { !it.succeeded }?.errorMessage
            _addonRefreshState.value = AddonRefreshState.Done(
                updatedCount = summary.updatedCount,
                failedCount = summary.failedCount,
                note = firstNote,
            )
        }
    }

    fun refreshSingleAddon(addonId: String) {
        viewModelScope.launch {
            val prev = _addonHealthState.value
            _addonHealthState.value = prev.copy(busyIds = prev.busyIds + addonId)
            val item = addonRepository.refreshManifestById(addonId)
            val latest = _addonHealthState.value
            val nextErrors = latest.errors.toMutableMap()
            if (item != null && item.succeeded) {
                nextErrors.remove(addonId)
            } else if (item != null) {
                nextErrors[addonId] = item.errorMessage ?: "Manifest check failed."
            }
            _addonHealthState.value = latest.copy(
                busyIds = latest.busyIds - addonId,
                errors = nextErrors,
            )
        }
    }

    fun moveAddonUp(addonId: String) {
        viewModelScope.launch {
            vaultRepository.moveAddon(addonId, -1)
        }
    }

    fun moveAddonDown(addonId: String) {
        viewModelScope.launch {
            vaultRepository.moveAddon(addonId, 1)
        }
    }

    fun saveXtream(serverUrl: String, username: String, password: String) {
        viewModelScope.launch {
            vaultRepository.updateXtreamSource(
                serverUrl = serverUrl,
                username = username,
                password = password,
            )
        }
    }

    fun saveM3u(m3uUrl: String, xmltvUrl: String) {
        viewModelScope.launch {
            vaultRepository.updateM3uSource(
                m3uUrl = m3uUrl,
                xmltvUrl = xmltvUrl,
            )
        }
    }

    fun clearIptvConfig() {
        viewModelScope.launch {
            vaultRepository.clearIptvConfig()
            iptvSyncManager.clearEpgAndReset()
        }
    }

    fun saveRealDebridToken(token: String) {
        viewModelScope.launch {
            vaultRepository.updateRealDebridToken(token)
            realDebridAccountManager.refreshStatus()
        }
    }

    fun clearRealDebridToken() {
        viewModelScope.launch {
            vaultRepository.clearRealDebridToken()
            realDebridAccountManager.markNotConfigured()
        }
    }

    fun saveTmdbApiKey(apiKey: String) {
        viewModelScope.launch {
            _tmdbVerifyState.value = TmdbVerifyState.Idle
            vaultRepository.updateTmdbApiKey(apiKey)
        }
    }

    fun clearTmdbApiKey() {
        viewModelScope.launch {
            _tmdbVerifyState.value = TmdbVerifyState.Idle
            vaultRepository.clearTmdbApiKey()
        }
    }

    fun addAddon(rawUrl: String) {
        viewModelScope.launch {
            val parsed = SecretMasker.parseAddonUrls(rawUrl)
            if (parsed.isEmpty()) return@launch
            parsed.forEach { url ->
                vaultRepository.addAddonManifestUrl(url)
            }
            _addonRefreshState.value = AddonRefreshState.Refreshing
            val summary = addonRepository.refreshManifestsForUrls(parsed)
            val nextErrors = _addonHealthState.value.errors.toMutableMap()
            summary.items.forEach { item ->
                if (item.succeeded) {
                    nextErrors.remove(item.addonId)
                } else {
                    nextErrors[item.addonId] = item.errorMessage ?: "Manifest check failed."
                }
            }
            _addonHealthState.value = _addonHealthState.value.copy(errors = nextErrors)
            val firstNote = summary.items.firstOrNull { !it.succeeded }?.errorMessage
            _addonRefreshState.value = AddonRefreshState.Done(
                updatedCount = summary.updatedCount,
                failedCount = summary.failedCount,
                note = firstNote,
            )
        }
    }

    fun toggleAddon(addonId: String, enabled: Boolean) {
        viewModelScope.launch {
            vaultRepository.setAddonEnabled(addonId, enabled)
        }
    }

    fun removeAddon(addonId: String, manifestUrl: String) {
        viewModelScope.launch {
            vaultRepository.removeAddon(addonId, manifestUrl)
        }
    }

    fun setLiveStreamFormat(format: LiveStreamFormat) {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(liveStreamFormat = format) }
        }
    }

    fun setAutoReconnect(enabled: Boolean) {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(autoReconnectLive = enabled) }
        }
    }

    fun setSubtitleScale(scale: SubtitleScale) {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(subtitleScale = scale) }
        }
    }

    fun setSkipIntroMode(mode: SkipIntroMode) {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(skipIntroMode = mode) }
        }
    }

    fun setAutoPlayNextMode(mode: AutoPlayNextMode) {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(autoPlayNextMode = mode) }
        }
    }

    fun setSmartPlayEnabled(enabled: Boolean) {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(smartPlayEnabled = enabled) }
        }
    }

    fun setPreferredQuality(pref: SmartQualityPref) {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(preferredQuality = pref) }
        }
    }

    fun setMaxFileSizeGb(capGb: Int) {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(maxFileSizeGb = capGb.coerceAtLeast(0)) }
        }
    }

    fun setExcludeCamRips(enabled: Boolean) {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(excludeCamRips = enabled) }
        }
    }

    fun setDefaultAspectRatio(mode: VideoAspectRatioMode) {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(defaultAspectRatio = mode) }
        }
    }

    fun updateVodBrowseRows(transform: (VodBrowseRowsConfig) -> VodBrowseRowsConfig) {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { prefs ->
                prefs.copy(vodBrowseRows = transform(prefs.vodBrowseRows))
            }
        }
    }

    fun resetVodBrowseRows() {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { prefs ->
                prefs.copy(vodBrowseRows = VodBrowseRowsConfig())
            }
        }
    }

    fun setSubtitleColor(preset: SubtitleColorPreset) {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(subtitleColor = preset) }
        }
    }

    fun setSubtitleEdgeStyle(style: SubtitleEdgeStyle) {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(subtitleEdgeStyle = style) }
        }
    }

    fun setSubtitleBackgroundOpacity(opacity: Int) {
        val clamped = opacity.coerceIn(0, 100)
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(subtitleBackgroundOpacity = clamped) }
        }
    }

    fun setSubtitleBottomPaddingFraction(fraction: Float) {
        val clamped = fraction.coerceIn(0.02f, 0.22f)
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(subtitleBottomPaddingFraction = clamped) }
        }
    }

    fun unpinLiveCategory(categoryName: String) {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { prefs ->
                prefs.copy(
                    pinnedLiveCategories = prefs.pinnedLiveCategories.filterNot {
                        it.equals(categoryName, ignoreCase = true)
                    },
                )
            }
        }
    }

    fun clearPinnedLiveCategories() {
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { it.copy(pinnedLiveCategories = emptyList()) }
        }
    }

    fun resetWatchProgress() {
        viewModelScope.launch {
            watchProgressDao.deleteAll()
            _maintenanceState.value = _maintenanceState.value.copy(
                statusMessage = "Watch progress cleared.",
            )
            refreshStorageMetrics()
        }
    }

    fun clearEpgCache() {
        viewModelScope.launch {
            iptvSyncManager.clearEpgAndReset()
            _maintenanceState.value = _maintenanceState.value.copy(
                statusMessage = "EPG cache cleared.",
            )
            refreshStorageMetrics()
        }
    }

    fun refreshStorageMetrics() {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                val cacheBytes = directorySizeBytes(appContext.cacheDir)
                val dbFile = appContext.getDatabasePath("nextv.db")
                val dbWal = File(dbFile.path + "-wal")
                val dbShm = File(dbFile.path + "-shm")
                cacheBytes + dbFile.length() + dbWal.length() + dbShm.length()
            }
            _maintenanceState.value = _maintenanceState.value.copy(cacheSizeBytes = bytes)
        }
    }

    private fun directorySizeBytes(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return dir.listFiles()?.sumOf { child -> directorySizeBytes(child) } ?: 0L
    }

    private fun formatStorageSummary(bytes: Long, favCount: Int, watchedCount: Int): String {
        val sizeText = when {
            bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
            bytes >= 1_024L -> "${bytes / 1_024L} KB"
            else -> "$bytes B"
        }
        return "$sizeText • $favCount favs • $watchedCount watched"
    }

    private fun readAppVersionName(context: Context): String =
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.versionName?.takeIf { it.isNotBlank() } ?: "0.1.0"
        }.getOrDefault("0.1.0")

    override fun onCleared() {
        localPairingServer.stop()
        super.onCleared()
    }

    private companion object {
        const val EDITOR_CHANNELS_CAP = 200
    }
}

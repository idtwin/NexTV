package com.nextv.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.core.crypto.LiveStreamFormat
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.SecretMasker
import com.nextv.core.crypto.SubtitleScale
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VaultSecrets
import com.nextv.core.network.SafeNetworkError
import com.nextv.core.pairing.LocalPairingServer
import com.nextv.core.pairing.PairingFocusSection
import com.nextv.core.pairing.PairingServerState
import com.nextv.data.addons.AddonRepository
import com.nextv.data.db.dao.AddonDao
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.entity.AddonEntity
import com.nextv.data.debrid.RealDebridAccountManager
import com.nextv.data.debrid.RealDebridAccountState
import com.nextv.data.iptv.IptvSyncManager
import com.nextv.data.iptv.IptvSyncState
import com.nextv.data.metadata.TmdbApiClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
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

private data class IptvSyncSummary(
    val syncState: IptvSyncState = IptvSyncState.Idle,
    val channelCount: Int = 0,
    val programCount: Int = 0,
    val lastSyncedEpoch: Long? = null,
    val sourceStatus: String? = null,
)

private data class AddonHealthSummary(
    val errors: Map<String, String> = emptyMap(),
    val busyIds: Set<String> = emptySet(),
)

private data class BackendStatusSummary(
    val iptv: IptvSyncSummary = IptvSyncSummary(),
    val realDebridState: RealDebridAccountState = RealDebridAccountState.NotConfigured,
    val tmdbVerifyState: TmdbVerifyState = TmdbVerifyState.Idle,
    val addonRefreshState: AddonRefreshState = AddonRefreshState.Idle,
    val addonHealth: AddonHealthSummary = AddonHealthSummary(),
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
    val syncedChannelCount: Int = 0,
    val syncedProgramCount: Int = 0,
    val lastSyncedEpoch: Long? = null,
    val iptvSourceStatus: String? = null,
    val realDebridState: RealDebridAccountState = RealDebridAccountState.NotConfigured,
    val tmdbVerifyState: TmdbVerifyState = TmdbVerifyState.Idle,
    val addonRefreshState: AddonRefreshState = AddonRefreshState.Idle,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val vaultRepository: VaultRepository,
    private val addonDao: AddonDao,
    private val localPairingServer: LocalPairingServer,
    private val iptvSyncManager: IptvSyncManager,
    private val realDebridAccountManager: RealDebridAccountManager,
    private val tmdbApiClient: TmdbApiClient,
    private val addonRepository: AddonRepository,
    iptvSourceDao: IptvSourceDao,
    channelDao: ChannelDao,
    epgProgramDao: EpgProgramDao,
) : ViewModel() {

    private val _tmdbVerifyState = MutableStateFlow<TmdbVerifyState>(TmdbVerifyState.Idle)
    private val _addonRefreshState = MutableStateFlow<AddonRefreshState>(AddonRefreshState.Idle)
    private val _addonHealthState = MutableStateFlow(AddonHealthSummary())

    init {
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

    private val iptvSummaryFlow = combine(
        iptvSyncManager.syncState,
        channelDao.countAll(),
        epgProgramDao.observeCount(),
        iptvSourceDao.observePrimary(),
    ) { syncState, channelCount, programCount, primarySource ->
        IptvSyncSummary(
            syncState = syncState,
            channelCount = channelCount,
            programCount = programCount,
            lastSyncedEpoch = primarySource?.lastSyncedEpoch,
            sourceStatus = primarySource?.status,
        )
    }

    private val backendStatusFlow = combine(
        iptvSummaryFlow,
        realDebridAccountManager.accountState,
        _tmdbVerifyState,
        _addonRefreshState,
        _addonHealthState,
    ) { iptvSummary, rdState, tmdbState, addonState, addonHealth ->
        BackendStatusSummary(
            iptv = iptvSummary,
            realDebridState = rdState,
            tmdbVerifyState = tmdbState,
            addonRefreshState = addonState,
            addonHealth = addonHealth,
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
        SettingsUiState(
            secrets = secrets,
            playbackPrefs = prefs,
            addons = addons,
            addonResources = resourcesById,
            addonErrors = backend.addonHealth.errors,
            busyAddonIds = backend.addonHealth.busyIds,
            pairingState = pairingState,
            iptvSyncState = backend.iptv.syncState,
            syncedChannelCount = backend.iptv.channelCount,
            syncedProgramCount = backend.iptv.programCount,
            lastSyncedEpoch = backend.iptv.lastSyncedEpoch,
            iptvSourceStatus = backend.iptv.sourceStatus,
            realDebridState = backend.realDebridState,
            tmdbVerifyState = backend.tmdbVerifyState,
            addonRefreshState = backend.addonRefreshState,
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
            iptvSyncManager.syncNow()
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

    override fun onCleared() {
        localPairingServer.stop()
        super.onCleared()
    }
}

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

private data class BackendStatusSummary(
    val iptv: IptvSyncSummary = IptvSyncSummary(),
    val realDebridState: RealDebridAccountState = RealDebridAccountState.NotConfigured,
    val tmdbVerifyState: TmdbVerifyState = TmdbVerifyState.Idle,
    val addonRefreshState: AddonRefreshState = AddonRefreshState.Idle,
)

data class SettingsUiState(
    val secrets: VaultSecrets = VaultSecrets(),
    val playbackPrefs: PlaybackPrefs = PlaybackPrefs(),
    val addons: List<AddonEntity> = emptyList(),
    val addonResources: Map<String, List<String>> = emptyMap(),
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
    ) { iptvSummary, rdState, tmdbState, addonState ->
        BackendStatusSummary(
            iptv = iptvSummary,
            realDebridState = rdState,
            tmdbVerifyState = tmdbState,
            addonRefreshState = addonState,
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

    fun startPairingSession() {
        localPairingServer.start(viewModelScope)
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
            val firstNote = summary.items.firstOrNull { !it.succeeded }?.errorMessage
            _addonRefreshState.value = AddonRefreshState.Done(
                updatedCount = summary.updatedCount,
                failedCount = summary.failedCount,
                note = firstNote,
            )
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
            val normalized = SecretMasker.normalizeAddonUrl(rawUrl)
            if (normalized.isEmpty()) return@launch
            vaultRepository.addAddonManifestUrl(normalized)
            val savedAddon = addonDao.getAllOnce().firstOrNull { it.manifestUrl == normalized }
                ?: return@launch
            _addonRefreshState.value = AddonRefreshState.Refreshing
            val result = addonRepository.refreshManifest(savedAddon)
            _addonRefreshState.value = AddonRefreshState.Done(
                updatedCount = if (result.succeeded) 1 else 0,
                failedCount = if (result.succeeded) 0 else 1,
                note = result.errorMessage,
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

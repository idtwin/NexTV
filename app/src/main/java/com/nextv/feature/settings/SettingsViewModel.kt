package com.nextv.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.core.crypto.LiveStreamFormat
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.SubtitleScale
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VaultSecrets
import com.nextv.core.pairing.LocalPairingServer
import com.nextv.core.pairing.PairingServerState
import com.nextv.data.db.dao.AddonDao
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.entity.AddonEntity
import com.nextv.data.iptv.IptvSyncManager
import com.nextv.data.iptv.IptvSyncState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private data class IptvSyncSummary(
    val syncState: IptvSyncState = IptvSyncState.Idle,
    val channelCount: Int = 0,
    val programCount: Int = 0,
    val lastSyncedEpoch: Long? = null,
    val sourceStatus: String? = null,
)

data class SettingsUiState(
    val secrets: VaultSecrets = VaultSecrets(),
    val playbackPrefs: PlaybackPrefs = PlaybackPrefs(),
    val addons: List<AddonEntity> = emptyList(),
    val pairingState: PairingServerState = PairingServerState.Idle,
    val iptvSyncState: IptvSyncState = IptvSyncState.Idle,
    val syncedChannelCount: Int = 0,
    val syncedProgramCount: Int = 0,
    val lastSyncedEpoch: Long? = null,
    val iptvSourceStatus: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val vaultRepository: VaultRepository,
    private val addonDao: AddonDao,
    private val localPairingServer: LocalPairingServer,
    private val iptvSyncManager: IptvSyncManager,
    iptvSourceDao: IptvSourceDao,
    channelDao: ChannelDao,
    epgProgramDao: EpgProgramDao,
) : ViewModel() {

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

    val uiState: StateFlow<SettingsUiState> = combine(
        vaultRepository.secrets,
        vaultRepository.playbackPrefs,
        addonDao.getAll(),
        localPairingServer.state,
        iptvSummaryFlow,
    ) { secrets, prefs, addons, pairingState, iptvSummary ->
        SettingsUiState(
            secrets = secrets,
            playbackPrefs = prefs,
            addons = addons,
            pairingState = pairingState,
            iptvSyncState = iptvSummary.syncState,
            syncedChannelCount = iptvSummary.channelCount,
            syncedProgramCount = iptvSummary.programCount,
            lastSyncedEpoch = iptvSummary.lastSyncedEpoch,
            iptvSourceStatus = iptvSummary.sourceStatus,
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
        }
    }

    fun clearRealDebridToken() {
        viewModelScope.launch {
            vaultRepository.clearRealDebridToken()
        }
    }

    fun saveTmdbApiKey(apiKey: String) {
        viewModelScope.launch {
            vaultRepository.updateTmdbApiKey(apiKey)
        }
    }

    fun clearTmdbApiKey() {
        viewModelScope.launch {
            vaultRepository.clearTmdbApiKey()
        }
    }

    fun addAddon(rawUrl: String) {
        viewModelScope.launch {
            vaultRepository.addAddonManifestUrl(rawUrl)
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

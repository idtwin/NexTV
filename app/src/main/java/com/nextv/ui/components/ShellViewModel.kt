package com.nextv.ui.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.model.DebridStatus
import com.nextv.core.model.IptvStatus
import com.nextv.core.model.SystemStatus
import com.nextv.core.network.ConnectivityMonitor
import com.nextv.core.update.AppUpdateManager
import com.nextv.core.update.AppUpdateRelease
import com.nextv.core.update.AppUpdateState
import com.nextv.data.cache.StartupWarmupCoordinator
import com.nextv.data.db.dao.AddonDao
import com.nextv.data.db.dao.CategoryDao
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.debrid.RealDebridAccountManager
import com.nextv.data.debrid.RealDebridAccountState
import com.nextv.data.iptv.ActiveIptvFilter
import com.nextv.data.iptv.IptvSyncManager
import com.nextv.data.iptv.IptvSyncState
import com.nextv.player.LivePiPController
import com.nextv.player.LivePiPState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Provides live top-bar status backed by encrypted [VaultRepository], Room [ChannelDao],
 * [IptvSourceDao], [CategoryDao], [IptvSyncManager], [RealDebridAccountManager], and
 * [ConnectivityMonitor].
 */
@UnstableApi
@HiltViewModel
class ShellViewModel @Inject constructor(
    channelDao: ChannelDao,
    iptvSourceDao: IptvSourceDao,
    categoryDao: CategoryDao,
    addonDao: AddonDao,
    vaultRepository: VaultRepository,
    iptvSyncManager: IptvSyncManager,
    private val realDebridAccountManager: RealDebridAccountManager,
    connectivityMonitor: ConnectivityMonitor,
    private val livePiPController: LivePiPController,
    private val appUpdateManager: AppUpdateManager,
    startupWarmupCoordinator: StartupWarmupCoordinator,
) : ViewModel() {

    val livePiPState: StateFlow<LivePiPState> = livePiPController.state
    val updateState: StateFlow<AppUpdateState> = appUpdateManager.state
    val showUpdatePrompt: StateFlow<Boolean> = appUpdateManager.showPromptDialog
    val currentVersionName: String = appUpdateManager.currentVersionName

    fun stopLivePiP() {
        livePiPController.stopAndRelease()
    }

    fun onVodPlaybackStarting() {
        livePiPController.onVodPlaybackStarting()
    }

    fun onLiveFullscreenStarting(request: com.nextv.player.PlaybackRequest.LiveChannel): com.nextv.player.PlaybackRequest.LiveChannel =
        livePiPController.prepareFullscreenExpansion(request)

    fun onStartUpdateDownload(release: AppUpdateRelease) {
        appUpdateManager.startDownload(release)
    }

    fun onCancelUpdateDownload() {
        appUpdateManager.cancelDownload()
    }

    fun onDismissUpdatePrompt(snoozeCurrentVersion: Boolean) {
        appUpdateManager.dismissPromptDialog(snoozeCurrentVersion)
    }

    fun onRefreshInstallPermission() {
        appUpdateManager.refreshInstallPermission()
    }

    init {
        startupWarmupCoordinator.warmPostFirstFrameAsync()
        viewModelScope.launch {
            delay(4_000L)
            appUpdateManager.checkForUpdates(force = false)
        }
        viewModelScope.launch {
            vaultRepository.secrets
                .map { it.realDebridToken.trim() }
                .distinctUntilChanged()
                .collect { token ->
                    if (token.isEmpty()) {
                        realDebridAccountManager.markNotConfigured()
                    } else {
                        realDebridAccountManager.refreshStatus()
                    }
                }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val activeChannelCountFlow = combine(
        iptvSourceDao.getAll(),
        vaultRepository.secrets.map { it.activeIptvProfileId }.distinctUntilChanged(),
    ) { sources, activeProfileId ->
        ActiveIptvFilter.resolveSqlSourceScope(sources, activeProfileId)
    }.distinctUntilChanged()
        .flatMapLatest { scope ->
            if (scope.isEmptyMatch) {
                flowOf(0)
            } else {
                channelDao.observeVisibleChannelCount(scope.useSourceFilter, scope.sourceIds)
            }
        }
        .distinctUntilChanged()

    private val activeAddonCountFlow = addonDao.getEnabled()
        .map { it.size }
        .distinctUntilChanged()

    private val statusInputsFlow = combine(
        activeChannelCountFlow,
        vaultRepository.secrets,
        iptvSyncManager.syncState,
        realDebridAccountManager.accountState,
    ) { channelCount, secrets, syncState, debridAccountState ->
        Triple(channelCount, secrets, Pair(syncState, debridAccountState))
    }

    val systemStatus: StateFlow<SystemStatus> = combine(
        statusInputsFlow,
        activeAddonCountFlow,
        connectivityMonitor.networkTransport,
    ) { (channelCount, secrets, syncAndDebrid), activeAddonCount, networkTransport ->
        val (syncState, debridAccountState) = syncAndDebrid
        val iptvStatus = when {
            syncState is IptvSyncState.SyncingChannels || syncState is IptvSyncState.SyncingEpg ->
                IptvStatus.SYNCING
            syncState is IptvSyncState.Error -> IptvStatus.SYNC_ERROR
            channelCount > 0 -> IptvStatus.CONNECTED
            secrets.isIptvConfigured -> IptvStatus.READY_TO_SYNC
            else -> IptvStatus.NOT_CONFIGURED
        }
        val debridStatus = if (!secrets.hasRealDebridToken) {
            DebridStatus.OFFLINE
        } else {
            when (debridAccountState) {
                is RealDebridAccountState.Checking -> DebridStatus.CHECKING
                is RealDebridAccountState.Premium -> DebridStatus.PREMIUM_ONLINE
                is RealDebridAccountState.Free -> DebridStatus.FREE_ONLINE
                is RealDebridAccountState.Error -> DebridStatus.AUTH_ERROR
                is RealDebridAccountState.NotConfigured -> DebridStatus.KEY_SAVED
            }
        }
        SystemStatus(
            iptvChannelCount = channelCount,
            iptvStatus = iptvStatus,
            debridStatus = debridStatus,
            activeAddonCount = activeAddonCount,
            networkTransport = networkTransport,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SystemStatus(),
        )
}

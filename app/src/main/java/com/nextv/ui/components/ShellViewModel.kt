package com.nextv.ui.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.core.model.SystemStatus
import com.nextv.core.network.ConnectivityMonitor
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.IptvSourceDao
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Provides live top-bar status backed by Room IPTV state and [ConnectivityMonitor].
 */
@HiltViewModel
class ShellViewModel @Inject constructor(
    channelDao: ChannelDao,
    iptvSourceDao: IptvSourceDao,
    connectivityMonitor: ConnectivityMonitor,
) : ViewModel() {
    val systemStatus: StateFlow<SystemStatus> = combine(
        channelDao.countAll(),
        iptvSourceDao.getAll(),
        connectivityMonitor.networkTransport,
    ) { channelCount, sources, networkTransport ->
        SystemStatus(
            iptvChannelCount = channelCount,
            isIptvConfigured = sources.any { it.isEnabled },
            isRealDebridConnected = false,
            networkTransport = networkTransport,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SystemStatus(),
    )
}

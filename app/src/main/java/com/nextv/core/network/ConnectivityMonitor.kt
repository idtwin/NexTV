package com.nextv.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.nextv.core.model.NetworkTransport
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Observes active Wi-Fi and Ethernet internet connectivity via [ConnectivityManager].
 */
@Singleton
class ConnectivityMonitor @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val connectivityManager: ConnectivityManager? =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _networkTransport = MutableStateFlow(queryCurrentTransport())
    val networkTransport: StateFlow<NetworkTransport> = _networkTransport.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _networkTransport.value = queryCurrentTransport()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities,
        ) {
            _networkTransport.value = resolveTransport(networkCapabilities)
        }

        override fun onLost(network: Network) {
            _networkTransport.value = queryCurrentTransport()
        }
    }

    init {
        runCatching {
            connectivityManager?.registerDefaultNetworkCallback(callback)
        }
    }

    private fun queryCurrentTransport(): NetworkTransport {
        val manager = connectivityManager ?: return NetworkTransport.OFFLINE
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork)
            ?: return NetworkTransport.OFFLINE
        return resolveTransport(capabilities)
    }

    private fun resolveTransport(capabilities: NetworkCapabilities): NetworkTransport =
        classifyNetworkTransport(
            hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
            hasEthernet = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
            hasWifi = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
        )
}

internal fun classifyNetworkTransport(
    hasInternet: Boolean,
    hasEthernet: Boolean,
    hasWifi: Boolean,
): NetworkTransport =
    when {
        !hasInternet -> NetworkTransport.OFFLINE
        hasEthernet -> NetworkTransport.ETHERNET
        hasWifi -> NetworkTransport.WIFI
        else -> NetworkTransport.OFFLINE
    }

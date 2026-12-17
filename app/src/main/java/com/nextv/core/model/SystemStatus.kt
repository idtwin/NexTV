package com.nextv.core.model

enum class NetworkTransport {
    WIFI,
    ETHERNET,
    OFFLINE,
}

/**
 * Aggregated status surfaced by the persistent top bar across all TV routes.
 */
data class SystemStatus(
    val iptvChannelCount: Int = 0,
    val isIptvConfigured: Boolean = false,
    val isRealDebridConnected: Boolean = false,
    val networkTransport: NetworkTransport = NetworkTransport.OFFLINE,
)

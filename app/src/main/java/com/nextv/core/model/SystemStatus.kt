package com.nextv.core.model

enum class NetworkTransport {
    WIFI,
    ETHERNET,
    OFFLINE,
}

enum class IptvStatus {
    NOT_CONFIGURED,
    READY_TO_SYNC,
    SYNCING,
    CONNECTED,
    SYNC_ERROR,
}

enum class DebridStatus {
    OFFLINE,
    CHECKING,
    KEY_SAVED,
    PREMIUM_ONLINE,
    FREE_ONLINE,
    AUTH_ERROR,
}

/**
 * Aggregated status surfaced by the persistent top bar across all TV routes.
 */
data class SystemStatus(
    val iptvChannelCount: Int = 0,
    val iptvStatus: IptvStatus = IptvStatus.NOT_CONFIGURED,
    val debridStatus: DebridStatus = DebridStatus.OFFLINE,
    val activeAddonCount: Int = 0,
    val networkTransport: NetworkTransport = NetworkTransport.OFFLINE,
)

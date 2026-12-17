package com.nextv.data.iptv

/**
 * Repository contract for user-configured IPTV playlists (Xtream Codes, M3U, XMLTV EPG).
 */
interface IptvRepositoryContract {
    suspend fun syncSource(sourceId: Long)
}

package com.nextv.core.crypto

import kotlinx.serialization.Serializable

@Serializable
enum class IptvMode {
    NONE,
    XTREAM,
    M3U,
}

@Serializable
enum class LiveStreamFormat {
    TS,
    HLS,
}

@Serializable
enum class SubtitleScale {
    SMALL,
    MEDIUM,
    LARGE,
}

/**
 * Encrypted secret bundle persisted via DataStore + Tink AEAD.
 */
@Serializable
data class VaultSecrets(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val m3uUrl: String = "",
    val xmltvUrl: String = "",
    val activeIptvMode: IptvMode = IptvMode.NONE,
    val realDebridToken: String = "",
    val tmdbApiKey: String = "",
    val addonManifestUrls: List<String> = emptyList(),
) {
    val isIptvConfigured: Boolean
        get() = when (activeIptvMode) {
            IptvMode.XTREAM -> serverUrl.isNotBlank() && username.isNotBlank()
            IptvMode.M3U -> m3uUrl.isNotBlank()
            IptvMode.NONE -> false
        }

    val hasRealDebridToken: Boolean
        get() = realDebridToken.isNotBlank()

    val hasTmdbApiKey: Boolean
        get() = tmdbApiKey.isNotBlank()
}

/**
 * Non-secret playback preferences stored in a separate DataStore.
 */
@Serializable
data class PlaybackPrefs(
    val liveStreamFormat: LiveStreamFormat = LiveStreamFormat.TS,
    val autoReconnectLive: Boolean = true,
    val subtitleScale: SubtitleScale = SubtitleScale.MEDIUM,
)

/**
 * Non-empty fields submitted from the temporary LAN pairing form.
 * Blank secret fields never overwrite previously saved credentials.
 */
data class PairingSubmission(
    val iptvMode: IptvMode? = null,
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val m3uUrl: String = "",
    val xmltvUrl: String = "",
    val realDebridToken: String = "",
    val tmdbApiKey: String = "",
    val addonManifestUrlsRaw: String = "",
)

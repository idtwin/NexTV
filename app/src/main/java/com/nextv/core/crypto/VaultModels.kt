package com.nextv.core.crypto

import kotlinx.serialization.Serializable
import java.util.UUID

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
enum class LiveGuideLayout {
    TIMELINE,
    COMPACT,
}

@Serializable
enum class SubtitleScale {
    SMALL,
    MEDIUM,
    LARGE,
    EXTRA_LARGE,
}

@Serializable
enum class SubtitleColorPreset {
    WHITE,
    SOFT_YELLOW,
}

@Serializable
enum class SubtitleEdgeStyle {
    DROP_SHADOW,
    OUTLINE,
    NONE,
}

@Serializable
enum class VideoAspectRatioMode {
    FIT,
    ZOOM,
    FILL,
}

@Serializable
enum class SkipIntroMode {
    BUTTON,
    AUTO_SKIP,
    OFF,
}

@Serializable
enum class AutoPlayNextMode {
    AUTO_COUNTDOWN,
    POPUP_ONLY,
    OFF,
}

@Serializable
enum class SmartQualityPref {
    UHD_4K_HDR,
    FHD_1080P,
}

/**
 * Single named IPTV playlist/portal profile stored inside the encrypted [VaultSecrets] bundle.
 */
@Serializable
data class IptvProfileSecret(
    val id: String = "",
    val name: String = "",
    val mode: IptvMode = IptvMode.XTREAM,
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val m3uUrl: String = "",
    val localM3uFilename: String = "",
    val hasLocalM3u: Boolean = false,
    val xmltvUrl: String = "",
    val extraXmltvUrls: List<String> = emptyList(),
    val epgTimeOffsetMinutes: Int = 0,
    val enabled: Boolean = true,
) {
    val isConfigured: Boolean
        get() = when (mode) {
            IptvMode.XTREAM -> serverUrl.isNotBlank() && username.isNotBlank()
            IptvMode.M3U -> m3uUrl.isNotBlank() || hasLocalM3u
            IptvMode.NONE -> false
        }

    companion object {
        const val MIN_EPG_OFFSET_MINUTES = -720
        const val MAX_EPG_OFFSET_MINUTES = 720

        fun newId(): String = UUID.randomUUID().toString()
    }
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
    val iptvProfiles: List<IptvProfileSecret> = emptyList(),
    val activeIptvProfileId: String? = null,
) {
    fun effectiveIptvProfiles(): List<IptvProfileSecret> {
        if (iptvProfiles.isNotEmpty()) return iptvProfiles
        val legacyXtreamReady = activeIptvMode == IptvMode.XTREAM &&
            serverUrl.isNotBlank() &&
            username.isNotBlank()
        val legacyM3uReady = activeIptvMode == IptvMode.M3U && m3uUrl.isNotBlank()
        if (!legacyXtreamReady && !legacyM3uReady) return emptyList()
        return listOf(
            IptvProfileSecret(
                id = LEGACY_PROFILE_ID,
                name = if (activeIptvMode == IptvMode.XTREAM) "Main Xtream" else "Main M3U",
                mode = activeIptvMode,
                serverUrl = serverUrl,
                username = username,
                password = password,
                m3uUrl = m3uUrl,
                xmltvUrl = xmltvUrl,
                enabled = true,
            ),
        )
    }

    val isIptvConfigured: Boolean
        get() = effectiveIptvProfiles().any { it.isConfigured }

    val hasEnabledIptvProfile: Boolean
        get() = effectiveIptvProfiles().any { it.enabled && it.isConfigured }

    val hasRealDebridToken: Boolean
        get() = realDebridToken.isNotBlank()

    val hasTmdbApiKey: Boolean
        get() = tmdbApiKey.isNotBlank()

    companion object {
        val LEGACY_PROFILE_ID: String =
            UUID.nameUUIDFromBytes("nextv-legacy-iptv-profile".toByteArray(Charsets.UTF_8)).toString()
    }
}

/**
 * Lightweight 4-toggle configuration for Movies & TV Series browse shelves.
 * Persisted in DataStore inside [PlaybackPrefs] with zero Room schema changes.
 */
@Serializable
data class VodBrowseRowsConfig(
    val showTrendingToday: Boolean = true,
    val showContinueWatching: Boolean = true,
    val showStreamingProviders: Boolean = true,
    val showGenresAndCategories: Boolean = false,
) {
    val enabledCount: Int
        get() = listOf(
            showTrendingToday,
            showContinueWatching,
            showStreamingProviders,
            showGenresAndCategories,
        ).count { it }

    val hasAnyEnabled: Boolean
        get() = showTrendingToday ||
            showContinueWatching ||
            showStreamingProviders ||
            showGenresAndCategories

    fun fingerprintToken(): String = buildString(4) {
        append(if (showTrendingToday) '1' else '0')
        append(if (showContinueWatching) '1' else '0')
        append(if (showStreamingProviders) '1' else '0')
        append(if (showGenresAndCategories) '1' else '0')
    }
}

/**
 * Non-secret playback preferences stored in a separate DataStore.
 */
@Serializable
data class PlaybackPrefs(
    val liveStreamFormat: LiveStreamFormat = LiveStreamFormat.TS,
    val autoReconnectLive: Boolean = true,
    val subtitleScale: SubtitleScale = SubtitleScale.MEDIUM,
    val skipIntroMode: SkipIntroMode = SkipIntroMode.BUTTON,
    val autoPlayNextMode: AutoPlayNextMode = AutoPlayNextMode.AUTO_COUNTDOWN,
    val smartPlayEnabled: Boolean = true,
    val preferredQuality: SmartQualityPref = SmartQualityPref.UHD_4K_HDR,
    val maxFileSizeGb: Int = 25,
    val excludeCamRips: Boolean = true,
    val subtitleColor: SubtitleColorPreset = SubtitleColorPreset.WHITE,
    val subtitleEdgeStyle: SubtitleEdgeStyle = SubtitleEdgeStyle.DROP_SHADOW,
    val subtitleBackgroundOpacity: Int = 70,
    val subtitleBottomPaddingFraction: Float = 0.08f,
    val defaultAspectRatio: VideoAspectRatioMode = VideoAspectRatioMode.FIT,
    val pinnedLiveCategories: List<String> = emptyList(),
    val liveGuideLayout: LiveGuideLayout = LiveGuideLayout.TIMELINE,
    val autoEpgFallbackEnabled: Boolean = true,
    val customBackupEpgUrls: List<String> = emptyList(),
    val favoriteVodKeys: Set<String> = emptySet(),
    val vodBrowseRows: VodBrowseRowsConfig = VodBrowseRowsConfig(),
    val lastIptvPlaylistSyncAtByProfile: Map<String, Long> = emptyMap(),
    val lastIptvEpgSyncAtByProfile: Map<String, Long> = emptyMap(),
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

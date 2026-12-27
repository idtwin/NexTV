package com.nextv.data.backup

import com.nextv.core.crypto.IptvMode
import com.nextv.core.crypto.PlaybackPrefs
import kotlinx.serialization.Serializable

@Serializable
data class VigilBackupBundle(
    val version: Int = CURRENT_VERSION,
    val exportedAtEpochMillis: Long = 0L,
    val includesSecrets: Boolean = false,
    val playbackPrefs: PlaybackPrefs = PlaybackPrefs(),
    val accounts: VigilBackupAccounts = VigilBackupAccounts(),
    val iptvProfiles: List<VigilBackupIptvProfile> = emptyList(),
    val activeIptvProfileId: String? = null,
    val addons: List<VigilBackupAddon> = emptyList(),
    val vodFavorites: List<VigilBackupVodFavorite> = emptyList(),
    val watchedItems: List<VigilBackupWatchedItem> = emptyList(),
    val channelOverrides: List<VigilBackupChannelOverride> = emptyList(),
) {
    companion object {
        const val CURRENT_VERSION = 1
        const val MAX_BACKUP_JSON_BYTES = 2 * 1024 * 1024
    }
}

@Serializable
data class VigilBackupAccounts(
    val realDebridToken: String = "",
    val tmdbApiKey: String = "",
)

@Serializable
data class VigilBackupIptvProfile(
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
)

@Serializable
data class VigilBackupAddon(
    val id: String = "",
    val name: String = "",
    val manifestUrl: String = "",
    val enabled: Boolean = true,
    val sortOrder: Int = 0,
)

@Serializable
data class VigilBackupVodFavorite(
    val mediaKey: String,
    val tmdbId: Long,
    val mediaType: String,
    val title: String,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val releaseYear: String? = null,
    val rating: Double? = null,
    val addedAtEpoch: Long,
)

@Serializable
data class VigilBackupWatchedItem(
    val mediaKey: String,
    val tmdbId: Int,
    val mediaType: String,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val watchedAtEpoch: Long,
)

@Serializable
data class VigilBackupChannelOverride(
    val profileId: String,
    val externalId: String,
    val streamUrl: String? = null,
    val isFavorite: Boolean = false,
    val isHidden: Boolean = false,
    val customName: String? = null,
    val customNumber: Int? = null,
    val customEpgChannelId: String? = null,
    val sortOrder: Int = 0,
)

data class VigilBackupRestoreSummary(
    val profilesRestored: Int,
    val addonsRestored: Int,
    val favoritesRestored: Int,
    val watchedRestored: Int,
    val channelOverridesRestored: Int,
    val playbackPrefsRestored: Boolean,
    val secretsRestored: Boolean,
)

class InvalidBackupException(
    message: String,
    cause: Throwable? = null,
) : IllegalArgumentException(message, cause)

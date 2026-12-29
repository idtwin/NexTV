package com.nextv.data.cache

import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VaultSecrets
import com.nextv.core.crypto.VodBrowseRowsConfig
import com.nextv.data.db.dao.AddonDao
import com.nextv.data.db.dao.IptvSourceDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Computes a deterministic SHA-256 fingerprint summarizing active TMDB key state,
 * enabled Stremio add-on manifest URLs, configured IPTV playlist/source IDs, and
 * [VodBrowseRowsConfig] toggles.
 *
 * Raw API keys, URLs, passwords, and tokens are never returned or written to disk.
 */
object StartupConfigFingerprint {

    fun compute(
        tmdbApiKey: String,
        enabledAddonManifestUrls: List<String>,
        playlistSourceIds: List<String>,
        activeProfileId: String?,
        vodBrowseRows: VodBrowseRowsConfig = VodBrowseRowsConfig(),
    ): String {
        val cleanTmdb = tmdbApiKey.trim()
        val tmdbToken = if (cleanTmdb.isEmpty()) "none" else sha256Hex(cleanTmdb)
        val addonsToken = enabledAddonManifestUrls
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
            .joinToString(",")
        val iptvToken = playlistSourceIds
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
            .joinToString(",")
        val activeToken = activeProfileId?.trim().orEmpty()
        return sha256Hex(
            "v1|tmdb=$tmdbToken|addons=$addonsToken|iptv=$iptvToken|active=$activeToken|rows=${vodBrowseRows.fingerprintToken()}",
        )
    }

    /**
     * Derives the fingerprint from [VaultSecrets] plus optional Room-sourced add-on URLs,
     * playlist source keys (`id:profileId:type:isEnabled` — excluding `lastSyncedEpoch` / `status`
     * so finishing a playlist sync never invalidates cached Home/VOD snapshots), and
     * [vodBrowseRows] preferences.
     */
    fun fromSecrets(
        secrets: VaultSecrets,
        enabledAddonManifestUrls: List<String>? = null,
        roomSourceKeys: List<String>? = null,
        vodBrowseRows: VodBrowseRowsConfig = VodBrowseRowsConfig(),
    ): String {
        val profileKeys = secrets.effectiveIptvProfiles()
            .filter { it.enabled && it.isConfigured }
            .sortedBy { it.id }
            .map { profile ->
                val extra = profile.extraXmltvUrls
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .sorted()
                    .joinToString(";")
                "${profile.id}|${profile.mode.name}|${profile.serverUrl.trim()}|" +
                    "${profile.m3uUrl.trim()}|${profile.hasLocalM3u}|" +
                    "${profile.localM3uFilename.trim()}|${profile.xmltvUrl.trim()}|$extra"
            }
        val combinedSources = buildList {
            addAll(profileKeys)
            if (roomSourceKeys != null) addAll(roomSourceKeys)
        }
        return compute(
            tmdbApiKey = secrets.tmdbApiKey,
            enabledAddonManifestUrls = enabledAddonManifestUrls ?: secrets.addonManifestUrls,
            playlistSourceIds = combinedSources,
            activeProfileId = secrets.activeIptvProfileId,
            vodBrowseRows = vodBrowseRows,
        )
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        val hex = CharArray(digest.size * 2)
        val digits = "0123456789abcdef"
        for (i in digest.indices) {
            val value = digest[i].toInt() and 0xFF
            hex[i * 2] = digits[value ushr 4]
            hex[i * 2 + 1] = digits[value and 0x0F]
        }
        return String(hex)
    }
}

@Singleton
class StartupConfigFingerprintProvider @Inject constructor(
    private val vaultRepository: VaultRepository,
    private val addonDao: AddonDao,
    private val iptvSourceDao: IptvSourceDao,
) {
    fun observeFingerprint(): Flow<String> = combine(
        vaultRepository.secrets,
        vaultRepository.playbackPrefs.map { it.vodBrowseRows }.distinctUntilChanged(),
        addonDao.getEnabled(),
        iptvSourceDao.getAll(),
    ) { secrets, browseRows, enabledAddons, sources ->
        StartupConfigFingerprint.fromSecrets(
            secrets = secrets,
            enabledAddonManifestUrls = enabledAddons.map { it.manifestUrl },
            roomSourceKeys = sources.map { src ->
                "${src.id}:${src.profileId.orEmpty()}:${src.type}:${src.isEnabled}"
            },
            vodBrowseRows = browseRows,
        )
    }.distinctUntilChanged()

    suspend fun currentFingerprint(): String {
        val secrets = vaultRepository.currentSecrets()
        val browseRows = vaultRepository.playbackPrefs.first().vodBrowseRows
        val enabledAddons = addonDao.getEnabledOnce()
        val sources = iptvSourceDao.getAllOnce()
        return StartupConfigFingerprint.fromSecrets(
            secrets = secrets,
            enabledAddonManifestUrls = enabledAddons.map { it.manifestUrl },
            roomSourceKeys = sources.map { src ->
                "${src.id}:${src.profileId.orEmpty()}:${src.type}:${src.isEnabled}"
            },
            vodBrowseRows = browseRows,
        )
    }
}

package com.nextv.data.backup

import androidx.room.withTransaction
import com.nextv.core.crypto.IptvMode
import com.nextv.core.crypto.IptvProfileSecret
import com.nextv.core.crypto.SecretMasker
import com.nextv.core.crypto.VaultRepository
import com.nextv.data.db.NexTVDatabase
import com.nextv.data.db.entity.VodFavoriteEntity
import com.nextv.data.db.entity.WatchedItemEntity
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Exports and imports versioned Vigil JSON backup bundles covering playback preferences,
 * IPTV profiles, Stremio add-ons, VOD favorites, watched items, and custom channel overrides.
 */
@Singleton
class VigilBackupManager internal constructor(
    private val vaultRepository: VaultRepository,
    private val database: NexTVDatabase,
    private val nowProvider: () -> Long,
) {
    @Inject
    constructor(
        vaultRepository: VaultRepository,
        database: NexTVDatabase,
    ) : this(
        vaultRepository = vaultRepository,
        database = database,
        nowProvider = System::currentTimeMillis,
    )

    private val exportJson = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private val importJson = Json {
        ignoreUnknownKeys = true
        isLenient = false
    }

    suspend fun exportBackup(includeSecrets: Boolean = false): VigilBackupBundle {
        val secrets = vaultRepository.currentSecrets()
        val prefs = vaultRepository.playbackPrefs.first()
        val addonEntities = database.addonDao().getAllOnce()
        val favorites = database.vodFavoriteDao().getAllOnce()
        val watched = database.watchedItemDao().getAllOnce()
        val sources = database.iptvSourceDao().getAllOnce()

        val backupProfiles = secrets.effectiveIptvProfiles().map { profile ->
            VigilBackupIptvProfile(
                id = profile.id,
                name = profile.name,
                mode = profile.mode,
                serverUrl = profile.serverUrl,
                username = profile.username,
                password = if (includeSecrets) profile.password else "",
                m3uUrl = profile.m3uUrl,
                localM3uFilename = profile.localM3uFilename,
                hasLocalM3u = profile.hasLocalM3u,
                xmltvUrl = profile.xmltvUrl,
                extraXmltvUrls = profile.extraXmltvUrls,
                epgTimeOffsetMinutes = profile.epgTimeOffsetMinutes,
                enabled = profile.enabled,
            )
        }

        val backupAddons = if (addonEntities.isNotEmpty()) {
            addonEntities
                .sortedWith(compareBy({ it.priority }, { it.installedAtEpoch }))
                .mapIndexed { index, entity ->
                    VigilBackupAddon(
                        id = entity.id,
                        name = entity.name,
                        manifestUrl = entity.manifestUrl,
                        enabled = entity.isEnabled,
                        sortOrder = index,
                    )
                }
        } else {
            secrets.addonManifestUrls.mapIndexed { index, url ->
                VigilBackupAddon(
                    id = SecretMasker.addonIdFromUrl(url),
                    name = SecretMasker.addonDisplayNameFromUrl(url),
                    manifestUrl = url,
                    enabled = true,
                    sortOrder = index,
                )
            }
        }

        val backupFavorites = favorites.map { entity ->
            VigilBackupVodFavorite(
                mediaKey = entity.mediaKey,
                tmdbId = entity.tmdbId,
                mediaType = entity.mediaType,
                title = entity.title,
                posterUrl = entity.posterUrl,
                backdropUrl = entity.backdropUrl,
                releaseYear = entity.releaseYear,
                rating = entity.rating,
                addedAtEpoch = entity.addedAtEpoch,
            )
        }

        val backupWatched = watched.map { entity ->
            VigilBackupWatchedItem(
                mediaKey = entity.mediaKey,
                tmdbId = entity.tmdbId,
                mediaType = entity.mediaType,
                seasonNumber = entity.seasonNumber,
                episodeNumber = entity.episodeNumber,
                watchedAtEpoch = entity.watchedAtEpoch,
            )
        }

        val channelOverrides = buildList {
            sources.forEach { source ->
                val profileId = source.profileId?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
                val channels = database.channelDao().getBySourceOnce(source.id)
                channels.forEach { ch ->
                    val hasOverride = ch.isFavorite ||
                        ch.isHidden ||
                        !ch.customName.isNullOrBlank() ||
                        ch.customNumber != null ||
                        !ch.customEpgChannelId.isNullOrBlank()
                    if (hasOverride) {
                        add(
                            VigilBackupChannelOverride(
                                profileId = profileId,
                                externalId = ch.externalId,
                                streamUrl = if (includeSecrets) ch.streamUrl else null,
                                isFavorite = ch.isFavorite,
                                isHidden = ch.isHidden,
                                customName = ch.customName?.trim()?.takeIf { it.isNotEmpty() },
                                customNumber = ch.customNumber,
                                customEpgChannelId = ch.customEpgChannelId?.trim()?.takeIf { it.isNotEmpty() },
                                sortOrder = ch.sortOrder,
                            ),
                        )
                    }
                }
            }
        }

        return VigilBackupBundle(
            version = VigilBackupBundle.CURRENT_VERSION,
            exportedAtEpochMillis = nowProvider(),
            includesSecrets = includeSecrets,
            playbackPrefs = prefs,
            accounts = if (includeSecrets) {
                VigilBackupAccounts(
                    realDebridToken = secrets.realDebridToken,
                    tmdbApiKey = secrets.tmdbApiKey,
                )
            } else {
                VigilBackupAccounts()
            },
            iptvProfiles = backupProfiles,
            activeIptvProfileId = secrets.activeIptvProfileId,
            addons = backupAddons,
            vodFavorites = backupFavorites,
            watchedItems = backupWatched,
            channelOverrides = channelOverrides,
        )
    }

    suspend fun exportBackupJson(includeSecrets: Boolean = false): String =
        exportJson.encodeToString(
            VigilBackupBundle.serializer(),
            exportBackup(includeSecrets = includeSecrets),
        )

    suspend fun importBackupJson(rawJson: String): VigilBackupRestoreSummary {
        val bundle = parseAndValidate(rawJson)

        // 1. Restore playback preferences
        vaultRepository.updatePlaybackPrefs {
            bundle.playbackPrefs.copy(
                maxFileSizeGb = bundle.playbackPrefs.maxFileSizeGb.coerceAtLeast(0),
                subtitleBackgroundOpacity = bundle.playbackPrefs.subtitleBackgroundOpacity.coerceIn(0, 100),
                subtitleBottomPaddingFraction = bundle.playbackPrefs.subtitleBottomPaddingFraction.coerceIn(0.03f, 0.25f),
                pinnedLiveCategories = bundle.playbackPrefs.pinnedLiveCategories
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct(),
                autoEpgFallbackEnabled = bundle.playbackPrefs.autoEpgFallbackEnabled,
                customBackupEpgUrls = bundle.playbackPrefs.customBackupEpgUrls
                    .map { it.trim() }
                    .filter {
                        it.startsWith("http://", ignoreCase = true) ||
                            it.startsWith("https://", ignoreCase = true)
                    }
                    .distinct(),
            )
        }

        // 2. Restore secrets only when non-blank (never wipe existing saved tokens)
        var rdRestored = false
        var tmdbRestored = false
        val cleanRd = bundle.accounts.realDebridToken.trim()
        if (cleanRd.isNotEmpty()) {
            vaultRepository.updateRealDebridToken(cleanRd)
            rdRestored = true
        }
        val cleanTmdb = bundle.accounts.tmdbApiKey.trim()
        if (cleanTmdb.isNotEmpty()) {
            vaultRepository.updateTmdbApiKey(cleanTmdb)
            tmdbRestored = true
        }

        // 3. Restore IPTV profiles
        var profilesRestored = 0
        var anyProfilePasswordRestored = false
        val configuredProfileIds = linkedSetOf<String>()
        bundle.iptvProfiles.forEach { entry ->
            if (entry.mode == IptvMode.NONE) return@forEach
            val secret = IptvProfileSecret(
                id = entry.id.trim().ifEmpty { IptvProfileSecret.newId() },
                name = entry.name.trim(),
                mode = entry.mode,
                serverUrl = entry.serverUrl.trim(),
                username = entry.username.trim(),
                password = entry.password,
                m3uUrl = entry.m3uUrl.trim(),
                localM3uFilename = entry.localM3uFilename.trim(),
                hasLocalM3u = entry.hasLocalM3u,
                xmltvUrl = entry.xmltvUrl.trim(),
                extraXmltvUrls = entry.extraXmltvUrls.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                epgTimeOffsetMinutes = entry.epgTimeOffsetMinutes.coerceIn(
                    IptvProfileSecret.MIN_EPG_OFFSET_MINUTES,
                    IptvProfileSecret.MAX_EPG_OFFSET_MINUTES,
                ),
                enabled = entry.enabled,
            )
            val saved = vaultRepository.upsertIptvProfile(secret, preserveBlankSecrets = true)
            if (saved.isConfigured) {
                profilesRestored++
                configuredProfileIds += saved.id
            }
            if (entry.password.isNotBlank()) {
                anyProfilePasswordRestored = true
            }
        }

        val requestedActiveId = bundle.activeIptvProfileId?.trim()?.takeIf { it.isNotEmpty() }
        if (requestedActiveId != null && requestedActiveId in configuredProfileIds) {
            vaultRepository.setActiveIptvProfile(requestedActiveId)
        } else if (bundle.iptvProfiles.isNotEmpty() && requestedActiveId == null) {
            vaultRepository.setActiveIptvProfile(null)
        }

        // 4. Restore Stremio add-ons and ordering
        val orderedIds = mutableListOf<String>()
        var addonsRestored = 0
        bundle.addons
            .sortedBy { it.sortOrder }
            .forEach { entry ->
                val normalizedUrl = SecretMasker.normalizeAddonUrl(entry.manifestUrl)
                if (normalizedUrl.isEmpty()) return@forEach
                vaultRepository.addAddonManifestUrl(normalizedUrl)
                val addonId = SecretMasker.addonIdFromUrl(normalizedUrl)
                vaultRepository.setAddonEnabled(addonId, entry.enabled)
                if (addonId !in orderedIds) {
                    orderedIds += addonId
                }
                addonsRestored++
            }
        if (orderedIds.isNotEmpty()) {
            vaultRepository.reorderAddons(orderedIds)
        }

        // 5. Restore Room tables atomically
        var channelOverridesRestored = 0
        database.withTransaction {
            if (bundle.vodFavorites.isNotEmpty()) {
                val favoriteEntities = bundle.vodFavorites.map { fav ->
                    VodFavoriteEntity(
                        mediaKey = fav.mediaKey,
                        tmdbId = fav.tmdbId,
                        mediaType = fav.mediaType,
                        title = fav.title,
                        posterUrl = fav.posterUrl,
                        backdropUrl = fav.backdropUrl,
                        releaseYear = fav.releaseYear,
                        rating = fav.rating,
                        addedAtEpoch = fav.addedAtEpoch,
                    )
                }
                database.vodFavoriteDao().upsertAll(favoriteEntities)
            }

            if (bundle.watchedItems.isNotEmpty()) {
                val watchedEntities = bundle.watchedItems.map { item ->
                    WatchedItemEntity(
                        mediaKey = item.mediaKey,
                        tmdbId = item.tmdbId,
                        mediaType = item.mediaType,
                        seasonNumber = item.seasonNumber,
                        episodeNumber = item.episodeNumber,
                        watchedAtEpoch = item.watchedAtEpoch,
                    )
                }
                database.watchedItemDao().upsertAll(watchedEntities)
            }

            if (bundle.channelOverrides.isNotEmpty()) {
                val allSources = database.iptvSourceDao().getAllOnce()
                val overridesByProfile = bundle.channelOverrides.groupBy { it.profileId.trim() }
                overridesByProfile.forEach { (profileId, overrides) ->
                    if (profileId.isEmpty()) return@forEach
                    val source = database.iptvSourceDao().getByProfileId(profileId)
                        ?: allSources.firstOrNull { it.profileId == profileId }
                        ?: return@forEach
                    val existingChannels = database.channelDao().getBySourceOnce(source.id)
                    if (existingChannels.isEmpty()) return@forEach
                    val byExternalId = existingChannels.associateBy { it.externalId }
                    val byStreamUrl = existingChannels.associateBy { it.streamUrl }

                    overrides.forEach { ov ->
                        val target = byExternalId[ov.externalId]
                            ?: ov.streamUrl?.takeIf { it.isNotBlank() }?.let { byStreamUrl[it] }
                            ?: return@forEach
                        database.channelDao().applyBackupOverride(
                            channelId = target.id,
                            isFavorite = ov.isFavorite,
                            isHidden = ov.isHidden,
                            customName = ov.customName?.trim()?.takeIf { it.isNotEmpty() },
                            customNumber = ov.customNumber,
                            customEpgChannelId = ov.customEpgChannelId?.trim()?.takeIf { it.isNotEmpty() },
                            sortOrder = ov.sortOrder,
                        )
                        channelOverridesRestored++
                    }
                }
            }
        }

        return VigilBackupRestoreSummary(
            profilesRestored = profilesRestored,
            addonsRestored = addonsRestored,
            favoritesRestored = bundle.vodFavorites.size,
            watchedRestored = bundle.watchedItems.size,
            channelOverridesRestored = channelOverridesRestored,
            playbackPrefsRestored = true,
            secretsRestored = rdRestored || tmdbRestored || anyProfilePasswordRestored,
        )
    }

    private fun parseAndValidate(rawJson: String): VigilBackupBundle {
        if (rawJson.isBlank()) {
            throw InvalidBackupException("Backup JSON is empty.")
        }
        val utf8Size = rawJson.toByteArray(Charsets.UTF_8).size
        if (utf8Size > VigilBackupBundle.MAX_BACKUP_JSON_BYTES) {
            throw InvalidBackupException("Backup JSON exceeds the 2 MB limit.")
        }

        val rootObject = try {
            importJson.parseToJsonElement(rawJson) as? JsonObject
                ?: throw InvalidBackupException("Backup JSON must be an object.")
        } catch (ex: SerializationException) {
            throw InvalidBackupException("Backup file is not valid JSON.", ex)
        } catch (ex: IllegalArgumentException) {
            if (ex is InvalidBackupException) throw ex
            throw InvalidBackupException("Backup file is not valid JSON.", ex)
        }

        val versionPrimitive = rootObject["version"] as? JsonPrimitive
            ?: throw InvalidBackupException("Backup JSON is missing a numeric 'version' field.")
        val version = if (versionPrimitive.isString) {
            null
        } else {
            versionPrimitive.intOrNull
        } ?: throw InvalidBackupException("Backup JSON 'version' must be an integer.")

        if (version !in 1..VigilBackupBundle.CURRENT_VERSION) {
            throw InvalidBackupException(
                "Unsupported backup version $version (supported: ${VigilBackupBundle.CURRENT_VERSION}).",
            )
        }

        val bundle = try {
            importJson.decodeFromString(VigilBackupBundle.serializer(), rawJson)
        } catch (ex: SerializationException) {
            throw InvalidBackupException("Backup schema validation failed: ${ex.message ?: "invalid fields"}", ex)
        } catch (ex: IllegalArgumentException) {
            throw InvalidBackupException("Backup schema validation failed: ${ex.message ?: "invalid fields"}", ex)
        }

        if (bundle.playbackPrefs.maxFileSizeGb < 0) {
            throw InvalidBackupException("Invalid maxFileSizeGb value in playback preferences.")
        }

        return bundle
    }
}

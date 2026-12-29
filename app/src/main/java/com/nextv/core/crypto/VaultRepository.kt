package com.nextv.core.crypto

import androidx.datastore.core.DataStore
import com.nextv.data.db.dao.AddonDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.entity.AddonEntity
import com.nextv.data.db.entity.IptvSourceEntity
import com.nextv.data.iptv.LocalM3uPlaylistStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Encrypted credential vault and playback preferences repository.
 */
interface VaultRepository {
    val secrets: Flow<VaultSecrets>
    val playbackPrefs: Flow<PlaybackPrefs>

    suspend fun currentSecrets(): VaultSecrets

    suspend fun applyPairingUpdate(submission: PairingSubmission)

    suspend fun updateXtreamSource(serverUrl: String, username: String, password: String)

    suspend fun updateM3uSource(m3uUrl: String, xmltvUrl: String)

    suspend fun upsertIptvProfile(
        profile: IptvProfileSecret,
        preserveBlankSecrets: Boolean = true,
    ): IptvProfileSecret = profile

    suspend fun deleteIptvProfile(profileId: String) = Unit

    suspend fun setIptvProfileEnabled(profileId: String, enabled: Boolean) = Unit

    suspend fun setActiveIptvProfile(profileId: String?) = Unit

    suspend fun updateIptvProfileEpgOffset(profileId: String, offsetMinutes: Int) = Unit

    suspend fun clearIptvConfig()

    suspend fun updateRealDebridToken(token: String)

    suspend fun clearRealDebridToken()

    suspend fun updateTmdbApiKey(apiKey: String)

    suspend fun clearTmdbApiKey()

    suspend fun addAddonManifestUrl(rawUrl: String)

    suspend fun setAddonEnabled(addonId: String, enabled: Boolean)

    suspend fun removeAddon(addonId: String, manifestUrl: String)

    suspend fun reorderAddons(orderedIds: List<String>) = Unit

    suspend fun moveAddon(addonId: String, delta: Int) = Unit

    suspend fun updatePlaybackPrefs(transform: (PlaybackPrefs) -> PlaybackPrefs)
}

@Singleton
class VaultRepositoryImpl internal constructor(
    private val vaultDataStore: DataStore<VaultSecrets>,
    private val playbackDataStore: DataStore<PlaybackPrefs>,
    private val iptvSourceDao: IptvSourceDao,
    private val addonDao: AddonDao,
    private val localM3uPlaylistStore: LocalM3uPlaylistStore? = null,
    @Suppress("UNUSED_PARAMETER") marker: Unit = Unit,
) : VaultRepository {

    @Inject
    constructor(
        @Named("vaultSecrets") vaultDataStore: DataStore<VaultSecrets>,
        @Named("playbackPrefs") playbackDataStore: DataStore<PlaybackPrefs>,
        iptvSourceDao: IptvSourceDao,
        addonDao: AddonDao,
        localM3uPlaylistStore: LocalM3uPlaylistStore,
    ) : this(
        vaultDataStore = vaultDataStore,
        playbackDataStore = playbackDataStore,
        iptvSourceDao = iptvSourceDao,
        addonDao = addonDao,
        localM3uPlaylistStore = localM3uPlaylistStore,
        marker = Unit,
    )

    private val writeMutex = Mutex()

    @Volatile
    private var legacyMigrationChecked = false

    override val secrets: Flow<VaultSecrets> = vaultDataStore.data.onStart {
        ensureLegacyMigrated()
    }

    override val playbackPrefs: Flow<PlaybackPrefs> = playbackDataStore.data

    override suspend fun currentSecrets(): VaultSecrets {
        ensureLegacyMigrated()
        return vaultDataStore.data.first()
    }

    private suspend fun ensureLegacyMigrated() {
        if (legacyMigrationChecked) return
        withContext(Dispatchers.IO) {
            writeMutex.withLock {
                if (legacyMigrationChecked) return@withLock
                val current = vaultDataStore.data.first()
                val effective = current.effectiveIptvProfiles()
                if (current.iptvProfiles.isEmpty() && effective.isNotEmpty()) {
                    val migrated = vaultDataStore.updateData { latest ->
                        val latestEffective = latest.effectiveIptvProfiles()
                        if (latest.iptvProfiles.isEmpty() && latestEffective.isNotEmpty()) {
                            latest.copy(iptvProfiles = latestEffective)
                        } else {
                            latest
                        }
                    }
                    syncIptvStubs(migrated)
                } else if (current.iptvProfiles.isNotEmpty()) {
                    syncIptvStubs(current)
                }
                legacyMigrationChecked = true
            }
        }
    }

    override suspend fun applyPairingUpdate(submission: PairingSubmission) {
        writeMutex.withLock {
            val updated = vaultDataStore.updateData { current ->
                mergePairingSubmission(current, submission)
            }
            legacyMigrationChecked = true
            syncIptvStubs(updated)
            syncAddonStubs(updated.addonManifestUrls)
        }
    }

    override suspend fun updateXtreamSource(
        serverUrl: String,
        username: String,
        password: String,
    ) {
        val cleanServer = serverUrl.trim()
        val cleanUser = username.trim()
        val cleanPassword = password.trim()
        writeMutex.withLock {
            val updated = vaultDataStore.updateData { current ->
                if (cleanServer.isEmpty() || cleanUser.isEmpty()) {
                    return@updateData current
                }
                val baseProfiles = current.effectiveIptvProfiles()
                val targetId = current.activeIptvProfileId?.takeIf { id ->
                    baseProfiles.any { it.id == id }
                } ?: baseProfiles.firstOrNull { it.mode == IptvMode.XTREAM }?.id
                    ?: baseProfiles.firstOrNull()?.id
                    ?: VaultSecrets.LEGACY_PROFILE_ID
                val existing = baseProfiles.firstOrNull { it.id == targetId }
                val nextProfile = IptvProfileSecret(
                    id = targetId,
                    name = existing?.name?.takeIf { it.isNotBlank() } ?: "Main Xtream",
                    mode = IptvMode.XTREAM,
                    serverUrl = cleanServer,
                    username = cleanUser,
                    password = cleanPassword.ifEmpty { existing?.password ?: current.password },
                    m3uUrl = "",
                    xmltvUrl = existing?.xmltvUrl ?: current.xmltvUrl,
                    extraXmltvUrls = existing?.extraXmltvUrls.orEmpty(),
                    epgTimeOffsetMinutes = existing?.epgTimeOffsetMinutes ?: 0,
                    enabled = existing?.enabled ?: true,
                )
                val nextProfiles = replaceOrAppendProfile(baseProfiles, nextProfile)
                syncLegacyMirror(
                    base = current.copy(iptvProfiles = nextProfiles),
                    primaryProfile = nextProfiles.firstOrNull(),
                )
            }
            legacyMigrationChecked = true
            syncIptvStubs(updated)
        }
    }

    override suspend fun updateM3uSource(m3uUrl: String, xmltvUrl: String) {
        val cleanM3u = m3uUrl.trim()
        val cleanXmltv = xmltvUrl.trim()
        writeMutex.withLock {
            val updated = vaultDataStore.updateData { current ->
                if (cleanM3u.isEmpty()) {
                    return@updateData current
                }
                val baseProfiles = current.effectiveIptvProfiles()
                val targetId = current.activeIptvProfileId?.takeIf { id ->
                    baseProfiles.any { it.id == id }
                } ?: baseProfiles.firstOrNull { it.mode == IptvMode.M3U }?.id
                    ?: baseProfiles.firstOrNull()?.id
                    ?: VaultSecrets.LEGACY_PROFILE_ID
                val existing = baseProfiles.firstOrNull { it.id == targetId }
                val nextProfile = IptvProfileSecret(
                    id = targetId,
                    name = existing?.name?.takeIf { it.isNotBlank() } ?: "Main M3U",
                    mode = IptvMode.M3U,
                    serverUrl = "",
                    username = "",
                    password = "",
                    m3uUrl = cleanM3u,
                    localM3uFilename = "",
                    hasLocalM3u = false,
                    xmltvUrl = cleanXmltv,
                    extraXmltvUrls = existing?.extraXmltvUrls.orEmpty(),
                    epgTimeOffsetMinutes = existing?.epgTimeOffsetMinutes ?: 0,
                    enabled = existing?.enabled ?: true,
                )
                if (existing?.hasLocalM3u == true) {
                    localM3uPlaylistStore?.delete(targetId)
                }
                val nextProfiles = replaceOrAppendProfile(baseProfiles, nextProfile)
                syncLegacyMirror(
                    base = current.copy(iptvProfiles = nextProfiles),
                    primaryProfile = nextProfiles.firstOrNull(),
                )
            }
            legacyMigrationChecked = true
            syncIptvStubs(updated)
        }
    }

    override suspend fun upsertIptvProfile(
        profile: IptvProfileSecret,
        preserveBlankSecrets: Boolean,
    ): IptvProfileSecret = writeMutex.withLock {
        val normalizedId = profile.id.trim().ifEmpty { IptvProfileSecret.newId() }
        val cleanExtra = profile.extraXmltvUrls
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val clampedOffset = profile.epgTimeOffsetMinutes.coerceIn(
            IptvProfileSecret.MIN_EPG_OFFSET_MINUTES,
            IptvProfileSecret.MAX_EPG_OFFSET_MINUTES,
        )
        var savedProfile = profile
        val updated = vaultDataStore.updateData { current ->
            val baseProfiles = current.effectiveIptvProfiles()
            val existing = baseProfiles.firstOrNull { it.id == normalizedId }
            val resolvedMode = when (profile.mode) {
                IptvMode.XTREAM, IptvMode.M3U -> profile.mode
                IptvMode.NONE -> existing?.mode ?: IptvMode.XTREAM
            }
            val cleanName = profile.name.trim().ifBlank {
                existing?.name?.takeIf { it.isNotBlank() }
                    ?: if (resolvedMode == IptvMode.XTREAM) "Xtream IPTV" else "M3U Playlist"
            }
            val cleanServer = profile.serverUrl.trim().ifEmpty {
                if (preserveBlankSecrets && resolvedMode == IptvMode.XTREAM) existing?.serverUrl.orEmpty() else ""
            }
            val cleanUser = profile.username.trim().ifEmpty {
                if (preserveBlankSecrets && resolvedMode == IptvMode.XTREAM) existing?.username.orEmpty() else ""
            }
            val cleanPass = profile.password.trim().ifEmpty {
                if (preserveBlankSecrets && resolvedMode == IptvMode.XTREAM) existing?.password.orEmpty() else ""
            }
            val cleanM3u: String
            val resolvedHasLocalM3u: Boolean
            val resolvedLocalFilename: String
            if (resolvedMode == IptvMode.M3U) {
                when {
                    profile.hasLocalM3u -> {
                        cleanM3u = ""
                        resolvedHasLocalM3u = true
                        resolvedLocalFilename = profile.localM3uFilename.trim()
                            .ifBlank { existing?.localM3uFilename.orEmpty() }
                    }
                    profile.m3uUrl.isNotBlank() -> {
                        cleanM3u = profile.m3uUrl.trim()
                        resolvedHasLocalM3u = false
                        resolvedLocalFilename = ""
                        if (existing?.hasLocalM3u == true) {
                            localM3uPlaylistStore?.delete(normalizedId)
                        }
                    }
                    preserveBlankSecrets && existing != null && existing.mode == IptvMode.M3U -> {
                        cleanM3u = existing.m3uUrl
                        resolvedHasLocalM3u = existing.hasLocalM3u
                        resolvedLocalFilename = existing.localM3uFilename
                    }
                    else -> {
                        cleanM3u = ""
                        resolvedHasLocalM3u = false
                        resolvedLocalFilename = ""
                    }
                }
            } else {
                cleanM3u = ""
                resolvedHasLocalM3u = false
                resolvedLocalFilename = ""
                if (existing?.hasLocalM3u == true) {
                    localM3uPlaylistStore?.delete(normalizedId)
                }
            }
            val cleanXmltv = profile.xmltvUrl.trim()

            val candidate = IptvProfileSecret(
                id = normalizedId,
                name = cleanName,
                mode = resolvedMode,
                serverUrl = if (resolvedMode == IptvMode.XTREAM) cleanServer else "",
                username = if (resolvedMode == IptvMode.XTREAM) cleanUser else "",
                password = if (resolvedMode == IptvMode.XTREAM) cleanPass else "",
                m3uUrl = cleanM3u,
                localM3uFilename = resolvedLocalFilename,
                hasLocalM3u = resolvedHasLocalM3u,
                xmltvUrl = cleanXmltv,
                extraXmltvUrls = cleanExtra,
                epgTimeOffsetMinutes = clampedOffset,
                enabled = profile.enabled,
            )
            savedProfile = candidate
            val nextProfiles = replaceOrAppendProfile(baseProfiles, candidate)
            val nextActiveId = current.activeIptvProfileId?.takeIf { id -> nextProfiles.any { it.id == id } }
            syncLegacyMirror(
                base = current.copy(
                    iptvProfiles = nextProfiles,
                    activeIptvProfileId = nextActiveId,
                ),
                primaryProfile = nextProfiles.firstOrNull { it.id == nextActiveId } ?: nextProfiles.firstOrNull(),
            )
        }
        legacyMigrationChecked = true
        syncIptvStubs(updated)
        savedProfile
    }

    override suspend fun deleteIptvProfile(profileId: String) {
        val cleanId = profileId.trim()
        if (cleanId.isEmpty()) return
        writeMutex.withLock {
            val updated = vaultDataStore.updateData { current ->
                val nextProfiles = current.effectiveIptvProfiles().filterNot { it.id == cleanId }
                val nextActiveId = if (current.activeIptvProfileId == cleanId) null else current.activeIptvProfileId
                syncLegacyMirror(
                    base = current.copy(
                        iptvProfiles = nextProfiles,
                        activeIptvProfileId = nextActiveId,
                    ),
                    primaryProfile = nextProfiles.firstOrNull { it.id == nextActiveId } ?: nextProfiles.firstOrNull(),
                )
            }
            legacyMigrationChecked = true
            localM3uPlaylistStore?.delete(cleanId)
            syncIptvStubs(updated)
        }
    }

    override suspend fun setIptvProfileEnabled(profileId: String, enabled: Boolean) {
        val cleanId = profileId.trim()
        if (cleanId.isEmpty()) return
        writeMutex.withLock {
            val updated = vaultDataStore.updateData { current ->
                val nextProfiles = current.effectiveIptvProfiles().map { profile ->
                    if (profile.id == cleanId) profile.copy(enabled = enabled) else profile
                }
                current.copy(iptvProfiles = nextProfiles)
            }
            legacyMigrationChecked = true
            syncIptvStubs(updated)
        }
    }

    override suspend fun setActiveIptvProfile(profileId: String?) {
        val cleanId = profileId?.trim()?.takeIf { it.isNotEmpty() }
        writeMutex.withLock {
            vaultDataStore.updateData { current ->
                val profiles = current.effectiveIptvProfiles()
                val validId = cleanId?.takeIf { id -> profiles.any { it.id == id } }
                current.copy(
                    iptvProfiles = profiles,
                    activeIptvProfileId = validId,
                )
            }
            legacyMigrationChecked = true
        }
    }

    override suspend fun updateIptvProfileEpgOffset(profileId: String, offsetMinutes: Int) {
        val cleanId = profileId.trim()
        if (cleanId.isEmpty()) return
        val clamped = offsetMinutes.coerceIn(
            IptvProfileSecret.MIN_EPG_OFFSET_MINUTES,
            IptvProfileSecret.MAX_EPG_OFFSET_MINUTES,
        )
        writeMutex.withLock {
            val updated = vaultDataStore.updateData { current ->
                val nextProfiles = current.effectiveIptvProfiles().map { profile ->
                    if (profile.id == cleanId) profile.copy(epgTimeOffsetMinutes = clamped) else profile
                }
                current.copy(iptvProfiles = nextProfiles)
            }
            legacyMigrationChecked = true
            syncIptvStubs(updated)
        }
    }

    override suspend fun clearIptvConfig() {
        writeMutex.withLock {
            val updated = vaultDataStore.updateData { current ->
                current.copy(
                    serverUrl = "",
                    username = "",
                    password = "",
                    m3uUrl = "",
                    xmltvUrl = "",
                    activeIptvMode = IptvMode.NONE,
                    iptvProfiles = emptyList(),
                    activeIptvProfileId = null,
                )
            }
            legacyMigrationChecked = true
            localM3uPlaylistStore?.deleteAll()
            syncIptvStubs(updated)
        }
    }

    override suspend fun updateRealDebridToken(token: String) {
        val cleanToken = token.trim()
        if (cleanToken.isEmpty()) return
        writeMutex.withLock {
            vaultDataStore.updateData { current ->
                current.copy(realDebridToken = cleanToken)
            }
        }
    }

    override suspend fun clearRealDebridToken() {
        writeMutex.withLock {
            vaultDataStore.updateData { current ->
                current.copy(realDebridToken = "")
            }
        }
    }

    override suspend fun updateTmdbApiKey(apiKey: String) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return
        writeMutex.withLock {
            vaultDataStore.updateData { current ->
                current.copy(tmdbApiKey = cleanKey)
            }
        }
    }

    override suspend fun clearTmdbApiKey() {
        writeMutex.withLock {
            vaultDataStore.updateData { current ->
                current.copy(tmdbApiKey = "")
            }
        }
    }

    override suspend fun addAddonManifestUrl(rawUrl: String) {
        val normalized = SecretMasker.normalizeAddonUrl(rawUrl)
        if (normalized.isEmpty()) return
        writeMutex.withLock {
            val updated = vaultDataStore.updateData { current ->
                val merged = (current.addonManifestUrls + normalized).distinct()
                current.copy(addonManifestUrls = merged)
            }
            syncAddonStubs(updated.addonManifestUrls)
        }
    }

    override suspend fun setAddonEnabled(addonId: String, enabled: Boolean) {
        writeMutex.withLock {
            addonDao.setEnabled(id = addonId, isEnabled = enabled)
        }
    }

    override suspend fun removeAddon(addonId: String, manifestUrl: String) {
        writeMutex.withLock {
            val updated = vaultDataStore.updateData { current ->
                current.copy(
                    addonManifestUrls = current.addonManifestUrls.filterNot { it == manifestUrl },
                )
            }
            addonDao.deleteById(addonId)
            syncAddonStubs(updated.addonManifestUrls)
        }
    }

    override suspend fun reorderAddons(orderedIds: List<String>) {
        writeMutex.withLock {
            reorderAddonsLocked(orderedIds)
        }
    }

    override suspend fun moveAddon(addonId: String, delta: Int) {
        if (delta == 0) return
        writeMutex.withLock {
            val currentAddons = addonDao.getAllOnce()
            if (currentAddons.size < 2) return@withLock
            val ids = currentAddons.map { it.id }.toMutableList()
            val idx = ids.indexOf(addonId)
            if (idx < 0) return@withLock
            val targetIdx = (idx + delta).coerceIn(0, ids.lastIndex)
            if (targetIdx == idx) return@withLock
            val moved = ids.removeAt(idx)
            ids.add(targetIdx, moved)
            reorderAddonsLocked(ids)
        }
    }

    private suspend fun reorderAddonsLocked(orderedIds: List<String>) {
        val currentAddons = addonDao.getAllOnce()
        if (currentAddons.isEmpty()) return
        val byId = currentAddons.associateBy { it.id }
        val seen = LinkedHashSet<String>()
        val ordered = mutableListOf<AddonEntity>()
        orderedIds.forEach { id ->
            val entity = byId[id] ?: return@forEach
            if (seen.add(id)) ordered.add(entity)
        }
        currentAddons.forEach { entity ->
            if (seen.add(entity.id)) ordered.add(entity)
        }
        vaultDataStore.updateData { current ->
            current.copy(addonManifestUrls = ordered.map { it.manifestUrl }.distinct())
        }
        ordered.forEachIndexed { index, entity ->
            if (entity.priority != index) {
                addonDao.updatePriority(entity.id, index)
            }
        }
    }

    override suspend fun updatePlaybackPrefs(transform: (PlaybackPrefs) -> PlaybackPrefs) {
        playbackDataStore.updateData { current -> transform(current) }
    }

    private fun mergePairingSubmission(
        current: VaultSecrets,
        submission: PairingSubmission,
    ): VaultSecrets {
        val nextServer = submission.serverUrl.trim().ifEmpty { current.serverUrl }
        val nextUser = submission.username.trim().ifEmpty { current.username }
        val nextPass = submission.password.trim().ifEmpty { current.password }
        val nextM3u = submission.m3uUrl.trim().ifEmpty { current.m3uUrl }
        val nextXmltv = submission.xmltvUrl.trim().ifEmpty { current.xmltvUrl }
        val nextRd = submission.realDebridToken.trim().ifEmpty { current.realDebridToken }
        val nextTmdb = submission.tmdbApiKey.trim().ifEmpty { current.tmdbApiKey }
        val addedAddons = SecretMasker.parseAddonUrls(submission.addonManifestUrlsRaw)
        val nextAddons = if (addedAddons.isEmpty()) {
            current.addonManifestUrls
        } else {
            (current.addonManifestUrls + addedAddons).distinct()
        }

        val submittedXtream = submission.serverUrl.isNotBlank() ||
            submission.username.isNotBlank() ||
            submission.password.isNotBlank()
        val submittedM3u = submission.m3uUrl.isNotBlank()

        val resolvedMode = resolveIptvMode(
            current = current.activeIptvMode,
            requested = submission.iptvMode,
            serverUrl = nextServer,
            username = nextUser,
            m3uUrl = nextM3u,
            submittedXtream = submittedXtream,
            submittedM3u = submittedM3u,
        )

        val baseProfiles = current.effectiveIptvProfiles()
        val updatedProfiles = if (submittedXtream || submittedM3u || submission.xmltvUrl.isNotBlank()) {
            val targetId = current.activeIptvProfileId?.takeIf { id -> baseProfiles.any { it.id == id } }
                ?: baseProfiles.firstOrNull { it.mode == resolvedMode }?.id
                ?: baseProfiles.firstOrNull()?.id
                ?: VaultSecrets.LEGACY_PROFILE_ID
            val existing = baseProfiles.firstOrNull { it.id == targetId }
            val mergedProfile = IptvProfileSecret(
                id = targetId,
                name = existing?.name?.takeIf { it.isNotBlank() }
                    ?: if (resolvedMode == IptvMode.XTREAM) "Main Xtream" else "Main M3U",
                mode = if (resolvedMode == IptvMode.NONE) existing?.mode ?: IptvMode.XTREAM else resolvedMode,
                serverUrl = if (resolvedMode == IptvMode.XTREAM) nextServer else existing?.serverUrl.orEmpty(),
                username = if (resolvedMode == IptvMode.XTREAM) nextUser else existing?.username.orEmpty(),
                password = if (resolvedMode == IptvMode.XTREAM) nextPass else existing?.password.orEmpty(),
                m3uUrl = if (resolvedMode == IptvMode.M3U) nextM3u else existing?.m3uUrl.orEmpty(),
                xmltvUrl = nextXmltv,
                extraXmltvUrls = existing?.extraXmltvUrls.orEmpty(),
                epgTimeOffsetMinutes = existing?.epgTimeOffsetMinutes ?: 0,
                enabled = existing?.enabled ?: true,
            )
            if (mergedProfile.isConfigured) {
                replaceOrAppendProfile(baseProfiles, mergedProfile)
            } else {
                baseProfiles
            }
        } else {
            baseProfiles
        }

        return current.copy(
            serverUrl = nextServer,
            username = nextUser,
            password = nextPass,
            m3uUrl = nextM3u,
            xmltvUrl = nextXmltv,
            activeIptvMode = resolvedMode,
            realDebridToken = nextRd,
            tmdbApiKey = nextTmdb,
            addonManifestUrls = nextAddons,
            iptvProfiles = updatedProfiles,
        )
    }

    private fun replaceOrAppendProfile(
        profiles: List<IptvProfileSecret>,
        candidate: IptvProfileSecret,
    ): List<IptvProfileSecret> {
        val idx = profiles.indexOfFirst { it.id == candidate.id }
        return if (idx >= 0) {
            profiles.toMutableList().apply { set(idx, candidate) }
        } else {
            profiles + candidate
        }
    }

    private fun syncLegacyMirror(
        base: VaultSecrets,
        primaryProfile: IptvProfileSecret?,
    ): VaultSecrets {
        if (primaryProfile == null || !primaryProfile.isConfigured) {
            return base.copy(
                serverUrl = "",
                username = "",
                password = "",
                m3uUrl = "",
                xmltvUrl = "",
                activeIptvMode = IptvMode.NONE,
            )
        }
        return base.copy(
            serverUrl = if (primaryProfile.mode == IptvMode.XTREAM) primaryProfile.serverUrl else "",
            username = if (primaryProfile.mode == IptvMode.XTREAM) primaryProfile.username else "",
            password = if (primaryProfile.mode == IptvMode.XTREAM) primaryProfile.password else "",
            m3uUrl = if (primaryProfile.mode == IptvMode.M3U) primaryProfile.m3uUrl else "",
            xmltvUrl = primaryProfile.xmltvUrl,
            activeIptvMode = primaryProfile.mode,
        )
    }

    private fun resolveIptvMode(
        current: IptvMode,
        requested: IptvMode?,
        serverUrl: String,
        username: String,
        m3uUrl: String,
        submittedXtream: Boolean,
        submittedM3u: Boolean,
    ): IptvMode {
        val xtreamReady = serverUrl.isNotBlank() && username.isNotBlank()
        val m3uReady = m3uUrl.isNotBlank()

        return when (requested) {
            IptvMode.XTREAM -> if (xtreamReady) IptvMode.XTREAM else current
            IptvMode.M3U -> if (m3uReady) IptvMode.M3U else current
            IptvMode.NONE, null -> when {
                submittedXtream && xtreamReady -> IptvMode.XTREAM
                submittedM3u && m3uReady -> IptvMode.M3U
                else -> current
            }
        }
    }

    private suspend fun syncIptvStubs(secrets: VaultSecrets) {
        val profiles = secrets.effectiveIptvProfiles()
        if (profiles.isEmpty()) {
            iptvSourceDao.deleteAll()
            return
        }
        val existingRows = iptvSourceDao.getAllOnce()
        val existingByProfileId = existingRows
            .filter { !it.profileId.isNullOrBlank() }
            .associateBy { it.profileId!! }
        val unassignedLegacy = existingRows.firstOrNull { it.profileId.isNullOrBlank() }
        var adoptedLegacyId: Long? = null
        val desiredProfileIds = profiles.map { it.id }.toSet()
        val now = System.currentTimeMillis()

        profiles.forEach { profile ->
            val matchedById = existingByProfileId[profile.id]
            val existing = matchedById ?: if (adoptedLegacyId == null && unassignedLegacy != null) {
                adoptedLegacyId = unassignedLegacy.id
                unassignedLegacy
            } else {
                null
            }
            val matchingType = existing?.takeIf { it.type == profile.mode.name }
            val preservedStatus = matchingType?.status ?: "READY_TO_SYNC"
            val hasEpg = profile.xmltvUrl.isNotBlank() || profile.extraXmltvUrls.isNotEmpty()
            val displayServer = when (profile.mode) {
                IptvMode.XTREAM -> SecretMasker.maskUrlForDisplay(profile.serverUrl)
                IptvMode.M3U -> "vault://m3u"
                IptvMode.NONE -> ""
            }
            val desired = IptvSourceEntity(
                id = existing?.id ?: 0L,
                profileId = profile.id,
                name = profile.name.ifBlank {
                    if (profile.mode == IptvMode.XTREAM) "Xtream IPTV" else "M3U Playlist"
                },
                type = profile.mode.name,
                serverUrl = displayServer,
                epgUrl = if (hasEpg) "vault://xmltv" else null,
                credentialKey = "vault:profile:${profile.id}",
                isEnabled = profile.enabled,
                epgOffsetMinutes = profile.epgTimeOffsetMinutes,
                lastSyncedEpoch = matchingType?.lastSyncedEpoch,
                status = preservedStatus,
                createdAtEpoch = existing?.createdAtEpoch ?: now,
            )
            val isUnchanged = existing != null &&
                existing.profileId == desired.profileId &&
                existing.name == desired.name &&
                existing.type == desired.type &&
                existing.serverUrl == desired.serverUrl &&
                existing.epgUrl == desired.epgUrl &&
                existing.credentialKey == desired.credentialKey &&
                existing.isEnabled == desired.isEnabled &&
                existing.epgOffsetMinutes == desired.epgOffsetMinutes &&
                existing.status == desired.status
            if (!isUnchanged) {
                iptvSourceDao.upsert(desired)
            }
        }

        existingRows.forEach { row ->
            val pid = row.profileId
            val shouldDelete = if (!pid.isNullOrBlank()) {
                pid !in desiredProfileIds
            } else {
                row.id != adoptedLegacyId
            }
            if (shouldDelete) {
                iptvSourceDao.deleteById(row.id)
            }
        }
    }

    private suspend fun syncAddonStubs(manifestUrls: List<String>) {
        val existingById = addonDao.getAll().first().associateBy { it.id }
        val desiredEntries = manifestUrls.mapIndexed { index, url ->
            val id = SecretMasker.addonIdFromUrl(url)
            id to (index to url)
        }
        val desiredIds = desiredEntries.map { it.first }.toSet()

        existingById.keys
            .filterNot { it in desiredIds }
            .forEach { staleId -> addonDao.deleteById(staleId) }

        val now = System.currentTimeMillis()
        desiredEntries.forEach { (id, indexedUrl) ->
            val (index, url) = indexedUrl
            val existing = existingById[id]
            addonDao.upsert(
                AddonEntity(
                    id = id,
                    name = existing?.name ?: SecretMasker.addonDisplayNameFromUrl(url),
                    manifestUrl = url,
                    version = existing?.version ?: "pending",
                    description = existing?.description ?: "BYO Stremio add-on (pending manifest refresh)",
                    resourcesJson = existing?.resourcesJson,
                    catalogsJson = existing?.catalogsJson,
                    isEnabled = existing?.isEnabled ?: true,
                    priority = index,
                    installedAtEpoch = existing?.installedAtEpoch ?: now,
                ),
            )
        }
    }
}

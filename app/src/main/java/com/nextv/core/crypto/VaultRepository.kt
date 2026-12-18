package com.nextv.core.crypto

import androidx.datastore.core.DataStore
import com.nextv.data.db.dao.AddonDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.entity.AddonEntity
import com.nextv.data.db.entity.IptvSourceEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
class VaultRepositoryImpl @Inject constructor(
    @Named("vaultSecrets") private val vaultDataStore: DataStore<VaultSecrets>,
    @Named("playbackPrefs") private val playbackDataStore: DataStore<PlaybackPrefs>,
    private val iptvSourceDao: IptvSourceDao,
    private val addonDao: AddonDao,
) : VaultRepository {

    private val writeMutex = Mutex()

    override val secrets: Flow<VaultSecrets> = vaultDataStore.data

    override val playbackPrefs: Flow<PlaybackPrefs> = playbackDataStore.data

    override suspend fun currentSecrets(): VaultSecrets = vaultDataStore.data.first()

    override suspend fun applyPairingUpdate(submission: PairingSubmission) {
        writeMutex.withLock {
            val updated = vaultDataStore.updateData { current ->
                mergePairingSubmission(current, submission)
            }
            syncIptvStub(updated)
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
                current.copy(
                    serverUrl = cleanServer,
                    username = cleanUser,
                    password = cleanPassword.ifEmpty { current.password },
                    activeIptvMode = if (cleanServer.isNotEmpty() && cleanUser.isNotEmpty()) {
                        IptvMode.XTREAM
                    } else {
                        IptvMode.NONE
                    },
                )
            }
            syncIptvStub(updated)
        }
    }

    override suspend fun updateM3uSource(m3uUrl: String, xmltvUrl: String) {
        val cleanM3u = m3uUrl.trim()
        val cleanXmltv = xmltvUrl.trim()
        writeMutex.withLock {
            val updated = vaultDataStore.updateData { current ->
                current.copy(
                    m3uUrl = cleanM3u,
                    xmltvUrl = cleanXmltv,
                    activeIptvMode = if (cleanM3u.isNotEmpty()) IptvMode.M3U else IptvMode.NONE,
                )
            }
            syncIptvStub(updated)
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
                )
            }
            syncIptvStub(updated)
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

        val resolvedMode = resolveIptvMode(
            current = current.activeIptvMode,
            requested = submission.iptvMode,
            serverUrl = nextServer,
            username = nextUser,
            m3uUrl = nextM3u,
            submittedXtream = submission.serverUrl.isNotBlank() ||
                submission.username.isNotBlank() ||
                submission.password.isNotBlank(),
            submittedM3u = submission.m3uUrl.isNotBlank(),
        )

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

    private suspend fun syncIptvStub(secrets: VaultSecrets) {
        if (!secrets.isIptvConfigured) {
            iptvSourceDao.deleteAll()
            return
        }
        val existing = iptvSourceDao.getAll().first().firstOrNull()
        val now = System.currentTimeMillis()
        val matchingExisting = existing?.takeIf { it.type == secrets.activeIptvMode.name }
        val preservedStatus = matchingExisting?.status ?: "READY_TO_SYNC"
        val stub = when (secrets.activeIptvMode) {
            IptvMode.XTREAM -> IptvSourceEntity(
                id = existing?.id ?: 0L,
                name = "Xtream IPTV",
                type = IptvMode.XTREAM.name,
                serverUrl = SecretMasker.maskUrlForDisplay(secrets.serverUrl),
                epgUrl = if (secrets.xmltvUrl.isNotBlank()) "vault://xmltv" else null,
                credentialKey = "vault:xtream",
                isEnabled = true,
                lastSyncedEpoch = matchingExisting?.lastSyncedEpoch,
                status = preservedStatus,
                createdAtEpoch = existing?.createdAtEpoch ?: now,
            )
            IptvMode.M3U -> IptvSourceEntity(
                id = existing?.id ?: 0L,
                name = "M3U Playlist",
                type = IptvMode.M3U.name,
                serverUrl = "vault://m3u",
                epgUrl = if (secrets.xmltvUrl.isNotBlank()) "vault://xmltv" else null,
                credentialKey = "vault:m3u",
                isEnabled = true,
                lastSyncedEpoch = matchingExisting?.lastSyncedEpoch,
                status = preservedStatus,
                createdAtEpoch = existing?.createdAtEpoch ?: now,
            )
            IptvMode.NONE -> return
        }
        iptvSourceDao.upsert(stub)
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
                    isEnabled = existing?.isEnabled ?: true,
                    priority = index,
                    installedAtEpoch = existing?.installedAtEpoch ?: now,
                ),
            )
        }
    }
}

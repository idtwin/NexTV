package com.nextv.data.iptv

import android.content.Context
import com.nextv.core.crypto.IptvMode
import com.nextv.core.crypto.IptvProfileSecret
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.SecretMasker
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.network.IptvUrlSanitizer
import com.nextv.core.network.SafeNetworkError
import com.nextv.core.network.StreamingHttpFetcher
import androidx.room.withTransaction
import com.nextv.data.cache.IptvSyncMetaSnapshot
import com.nextv.data.cache.StartupConfigFingerprint
import com.nextv.data.cache.StartupSnapshotCache
import com.nextv.data.db.NexTVDatabase
import com.nextv.data.db.dao.CategoryDao
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.EpgProgramEntity
import com.nextv.data.db.entity.IptvSourceEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

enum class AutoSyncDecision {
    SKIPPED_NOT_CONFIGURED,
    SKIPPED_FRESH,
    SKIPPED_ALREADY_SYNCING,
    SYNCED_FULL,
    SYNCED_EPG_ONLY,
}

sealed interface IptvSyncState {
    data object Idle : IptvSyncState

    data object SyncingChannels : IptvSyncState

    data object SyncingEpg : IptvSyncState

    data class Success(
        val channelCount: Int,
        val programCount: Int,
        val syncedAtEpochMillis: Long,
        val warning: String? = null,
        val accountStatus: String? = null,
        val accountExpiryEpochSeconds: Long? = null,
        val profileId: String? = null,
        val matchedChannelCount: Int = 0,
        val visibleChannelCount: Int = 0,
        val epgMatchSummary: String? = null,
    ) : IptvSyncState

    data class Error(
        val message: String,
        val profileId: String? = null,
    ) : IptvSyncState
}

data class IptvSyncProgress(
    val profileName: String = "",
    val stage: String = "",
    val detail: String = "",
    val bytesDownloaded: Long = 0L,
    val channelsSaved: Int = 0,
    val programsSaved: Int = 0,
)

/**
 * Identifies Xtream VOD movie/series entries embedded inside large `m3u_plus` playlists so
 * Live TV sync only imports live channels into the `channels` table.
 */
internal fun isXtreamVodM3uEntry(streamUrl: String): Boolean {
    val cleanPath = streamUrl
        .substringBefore('#')
        .substringBefore('?')
        .lowercase()
    val isVodPath = cleanPath.contains("/movie/") || cleanPath.contains("/series/")
    if (!isVodPath) return false
    return cleanPath.endsWith(".mp4") ||
        cleanPath.endsWith(".mkv") ||
        cleanPath.endsWith(".avi") ||
        cleanPath.endsWith(".mov") ||
        cleanPath.endsWith(".m4v")
}

internal fun cleanupOrphanedSyncTempFiles(cacheDir: File) {
    runCatching {
        if (!cacheDir.exists() || !cacheDir.isDirectory) return
        val files = cacheDir.listFiles() ?: return
        for (file in files) {
            if (!file.isFile) continue
            val name = file.name
            val isOrphanedSyncTemp =
                (name.startsWith("m3u_sync_") && name.endsWith(".m3u")) ||
                    (name.startsWith("epg_feed_") && name.endsWith(".tmp")) ||
                    (name.startsWith("xtream_live_") && name.endsWith(".json"))
            if (isOrphanedSyncTemp) {
                runCatching { file.delete() }
            }
        }
    }
}

internal data class AdaptiveEpgWindow(
    val pastWindowMillis: Long,
    val futureWindowMillis: Long,
)

internal fun resolveAdaptiveEpgWindow(visibleChannelCount: Int): AdaptiveEpgWindow =
    if (visibleChannelCount > IptvSyncManager.LARGE_PLAYLIST_EPG_CHANNEL_THRESHOLD) {
        AdaptiveEpgWindow(
            pastWindowMillis = IptvSyncManager.LARGE_PLAYLIST_PAST_WINDOW_MILLIS,
            futureWindowMillis = IptvSyncManager.LARGE_PLAYLIST_FUTURE_WINDOW_MILLIS,
        )
    } else {
        AdaptiveEpgWindow(
            pastWindowMillis = XmltvStreamingParser.TWO_PASS_PAST_WINDOW_MILLIS,
            futureWindowMillis = XmltvStreamingParser.TWO_PASS_FUTURE_WINDOW_MILLIS,
        )
    }

internal fun shouldRunAutoEpgFallback(
    autoEpgEnabled: Boolean,
    providerOrCustomAttempted: Boolean,
    matchedChannelCount: Int,
    visibleChannelCount: Int,
    programsImported: Int,
): Boolean {
    if (!autoEpgEnabled || visibleChannelCount <= 0 || matchedChannelCount >= visibleChannelCount) {
        return false
    }
    if (providerOrCustomAttempted && programsImported > 0) {
        val meetsLargeCount = matchedChannelCount >= IptvSyncManager.AUTO_EPG_SKIP_MIN_MATCHED_CHANNELS
        val meetsHalfCoverage = matchedChannelCount.toLong() * 2L >= visibleChannelCount.toLong()
        if (meetsLargeCount || meetsHalfCoverage) {
            return false
        }
    }
    return true
}

/**
 * Coordinates single- and multi-profile Live IPTV playlist/API sync and non-fatal streaming
 * XMLTV EPG updates (with primary + extra URLs and time-shift offsets) into Room while
 * preserving user favorites, hidden flags, custom names, custom numbers, custom EPG IDs,
 * and sort orders across re-syncs.
 */
@Singleton
class IptvSyncManager internal constructor(
    private val vaultRepository: VaultRepository,
    private val iptvSourceDao: IptvSourceDao,
    private val categoryDao: CategoryDao,
    private val channelDao: ChannelDao,
    private val epgProgramDao: EpgProgramDao,
    private val xtreamApiClient: XtreamApiClient,
    private val streamingHttpFetcher: StreamingHttpFetcher,
    private val m3uParser: M3uStreamingParser,
    private val xmltvParser: XmltvStreamingParser,
    private val nowProvider: () -> Long,
    private val localM3uPlaylistStore: LocalM3uPlaylistStore? = null,
    private val cacheDirProvider: () -> File = { File(System.getProperty("java.io.tmpdir") ?: ".") },
    private val epgChannelIndex: EpgXmltvChannelIndex = EpgXmltvChannelIndex(),
    private val startupSnapshotCache: StartupSnapshotCache? = null,
    private val database: NexTVDatabase? = null,
) : IptvRepositoryContract {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        vaultRepository: VaultRepository,
        iptvSourceDao: IptvSourceDao,
        categoryDao: CategoryDao,
        channelDao: ChannelDao,
        epgProgramDao: EpgProgramDao,
        xtreamApiClient: XtreamApiClient,
        streamingHttpFetcher: StreamingHttpFetcher,
        m3uParser: M3uStreamingParser,
        xmltvParser: XmltvStreamingParser,
        localM3uPlaylistStore: LocalM3uPlaylistStore,
        epgChannelIndex: EpgXmltvChannelIndex,
        startupSnapshotCache: StartupSnapshotCache,
        database: NexTVDatabase,
    ) : this(
        vaultRepository = vaultRepository,
        iptvSourceDao = iptvSourceDao,
        categoryDao = categoryDao,
        channelDao = channelDao,
        epgProgramDao = epgProgramDao,
        xtreamApiClient = xtreamApiClient,
        streamingHttpFetcher = streamingHttpFetcher,
        m3uParser = m3uParser,
        xmltvParser = xmltvParser,
        nowProvider = System::currentTimeMillis,
        localM3uPlaylistStore = localM3uPlaylistStore,
        cacheDirProvider = { context.cacheDir },
        epgChannelIndex = epgChannelIndex,
        startupSnapshotCache = startupSnapshotCache,
        database = database,
    )

    private suspend fun <T> runInTransactionIfAvailable(block: suspend () -> T): T =
        if (database != null) {
            database.withTransaction { block() }
        } else {
            block()
        }

    private val syncMutex = Mutex()
    private val _syncState = MutableStateFlow<IptvSyncState>(IptvSyncState.Idle)
    val syncState: StateFlow<IptvSyncState> = _syncState.asStateFlow()

    private val _syncingProfileId = MutableStateFlow<String?>(null)
    val syncingProfileId: StateFlow<String?> = _syncingProfileId.asStateFlow()

    private val _syncProgress = MutableStateFlow<IptvSyncProgress?>(null)
    val syncProgress: StateFlow<IptvSyncProgress?> = _syncProgress.asStateFlow()

    private fun emitProgress(
        profileName: String,
        stage: String,
        detail: String,
        bytesDownloaded: Long = 0L,
        channelsSaved: Int = 0,
        programsSaved: Int = 0,
    ) {
        _syncProgress.value = IptvSyncProgress(
            profileName = profileName,
            stage = stage,
            detail = detail,
            bytesDownloaded = bytesDownloaded,
            channelsSaved = channelsSaved,
            programsSaved = programsSaved,
        )
    }

    private fun formatMegabytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(java.util.Locale.US, "%.1f MB", mb)
    }

    private fun formatCount(count: Int): String =
        java.text.NumberFormat.getIntegerInstance(java.util.Locale.US).format(count)

    override suspend fun syncSource(sourceId: Long) {
        val profileId = iptvSourceDao.getById(sourceId)?.profileId
        if (!profileId.isNullOrBlank()) {
            syncProfile(profileId)
        } else {
            syncAllEnabledProfiles()
        }
    }

    suspend fun clearEpgAndReset() {
        epgProgramDao.deleteAll()
        epgChannelIndex.clear()
        clearEpgTimestampsInMeta()
        _syncState.value = IptvSyncState.Idle
        _syncingProfileId.value = null
    }

    suspend fun syncNow() {
        syncAllEnabledProfiles()
    }

    /**
     * TTL-gated automatic startup/tab sync. Skips network completely when Room already
     * holds fresh playlists and EPG programmes, refreshes EPG-only when playlists are fresh
     * but guide data is stale, and performs a quiet full sync only when playlist data is stale.
     */
    suspend fun syncIfStale(
        playlistTtlMs: Long = PLAYLIST_AUTO_SYNC_INTERVAL_MS,
        epgTtlMs: Long = EPG_AUTO_SYNC_INTERVAL_MS,
        epgLowCoverageTtlMs: Long = EPG_LOW_COVERAGE_AUTO_SYNC_INTERVAL_MS,
        force: Boolean = false,
    ): AutoSyncDecision = withContext(Dispatchers.IO) {
        val secrets = vaultRepository.currentSecrets()
        val enabledProfiles = secrets.effectiveIptvProfiles().filter { it.enabled && it.isConfigured }
        if (enabledProfiles.isEmpty()) {
            return@withContext AutoSyncDecision.SKIPPED_NOT_CONFIGURED
        }
        if (syncMutex.isLocked) {
            return@withContext AutoSyncDecision.SKIPPED_ALREADY_SYNCING
        }
        if (force) {
            syncAllEnabledProfilesInternal(
                quietOnErrorIfPopulated = false,
                silentBackground = false,
            )
            return@withContext AutoSyncDecision.SYNCED_FULL
        }

        val now = nowProvider()
        val prefs = vaultRepository.playbackPrefs.first()
        val sourcesByPid = iptvSourceDao.getAllOnce()
            .filter { !it.profileId.isNullOrBlank() }
            .associateBy { it.profileId!! }
        val upcomingEpgPrograms = epgProgramDao.countUpcomingPrograms(now)
        val effectiveEpgTtlMs = if (upcomingEpgPrograms < MIN_UPCOMING_EPG_PROGRAMS_FOR_FULL_TTL) {
            epgLowCoverageTtlMs
        } else {
            epgTtlMs
        }
        val meta = readSyncMeta(enabledProfiles)

        var anyPlaylistStale = false
        var anyEpgStale = false
        var hasAnyPopulatedChannels = false
        for (profile in enabledProfiles) {
            val source = sourcesByPid[profile.id]
            val hasChannels = source != null && channelDao.countAllBySource(source.id) > 0
            if (hasChannels) hasAnyPopulatedChannels = true
            val lastPlaylist = listOfNotNull(
                prefs.lastIptvPlaylistSyncAtByProfile[profile.id],
                meta?.playlistLastSyncedByProfile?.get(profile.id),
                source?.lastSyncedEpoch,
            ).maxOrNull()
            if (!hasChannels || lastPlaylist == null || (now - lastPlaylist) !in 0L until playlistTtlMs) {
                anyPlaylistStale = true
            }
            val lastEpg = listOfNotNull(
                prefs.lastIptvEpgSyncAtByProfile[profile.id],
                meta?.epgLastSyncedByProfile?.get(profile.id),
                source?.lastSyncedEpoch?.takeIf { upcomingEpgPrograms > 0 },
            ).maxOrNull()
            if (lastEpg == null || (now - lastEpg) !in 0L until effectiveEpgTtlMs) {
                anyEpgStale = true
            }
        }

        when {
            !anyPlaylistStale && !anyEpgStale -> AutoSyncDecision.SKIPPED_FRESH
            anyPlaylistStale -> {
                syncAllEnabledProfilesInternal(
                    quietOnErrorIfPopulated = true,
                    silentBackground = hasAnyPopulatedChannels,
                )
                AutoSyncDecision.SYNCED_FULL
            }
            else -> {
                syncEpgOnlyForEnabledProfiles(
                    enabledProfiles = enabledProfiles,
                    sourcesByPid = sourcesByPid,
                    existingMeta = meta,
                    silentBackground = true,
                )
                AutoSyncDecision.SYNCED_EPG_ONLY
            }
        }
    }

    suspend fun syncProfile(profileId: String) {
        if (!syncMutex.tryLock()) return
        var activeSource: IptvSourceEntity? = null
        try {
            cleanupOrphanedSyncTempFiles(cacheDirProvider())
            val secrets = vaultRepository.currentSecrets()
            val profile = secrets.effectiveIptvProfiles().firstOrNull { it.id == profileId }
            if (profile == null || !profile.isConfigured) {
                _syncState.value = IptvSyncState.Error("Selected IPTV profile is not configured.", profileId = profileId)
                return
            }
            val prefs = vaultRepository.playbackPrefs.first()
            _syncingProfileId.value = profile.id

            val source = ensureSourceForProfile(profile)
            activeSource = source
            val totalSources = iptvSourceDao.getAllOnce().size
            val epgCoordinator = EpgClearCoordinator(
                clearAllOnFirstBatch = totalSources <= 1,
                channelEpgIdsToReplace = if (totalSources > 1) {
                    collectSourceEpgIds(source.id)
                } else {
                    emptyList()
                },
            )

            val result = executeProfileSync(
                profile = profile,
                source = source,
                prefs = prefs,
                epgCoordinator = epgCoordinator,
            )
            _syncState.value = result
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            activeSource?.let { source ->
                iptvSourceDao.updateSyncStatus(
                    id = source.id,
                    lastSyncedEpoch = source.lastSyncedEpoch,
                    status = STATUS_ERROR,
                )
            }
            _syncState.value = IptvSyncState.Error(
                message = SafeNetworkError.summarize(e),
                profileId = profileId,
            )
        } finally {
            _syncingProfileId.value = null
            _syncProgress.value = null
            syncMutex.unlock()
        }
    }

    suspend fun syncAllEnabledProfiles() {
        syncAllEnabledProfilesInternal(quietOnErrorIfPopulated = false, silentBackground = false)
    }

    private suspend fun syncAllEnabledProfilesInternal(
        quietOnErrorIfPopulated: Boolean,
        silentBackground: Boolean,
    ) {
        if (!syncMutex.tryLock()) return
        try {
            cleanupOrphanedSyncTempFiles(cacheDirProvider())
            val secrets = vaultRepository.currentSecrets()
            val enabledProfiles = secrets.effectiveIptvProfiles().filter { it.enabled && it.isConfigured }
            if (enabledProfiles.isEmpty()) {
                if (!quietOnErrorIfPopulated) {
                    _syncState.value = IptvSyncState.Error("No enabled IPTV source configured.")
                }
                return
            }
            val prefs = vaultRepository.playbackPrefs.first()
            val hadExistingChannels = quietOnErrorIfPopulated && channelDao.countAll().first() > 0
            val epgCoordinator = EpgClearCoordinator(
                clearAllOnFirstBatch = true,
                channelEpgIdsToReplace = emptyList(),
            )

            var totalChannels = 0
            var totalPrograms = 0
            var totalMatched = 0
            var totalVisible = 0
            val warnings = mutableListOf<String>()
            var lastAccountStatus: String? = null
            var lastAccountExpiry: Long? = null
            var anySuccess = false
            var lastError: String? = null
            var lastSyncedAt = nowProvider()

            for (profile in enabledProfiles) {
                var activeSource: IptvSourceEntity? = null
                if (!silentBackground) {
                    _syncingProfileId.value = profile.id
                }
                try {
                    val source = ensureSourceForProfile(profile)
                    activeSource = source
                    val outcome = executeProfileSync(
                        profile = profile,
                        source = source,
                        prefs = prefs,
                        epgCoordinator = epgCoordinator,
                        silentBackground = silentBackground,
                    )
                    anySuccess = true
                    totalChannels += outcome.channelCount
                    totalPrograms += outcome.programCount
                    totalMatched += outcome.matchedChannelCount
                    totalVisible += outcome.visibleChannelCount
                    lastSyncedAt = outcome.syncedAtEpochMillis
                    if (!outcome.warning.isNullOrBlank()) {
                        warnings.add(
                            if (enabledProfiles.size > 1) "${profile.name}: ${outcome.warning}" else outcome.warning,
                        )
                    }
                    if (outcome.accountStatus != null) lastAccountStatus = outcome.accountStatus
                    if (outcome.accountExpiryEpochSeconds != null) lastAccountExpiry = outcome.accountExpiryEpochSeconds
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    val summary = SafeNetworkError.summarize(e)
                    lastError = summary
                    if (!hadExistingChannels) {
                        activeSource?.let { source ->
                            iptvSourceDao.updateSyncStatus(
                                id = source.id,
                                lastSyncedEpoch = source.lastSyncedEpoch,
                                status = STATUS_ERROR,
                            )
                        }
                    }
                    warnings.add("${profile.name}: $summary")
                }
            }

            if (anySuccess) {
                if (!silentBackground) {
                    val summary = if (totalVisible > 0 && (totalPrograms > 0 || totalMatched > 0)) {
                        "EPG matched $totalMatched / $totalVisible channels"
                    } else {
                        null
                    }
                    _syncState.value = IptvSyncState.Success(
                        channelCount = totalChannels,
                        programCount = totalPrograms,
                        syncedAtEpochMillis = lastSyncedAt,
                        warning = warnings.takeIf { it.isNotEmpty() }?.joinToString(" | "),
                        accountStatus = lastAccountStatus,
                        accountExpiryEpochSeconds = lastAccountExpiry,
                        profileId = enabledProfiles.singleOrNull()?.id,
                        matchedChannelCount = totalMatched,
                        visibleChannelCount = totalVisible,
                        epgMatchSummary = summary,
                    )
                }
            } else if (!hadExistingChannels) {
                _syncState.value = IptvSyncState.Error(
                    message = lastError ?: "Failed to sync IPTV profiles.",
                    profileId = enabledProfiles.singleOrNull()?.id,
                )
            } else if (!silentBackground) {
                _syncState.value = IptvSyncState.Idle
            }
        } finally {
            _syncingProfileId.value = null
            _syncProgress.value = null
            syncMutex.unlock()
        }
    }

    private suspend fun syncEpgOnlyForEnabledProfiles(
        enabledProfiles: List<IptvProfileSecret>,
        sourcesByPid: Map<String, IptvSourceEntity>,
        existingMeta: IptvSyncMetaSnapshot?,
        silentBackground: Boolean = true,
    ) {
        if (!syncMutex.tryLock()) return
        val previousState = _syncState.value
        try {
            cleanupOrphanedSyncTempFiles(cacheDirProvider())
            val prefs = vaultRepository.playbackPrefs.first()
            val epgCoordinator = EpgClearCoordinator(
                clearAllOnFirstBatch = true,
                channelEpgIdsToReplace = emptyList(),
            )
            val nowMillis = nowProvider()
            var anyPrograms = 0
            for (profile in enabledProfiles) {
                val source = sourcesByPid[profile.id] ?: continue
                if (!silentBackground) {
                    _syncingProfileId.value = profile.id
                }
                val epgUrls = when (profile.mode) {
                    IptvMode.XTREAM -> {
                        val primary = profile.xmltvUrl.trim().ifBlank {
                            xtreamApiClient.buildDefaultXmltvUrl(
                                serverUrl = profile.serverUrl,
                                username = profile.username,
                                password = profile.password,
                            )
                        }
                        buildXmltvUrlList(primary, profile.extraXmltvUrls)
                    }
                    IptvMode.M3U -> {
                        val explicit = buildXmltvUrlList(profile.xmltvUrl, profile.extraXmltvUrls)
                        if (explicit.isNotEmpty()) {
                            explicit
                        } else {
                            existingMeta?.headerEpgUrlsByProfile?.get(profile.id).orEmpty()
                        }
                    }
                    IptvMode.NONE -> emptyList()
                }
                val outcome = runCatching {
                    syncEpgWaterfall(
                        sourceId = source.id,
                        providerEpgUrls = epgUrls,
                        prefs = prefs,
                        nowMillis = nowMillis,
                        offsetMillis = profile.epgTimeOffsetMinutes.toLong() * 60_000L,
                        epgCoordinator = epgCoordinator,
                        silentBackground = silentBackground,
                    )
                }.getOrNull() ?: continue
                anyPrograms += outcome.programCount
                persistSyncMeta(
                    profileId = profile.id,
                    playlistSyncedAt = null,
                    epgSyncedAt = nowMillis,
                    headerEpgUrls = null,
                )
            }
            if (!silentBackground) {
                if (anyPrograms == 0) {
                    _syncState.value = previousState
                } else {
                    _syncState.value = IptvSyncState.Idle
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            if (!silentBackground) {
                _syncState.value = previousState
            }
        } finally {
            _syncingProfileId.value = null
            _syncProgress.value = null
            syncMutex.unlock()
        }
    }

    private suspend fun executeProfileSync(
        profile: IptvProfileSecret,
        source: IptvSourceEntity,
        prefs: PlaybackPrefs,
        epgCoordinator: EpgClearCoordinator,
        silentBackground: Boolean = false,
    ): IptvSyncState.Success {
        if (!silentBackground) {
            _syncState.value = IptvSyncState.SyncingChannels
            iptvSourceDao.updateSyncStatus(
                id = source.id,
                lastSyncedEpoch = source.lastSyncedEpoch,
                status = STATUS_SYNCING,
            )
        }

        val previousCategories = categoryDao.getBySourceOnce(source.id)
        val previousChannels = channelDao.getBySourceOnce(source.id)
        val categorySnapshot = CategorySnapshot.from(previousCategories)
        val channelSnapshot = ChannelSnapshot.from(previousChannels)

        val result = when (profile.mode) {
            IptvMode.XTREAM -> syncXtreamProfile(
                sourceId = source.id,
                profile = profile,
                prefs = prefs,
                categorySnapshot = categorySnapshot,
                channelSnapshot = channelSnapshot,
                epgCoordinator = epgCoordinator,
                silentBackground = silentBackground,
            )
            IptvMode.M3U -> syncM3uProfile(
                sourceId = source.id,
                profile = profile,
                prefs = prefs,
                categorySnapshot = categorySnapshot,
                channelSnapshot = channelSnapshot,
                epgCoordinator = epgCoordinator,
                silentBackground = silentBackground,
            )
            IptvMode.NONE -> throw IllegalStateException("Profile '${profile.name}' has no IPTV mode configured.")
        }

        val finalDbStatus = if (result.warning == null) {
            STATUS_CONNECTED
        } else {
            STATUS_CONNECTED_NO_EPG
        }
        iptvSourceDao.updateSyncStatus(
            id = source.id,
            lastSyncedEpoch = result.syncedAtEpochMillis,
            status = finalDbStatus,
        )
        persistSyncMeta(
            profileId = profile.id,
            playlistSyncedAt = result.syncedAtEpochMillis,
            epgSyncedAt = result.syncedAtEpochMillis,
            headerEpgUrls = null,
        )
        return result
    }

    private suspend fun syncXtreamProfile(
        sourceId: Long,
        profile: IptvProfileSecret,
        prefs: PlaybackPrefs,
        categorySnapshot: CategorySnapshot,
        channelSnapshot: ChannelSnapshot,
        epgCoordinator: EpgClearCoordinator,
        silentBackground: Boolean = false,
    ): IptvSyncState.Success {
        val profileLabel = profile.name.ifBlank { if (profile.mode == IptvMode.XTREAM) "Xtream IPTV" else "M3U Playlist" }
        if (!silentBackground) {
            emitProgress(profileName = profileLabel, stage = "Connecting", detail = "Connecting to $profileLabel…")
        }
        val accountInfo = xtreamApiClient.getAccountInfo(
            serverUrl = profile.serverUrl,
            username = profile.username,
            password = profile.password,
        )
        if (!accountInfo.isAuthenticated) {
            val statusLabel = accountInfo.userInfo?.status ?: "invalid credentials"
            throw IllegalStateException("Xtream authentication failed ($statusLabel).")
        }

        val remoteCategories = xtreamApiClient.getLiveCategories(
            serverUrl = profile.serverUrl,
            username = profile.username,
            password = profile.password,
        )
        if (!silentBackground) {
            emitProgress(profileName = profileLabel, stage = "Downloading channels", detail = "Starting download…")
        }
        // Download live streams JSON to a temp file BEFORE opening a SQLite write transaction
        // so network latency never blocks concurrent Room reads or holds a write lock.
        val streamsTempFile = xtreamApiClient.downloadLiveStreamsToTempFile(
            serverUrl = profile.serverUrl,
            username = profile.username,
            password = profile.password,
            cacheDir = cacheDirProvider(),
            onBytesDownloaded = { bytes ->
                if (!silentBackground) {
                    emitProgress(
                        profileName = profileLabel,
                        stage = "Downloading channels",
                        detail = "${formatMegabytes(bytes)} downloaded",
                        bytesDownloaded = bytes,
                    )
                }
            },
        )
        if (!silentBackground) {
            emitProgress(profileName = profileLabel, stage = "Saving channels", detail = "Importing live channels…")
        }
        val totalChannels = try {
            runInTransactionIfAvailable {
                channelDao.deleteBySource(sourceId)
                categoryDao.deleteBySource(sourceId)

                if (remoteCategories.isNotEmpty()) {
                    val categoryEntities = remoteCategories.mapIndexed { index, cat ->
                        val preserved = categorySnapshot.find(cat.categoryId, cat.categoryName)
                        CategoryEntity(
                            sourceId = sourceId,
                            externalId = cat.categoryId,
                            name = cat.categoryName,
                            type = CATEGORY_TYPE_LIVE,
                            sortOrder = preserved?.sortOrder ?: index,
                            isHidden = preserved?.isHidden ?: false,
                        )
                    }
                    categoryDao.upsertAll(categoryEntities)
                }

                val categoryMap = categoryDao.getBySourceOnce(sourceId)
                    .associate { it.externalId to it.id }

                var nextIndex = 0
                streamsTempFile.inputStream().use { input ->
                    XtreamStreamingParser.parseLiveStreamsBatched(
                        inputStream = input,
                        batchSize = CHANNEL_BATCH_SIZE,
                    ) { batch ->
                        val entities = ArrayList<ChannelEntity>(batch.size)
                        for (stream in batch) {
                            val index = nextIndex++
                            val streamUrl = xtreamApiClient.buildLiveStreamUrl(
                                serverUrl = profile.serverUrl,
                                username = profile.username,
                                password = profile.password,
                                streamId = stream.streamId,
                                format = prefs.liveStreamFormat,
                            )
                            val preserved = channelSnapshot.find(stream.streamId, streamUrl)
                            entities.add(
                                ChannelEntity(
                                    sourceId = sourceId,
                                    categoryId = stream.categoryId?.let { categoryMap[it] },
                                    externalId = stream.streamId,
                                    epgChannelId = stream.epgChannelId,
                                    name = stream.name,
                                    streamUrl = streamUrl,
                                    logoUrl = stream.streamIcon,
                                    channelNumber = stream.num?.takeIf { it > 0 } ?: (index + 1),
                                    isFavorite = preserved?.isFavorite ?: false,
                                    isHidden = preserved?.isHidden ?: false,
                                    customName = preserved?.customName,
                                    customNumber = preserved?.customNumber,
                                    customEpgChannelId = preserved?.customEpgChannelId,
                                    sortOrder = preserved?.sortOrder ?: index,
                                ),
                            )
                        }
                        channelDao.insertAll(entities)
                        if (!silentBackground) {
                            emitProgress(
                                profileName = profileLabel,
                                stage = "Saving channels",
                                detail = "${formatCount(nextIndex)} channels",
                                channelsSaved = nextIndex,
                            )
                        }
                    }
                }
            }
        } finally {
            runCatching { streamsTempFile.delete() }
        }

        val nowMillis = nowProvider()
        val primaryXmltv = profile.xmltvUrl.trim().ifBlank {
            xtreamApiClient.buildDefaultXmltvUrl(
                serverUrl = profile.serverUrl,
                username = profile.username,
                password = profile.password,
            )
        }
        val epgUrls = buildXmltvUrlList(primaryXmltv, profile.extraXmltvUrls)
        val epgOutcome = syncEpgWaterfall(
            sourceId = sourceId,
            providerEpgUrls = epgUrls,
            prefs = prefs,
            nowMillis = nowMillis,
            offsetMillis = profile.epgTimeOffsetMinutes.toLong() * 60_000L,
            epgCoordinator = epgCoordinator,
            silentBackground = silentBackground,
        )

        return IptvSyncState.Success(
            channelCount = totalChannels,
            programCount = epgOutcome.programCount,
            syncedAtEpochMillis = nowMillis,
            warning = epgOutcome.warning,
            accountStatus = accountInfo.userInfo?.status,
            accountExpiryEpochSeconds = accountInfo.userInfo?.expDate,
            profileId = profile.id,
            matchedChannelCount = epgOutcome.matchedChannelCount,
            visibleChannelCount = epgOutcome.visibleChannelCount,
            epgMatchSummary = epgOutcome.matchSummary,
        )
    }

    private data class M3uImportOutcome(
        val channelCount: Int,
        val headerEpgUrls: List<String>,
    )

    private suspend fun syncM3uProfile(
        sourceId: Long,
        profile: IptvProfileSecret,
        prefs: PlaybackPrefs,
        categorySnapshot: CategorySnapshot,
        channelSnapshot: ChannelSnapshot,
        epgCoordinator: EpgClearCoordinator,
        silentBackground: Boolean = false,
    ): IptvSyncState.Success {
        val profileLabel = profile.name.ifBlank { "M3U Playlist" }
        val importOutcome = if (profile.hasLocalM3u) {
            if (!silentBackground) {
                emitProgress(profileName = profileLabel, stage = "Importing live channels", detail = "Reading uploaded playlist…")
            }
            val localStream = localM3uPlaylistStore?.openInputStream(profile.id)
                ?: throw IllegalStateException("Uploaded M3U playlist file is missing. Re-upload it in the Web Companion.")
            localStream.use { stream ->
                runInTransactionIfAvailable {
                    parseAndPersistM3uStream(
                        sourceId = sourceId,
                        profileLabel = profileLabel,
                        stream = stream,
                        categorySnapshot = categorySnapshot,
                        channelSnapshot = channelSnapshot,
                        silentBackground = silentBackground,
                    )
                }
            }
        } else {
            val m3uUrl = IptvUrlSanitizer.sanitize(profile.m3uUrl)
            require(m3uUrl.isNotBlank()) { "M3U playlist URL is empty." }

            if (!silentBackground) {
                emitProgress(profileName = profileLabel, stage = "Downloading playlist", detail = "Starting download…")
            }
            // Download remote M3U to a temp file BEFORE opening a SQLite write transaction.
            val cacheDir = cacheDirProvider()
            if (!cacheDir.exists()) cacheDir.mkdirs()
            val tempFile = File(cacheDir, "m3u_sync_${java.util.UUID.randomUUID()}.m3u")
            try {
                streamingHttpFetcher.getStream(m3uUrl) { statusCode, stream ->
                    if (statusCode !in 200..299) {
                        throw IllegalStateException("M3U download failed (HTTP $statusCode).")
                    }
                    tempFile.outputStream().buffered(64 * 1024).use { out ->
                        val buffer = ByteArray(64 * 1024)
                        var totalBytes = 0L
                        var lastReportedBytes = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = stream.read(buffer)
                            if (read == -1) break
                            out.write(buffer, 0, read)
                            totalBytes += read
                            if (!silentBackground && totalBytes - lastReportedBytes >= DOWNLOAD_PROGRESS_STEP_BYTES) {
                                lastReportedBytes = totalBytes
                                emitProgress(
                                    profileName = profileLabel,
                                    stage = "Downloading playlist",
                                    detail = "${formatMegabytes(totalBytes)} downloaded",
                                    bytesDownloaded = totalBytes,
                                )
                            }
                        }
                        out.flush()
                        if (!silentBackground && totalBytes > lastReportedBytes) {
                            emitProgress(
                                profileName = profileLabel,
                                stage = "Downloading playlist",
                                detail = "${formatMegabytes(totalBytes)} downloaded",
                                bytesDownloaded = totalBytes,
                            )
                        }
                    }
                }
                if (!silentBackground) {
                    emitProgress(profileName = profileLabel, stage = "Importing live channels", detail = "Parsing playlist…")
                }
                tempFile.inputStream().use { fileStream ->
                    runInTransactionIfAvailable {
                        parseAndPersistM3uStream(
                            sourceId = sourceId,
                            profileLabel = profileLabel,
                            stream = fileStream,
                            categorySnapshot = categorySnapshot,
                            channelSnapshot = channelSnapshot,
                            silentBackground = silentBackground,
                        )
                    }
                }
            } finally {
                runCatching { tempFile.delete() }
            }
        }

        val nowMillis = nowProvider()
        val explicitEpgUrls = buildXmltvUrlList(profile.xmltvUrl, profile.extraXmltvUrls)
        val epgUrls = if (explicitEpgUrls.isNotEmpty()) {
            explicitEpgUrls
        } else {
            importOutcome.headerEpgUrls.distinct()
        }
        if (importOutcome.headerEpgUrls.isNotEmpty()) {
            persistSyncMeta(
                profileId = profile.id,
                playlistSyncedAt = null,
                epgSyncedAt = null,
                headerEpgUrls = importOutcome.headerEpgUrls.distinct(),
            )
        }
        val epgOutcome = syncEpgWaterfall(
            sourceId = sourceId,
            providerEpgUrls = epgUrls,
            prefs = prefs,
            nowMillis = nowMillis,
            offsetMillis = profile.epgTimeOffsetMinutes.toLong() * 60_000L,
            epgCoordinator = epgCoordinator,
            silentBackground = silentBackground,
        )

        return IptvSyncState.Success(
            channelCount = importOutcome.channelCount,
            programCount = epgOutcome.programCount,
            syncedAtEpochMillis = nowMillis,
            warning = epgOutcome.warning,
            profileId = profile.id,
            matchedChannelCount = epgOutcome.matchedChannelCount,
            visibleChannelCount = epgOutcome.visibleChannelCount,
            epgMatchSummary = epgOutcome.matchSummary,
        )
    }

    private suspend fun parseAndPersistM3uStream(
        sourceId: Long,
        profileLabel: String,
        stream: InputStream,
        categorySnapshot: CategorySnapshot,
        channelSnapshot: ChannelSnapshot,
        silentBackground: Boolean = false,
    ): M3uImportOutcome {
        channelDao.deleteBySource(sourceId)
        categoryDao.deleteBySource(sourceId)

        val categoryIdByKey = HashMap<String, Long>()
        val usedChannelNumbers = HashSet<Int>()
        val headerEpgUrls = LinkedHashSet<String>()
        val sha256 = MessageDigest.getInstance("SHA-256")
        var nextChannelOrder = 0
        var nextFallbackNumber = 1
        var skippedVodCount = 0

        m3uParser.parseOnCurrentContext(
            inputStream = stream,
            batchSize = CHANNEL_BATCH_SIZE,
            onHeaderEpgUrls = { detected -> headerEpgUrls.addAll(detected) },
        ) { parsedBatch ->
            val entities = ArrayList<ChannelEntity>(parsedBatch.size)
            for (parsed in parsedBatch) {
                if (isXtreamVodM3uEntry(parsed.streamUrl)) {
                    skippedVodCount++
                    continue
                }
                val categoryId = parsed.groupTitle
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { groupName ->
                        val key = groupName.lowercase()
                        categoryIdByKey[key] ?: run {
                            val externalCatId = "m3u_$key"
                            val preservedCat = categorySnapshot.find(externalCatId, groupName)
                            val insertedId = categoryDao.insert(
                                CategoryEntity(
                                    sourceId = sourceId,
                                    externalId = externalCatId,
                                    name = groupName,
                                    type = CATEGORY_TYPE_LIVE,
                                    sortOrder = preservedCat?.sortOrder ?: categoryIdByKey.size,
                                    isHidden = preservedCat?.isHidden ?: false,
                                ),
                            )
                            categoryIdByKey[key] = insertedId
                            insertedId
                        }
                    }

                val externalId = parsed.tvgId?.takeIf { it.isNotBlank() }
                    ?: stableM3uKeyFast(sha256, parsed.streamUrl)
                val preserved = channelSnapshot.find(externalId, parsed.streamUrl)
                val order = nextChannelOrder++
                val candidateNumber = parsed.channelNumber?.takeIf { it > 0 }
                val resolvedChannelNumber = if (candidateNumber != null && usedChannelNumbers.add(candidateNumber)) {
                    candidateNumber
                } else {
                    while (!usedChannelNumbers.add(nextFallbackNumber)) {
                        nextFallbackNumber++
                    }
                    nextFallbackNumber++
                }

                entities.add(
                    ChannelEntity(
                        sourceId = sourceId,
                        categoryId = categoryId,
                        externalId = externalId,
                        epgChannelId = parsed.tvgId,
                        name = parsed.name,
                        streamUrl = parsed.streamUrl,
                        logoUrl = parsed.logoUrl,
                        channelNumber = resolvedChannelNumber,
                        isFavorite = preserved?.isFavorite ?: false,
                        isHidden = preserved?.isHidden ?: false,
                        customName = preserved?.customName,
                        customNumber = preserved?.customNumber,
                        customEpgChannelId = preserved?.customEpgChannelId,
                        sortOrder = preserved?.sortOrder ?: order,
                    ),
                )
            }
            if (entities.isNotEmpty()) {
                channelDao.insertAll(entities)
            }
            if (!silentBackground) {
                val skippedSuffix = if (skippedVodCount > 0) " (${formatCount(skippedVodCount)} VOD skipped)" else ""
                emitProgress(
                    profileName = profileLabel,
                    stage = "Importing live channels",
                    detail = "${formatCount(nextChannelOrder)} live channels$skippedSuffix",
                    channelsSaved = nextChannelOrder,
                )
            }
        }

        return M3uImportOutcome(
            channelCount = nextChannelOrder,
            headerEpgUrls = headerEpgUrls.toList(),
        )
    }

    private suspend fun syncEpgWaterfall(
        sourceId: Long,
        providerEpgUrls: List<String>,
        prefs: PlaybackPrefs,
        nowMillis: Long,
        offsetMillis: Long,
        epgCoordinator: EpgClearCoordinator,
        silentBackground: Boolean = false,
    ): EpgSyncOutcome {
        val visibleChannels = channelDao.getBySourceOnce(sourceId)
            .filterNot { it.isHidden }
            .toMutableList()
        val categoryNamesById = categoryDao.getBySourceOnce(sourceId).associate { it.id to it.name }
        val customBackupUrls = prefs.customBackupEpgUrls
            .map { it.trim() }
            .filter {
                it.startsWith("http://", ignoreCase = true) ||
                    it.startsWith("https://", ignoreCase = true)
            }
            .distinct()

        val initialDetectedRegions = if (
            prefs.autoEpgFallbackEnabled &&
            visibleChannels.isNotEmpty() &&
            providerEpgUrls.isEmpty() &&
            customBackupUrls.isEmpty()
        ) {
            AutoEpgCatalog.detectPlaylistRegions(
                channels = visibleChannels,
                categoryNamesById = categoryNamesById,
                maxRegions = AutoEpgCatalog.DEFAULT_MAX_REGIONS,
            )
        } else {
            emptyList()
        }

        if (providerEpgUrls.isEmpty() && customBackupUrls.isEmpty() && initialDetectedRegions.isEmpty()) {
            return EpgSyncOutcome(
                programCount = 0,
                warning = null,
                matchedChannelCount = 0,
                visibleChannelCount = visibleChannels.size,
                matchSummary = null,
            )
        }

        if (!silentBackground) {
            _syncState.value = IptvSyncState.SyncingEpg
        }
        val adaptiveWindow = resolveAdaptiveEpgWindow(visibleChannels.size)

        val matchedChannelIds = HashSet<Long>()
        val fetchedUrls = HashSet<String>()
        var totalPrograms = 0
        var providerOrCustomAttempted = false
        val providerWarnings = mutableListOf<String>()
        val fallbackWarnings = mutableListOf<String>()

        suspend fun runFeed(
            epgUrl: String,
            strictChannelFilter: Boolean,
        ): SingleFeedOutcome {
            val cleanUrl = epgUrl.trim()
            if (cleanUrl.isEmpty() || !fetchedUrls.add(cleanUrl.lowercase())) {
                return SingleFeedOutcome(programCount = 0, warning = null, attempted = false)
            }
            return syncSingleXmltvTwoPassNonFatal(
                epgUrl = cleanUrl,
                visibleChannels = visibleChannels,
                categoryNamesById = categoryNamesById,
                matchedChannelIds = matchedChannelIds,
                strictChannelFilter = strictChannelFilter,
                nowMillis = nowMillis,
                pastWindowMillis = adaptiveWindow.pastWindowMillis,
                futureWindowMillis = adaptiveWindow.futureWindowMillis,
                offsetMillis = offsetMillis,
                epgCoordinator = epgCoordinator,
                silentBackground = silentBackground,
            )
        }

        // Stage 1: Provider / explicit XMLTV or M3U header EPG URLs
        for (epgUrl in providerEpgUrls) {
            val outcome = runFeed(epgUrl = epgUrl, strictChannelFilter = false)
            if (outcome.attempted) providerOrCustomAttempted = true
            totalPrograms += outcome.programCount
            if (!outcome.warning.isNullOrBlank()) {
                providerWarnings.add(outcome.warning)
            }
        }

        // Stage 2: User-configured custom backup XMLTV URLs (for still-unmatched visible channels)
        if (customBackupUrls.isNotEmpty()) {
            val unmatchedRemain = visibleChannels.any { it.id !in matchedChannelIds }
            if (unmatchedRemain) {
                for (backupUrl in customBackupUrls) {
                    if (visibleChannels.none { it.id !in matchedChannelIds }) break
                    val outcome = runFeed(epgUrl = backupUrl, strictChannelFilter = true)
                    if (outcome.attempted) providerOrCustomAttempted = true
                    totalPrograms += outcome.programCount
                    if (!outcome.warning.isNullOrBlank()) {
                        fallbackWarnings.add(outcome.warning)
                    }
                }
            }
        }

        // Stage 3: Auto-detected regional fallback feeds (top 3 unmatched regions, primary -> mirror)
        val runStage3 = shouldRunAutoEpgFallback(
            autoEpgEnabled = prefs.autoEpgFallbackEnabled,
            providerOrCustomAttempted = providerOrCustomAttempted,
            matchedChannelCount = matchedChannelIds.size,
            visibleChannelCount = visibleChannels.size,
            programsImported = totalPrograms,
        )
        if (prefs.autoEpgFallbackEnabled && !runStage3 && matchedChannelIds.size < visibleChannels.size) {
            logEpgSync(
                "Auto-EPG Stage 3 skipped (provider matched ${matchedChannelIds.size}/${visibleChannels.size}, " +
                    "programs=$totalPrograms)",
            )
        } else if (runStage3) {
            val unmatchedChannels = visibleChannels.filter { it.id !in matchedChannelIds }
            val regions = if (
                matchedChannelIds.isEmpty() &&
                initialDetectedRegions.isNotEmpty()
            ) {
                initialDetectedRegions
            } else {
                AutoEpgCatalog.detectPlaylistRegions(
                    channels = unmatchedChannels,
                    categoryNamesById = categoryNamesById,
                    maxRegions = AutoEpgCatalog.DEFAULT_MAX_REGIONS,
                )
            }
            logEpgSync("Auto-EPG detected regions=$regions unmatched=${unmatchedChannels.size}/${visibleChannels.size}")
            for (regionCode in regions) {
                if (visibleChannels.none { it.id !in matchedChannelIds }) break
                val feedUrls = AutoEpgCatalog.getUrlsForRegion(regionCode)
                for (candidateUrl in feedUrls) {
                    val outcome = runFeed(epgUrl = candidateUrl, strictChannelFilter = true)
                    totalPrograms += outcome.programCount
                    if (!outcome.warning.isNullOrBlank()) {
                        fallbackWarnings.add(outcome.warning)
                    }
                    if (outcome.attempted && outcome.warning == null && outcome.programCount > 0) {
                        break
                    }
                }
            }
        }

        if (!epgCoordinator.hasCleared && totalPrograms == 0 && providerEpgUrls.isNotEmpty()) {
            epgProgramDao.deleteExpiredBefore(nowMillis - adaptiveWindow.pastWindowMillis)
        }

        val matchedCount = visibleChannels.count { it.id in matchedChannelIds }
        val matchSummary = if (visibleChannels.isNotEmpty() && (totalPrograms > 0 || matchedCount > 0)) {
            "EPG matched $matchedCount / ${visibleChannels.size} channels"
        } else {
            null
        }
        val finalWarning = when {
            totalPrograms > 0 -> null
            providerWarnings.isNotEmpty() -> providerWarnings.joinToString(" | ")
            fallbackWarnings.isNotEmpty() -> fallbackWarnings.first()
            else -> null
        }

        return EpgSyncOutcome(
            programCount = totalPrograms,
            warning = finalWarning,
            matchedChannelCount = matchedCount,
            visibleChannelCount = visibleChannels.size,
            matchSummary = matchSummary,
        )
    }

    private suspend fun syncSingleXmltvTwoPassNonFatal(
        epgUrl: String,
        visibleChannels: MutableList<ChannelEntity>,
        categoryNamesById: Map<Long, String>,
        matchedChannelIds: MutableSet<Long>,
        strictChannelFilter: Boolean,
        nowMillis: Long,
        pastWindowMillis: Long,
        futureWindowMillis: Long,
        offsetMillis: Long,
        epgCoordinator: EpgClearCoordinator,
        silentBackground: Boolean = false,
    ): SingleFeedOutcome {
        val safeFeedLabel = safeLogFeedLabel(epgUrl)
        val startedAtMs = System.nanoTime() / 1_000_000L
        var downloadedTempFile: File? = null
        return try {
            // Download strictly inside Ktor's HTTP stream scope so requestTimeoutMillis closes
            // immediately once the file lands on disk (never canceling Pass 1 / matching / Pass 2).
            val downloadResult = streamingHttpFetcher.getStream(epgUrl) { statusCode, stream ->
                if (statusCode !in 200..299) {
                    DownloadOutcome.HttpError(statusCode)
                } else {
                    val tempFile = xmltvParser.streamToTempFile(
                        inputStream = stream,
                        cacheDir = cacheDirProvider(),
                    )
                    // Assign immediately so even an error/cancellation while closing the HTTP stream deletes it.
                    downloadedTempFile = tempFile
                    DownloadOutcome.Downloaded(tempFile)
                }
            }

            val tempFile = when (downloadResult) {
                is DownloadOutcome.HttpError -> {
                    logEpgSync("Feed $safeFeedLabel HTTP ${downloadResult.statusCode}")
                    return SingleFeedOutcome(
                        programCount = 0,
                        warning = "EPG unavailable (HTTP ${downloadResult.statusCode}); synced channels kept.",
                        attempted = true,
                    )
                }
                is DownloadOutcome.Downloaded -> {
                    downloadedTempFile = downloadResult.file
                    downloadResult.file
                }
            }

            val downloadMs = (System.nanoTime() / 1_000_000L) - startedAtMs
            if (!silentBackground) {
                emitProgress(
                    profileName = safeFeedLabel,
                    stage = "Matching guide",
                    detail = "Scanning $safeFeedLabel…",
                )
            }
            val scanStartMs = System.nanoTime() / 1_000_000L
            val scanResult = xmltvParser.parseChannelsFromFile(tempFile)
            val pass1Ms = (System.nanoTime() / 1_000_000L) - scanStartMs
            if (scanResult.channels.isNotEmpty()) {
                epgChannelIndex.recordChannels(scanResult.channels)
            }

            val pendingAutoMatchByXmltvLower = HashMap<String, MutableList<Int>>()
            val channelsByEffectiveEpgLower = HashMap<String, MutableList<Long>>()
            visibleChannels.forEach { ch ->
                ch.effectiveEpgChannelId?.trim()?.takeIf { it.isNotEmpty() }?.lowercase()?.let { key ->
                    channelsByEffectiveEpgLower.getOrPut(key) { mutableListOf() }.add(ch.id)
                }
            }
            val matchedChannelIdsInThisFeed = HashSet<Long>()
            val insertedXmltvIdsLower = HashSet<String>()

            val matchStartMs = System.nanoTime() / 1_000_000L
            val allowedIds: Set<String>? = if (!scanResult.hasExplicitChannelTags) {
                if (strictChannelFilter) emptySet() else null
            } else {
                val candidates = visibleChannels.mapIndexedNotNull { idx, ch ->
                    val hasManualOverride = !ch.customEpgChannelId.isNullOrBlank()
                    if (ch.id in matchedChannelIds && !hasManualOverride) {
                        null
                    } else {
                        EpgMatchCandidate(
                            channelKey = idx.toString(),
                            channelId = ch.id,
                            name = ch.effectiveName,
                            tvgId = ch.epgChannelId,
                            customEpgChannelId = ch.customEpgChannelId,
                            groupTitle = ch.categoryId?.let { categoryNamesById[it] },
                        )
                    }
                }

                val matchResult = EpgChannelMatcher.match(
                    candidates = candidates,
                    xmltvChannels = scanResult.channels,
                )
                val resolvedAllowed = LinkedHashSet<String>()
                matchResult.matchesByChannelKey.values.forEach { match ->
                    resolvedAllowed.add(match.xmltvChannelId)
                    val idx = match.channelKey.toIntOrNull() ?: return@forEach
                    val channel = visibleChannels.getOrNull(idx) ?: return@forEach
                    val keyLower = match.xmltvChannelId.lowercase()
                    channelsByEffectiveEpgLower.getOrPut(keyLower) { mutableListOf() }.add(channel.id)
                    if (match.pass != EpgMatchPass.MANUAL_OVERRIDE &&
                        channel.customEpgChannelId.isNullOrBlank() &&
                        channel.epgChannelId != match.xmltvChannelId
                    ) {
                        pendingAutoMatchByXmltvLower.getOrPut(keyLower) { mutableListOf() }.add(idx)
                    }
                }

                // Also keep already-assigned effective EPG IDs present in this feed
                val xmltvByLower = scanResult.channels.associateBy { it.id.trim().lowercase() }
                visibleChannels.forEach { ch ->
                    val eff = ch.effectiveEpgChannelId?.trim()?.lowercase() ?: return@forEach
                    xmltvByLower[eff]?.let { resolvedAllowed.add(it.id) }
                }

                resolvedAllowed
            }
            val matchMs = (System.nanoTime() / 1_000_000L) - matchStartMs

            val pass2StartMs = System.nanoTime() / 1_000_000L
            var savedProgramsRunning = 0
            val totalPrograms = if (allowedIds != null && allowedIds.isEmpty()) {
                0
            } else {
                if (!silentBackground) {
                    emitProgress(
                        profileName = safeFeedLabel,
                        stage = "Saving guide",
                        detail = "Importing TV guide…",
                    )
                }
                val seenBatchChannelIds = HashSet<String>()
                xmltvParser.parseProgrammesFromFile(
                    file = tempFile,
                    allowedChannelIds = allowedIds,
                    nowEpochMillis = nowMillis,
                    pastWindowMillis = pastWindowMillis,
                    futureWindowMillis = futureWindowMillis,
                    timeOffsetMillis = offsetMillis,
                    batchSize = EPG_BATCH_SIZE,
                ) { parsedBatch ->
                    val entities = ArrayList<EpgProgramEntity>(parsedBatch.size)
                    for (program in parsedBatch) {
                        if (seenBatchChannelIds.add(program.channelId)) {
                            val idLower = program.channelId.trim().lowercase()
                            insertedXmltvIdsLower.add(idLower)
                            channelsByEffectiveEpgLower[idLower]?.forEach { chId ->
                                matchedChannelIdsInThisFeed.add(chId)
                            }
                        }
                        entities.add(
                            EpgProgramEntity(
                                epgChannelId = program.channelId,
                                title = program.title,
                                description = program.description,
                                category = program.category,
                                startEpoch = program.startEpoch,
                                endEpoch = program.endEpoch,
                                iconUrl = program.iconUrl,
                            ),
                        )
                    }
                    runInTransactionIfAvailable {
                        epgCoordinator.prepareForInsert(epgProgramDao)
                        epgProgramDao.insertAll(entities)
                    }
                    savedProgramsRunning += entities.size
                    if (!silentBackground) {
                        emitProgress(
                            profileName = safeFeedLabel,
                            stage = "Saving guide",
                            detail = "${formatCount(savedProgramsRunning)} programs",
                            programsSaved = savedProgramsRunning,
                        )
                    }
                }
            }
            val pass2Ms = (System.nanoTime() / 1_000_000L) - pass2StartMs

            // Persist auto-matched epgChannelId in ONE transaction using O(1) canonical ID lookup
            // and never overwrite a manual customEpgChannelId override.
            runInTransactionIfAvailable {
                for ((xmltvLower, channelIndices) in pendingAutoMatchByXmltvLower) {
                    if (xmltvLower !in insertedXmltvIdsLower) continue
                    val canonicalId = epgChannelIndex.findCanonicalId(xmltvLower) ?: continue
                    for (idx in channelIndices) {
                        val ch = visibleChannels.getOrNull(idx) ?: continue
                        if (!ch.customEpgChannelId.isNullOrBlank()) continue
                        if (ch.epgChannelId == canonicalId) continue
                        channelDao.updateAutoMatchedEpgChannelId(ch.id, canonicalId)
                        visibleChannels[idx] = ch.copy(epgChannelId = canonicalId)
                    }
                }
            }
            matchedChannelIds.addAll(matchedChannelIdsInThisFeed)

            logEpgSync(
                "Feed $safeFeedLabel xmltvCh=${scanResult.channels.size} allowed=${allowedIds?.size ?: -1} " +
                    "matchedCh=${matchedChannelIdsInThisFeed.size} programs=$totalPrograms " +
                    "dl=${downloadMs}ms p1=${pass1Ms}ms match=${matchMs}ms p2=${pass2Ms}ms",
            )

            SingleFeedOutcome(
                programCount = totalPrograms,
                warning = null,
                attempted = true,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val summary = SafeNetworkError.summarize(e)
            logEpgSync("Feed $safeFeedLabel failed: $summary")
            SingleFeedOutcome(
                programCount = 0,
                warning = "EPG unavailable ($summary); synced channels kept.",
                attempted = true,
            )
        } finally {
            downloadedTempFile?.let { file ->
                runCatching { file.delete() }
            }
        }
    }

    private fun safeLogFeedLabel(url: String): String = runCatching {
        val uri = java.net.URI(url.trim())
        val host = uri.host.orEmpty().ifBlank { "unknown-host" }
        val lastSeg = uri.path.orEmpty().substringAfterLast('/').ifBlank { "feed" }
        "$host/$lastSeg"
    }.getOrDefault("epg-feed")

    private fun logEpgSync(message: String) {
        runCatching {
            android.util.Log.i("VigilEpgSync", message)
        }
    }

    private sealed interface DownloadOutcome {
        data class HttpError(val statusCode: Int) : DownloadOutcome
        data class Downloaded(val file: File) : DownloadOutcome
    }

    private suspend fun collectSourceEpgIds(sourceId: Long): List<String> =
        channelDao.getBySourceOnce(sourceId)
            .flatMap { listOfNotNull(it.epgChannelId, it.customEpgChannelId) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    private fun buildXmltvUrlList(primaryUrl: String, extraUrls: List<String>): List<String> =
        buildList {
            IptvUrlSanitizer.sanitize(primaryUrl).takeIf { it.isNotEmpty() }?.let { add(it) }
            extraUrls.forEach { raw ->
                IptvUrlSanitizer.sanitize(raw).takeIf { it.isNotEmpty() }?.let { add(it) }
            }
        }.distinct()

    private suspend fun ensureSourceForProfile(profile: IptvProfileSecret): IptvSourceEntity {
        val byProfile = iptvSourceDao.getByProfileId(profile.id)
        val existing = byProfile ?: iptvSourceDao.getAllOnce().firstOrNull { it.profileId.isNullOrBlank() }
        val now = nowProvider()
        val hasEpg = profile.xmltvUrl.isNotBlank() || profile.extraXmltvUrls.isNotEmpty()
        val displayServer = when (profile.mode) {
            IptvMode.XTREAM -> SecretMasker.maskUrlForDisplay(profile.serverUrl)
            IptvMode.M3U -> "vault://m3u"
            IptvMode.NONE -> throw IllegalStateException("No IPTV source configured.")
        }
        val stub = IptvSourceEntity(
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
            lastSyncedEpoch = existing?.takeIf { it.type == profile.mode.name }?.lastSyncedEpoch,
            status = existing?.takeIf { it.type == profile.mode.name }?.status ?: STATUS_READY_TO_SYNC,
            createdAtEpoch = existing?.createdAtEpoch ?: now,
        )
        val rowId = iptvSourceDao.upsert(stub)
        val resolvedId = existing?.id ?: rowId
        return iptvSourceDao.getById(resolvedId) ?: stub.copy(id = resolvedId)
    }

    private fun stableM3uKeyFast(digest: MessageDigest, streamUrl: String): String {
        digest.reset()
        val hash = digest.digest(streamUrl.toByteArray(Charsets.UTF_8))
        val chars = CharArray(20)
        chars[0] = 'm'
        chars[1] = '3'
        chars[2] = 'u'
        chars[3] = '_'
        for (i in 0 until 8) {
            val v = hash[i].toInt() and 0xFF
            chars[4 + (i * 2)] = HEX_CHARS[v ushr 4]
            chars[5 + (i * 2)] = HEX_CHARS[v and 0x0F]
        }
        return String(chars)
    }

    private class EpgClearCoordinator(
        private val clearAllOnFirstBatch: Boolean,
        private val channelEpgIdsToReplace: List<String>,
    ) {
        var hasCleared: Boolean = false
            private set

        suspend fun prepareForInsert(epgProgramDao: EpgProgramDao) {
            if (hasCleared) return
            hasCleared = true
            if (clearAllOnFirstBatch) {
                epgProgramDao.deleteAll()
            } else {
                channelEpgIdsToReplace.chunked(SQLITE_IN_CHUNK_SIZE).forEach { chunk ->
                    epgProgramDao.deleteByChannelIds(chunk)
                }
            }
        }
    }

    private data class CategoryCustomization(
        val isHidden: Boolean,
        val sortOrder: Int,
    )

    private class CategorySnapshot(
        private val byExternalId: Map<String, CategoryCustomization>,
        private val byNameLower: Map<String, CategoryCustomization>,
    ) {
        fun find(externalId: String, name: String): CategoryCustomization? =
            byExternalId[externalId] ?: byNameLower[name.trim().lowercase()]

        companion object {
            fun from(categories: List<CategoryEntity>): CategorySnapshot {
                val byExt = HashMap<String, CategoryCustomization>(categories.size)
                val byName = HashMap<String, CategoryCustomization>(categories.size)
                categories.forEach { cat ->
                    val custom = CategoryCustomization(isHidden = cat.isHidden, sortOrder = cat.sortOrder)
                    byExt[cat.externalId] = custom
                    byName[cat.name.trim().lowercase()] = custom
                }
                return CategorySnapshot(byExt, byName)
            }
        }
    }

    private data class ChannelCustomization(
        val isFavorite: Boolean,
        val isHidden: Boolean,
        val customName: String?,
        val customNumber: Int?,
        val customEpgChannelId: String?,
        val sortOrder: Int,
    )

    private class ChannelSnapshot(
        private val byExternalId: Map<String, ChannelCustomization>,
        private val byStreamUrl: Map<String, ChannelCustomization>,
    ) {
        fun find(externalId: String, streamUrl: String): ChannelCustomization? =
            byExternalId[externalId] ?: byStreamUrl[streamUrl]

        companion object {
            fun from(channels: List<ChannelEntity>): ChannelSnapshot {
                val byExt = HashMap<String, ChannelCustomization>()
                val byUrl = HashMap<String, ChannelCustomization>()
                channels.forEach { ch ->
                    val hasCustomization = ch.isFavorite ||
                        ch.isHidden ||
                        ch.customName != null ||
                        ch.customNumber != null ||
                        ch.customEpgChannelId != null
                    if (!hasCustomization) return@forEach
                    val custom = ChannelCustomization(
                        isFavorite = ch.isFavorite,
                        isHidden = ch.isHidden,
                        customName = ch.customName,
                        customNumber = ch.customNumber,
                        customEpgChannelId = ch.customEpgChannelId,
                        sortOrder = ch.sortOrder,
                    )
                    byExt[ch.externalId] = custom
                    byUrl[ch.streamUrl] = custom
                }
                return ChannelSnapshot(byExt, byUrl)
            }
        }
    }

    private data class SingleFeedOutcome(
        val programCount: Int,
        val warning: String?,
        val attempted: Boolean,
    )

    private data class EpgSyncOutcome(
        val programCount: Int,
        val warning: String?,
        val matchedChannelCount: Int = 0,
        val visibleChannelCount: Int = 0,
        val matchSummary: String? = null,
    )

    private suspend fun computeIptvMetaFingerprint(
        profilesOverride: List<IptvProfileSecret>? = null,
    ): String {
        val profiles = profilesOverride
            ?: vaultRepository.currentSecrets().effectiveIptvProfiles().filter { it.enabled && it.isConfigured }
        val keys = profiles.sortedBy { it.id }.map { p ->
            "${p.id}|${p.mode.name}|${p.serverUrl.trim()}|${p.m3uUrl.trim()}|${p.hasLocalM3u}|${p.localM3uFilename.trim()}|${p.xmltvUrl.trim()}"
        }
        return StartupConfigFingerprint.compute(
            tmdbApiKey = "",
            enabledAddonManifestUrls = emptyList(),
            playlistSourceIds = keys,
            activeProfileId = null,
        )
    }

    private suspend fun readSyncMeta(
        profilesOverride: List<IptvProfileSecret>? = null,
    ): IptvSyncMetaSnapshot? {
        val cache = startupSnapshotCache ?: return null
        val fp = computeIptvMetaFingerprint(profilesOverride)
        return cache.readIptvSyncMeta(fp)?.payload
    }

    private suspend fun persistSyncMeta(
        profileId: String,
        playlistSyncedAt: Long?,
        epgSyncedAt: Long?,
        headerEpgUrls: List<String>?,
    ) {
        if (playlistSyncedAt != null || epgSyncedAt != null) {
            runCatching {
                vaultRepository.updatePlaybackPrefs { current ->
                    current.copy(
                        lastIptvPlaylistSyncAtByProfile = if (playlistSyncedAt != null) {
                            current.lastIptvPlaylistSyncAtByProfile + (profileId to playlistSyncedAt)
                        } else {
                            current.lastIptvPlaylistSyncAtByProfile
                        },
                        lastIptvEpgSyncAtByProfile = if (epgSyncedAt != null) {
                            current.lastIptvEpgSyncAtByProfile + (profileId to epgSyncedAt)
                        } else {
                            current.lastIptvEpgSyncAtByProfile
                        },
                    )
                }
            }
        }
        val cache = startupSnapshotCache ?: return
        val fp = computeIptvMetaFingerprint()
        val existing = cache.readIptvSyncMeta(fp)?.payload ?: IptvSyncMetaSnapshot()
        val nextPlaylists = if (playlistSyncedAt != null) {
            existing.playlistLastSyncedByProfile + (profileId to playlistSyncedAt)
        } else {
            existing.playlistLastSyncedByProfile
        }
        val nextEpg = if (epgSyncedAt != null) {
            existing.epgLastSyncedByProfile + (profileId to epgSyncedAt)
        } else {
            existing.epgLastSyncedByProfile
        }
        val nextHeaders = if (headerEpgUrls != null) {
            existing.headerEpgUrlsByProfile + (profileId to headerEpgUrls)
        } else {
            existing.headerEpgUrlsByProfile
        }
        cache.writeIptvSyncMeta(
            meta = IptvSyncMetaSnapshot(
                playlistLastSyncedByProfile = nextPlaylists,
                epgLastSyncedByProfile = nextEpg,
                headerEpgUrlsByProfile = nextHeaders,
            ),
            configFingerprint = fp,
            cachedAtEpochMs = nowProvider(),
        )
    }

    private suspend fun clearEpgTimestampsInMeta() {
        runCatching {
            vaultRepository.updatePlaybackPrefs { current ->
                current.copy(lastIptvEpgSyncAtByProfile = emptyMap())
            }
        }
        val cache = startupSnapshotCache ?: return
        val fp = computeIptvMetaFingerprint()
        val existing = cache.readIptvSyncMeta(fp)?.payload ?: return
        cache.writeIptvSyncMeta(
            meta = existing.copy(epgLastSyncedByProfile = emptyMap()),
            configFingerprint = fp,
            cachedAtEpochMs = nowProvider(),
        )
    }

    companion object {
        const val PLAYLIST_AUTO_SYNC_INTERVAL_MS = 24L * 60L * 60L * 1_000L
        const val EPG_AUTO_SYNC_INTERVAL_MS = 24L * 60L * 60L * 1_000L
        const val EPG_LOW_COVERAGE_AUTO_SYNC_INTERVAL_MS = 12L * 60L * 60L * 1_000L
        const val MIN_UPCOMING_EPG_PROGRAMS_FOR_FULL_TTL = 5
        const val DEFAULT_PLAYLIST_SYNC_TTL_MS = PLAYLIST_AUTO_SYNC_INTERVAL_MS
        const val DEFAULT_EPG_SYNC_TTL_MS = EPG_AUTO_SYNC_INTERVAL_MS
        const val LARGE_PLAYLIST_EPG_CHANNEL_THRESHOLD = 5_000
        const val LARGE_PLAYLIST_PAST_WINDOW_MILLIS = 2L * 60L * 60L * 1_000L
        const val LARGE_PLAYLIST_FUTURE_WINDOW_MILLIS = 24L * 60L * 60L * 1_000L
        const val AUTO_EPG_SKIP_MIN_MATCHED_CHANNELS = 1_000
        private const val CHANNEL_BATCH_SIZE = 500
        private const val EPG_BATCH_SIZE = 2_500
        private const val SQLITE_IN_CHUNK_SIZE = 500
        private const val DOWNLOAD_PROGRESS_STEP_BYTES = 256L * 1024L
        private const val HEX_CHARS = "0123456789abcdef"
        private const val CATEGORY_TYPE_LIVE = "LIVE"
        const val STATUS_READY_TO_SYNC = "READY_TO_SYNC"
        const val STATUS_SYNCING = "SYNCING"
        const val STATUS_CONNECTED = "CONNECTED"
        const val STATUS_CONNECTED_NO_EPG = "CONNECTED_NO_EPG"
        const val STATUS_ERROR = "ERROR"
    }
}

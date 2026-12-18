package com.nextv.data.iptv

import com.nextv.core.crypto.IptvMode
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.SecretMasker
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.crypto.VaultSecrets
import com.nextv.core.network.SafeNetworkError
import com.nextv.core.network.StreamingHttpFetcher
import com.nextv.data.db.dao.CategoryDao
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.dao.IptvSourceDao
import com.nextv.data.db.entity.CategoryEntity
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.EpgProgramEntity
import com.nextv.data.db.entity.IptvSourceEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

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
    ) : IptvSyncState

    data class Error(val message: String) : IptvSyncState
}

/**
 * Coordinates Live IPTV playlist/API sync and non-fatal streaming XMLTV EPG updates
 * into Room while preserving user channel favorites across re-syncs.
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
) : IptvRepositoryContract {

    @Inject
    constructor(
        vaultRepository: VaultRepository,
        iptvSourceDao: IptvSourceDao,
        categoryDao: CategoryDao,
        channelDao: ChannelDao,
        epgProgramDao: EpgProgramDao,
        xtreamApiClient: XtreamApiClient,
        streamingHttpFetcher: StreamingHttpFetcher,
        m3uParser: M3uStreamingParser,
        xmltvParser: XmltvStreamingParser,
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
    )

    private val syncMutex = Mutex()
    private val _syncState = MutableStateFlow<IptvSyncState>(IptvSyncState.Idle)
    val syncState: StateFlow<IptvSyncState> = _syncState.asStateFlow()

    override suspend fun syncSource(sourceId: Long) {
        syncNow()
    }

    suspend fun clearEpgAndReset() {
        epgProgramDao.deleteAll()
        _syncState.value = IptvSyncState.Idle
    }

    suspend fun syncNow() {
        if (!syncMutex.tryLock()) return
        var activeSource: IptvSourceEntity? = null
        try {
            val secrets = vaultRepository.currentSecrets()
            if (!secrets.isIptvConfigured) {
                _syncState.value = IptvSyncState.Error("No IPTV source configured.")
                return
            }
            val prefs = vaultRepository.playbackPrefs.first()
            val source = ensureActiveSource(secrets)
            activeSource = source

            _syncState.value = IptvSyncState.SyncingChannels
            iptvSourceDao.updateSyncStatus(
                id = source.id,
                lastSyncedEpoch = source.lastSyncedEpoch,
                status = STATUS_SYNCING,
            )

            val favExternalIds = channelDao.getFavoriteExternalIds(source.id).toSet()
            val favStreamUrls = channelDao.getFavoriteStreamUrls(source.id).toSet()

            val result = when (secrets.activeIptvMode) {
                IptvMode.XTREAM -> syncXtream(
                    sourceId = source.id,
                    secrets = secrets,
                    prefs = prefs,
                    favExternalIds = favExternalIds,
                    favStreamUrls = favStreamUrls,
                )
                IptvMode.M3U -> syncM3u(
                    sourceId = source.id,
                    secrets = secrets,
                    favExternalIds = favExternalIds,
                    favStreamUrls = favStreamUrls,
                )
                IptvMode.NONE -> throw IllegalStateException("No IPTV source configured.")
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
            _syncState.value = IptvSyncState.Error(SafeNetworkError.summarize(e))
        } finally {
            syncMutex.unlock()
        }
    }

    private suspend fun syncXtream(
        sourceId: Long,
        secrets: VaultSecrets,
        prefs: PlaybackPrefs,
        favExternalIds: Set<String>,
        favStreamUrls: Set<String>,
    ): IptvSyncState.Success {
        val accountInfo = xtreamApiClient.getAccountInfo(
            serverUrl = secrets.serverUrl,
            username = secrets.username,
            password = secrets.password,
        )
        if (!accountInfo.isAuthenticated) {
            val statusLabel = accountInfo.userInfo?.status ?: "invalid credentials"
            throw IllegalStateException("Xtream authentication failed ($statusLabel).")
        }

        val remoteCategories = xtreamApiClient.getLiveCategories(
            serverUrl = secrets.serverUrl,
            username = secrets.username,
            password = secrets.password,
        )
        val remoteStreams = xtreamApiClient.getLiveStreams(
            serverUrl = secrets.serverUrl,
            username = secrets.username,
            password = secrets.password,
        )

        channelDao.deleteBySource(sourceId)
        categoryDao.deleteBySource(sourceId)

        if (remoteCategories.isNotEmpty()) {
            val categoryEntities = remoteCategories.mapIndexed { index, cat ->
                CategoryEntity(
                    sourceId = sourceId,
                    externalId = cat.categoryId,
                    name = cat.categoryName,
                    type = CATEGORY_TYPE_LIVE,
                    sortOrder = index,
                )
            }
            categoryDao.upsertAll(categoryEntities)
        }

        val categoryMap = categoryDao.getBySource(sourceId)
            .first()
            .associate { it.externalId to it.id }

        val channelEntities = remoteStreams.mapIndexed { index, stream ->
            val streamUrl = xtreamApiClient.buildLiveStreamUrl(
                serverUrl = secrets.serverUrl,
                username = secrets.username,
                password = secrets.password,
                streamId = stream.streamId,
                format = prefs.liveStreamFormat,
            )
            ChannelEntity(
                sourceId = sourceId,
                categoryId = stream.categoryId?.let { categoryMap[it] },
                externalId = stream.streamId,
                epgChannelId = stream.epgChannelId,
                name = stream.name,
                streamUrl = streamUrl,
                logoUrl = stream.streamIcon,
                channelNumber = stream.num,
                isFavorite = stream.streamId in favExternalIds || streamUrl in favStreamUrls,
                sortOrder = index,
            )
        }
        channelEntities.chunked(CHANNEL_BATCH_SIZE).forEach { chunk ->
            channelDao.insertAll(chunk)
        }

        _syncState.value = IptvSyncState.SyncingEpg
        val nowMillis = nowProvider()
        val xmltvUrl = secrets.xmltvUrl.trim().ifBlank {
            xtreamApiClient.buildDefaultXmltvUrl(
                serverUrl = secrets.serverUrl,
                username = secrets.username,
                password = secrets.password,
            )
        }
        val epgOutcome = syncXmltvNonFatal(epgUrl = xmltvUrl, nowMillis = nowMillis)

        return IptvSyncState.Success(
            channelCount = channelEntities.size,
            programCount = epgOutcome.programCount,
            syncedAtEpochMillis = nowMillis,
            warning = epgOutcome.warning,
            accountStatus = accountInfo.userInfo?.status,
            accountExpiryEpochSeconds = accountInfo.userInfo?.expDate,
        )
    }

    private suspend fun syncM3u(
        sourceId: Long,
        secrets: VaultSecrets,
        favExternalIds: Set<String>,
        favStreamUrls: Set<String>,
    ): IptvSyncState.Success {
        val m3uUrl = secrets.m3uUrl.trim()
        require(m3uUrl.isNotBlank()) { "M3U playlist URL is empty." }

        val syncedChannelCount = streamingHttpFetcher.getStream(m3uUrl) { statusCode, stream ->
            if (statusCode !in 200..299) {
                throw IllegalStateException("M3U download failed (HTTP $statusCode).")
            }

            channelDao.deleteBySource(sourceId)
            categoryDao.deleteBySource(sourceId)

            val categoryIdByKey = HashMap<String, Long>()
            var nextChannelOrder = 0

            m3uParser.parse(stream, batchSize = CHANNEL_BATCH_SIZE) { parsedBatch ->
                val entities = ArrayList<ChannelEntity>(parsedBatch.size)
                for (parsed in parsedBatch) {
                    val categoryId = parsed.groupTitle
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { groupName ->
                            val key = groupName.lowercase()
                            categoryIdByKey[key] ?: run {
                                val insertedId = categoryDao.insert(
                                    CategoryEntity(
                                        sourceId = sourceId,
                                        externalId = "m3u_$key",
                                        name = groupName,
                                        type = CATEGORY_TYPE_LIVE,
                                        sortOrder = categoryIdByKey.size,
                                    ),
                                )
                                categoryIdByKey[key] = insertedId
                                insertedId
                            }
                        }

                    val externalId = parsed.tvgId?.takeIf { it.isNotBlank() }
                        ?: stableM3uKey(parsed.streamUrl)
                    val isFav = externalId in favExternalIds || parsed.streamUrl in favStreamUrls

                    entities.add(
                        ChannelEntity(
                            sourceId = sourceId,
                            categoryId = categoryId,
                            externalId = externalId,
                            epgChannelId = parsed.tvgId,
                            name = parsed.name,
                            streamUrl = parsed.streamUrl,
                            logoUrl = parsed.logoUrl,
                            channelNumber = parsed.channelNumber,
                            isFavorite = isFav,
                            sortOrder = nextChannelOrder++,
                        ),
                    )
                }
                channelDao.insertAll(entities)
            }
        }

        val nowMillis = nowProvider()
        val xmltvUrl = secrets.xmltvUrl.trim()
        val epgOutcome = if (xmltvUrl.isNotBlank()) {
            _syncState.value = IptvSyncState.SyncingEpg
            syncXmltvNonFatal(epgUrl = xmltvUrl, nowMillis = nowMillis)
        } else {
            EpgSyncOutcome(programCount = 0, warning = null)
        }

        return IptvSyncState.Success(
            channelCount = syncedChannelCount,
            programCount = epgOutcome.programCount,
            syncedAtEpochMillis = nowMillis,
            warning = epgOutcome.warning,
        )
    }

    private suspend fun syncXmltvNonFatal(
        epgUrl: String,
        nowMillis: Long,
    ): EpgSyncOutcome = try {
        streamingHttpFetcher.getStream(epgUrl) { statusCode, stream ->
            if (statusCode !in 200..299) {
                return@getStream EpgSyncOutcome(
                    programCount = 0,
                    warning = "EPG unavailable (HTTP $statusCode); synced channels kept.",
                )
            }
            var clearedExisting = false
            val totalPrograms = xmltvParser.parse(
                inputStream = stream,
                nowEpochMillis = nowMillis,
                batchSize = EPG_BATCH_SIZE,
            ) { parsedBatch ->
                if (!clearedExisting) {
                    epgProgramDao.deleteAll()
                    clearedExisting = true
                }
                val entities = parsedBatch.map { program ->
                    EpgProgramEntity(
                        epgChannelId = program.channelId,
                        title = program.title,
                        description = program.description,
                        category = program.category,
                        startEpoch = program.startEpoch,
                        endEpoch = program.endEpoch,
                        iconUrl = program.iconUrl,
                    )
                }
                epgProgramDao.insertAll(entities)
            }
            if (!clearedExisting) {
                epgProgramDao.deleteExpiredBefore(
                    nowMillis - XmltvStreamingParser.DEFAULT_PAST_WINDOW_MILLIS,
                )
            }
            EpgSyncOutcome(programCount = totalPrograms, warning = null)
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: Exception) {
        EpgSyncOutcome(
            programCount = 0,
            warning = "EPG unavailable (${SafeNetworkError.summarize(e)}); synced channels kept.",
        )
    }

    private suspend fun ensureActiveSource(secrets: VaultSecrets): IptvSourceEntity {
        val existing = iptvSourceDao.getPrimary()
        if (existing != null && existing.type == secrets.activeIptvMode.name) {
            return existing
        }
        val now = nowProvider()
        val stub = when (secrets.activeIptvMode) {
            IptvMode.XTREAM -> IptvSourceEntity(
                id = existing?.id ?: 0L,
                name = "Xtream IPTV",
                type = IptvMode.XTREAM.name,
                serverUrl = SecretMasker.maskUrlForDisplay(secrets.serverUrl),
                epgUrl = if (secrets.xmltvUrl.isNotBlank()) "vault://xmltv" else null,
                credentialKey = "vault:xtream",
                isEnabled = true,
                lastSyncedEpoch = null,
                status = STATUS_READY_TO_SYNC,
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
                lastSyncedEpoch = null,
                status = STATUS_READY_TO_SYNC,
                createdAtEpoch = existing?.createdAtEpoch ?: now,
            )
            IptvMode.NONE -> throw IllegalStateException("No IPTV source configured.")
        }
        val rowId = iptvSourceDao.upsert(stub)
        val resolvedId = existing?.id ?: rowId
        return iptvSourceDao.getById(resolvedId) ?: stub.copy(id = resolvedId)
    }

    private fun stableM3uKey(streamUrl: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(streamUrl.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
        return "m3u_${hex.take(16)}"
    }

    private data class EpgSyncOutcome(
        val programCount: Int,
        val warning: String?,
    )

    companion object {
        private const val CHANNEL_BATCH_SIZE = 500
        private const val EPG_BATCH_SIZE = 1_000
        private const val CATEGORY_TYPE_LIVE = "LIVE"
        const val STATUS_READY_TO_SYNC = "READY_TO_SYNC"
        const val STATUS_SYNCING = "SYNCING"
        const val STATUS_CONNECTED = "CONNECTED"
        const val STATUS_CONNECTED_NO_EPG = "CONNECTED_NO_EPG"
        const val STATUS_ERROR = "ERROR"
    }
}

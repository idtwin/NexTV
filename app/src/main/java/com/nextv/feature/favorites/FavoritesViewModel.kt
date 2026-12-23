package com.nextv.feature.favorites

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.dao.VodFavoriteDao
import com.nextv.data.db.dao.WatchProgressDao
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.WatchProgressEntity
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.data.metadata.WatchTrackingKeys
import com.nextv.data.metadata.WatchTrackingRepository
import com.nextv.feature.epg.EpgGridBuilder
import com.nextv.feature.vod.VodPosterItem
import com.nextv.feature.vod.toVodPosterItem
import com.nextv.player.PlaybackRequest
import com.nextv.player.formatDurationMs
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ContinueWatchingCardUi(
    val mediaKey: String,
    val title: String,
    val mediaTypeLabel: String,
    val posterUrl: String?,
    val progressFraction: Float,
    val remainingLabel: String,
    val playbackRequest: PlaybackRequest.VodStream,
    val tmdbId: Int? = null,
    val newEpisodeCount: Int = 0,
)

data class FavoriteChannelCardUi(
    val channel: ChannelEntity,
    val programTitle: String,
    val programSubtitle: String,
    val progressFraction: Float,
    val hasGuideData: Boolean,
    val playbackRequest: PlaybackRequest.LiveChannel,
)

data class FavoritesUiState(
    val continueWatching: List<ContinueWatchingCardUi> = emptyList(),
    val favoriteChannels: List<FavoriteChannelCardUi> = emptyList(),
    val watchlistItems: List<VodPosterItem> = emptyList(),
    val watchedKeys: Set<String> = emptySet(),
    val unwatchedEpisodeCounts: Map<Int, Int> = emptyMap(),
)

@HiltViewModel
class FavoritesViewModel internal constructor(
    private val watchProgressDao: WatchProgressDao,
    private val channelDao: ChannelDao,
    epgProgramDao: EpgProgramDao,
    private val vodFavoriteDao: VodFavoriteDao,
    private val epgQueryHelper: EpgQueryHelper,
    private val nowProvider: () -> Long,
    watchTrackingRepository: WatchTrackingRepository? = null,
) : ViewModel() {

    @Inject
    constructor(
        watchProgressDao: WatchProgressDao,
        channelDao: ChannelDao,
        epgProgramDao: EpgProgramDao,
        vodFavoriteDao: VodFavoriteDao,
        epgQueryHelper: EpgQueryHelper,
        watchTrackingRepository: WatchTrackingRepository,
    ) : this(
        watchProgressDao = watchProgressDao,
        channelDao = channelDao,
        epgProgramDao = epgProgramDao,
        vodFavoriteDao = vodFavoriteDao,
        epgQueryHelper = epgQueryHelper,
        nowProvider = System::currentTimeMillis,
        watchTrackingRepository = watchTrackingRepository,
    )

    init {
        watchTrackingRepository?.let { repo ->
            viewModelScope.launch {
                combine(
                    vodFavoriteDao.getAll(),
                    watchProgressDao.getRecent(MAX_PROGRESS_ITEMS),
                ) { favorites, progress ->
                    buildSet {
                        favorites.forEach { fav ->
                            if (fav.mediaType.equals("tv", ignoreCase = true) && fav.tmdbId > 0L) {
                                add(fav.tmdbId.toInt())
                            }
                        }
                        progress.forEach { prog ->
                            if (!prog.isCompleted &&
                                (prog.mediaType.equals("tv", ignoreCase = true) || prog.mediaType.equals("series", ignoreCase = true))
                            ) {
                                WatchTrackingKeys.parseSeriesTmdbId(prog.mediaKey)?.let { add(it) }
                            }
                        }
                    }
                }
                    .distinctUntilChanged()
                    .collect { seriesIds ->
                        if (seriesIds.isNotEmpty()) {
                            repo.refreshSeriesEpisodeCounts(seriesIds)
                        }
                    }
            }
        }
    }

    private val trackingSignalsFlow = combine(
        watchTrackingRepository?.observeWatchedKeys() ?: flowOf(emptySet()),
        watchTrackingRepository?.observeUnwatchedEpisodeCounts() ?: flowOf(emptyMap()),
    ) { watchedKeys, unwatchedCounts ->
        watchedKeys to unwatchedCounts
    }

    val uiState: StateFlow<FavoritesUiState> = combine(
        watchProgressDao.getRecent(MAX_PROGRESS_ITEMS),
        channelDao.getFavorites(),
        epgProgramDao.observeCount(),
        vodFavoriteDao.getAll(),
        trackingSignalsFlow,
    ) { progressList, favChannels, _, vodFavorites, (watchedKeys, unwatchedCounts) ->
        val nowMs = nowProvider()
        val continueCards = progressList
            .filterNot { it.isCompleted }
            .map { it.toContinueCard(unwatchedCounts) }

        val epgIds = favChannels.mapNotNull { it.effectiveEpgChannelId }
        val programsByEpgId = if (epgIds.isEmpty()) {
            emptyMap()
        } else {
            val anchor = EpgGridBuilder.floorToHalfHour(nowMs)
            epgQueryHelper.loadProgramsInWindow(
                epgChannelIds = epgIds,
                windowStartEpoch = anchor,
                windowEndEpoch = anchor + EpgGridBuilder.HALF_HOUR_MS,
            )
        }

        val favOrderIds = favChannels.map { it.id }
        val channelCards = favChannels.map { channel ->
            val programs = channel.effectiveEpgChannelId?.let { programsByEpgId[it].orEmpty() }.orEmpty()
            val activeProgram = programs.firstOrNull { nowMs in it.startEpoch until it.endEpoch }
            val progress = activeProgram?.let {
                EpgQueryHelper.computeElapsedProgress(it.startEpoch, it.endEpoch, nowMs)
            } ?: 0f
            val subtitle = activeProgram?.let { EpgQueryHelper.formatClockRange(it.startEpoch, it.endEpoch) }
                ?: "No guide data"

            FavoriteChannelCardUi(
                channel = channel,
                programTitle = activeProgram?.title ?: "Live Broadcast",
                programSubtitle = subtitle,
                progressFraction = progress,
                hasGuideData = activeProgram != null,
                playbackRequest = PlaybackRequest.LiveChannel(
                    channelId = channel.id,
                    streamUrl = channel.streamUrl,
                    channelName = channel.effectiveName,
                    logoUrl = channel.logoUrl,
                    currentProgramTitle = activeProgram?.title,
                    channelIdsOrder = favOrderIds,
                ),
            )
        }

        val watchlistCards = vodFavorites.map { it.toVodPosterItem() }

        FavoritesUiState(
            continueWatching = continueCards,
            favoriteChannels = channelCards,
            watchlistItems = watchlistCards,
            watchedKeys = watchedKeys,
            unwatchedEpisodeCounts = unwatchedCounts,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = FavoritesUiState(),
    )

    fun removeWatchProgress(mediaKey: String) {
        viewModelScope.launch {
            watchProgressDao.deleteByMediaKey(mediaKey)
        }
    }

    fun removeFavoriteChannel(channelId: Long) {
        viewModelScope.launch {
            channelDao.setFavorite(channelId = channelId, isFavorite = false)
        }
    }

    fun removeVodFavorite(mediaKey: String) {
        viewModelScope.launch {
            vodFavoriteDao.deleteByMediaKey(mediaKey)
        }
    }

    private fun WatchProgressEntity.toContinueCard(
        unwatchedCounts: Map<Int, Int>,
    ): ContinueWatchingCardUi {
        val fraction = if (durationMs > 0L) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0.1f
        }
        val remaining = if (durationMs > positionMs) {
            val leftMin = ((durationMs - positionMs) / 60_000L).coerceAtLeast(1L)
            "${leftMin}m left"
        } else {
            "Resume ${formatDurationMs(positionMs)}"
        }
        val epCoords = WatchTrackingKeys.parseEpisodeCoords(mediaKey)
        val seriesTmdbId = epCoords?.first ?: WatchTrackingKeys.parseSeriesTmdbId(mediaKey)
        val isSeries = epCoords != null ||
            mediaType.equals("tv", ignoreCase = true) ||
            mediaType.equals("series", ignoreCase = true)
        val newEpCount = if (isSeries && seriesTmdbId != null) unwatchedCounts[seriesTmdbId] ?: 0 else 0
        return ContinueWatchingCardUi(
            mediaKey = mediaKey,
            title = title,
            mediaTypeLabel = mediaType.uppercase().ifBlank { "VOD" },
            posterUrl = posterUrl,
            progressFraction = fraction,
            remainingLabel = remaining,
            playbackRequest = PlaybackRequest.VodStream(
                mediaKey = mediaKey,
                title = title,
                streamUrl = "",
                posterUrl = posterUrl,
                backdropUrl = posterUrl,
                resumePositionMs = positionMs,
                mediaType = mediaType,
            ),
            tmdbId = seriesTmdbId,
            newEpisodeCount = newEpCount,
        )
    }

    private companion object {
        const val MAX_PROGRESS_ITEMS = 20
    }
}

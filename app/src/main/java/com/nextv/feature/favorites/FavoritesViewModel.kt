package com.nextv.feature.favorites

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.data.cache.WarmTabStateStore
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.dao.VodFavoriteDao
import com.nextv.data.db.dao.WatchProgressDao
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.VodFavoriteEntity
import com.nextv.data.db.entity.WatchProgressEntity
import com.nextv.data.db.entity.normalizeVodMediaType
import com.nextv.data.db.entity.vodMediaKey
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.data.metadata.WatchTrackingKeys
import com.nextv.data.metadata.WatchTrackingRepository
import com.nextv.feature.epg.EpgGridBuilder
import com.nextv.feature.vod.VodPosterItem
import com.nextv.feature.vod.toVodPosterItem
import com.nextv.player.PlaybackRequest
import com.nextv.player.SmartPlayCurtainUi
import com.nextv.player.SmartResolveOutcome
import com.nextv.player.SmartVodPlaybackResolver
import com.nextv.player.formatDurationMs
import com.nextv.player.ui.CurtainLoadStage
import com.nextv.ui.components.VodQuickActionTarget
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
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
    val mediaType: String = "movie",
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val positionMs: Long = 0L,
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
    val smartPlayCurtain: SmartPlayCurtainUi? = null,
    val pendingPlaybackRequest: PlaybackRequest.VodStream? = null,
    val pendingDetailFallback: Pair<Long, String>? = null,
)

@HiltViewModel
class FavoritesViewModel internal constructor(
    private val watchProgressDao: WatchProgressDao,
    private val channelDao: ChannelDao,
    epgProgramDao: EpgProgramDao,
    private val vodFavoriteDao: VodFavoriteDao,
    private val epgQueryHelper: EpgQueryHelper,
    private val nowProvider: () -> Long,
    private val watchTrackingRepository: WatchTrackingRepository? = null,
    private val smartVodPlaybackResolver: SmartVodPlaybackResolver? = null,
    private val warmTabStateStore: WarmTabStateStore? = null,
) : ViewModel() {

    @Inject
    constructor(
        watchProgressDao: WatchProgressDao,
        channelDao: ChannelDao,
        epgProgramDao: EpgProgramDao,
        vodFavoriteDao: VodFavoriteDao,
        epgQueryHelper: EpgQueryHelper,
        watchTrackingRepository: WatchTrackingRepository,
        smartVodPlaybackResolver: SmartVodPlaybackResolver,
        warmTabStateStore: WarmTabStateStore,
    ) : this(
        watchProgressDao = watchProgressDao,
        channelDao = channelDao,
        epgProgramDao = epgProgramDao,
        vodFavoriteDao = vodFavoriteDao,
        epgQueryHelper = epgQueryHelper,
        nowProvider = System::currentTimeMillis,
        watchTrackingRepository = watchTrackingRepository,
        smartVodPlaybackResolver = smartVodPlaybackResolver,
        warmTabStateStore = warmTabStateStore,
    )

    private val smartPlayCurtainFlow = MutableStateFlow<SmartPlayCurtainUi?>(null)
    private val pendingPlaybackFlow = MutableStateFlow<PlaybackRequest.VodStream?>(null)
    private val pendingDetailFallbackFlow = MutableStateFlow<Pair<Long, String>?>(null)
    private var smartPlayJob: Job? = null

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
        smartPlayCurtainFlow,
        pendingPlaybackFlow,
        pendingDetailFallbackFlow,
    ) { watchedKeys, unwatchedCounts, curtain, pendingReq, detailFallback ->
        FavoritesOverlaySignals(watchedKeys, unwatchedCounts, curtain, pendingReq, detailFallback)
    }

    private data class FavoritesOverlaySignals(
        val watchedKeys: Set<String> = emptySet(),
        val unwatchedEpisodeCounts: Map<Int, Int> = emptyMap(),
        val smartPlayCurtain: SmartPlayCurtainUi? = null,
        val pendingPlaybackRequest: PlaybackRequest.VodStream? = null,
        val pendingDetailFallback: Pair<Long, String>? = null,
    )

    val uiState: StateFlow<FavoritesUiState> = combine(
        watchProgressDao.getRecent(MAX_PROGRESS_ITEMS),
        channelDao.getFavorites(),
        epgProgramDao.observeCount(),
        vodFavoriteDao.getAll(),
        trackingSignalsFlow,
    ) { progressList, favChannels, _, vodFavorites, overlay ->
        val watchedKeys = overlay.watchedKeys
        val unwatchedCounts = overlay.unwatchedEpisodeCounts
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
            smartPlayCurtain = overlay.smartPlayCurtain,
            pendingPlaybackRequest = overlay.pendingPlaybackRequest,
            pendingDetailFallback = overlay.pendingDetailFallback,
        )
    }
        .flowOn(Dispatchers.Default)
        .onEach { state ->
            warmTabStateStore?.saveFavoritesUiState(state)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = warmTabStateStore?.getFavoritesUiState() ?: FavoritesUiState(),
        )

    fun removeWatchProgress(mediaKey: String) {
        viewModelScope.launch {
            watchProgressDao.deleteByItem(mediaKey)
        }
    }

    fun smartPlayQuickAction(target: VodQuickActionTarget) {
        val resolver = smartVodPlaybackResolver
        val normalizedType = normalizeVodMediaType(target.mediaType)
        if (resolver == null || target.tmdbId <= 0L) {
            if (target.tmdbId > 0L) {
                pendingDetailFallbackFlow.value = target.tmdbId to normalizedType
            }
            return
        }
        val cwMatch = target.continueWatchingMediaKey?.let { key ->
            uiState.value.continueWatching.firstOrNull { it.mediaKey == key }
        }
        smartPlayJob?.cancel()
        smartPlayJob = viewModelScope.launch {
            if (!resolver.isSmartPlayEnabled()) {
                pendingDetailFallbackFlow.value = target.tmdbId to normalizedType
                return@launch
            }
            smartPlayCurtainFlow.value = SmartPlayCurtainUi(
                title = target.title,
                subtitle = target.subtitle,
                backdropUrl = target.backdropUrl ?: target.posterUrl,
                stage = CurtainLoadStage.FINDING_BEST_SOURCE,
            )
            val outcome = resolver.resolveForSpotlight(
                tmdbId = target.tmdbId,
                mediaType = normalizedType,
                title = target.title,
                posterUrl = target.posterUrl,
                backdropUrl = target.backdropUrl ?: target.posterUrl,
                preferredSeason = target.seasonNumber ?: cwMatch?.seasonNumber,
                preferredEpisode = target.episodeNumber ?: cwMatch?.episodeNumber,
                preferredResumeMs = cwMatch?.positionMs,
                onStage = { stage ->
                    smartPlayCurtainFlow.value = smartPlayCurtainFlow.value?.copy(stage = stage)
                },
            )
            smartPlayCurtainFlow.value = null
            when (outcome) {
                is SmartResolveOutcome.Ready -> pendingPlaybackFlow.value = outcome.request
                is SmartResolveOutcome.FallbackNeeded -> pendingDetailFallbackFlow.value = target.tmdbId to normalizedType
            }
        }
    }

    fun cancelSmartPlay() {
        smartPlayJob?.cancel()
        smartPlayJob = null
        smartPlayCurtainFlow.value = null
    }

    fun consumePendingPlaybackRequest() {
        pendingPlaybackFlow.value = null
    }

    fun consumePendingDetailFallback() {
        pendingDetailFallbackFlow.value = null
    }

    fun toggleWatched(target: VodQuickActionTarget) {
        val repo = watchTrackingRepository ?: return
        viewModelScope.launch {
            val cwKey = target.continueWatchingMediaKey
            if (cwKey != null) {
                val coords = WatchTrackingKeys.parseEpisodeCoords(cwKey)
                if (coords != null) {
                    val markedWatched = repo.toggleEpisodeWatched(coords.first, coords.second, coords.third)
                    if (markedWatched) {
                        watchProgressDao.deleteByItem(cwKey)
                    }
                    return@launch
                }
            }
            if (target.tmdbId <= 0L) return@launch
            if (normalizeVodMediaType(target.mediaType) == "movie") {
                val markedWatched = repo.toggleMovieWatched(target.tmdbId.toInt())
                if (markedWatched && cwKey != null) {
                    watchProgressDao.deleteByItem(cwKey)
                }
            } else {
                repo.toggleSeriesWatched(target.tmdbId.toInt())
            }
        }
    }

    fun toggleWatchlist(target: VodQuickActionTarget) {
        if (target.tmdbId <= 0L) return
        val normalizedType = normalizeVodMediaType(target.mediaType)
        val favKey = vodMediaKey(normalizedType, target.tmdbId)
        viewModelScope.launch {
            val existing = vodFavoriteDao.getByMediaKey(favKey)
            if (existing != null) {
                vodFavoriteDao.deleteByMediaKey(favKey)
            } else {
                vodFavoriteDao.upsert(
                    VodFavoriteEntity(
                        mediaKey = favKey,
                        tmdbId = target.tmdbId,
                        mediaType = normalizedType,
                        title = target.title,
                        posterUrl = target.posterUrl,
                        backdropUrl = target.backdropUrl,
                        releaseYear = target.releaseYear,
                        rating = target.rawRating,
                        addedAtEpoch = nowProvider(),
                    ),
                )
            }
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
        val resolvedTmdbId = epCoords?.first
            ?: WatchTrackingKeys.parseSeriesTmdbId(mediaKey)
            ?: WatchTrackingKeys.parseMovieTmdbId(mediaKey)
        val isSeries = epCoords != null ||
            mediaType.equals("tv", ignoreCase = true) ||
            mediaType.equals("series", ignoreCase = true)
        val normalizedType = if (isSeries) "tv" else "movie"
        val newEpCount = if (isSeries && resolvedTmdbId != null) unwatchedCounts[resolvedTmdbId] ?: 0 else 0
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
                tmdbId = resolvedTmdbId?.toLong(),
                seasonNumber = epCoords?.second,
                episodeNumber = epCoords?.third,
                resumePositionMs = positionMs,
                mediaType = normalizedType,
            ),
            tmdbId = resolvedTmdbId,
            newEpisodeCount = newEpCount,
            mediaType = normalizedType,
            seasonNumber = epCoords?.second,
            episodeNumber = epCoords?.third,
            positionMs = positionMs,
        )
    }

    private companion object {
        const val MAX_PROGRESS_ITEMS = 20
    }
}

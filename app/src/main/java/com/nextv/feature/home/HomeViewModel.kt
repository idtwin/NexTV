package com.nextv.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.network.SafeNetworkError
import com.nextv.data.db.dao.ChannelDao
import com.nextv.data.db.dao.EpgProgramDao
import com.nextv.data.db.dao.WatchProgressDao
import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.EpgProgramEntity
import com.nextv.data.db.entity.WatchProgressEntity
import com.nextv.data.iptv.EpgQueryHelper
import com.nextv.data.metadata.TmdbApiClient
import com.nextv.data.metadata.TmdbMediaSummaryDto
import com.nextv.feature.epg.EpgGridBuilder
import com.nextv.player.PlaybackRequest
import com.nextv.player.formatDurationMs
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import javax.inject.Inject

data class HomeLiveHero(
    val channel: ChannelEntity,
    val programTitle: String,
    val programDescription: String?,
    val timeRangeLabel: String?,
    val progressFraction: Float,
    val playbackRequest: PlaybackRequest.LiveChannel,
)

sealed interface HomeStreamingHero {
    data class ContinueWatching(
        val title: String,
        val subtitle: String,
        val mediaTypeLabel: String,
        val imageUrl: String?,
        val progressFraction: Float,
        val resumeLabel: String,
        val playbackRequest: PlaybackRequest.VodStream,
    ) : HomeStreamingHero

    data class TrendingSpotlight(
        val tmdbId: Long,
        val mediaType: String,
        val title: String,
        val overview: String,
        val mediaTypeLabel: String,
        val yearLabel: String?,
        val ratingLabel: String?,
        val imageUrl: String?,
        val playbackRequest: PlaybackRequest.VodStream,
    ) : HomeStreamingHero
}

data class HomeLiveChannelCard(
    val channel: ChannelEntity,
    val programTitle: String,
    val programSubtitle: String,
    val progressFraction: Float,
    val hasGuideData: Boolean,
    val playbackRequest: PlaybackRequest.LiveChannel,
)

data class HomeOnDemandItem(
    val key: String,
    val tmdbId: Long,
    val mediaType: String,
    val title: String,
    val mediaTypeLabel: String,
    val yearLabel: String?,
    val ratingLabel: String?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val playbackRequest: PlaybackRequest.VodStream,
)

data class HomeEpgPreviewCell(
    val slotIndex: Int,
    val programTitle: String,
    val isLiveSlot: Boolean,
    val hasGuideData: Boolean,
)

data class HomeEpgPreviewRow(
    val channel: ChannelEntity,
    val cells: List<HomeEpgPreviewCell>,
)

data class HomeEpgPreview(
    val slotLabels: List<String> = emptyList(),
    val rows: List<HomeEpgPreviewRow> = emptyList(),
)

data class HomeUiState(
    val isIptvConfigured: Boolean = false,
    val hasTmdbKey: Boolean = false,
    val hasRealDebridToken: Boolean = false,
    val liveHero: HomeLiveHero? = null,
    val streamingHero: HomeStreamingHero? = null,
    val nowOnAirChannels: List<HomeLiveChannelCard> = emptyList(),
    val onDemandItems: List<HomeOnDemandItem> = emptyList(),
    val isTmdbLoading: Boolean = false,
    val tmdbError: String? = null,
    val epgPreview: HomeEpgPreview = HomeEpgPreview(),
)

private data class HomeTmdbCacheState(
    val keyFingerprint: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val items: List<HomeOnDemandItem> = emptyList(),
    val topMovieBackdropUrl: String? = null,
    val topMovieOverview: String? = null,
)

@HiltViewModel
class HomeViewModel internal constructor(
    channelDao: ChannelDao,
    epgProgramDao: EpgProgramDao,
    watchProgressDao: WatchProgressDao,
    private val vaultRepository: VaultRepository,
    private val tmdbApiClient: TmdbApiClient,
    private val epgQueryHelper: EpgQueryHelper,
    private val nowProvider: () -> Long,
) : ViewModel() {

    @Inject
    constructor(
        channelDao: ChannelDao,
        epgProgramDao: EpgProgramDao,
        watchProgressDao: WatchProgressDao,
        vaultRepository: VaultRepository,
        tmdbApiClient: TmdbApiClient,
        epgQueryHelper: EpgQueryHelper,
    ) : this(
        channelDao = channelDao,
        epgProgramDao = epgProgramDao,
        watchProgressDao = watchProgressDao,
        vaultRepository = vaultRepository,
        tmdbApiClient = tmdbApiClient,
        epgQueryHelper = epgQueryHelper,
        nowProvider = System::currentTimeMillis,
    )

    private val tmdbCacheState = MutableStateFlow(HomeTmdbCacheState())

    init {
        viewModelScope.launch {
            vaultRepository.secrets
                .map { it.tmdbApiKey.trim() }
                .distinctUntilChanged()
                .collect { key ->
                    if (key.isEmpty()) {
                        tmdbCacheState.value = HomeTmdbCacheState()
                    } else {
                        val current = tmdbCacheState.value
                        if (current.keyFingerprint != key || (current.items.isEmpty() && current.errorMessage != null)) {
                            fetchTrending(key)
                        }
                    }
                }
        }
    }

    val uiState: StateFlow<HomeUiState> = combine(
        channelDao.getAll(),
        epgProgramDao.observeCount(),
        watchProgressDao.getRecent(5),
        vaultRepository.secrets,
        tmdbCacheState,
    ) { channels, _, recentProgress, secrets, tmdbState ->
        val nowMs = nowProvider()
        val halfHourAnchor = EpgGridBuilder.floorToHalfHour(nowMs)
        val slotStarts = (0 until PREVIEW_SLOT_COUNT).map { index ->
            halfHourAnchor + (index * EpgGridBuilder.HALF_HOUR_MS)
        }
        val windowStart = slotStarts.first()
        val windowEnd = slotStarts.last() + EpgGridBuilder.HALF_HOUR_MS

        val prioritizedChannels = channels.sortedByDescending { it.isFavorite }
        val previewChannels = prioritizedChannels.take(MAX_CHANNEL_CARDS)
        val epgIds = previewChannels.mapNotNull { it.epgChannelId?.trim()?.takeIf(String::isNotEmpty) }
        val programsByEpgId = if (epgIds.isEmpty()) {
            emptyMap()
        } else {
            epgQueryHelper.loadProgramsInWindow(
                epgChannelIds = epgIds,
                windowStartEpoch = windowStart,
                windowEndEpoch = windowEnd,
            )
        }

        val liveHero = previewChannels.firstOrNull()?.let { heroChannel ->
            val channelPrograms = heroChannel.epgChannelId?.let { programsByEpgId[it].orEmpty() }.orEmpty()
            val activeProgram = findProgramAt(channelPrograms, nowMs)
            HomeLiveHero(
                channel = heroChannel,
                programTitle = activeProgram?.title ?: "Live Broadcast",
                programDescription = activeProgram?.description?.takeIf { it.isNotBlank() },
                timeRangeLabel = activeProgram?.let { EpgQueryHelper.formatClockRange(it.startEpoch, it.endEpoch) },
                progressFraction = activeProgram?.let {
                    EpgQueryHelper.computeElapsedProgress(it.startEpoch, it.endEpoch, nowMs)
                } ?: 0f,
                playbackRequest = PlaybackRequest.LiveChannel(
                    channelId = heroChannel.id,
                    streamUrl = heroChannel.streamUrl,
                    channelName = heroChannel.name,
                    logoUrl = heroChannel.logoUrl,
                    currentProgramTitle = activeProgram?.title,
                ),
            )
        }

        val streamingHero = buildStreamingHero(
            recentProgress = recentProgress.firstOrNull(),
            tmdbState = tmdbState,
        )

        val nowOnAir = previewChannels.map { channel ->
            val channelPrograms = channel.epgChannelId?.let { programsByEpgId[it].orEmpty() }.orEmpty()
            val activeProgram = findProgramAt(channelPrograms, nowMs)
            val progress = activeProgram?.let {
                EpgQueryHelper.computeElapsedProgress(it.startEpoch, it.endEpoch, nowMs)
            } ?: 0f
            val subtitle = activeProgram?.description?.takeIf { it.isNotBlank() }
                ?: activeProgram?.let { EpgQueryHelper.formatClockRange(it.startEpoch, it.endEpoch) }
                ?: "No guide data"

            HomeLiveChannelCard(
                channel = channel,
                programTitle = activeProgram?.title ?: "Live Stream",
                programSubtitle = subtitle,
                progressFraction = progress,
                hasGuideData = activeProgram != null,
                playbackRequest = PlaybackRequest.LiveChannel(
                    channelId = channel.id,
                    streamUrl = channel.streamUrl,
                    channelName = channel.name,
                    logoUrl = channel.logoUrl,
                    currentProgramTitle = activeProgram?.title,
                ),
            )
        }

        val epgPreviewRows = prioritizedChannels.take(PREVIEW_CHANNEL_COUNT).map { channel ->
            val channelPrograms = channel.epgChannelId?.let { programsByEpgId[it].orEmpty() }.orEmpty()
            val cells = slotStarts.mapIndexed { idx, slotStart ->
                val slotEnd = slotStart + EpgGridBuilder.HALF_HOUR_MS
                val overlapping = channelPrograms.firstOrNull { prog ->
                    prog.endEpoch > slotStart && prog.startEpoch < slotEnd
                }
                HomeEpgPreviewCell(
                    slotIndex = idx,
                    programTitle = overlapping?.title?.ifBlank { EpgGridBuilder.NO_GUIDE_TITLE }
                        ?: EpgGridBuilder.NO_GUIDE_TITLE,
                    isLiveSlot = nowMs in slotStart until slotEnd,
                    hasGuideData = overlapping != null,
                )
            }
            HomeEpgPreviewRow(channel = channel, cells = cells)
        }

        HomeUiState(
            isIptvConfigured = secrets.isIptvConfigured,
            hasTmdbKey = secrets.hasTmdbApiKey,
            hasRealDebridToken = secrets.hasRealDebridToken,
            liveHero = liveHero,
            streamingHero = streamingHero,
            nowOnAirChannels = nowOnAir,
            onDemandItems = tmdbState.items,
            isTmdbLoading = tmdbState.isLoading,
            tmdbError = tmdbState.errorMessage,
            epgPreview = HomeEpgPreview(
                slotLabels = slotStarts.map { EpgQueryHelper.formatClock(it) },
                rows = epgPreviewRows,
            ),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState(),
    )

    fun retryTmdbFetch() {
        viewModelScope.launch {
            val key = vaultRepository.currentSecrets().tmdbApiKey.trim()
            if (key.isNotEmpty()) {
                fetchTrending(key)
            }
        }
    }

    private suspend fun fetchTrending(apiKey: String) {
        tmdbCacheState.value = HomeTmdbCacheState(
            keyFingerprint = apiKey,
            isLoading = true,
        )
        try {
            val (moviesPage, tvPage) = supervisorScope {
                val moviesDeferred = async { tmdbApiClient.getTrendingMovies(apiKey, page = 1) }
                val tvDeferred = async { tmdbApiClient.getTrendingTv(apiKey, page = 1) }
                moviesDeferred.await() to tvDeferred.await()
            }

            val movieDtos = moviesPage.results
            val tvDtos = tvPage.results
            val mergedDtos = interleave(movieDtos, tvDtos).take(MAX_ONDEMAND_CARDS)
            val mappedItems = mergedDtos.map { dto ->
                val isSeries = dto.mediaType.equals("tv", ignoreCase = true) ||
                    (dto.title.isNullOrBlank() && !dto.name.isNullOrBlank())
                toOnDemandItem(dto, isSeries = isSeries)
            }
            val spotlightMovie = movieDtos.firstOrNull()

            tmdbCacheState.value = HomeTmdbCacheState(
                keyFingerprint = apiKey,
                isLoading = false,
                errorMessage = null,
                items = mappedItems,
                topMovieBackdropUrl = spotlightMovie?.backdropUrl ?: spotlightMovie?.posterUrl,
                topMovieOverview = spotlightMovie?.overview,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            tmdbCacheState.value = HomeTmdbCacheState(
                keyFingerprint = apiKey,
                isLoading = false,
                errorMessage = SafeNetworkError.summarize(t),
                items = emptyList(),
            )
        }
    }

    private fun buildStreamingHero(
        recentProgress: WatchProgressEntity?,
        tmdbState: HomeTmdbCacheState,
    ): HomeStreamingHero? {
        if (recentProgress != null) {
            val progressFraction = if (recentProgress.durationMs > 0L) {
                (recentProgress.positionMs.toFloat() / recentProgress.durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0.15f
            }
            val resumeFormatted = formatDurationMs(recentProgress.positionMs)
            val durationFormatted = if (recentProgress.durationMs > 0L) {
                " / ${formatDurationMs(recentProgress.durationMs)}"
            } else {
                ""
            }
            return HomeStreamingHero.ContinueWatching(
                title = recentProgress.title,
                subtitle = "Resume $resumeFormatted$durationFormatted",
                mediaTypeLabel = recentProgress.mediaType.uppercase().ifBlank { "VOD" },
                imageUrl = recentProgress.posterUrl,
                progressFraction = progressFraction,
                resumeLabel = "Continue Watching",
                playbackRequest = PlaybackRequest.VodStream(
                    mediaKey = recentProgress.mediaKey,
                    title = recentProgress.title,
                    streamUrl = "",
                    posterUrl = recentProgress.posterUrl,
                    backdropUrl = recentProgress.posterUrl,
                    resumePositionMs = recentProgress.positionMs,
                ),
            )
        }

        val spotlight = tmdbState.items.firstOrNull() ?: return null
        return HomeStreamingHero.TrendingSpotlight(
            tmdbId = spotlight.tmdbId,
            mediaType = spotlight.mediaType,
            title = spotlight.title,
            overview = tmdbState.topMovieOverview?.takeIf { it.isNotBlank() }
                ?: "Trending on TMDB this week. Select to view details and resolve Debrid streams.",
            mediaTypeLabel = spotlight.mediaTypeLabel,
            yearLabel = spotlight.yearLabel,
            ratingLabel = spotlight.ratingLabel,
            imageUrl = tmdbState.topMovieBackdropUrl ?: spotlight.backdropUrl ?: spotlight.posterUrl,
            playbackRequest = spotlight.playbackRequest,
        )
    }

    private fun toOnDemandItem(
        dto: TmdbMediaSummaryDto,
        isSeries: Boolean,
    ): HomeOnDemandItem {
        val typeTag = if (isSeries) "SERIES" else "MOVIE"
        val normalizedType = if (isSeries) "tv" else "movie"
        val cleanTitle = dto.displayTitle.ifBlank { "Untitled" }
        val year = (dto.releaseDate ?: dto.firstAirDate)
            ?.trim()
            ?.take(4)
            ?.takeIf { it.length == 4 && it.all(Char::isDigit) }
        val rating = dto.voteAverage
            .takeIf { it > 0.0 }
            ?.let { "★ %.1f".format(it) }
        val mediaKey = if (isSeries) "tmdb:tv:${dto.id}" else "tmdb:movie:${dto.id}"
        return HomeOnDemandItem(
            key = mediaKey,
            tmdbId = dto.id,
            mediaType = normalizedType,
            title = cleanTitle,
            mediaTypeLabel = typeTag,
            yearLabel = year,
            ratingLabel = rating,
            posterUrl = dto.posterUrl,
            backdropUrl = dto.backdropUrl,
            playbackRequest = PlaybackRequest.VodStream(
                mediaKey = mediaKey,
                title = cleanTitle,
                streamUrl = "",
                posterUrl = dto.posterUrl,
                backdropUrl = dto.backdropUrl,
                resumePositionMs = 0L,
            ),
        )
    }

    private fun findProgramAt(
        programs: List<EpgProgramEntity>,
        nowMs: Long,
    ): EpgProgramEntity? = programs.firstOrNull { nowMs in it.startEpoch until it.endEpoch }

    private fun <T> interleave(first: List<T>, second: List<T>): List<T> {
        val maxLen = maxOf(first.size, second.size)
        val merged = ArrayList<T>(first.size + second.size)
        for (i in 0 until maxLen) {
            if (i < first.size) merged.add(first[i])
            if (i < second.size) merged.add(second[i])
        }
        return merged
    }

    private companion object {
        const val MAX_CHANNEL_CARDS = 12
        const val MAX_ONDEMAND_CARDS = 12
        const val PREVIEW_SLOT_COUNT = 3
        const val PREVIEW_CHANNEL_COUNT = 4
    }
}

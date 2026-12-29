package com.nextv.feature.vod

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.nextv.core.crypto.VaultRepository
import com.nextv.core.network.SafeNetworkError
import com.nextv.data.addons.AddonRepository
import com.nextv.data.addons.SmartStreamEntry
import com.nextv.data.addons.SmartStreamSelector
import com.nextv.data.addons.StremioMetaDetail
import com.nextv.data.addons.StremioStream
import com.nextv.data.cache.SeriesSeasonMemoryStore
import com.nextv.data.cache.resolveInitialSeriesSeason
import com.nextv.data.db.dao.AddonDao
import com.nextv.data.db.dao.VodFavoriteDao
import com.nextv.data.db.dao.WatchProgressDao
import com.nextv.data.db.entity.VodFavoriteEntity
import com.nextv.data.db.entity.WatchProgressEntity
import com.nextv.data.db.entity.isEpisodeWatchlistKey
import com.nextv.data.db.entity.normalizeVodMediaType
import com.nextv.data.db.entity.vodEpisodeWatchlistKeyForSeriesKey
import com.nextv.data.db.entity.vodMediaKey
import com.nextv.data.debrid.DebridCandidate
import com.nextv.data.debrid.RealDebridError
import com.nextv.data.debrid.RealDebridResolutionException
import com.nextv.data.debrid.RealDebridResolver
import com.nextv.data.metadata.TmdbApiClient
import com.nextv.data.metadata.TmdbDetailEnrichment
import com.nextv.data.metadata.TmdbEpisodeDto
import com.nextv.data.metadata.TmdbMovieDetailDto
import com.nextv.data.metadata.TmdbTvDetailDto
import com.nextv.data.metadata.WatchTrackingKeys
import com.nextv.data.metadata.WatchTrackingRepository
import com.nextv.player.NextEpisodeHint
import com.nextv.player.PlaybackRequest
import com.nextv.player.SmartPlayCurtainUi
import com.nextv.player.SubtitleTrackOption
import com.nextv.player.formatDurationMs
import com.nextv.player.ui.CurtainLoadStage
import com.nextv.ui.navigation.NexTVRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import java.util.Locale
import javax.inject.Inject

enum class StreamSourceKind(val label: String) {
    DIRECT_HTTPS("Direct HTTPS"),
    MAGNET_DEBRID("Real-Debrid"),
}

data class VodSeasonTabUi(
    val seasonNumber: Int,
    val label: String,
    val episodeCount: Int,
)

data class VodEpisodeUi(
    val id: Long,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val name: String,
    val overview: String,
    val airDate: String?,
    val runtimeMinutes: Int?,
    val stillUrl: String?,
)

data class VodCastMemberUi(
    val id: Long,
    val name: String,
    val character: String?,
    val profileUrl: String?,
    val initials: String,
)

data class VodCollectionUi(
    val id: Long,
    val name: String,
    val parts: List<VodPosterItem>,
)

enum class ActorFilmographyFilter(val label: String) {
    ALL("All"),
    MOVIES("Movies"),
    SERIES("Series"),
}

data class ActorFilmographyState(
    val isOpen: Boolean = false,
    val personId: Long = 0L,
    val name: String = "",
    val profileUrl: String? = null,
    val initials: String = "",
    val biography: String? = null,
    val knownForDepartment: String? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val items: List<VodPosterItem> = emptyList(),
    val selectedFilter: ActorFilmographyFilter = ActorFilmographyFilter.ALL,
) {
    val filteredItems: List<VodPosterItem>
        get() = when (selectedFilter) {
            ActorFilmographyFilter.ALL -> items
            ActorFilmographyFilter.MOVIES -> items.filter { it.mediaType == "movie" }
            ActorFilmographyFilter.SERIES -> items.filter { it.mediaType == "tv" }
        }
}

data class VodExtraVideoUi(
    val id: String,
    val name: String,
    val youtubeKey: String,
    val typeLabel: String,
    val official: Boolean = false,
)

data class VodDetailContent(
    val tmdbId: Long,
    val mediaType: String,
    val title: String,
    val overview: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val clearLogoUrl: String? = null,
    val releaseYear: String?,
    val ratingLabel: String?,
    val rawRating: Double?,
    val durationOrSeasonsLabel: String?,
    val genres: List<String>,
    val imdbId: String?,
    val seasons: List<VodSeasonTabUi>,
    val trailerKey: String? = null,
    val directorOrCreatorLabel: String? = null,
    val cast: List<VodCastMemberUi> = emptyList(),
    val moreLikeThis: List<VodPosterItem> = emptyList(),
    val collectionId: Long? = null,
    val collectionName: String? = null,
    val networkLabel: String? = null,
    val contentRating: String? = null,
    val episodeRuntimeMinutes: Int? = null,
    val extras: List<VodExtraVideoUi> = emptyList(),
)

data class VodStreamOption(
    val id: String,
    val addonName: String,
    val displayTitle: String,
    val displaySubtitle: String,
    val badges: List<String>,
    val sizeLabel: String?,
    val sourceKind: StreamSourceKind,
    val candidate: DebridCandidate,
)

data class StreamPickerState(
    val isOpen: Boolean = false,
    val queryTitle: String = "",
    val playbackTitle: String = "",
    val playbackMediaKey: String = "",
    val playbackSeasonNumber: Int? = null,
    val playbackEpisodeNumber: Int? = null,
    val isLoadingStreams: Boolean = false,
    val resolvingOptionId: String? = null,
    val options: List<VodStreamOption> = emptyList(),
    val externalSubtitles: List<SubtitleTrackOption> = emptyList(),
    val nonFatalWarnings: List<String> = emptyList(),
    val errorMessage: String? = null,
    val needsAddonsSetup: Boolean = false,
    val needsRealDebridSetup: Boolean = false,
    val nextEpisodeHint: NextEpisodeHint? = null,
)

data class VodDetailUiState(
    val tmdbId: Long = 0L,
    val mediaType: String = "movie",
    val isLoadingDetail: Boolean = true,
    val needsTmdbSetup: Boolean = false,
    val errorMessage: String? = null,
    val detail: VodDetailContent? = null,
    val isInWatchlist: Boolean = false,
    val isFavorited: Boolean = false,
    val savedEpisodeWatchlistKeys: Set<String> = emptySet(),
    val isWatched: Boolean = false,
    val watchedKeys: Set<String> = emptySet(),
    val watchedEpisodeKeys: Set<String> = emptySet(),
    val movieResumePositionMs: Long = 0L,
    val inProgressEpisodeSeason: Int? = null,
    val inProgressEpisodeNumber: Int? = null,
    val inProgressEpisodePositionMs: Long = 0L,
    val episodeProgressMs: Map<Pair<Int, Int>, Long> = emptyMap(),
    val focusedEpisodeId: Long? = null,
    val selectedSeasonNumber: Int = 1,
    val isLoadingEpisodes: Boolean = false,
    val episodesError: String? = null,
    val episodes: List<VodEpisodeUi> = emptyList(),
    val collection: VodCollectionUi? = null,
    val actorFilmography: ActorFilmographyState = ActorFilmographyState(),
    val statusMessage: String? = null,
    val enabledAddonCount: Int = 0,
    val hasRealDebridToken: Boolean = false,
    val smartPlayEnabled: Boolean = true,
    val smartPlayCurtain: SmartPlayCurtainUi? = null,
    val streamPicker: StreamPickerState = StreamPickerState(),
    val pendingPlaybackRequest: PlaybackRequest.VodStream? = null,
) {
    /**
     * Resolves the target episode for the TV series hero Play CTA:
     * 1. In-progress episode in the currently loaded season
     * 2. First unwatched episode in the currently loaded season
     * 3. First episode of the currently loaded season
     */
    val primaryEpisodeTarget: VodEpisodeUi?
        get() {
            if (mediaType != "tv" || episodes.isEmpty()) return null
            val inProgEp = if (inProgressEpisodeSeason == selectedSeasonNumber) {
                episodes.firstOrNull { it.episodeNumber == inProgressEpisodeNumber }
            } else {
                null
            }
            if (inProgEp != null) return inProgEp
            val seriesId = detail?.tmdbId ?: tmdbId
            return episodes.firstOrNull { ep ->
                WatchTrackingKeys.episodeKey(seriesId, ep.seasonNumber, ep.episodeNumber) !in watchedEpisodeKeys
            } ?: episodes.firstOrNull()
        }

    val activePreviewEpisode: VodEpisodeUi?
        get() {
            if (mediaType != "tv") return null
            return focusedEpisodeId?.let { id -> episodes.firstOrNull { it.id == id } }
                ?: primaryEpisodeTarget
        }

    val primaryTargetResumePositionMs: Long
        get() = if (mediaType == "tv") {
            val target = primaryEpisodeTarget ?: return 0L
            episodeProgressMs[target.seasonNumber to target.episodeNumber] ?: 0L
        } else {
            movieResumePositionMs
        }

    val seasonAvailabilityLabel: String?
        get() {
            if (mediaType != "tv") return null
            val totalSeasons = detail?.seasons?.size ?: 0
            return when {
                totalSeasons > 1 -> "$totalSeasons Seasons Available"
                totalSeasons == 1 -> "Season ${detail?.seasons?.first()?.seasonNumber ?: 1} Available"
                else -> detail?.durationOrSeasonsLabel?.takeIf { it.isNotBlank() }?.let { "$it Available" }
            }
        }

    val primaryCtaLabel: String
        get() = if (mediaType == "tv") {
            val target = primaryEpisodeTarget
            if (target != null) {
                val resumeMs = episodeProgressMs[target.seasonNumber to target.episodeNumber] ?: 0L
                val verb = if (resumeMs > 0L) "Resume" else "Play"
                "$verb S${target.seasonNumber} E${target.episodeNumber}"
            } else if (inProgressEpisodeSeason != null && inProgressEpisodeNumber != null) {
                val verb = if (inProgressEpisodePositionMs > 0L) "Resume" else "Play"
                "$verb S$inProgressEpisodeSeason E$inProgressEpisodeNumber"
            } else {
                "Play"
            }
        } else {
            if (movieResumePositionMs > 0L) {
                "Resume ${formatDurationMs(movieResumePositionMs)}"
            } else {
                "Play"
            }
        }
}

@HiltViewModel
class VodDetailViewModel internal constructor(
    private val tmdbId: Long,
    rawMediaType: String,
    private val tmdbApiClient: TmdbApiClient,
    private val addonRepository: AddonRepository,
    private val realDebridResolver: RealDebridResolver,
    private val vaultRepository: VaultRepository,
    private val vodFavoriteDao: VodFavoriteDao,
    private val addonDao: AddonDao,
    private val stremioId: String? = null,
    private val stremioAddonId: String? = null,
    private val watchTrackingRepository: WatchTrackingRepository? = null,
    private val watchProgressDao: WatchProgressDao? = null,
    private val autoOpenStreamPicker: Boolean = false,
    private val seriesSeasonMemoryStore: SeriesSeasonMemoryStore? = null,
) : ViewModel() {

    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        tmdbApiClient: TmdbApiClient,
        addonRepository: AddonRepository,
        realDebridResolver: RealDebridResolver,
        vaultRepository: VaultRepository,
        vodFavoriteDao: VodFavoriteDao,
        addonDao: AddonDao,
        watchTrackingRepository: WatchTrackingRepository,
        watchProgressDao: WatchProgressDao,
        seriesSeasonMemoryStore: SeriesSeasonMemoryStore,
    ) : this(
        tmdbId = savedStateHandle.toRoute<NexTVRoute.VodDetail>().tmdbId,
        rawMediaType = savedStateHandle.toRoute<NexTVRoute.VodDetail>().mediaType,
        tmdbApiClient = tmdbApiClient,
        addonRepository = addonRepository,
        realDebridResolver = realDebridResolver,
        vaultRepository = vaultRepository,
        vodFavoriteDao = vodFavoriteDao,
        addonDao = addonDao,
        stremioId = savedStateHandle.toRoute<NexTVRoute.VodDetail>().stremioId,
        stremioAddonId = savedStateHandle.toRoute<NexTVRoute.VodDetail>().stremioAddonId,
        watchTrackingRepository = watchTrackingRepository,
        watchProgressDao = watchProgressDao,
        autoOpenStreamPicker = savedStateHandle.toRoute<NexTVRoute.VodDetail>().autoOpenStreamPicker,
        seriesSeasonMemoryStore = seriesSeasonMemoryStore,
    )

    private val mediaType: String = normalizeVodMediaType(rawMediaType)
    private val mediaKey: String = if (tmdbId > 0L) {
        vodMediaKey(mediaType, tmdbId)
    } else {
        "stremio:$mediaType:${stremioId?.trim().orEmpty()}"
    }

    private val _uiState = MutableStateFlow(
        VodDetailUiState(
            tmdbId = tmdbId,
            mediaType = mediaType,
        ),
    )
    val uiState: StateFlow<VodDetailUiState> = _uiState.asStateFlow()

    private val seasonCache = mutableMapOf<Int, List<VodEpisodeUi>>()
    private var cachedTmdbKey: String = ""
    private var detailJob: Job? = null
    private var seasonJob: Job? = null
    private var streamJob: Job? = null
    private var resolveJob: Job? = null
    private var smartPlayJob: Job? = null
    private var collectionJob: Job? = null
    private var filmographyJob: Job? = null
    private var didAutoOpenPicker = false
    private var autoSelectedInitialSeason = false
    private val episodeProgressMsByCoord = mutableMapOf<Pair<Int, Int>, Long>()

    init {
        viewModelScope.launch {
            vodFavoriteDao.getAll().collect { entries ->
                val seriesSaved = entries.any { it.mediaKey == mediaKey }
                val episodePrefix = if (mediaType == "tv") "$mediaKey:s" else null
                val epKeys = if (episodePrefix != null) {
                    entries.asSequence()
                        .map { it.mediaKey }
                        .filter { it.startsWith(episodePrefix) && isEpisodeWatchlistKey(it) }
                        .toSet()
                } else {
                    emptySet()
                }
                _uiState.update {
                    it.copy(
                        isInWatchlist = seriesSaved,
                        savedEpisodeWatchlistKeys = epKeys,
                    )
                }
            }
        }
        viewModelScope.launch {
            vaultRepository.playbackPrefs.collect { prefs ->
                _uiState.update {
                    it.copy(
                        smartPlayEnabled = prefs.smartPlayEnabled,
                        isFavorited = mediaKey in prefs.favoriteVodKeys,
                    )
                }
            }
        }
        watchProgressDao?.let { dao ->
            if (tmdbId > 0L) {
                viewModelScope.launch {
                    dao.getRecent(50).collect { list ->
                        applyWatchProgressSnapshot(list)
                    }
                }
            }
        }
        watchTrackingRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeWatchedKeys().collect { keys ->
                    val movieWatched = mediaType == "movie" && tmdbId > 0L && WatchTrackingKeys.movieKey(tmdbId) in keys
                    _uiState.update {
                        it.copy(
                            watchedKeys = keys,
                            isWatched = if (mediaType == "movie") movieWatched else it.isWatched,
                        )
                    }
                }
            }
            if (tmdbId > 0L && mediaType == "tv") {
                viewModelScope.launch {
                    repo.observeWatchedEpisodeKeysForSeries(tmdbId.toInt()).collect { keys ->
                        _uiState.update { it.copy(watchedEpisodeKeys = keys) }
                    }
                }
            }
        }
        viewModelScope.launch {
            addonDao.getEnabled().collect { enabled ->
                _uiState.update { it.copy(enabledAddonCount = enabled.size) }
            }
        }
        viewModelScope.launch {
            vaultRepository.secrets.collect { secrets ->
                val rdPresent = secrets.realDebridToken.trim().isNotEmpty()
                _uiState.update { it.copy(hasRealDebridToken = rdPresent) }
            }
        }
        viewModelScope.launch {
            vaultRepository.secrets
                .map { it.tmdbApiKey.trim() }
                .distinctUntilChanged()
                .collect { key ->
                    cachedTmdbKey = key
                    val cleanStremioId = stremioId?.trim()?.takeIf { it.isNotEmpty() }
                    when {
                        tmdbId <= 0L && cleanStremioId != null -> {
                            loadDetailsFromStremio(cleanStremioId)
                        }
                        key.isEmpty() && cleanStremioId != null -> {
                            loadDetailsFromStremio(cleanStremioId)
                        }
                        key.isEmpty() -> {
                            detailJob?.cancel()
                            seasonJob?.cancel()
                            _uiState.update {
                                it.copy(
                                    isLoadingDetail = false,
                                    needsTmdbSetup = true,
                                    errorMessage = "TMDB API key is required to load title details.",
                                )
                            }
                        }
                        else -> {
                            loadDetails(apiKey = key)
                        }
                    }
                }
        }
    }

    fun retryLoad() {
        val key = cachedTmdbKey
        val cleanStremioId = stremioId?.trim()?.takeIf { it.isNotEmpty() }
        when {
            tmdbId <= 0L && cleanStremioId != null -> loadDetailsFromStremio(cleanStremioId)
            key.isNotEmpty() -> loadDetails(key)
            cleanStremioId != null -> loadDetailsFromStremio(cleanStremioId)
        }
    }

    fun selectSeason(
        seasonNumber: Int,
        persistMemory: Boolean = true,
    ) {
        if (persistMemory) {
            autoSelectedInitialSeason = true
            recordRememberedSeason(seasonNumber)
        }
        if (_uiState.value.selectedSeasonNumber == seasonNumber && _uiState.value.episodes.isNotEmpty()) return
        val cached = seasonCache[seasonNumber]
        if (cached != null) {
            _uiState.update {
                it.copy(
                    selectedSeasonNumber = seasonNumber,
                    isLoadingEpisodes = false,
                    episodesError = null,
                    episodes = cached,
                    focusedEpisodeId = cached.firstOrNull()?.id,
                )
            }
            return
        }
        val key = cachedTmdbKey
        if (key.isNotEmpty()) {
            loadSeasonEpisodes(apiKey = key, seasonNumber = seasonNumber)
        }
    }

    private fun recordRememberedSeason(seasonNumber: Int) {
        if (mediaType != "tv" || seasonNumber <= 0) return
        val seriesId = (_uiState.value.detail?.tmdbId ?: tmdbId).takeIf { it > 0L } ?: return
        val store = seriesSeasonMemoryStore ?: return
        viewModelScope.launch(Dispatchers.IO) {
            store.recordSeason(seriesId, seasonNumber)
        }
    }

    fun onEpisodeFocused(episode: VodEpisodeUi) {
        _uiState.update { current ->
            if (current.focusedEpisodeId == episode.id) current
            else current.copy(focusedEpisodeId = episode.id)
        }
    }

    fun toggleWatchlist() {
        val detail = _uiState.value.detail ?: return
        viewModelScope.launch {
            val currentlySaved = vodFavoriteDao.getByMediaKey(mediaKey) != null
            if (currentlySaved) {
                vodFavoriteDao.deleteByMediaKey(mediaKey)
            } else {
                vodFavoriteDao.upsert(
                    VodFavoriteEntity(
                        mediaKey = mediaKey,
                        tmdbId = detail.tmdbId,
                        mediaType = detail.mediaType,
                        title = detail.title,
                        posterUrl = detail.posterUrl,
                        backdropUrl = detail.backdropUrl,
                        releaseYear = detail.releaseYear,
                        rating = detail.rawRating,
                        addedAtEpoch = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    fun toggleEpisodeWatchlist(episode: VodEpisodeUi) {
        val detail = _uiState.value.detail ?: return
        if (detail.mediaType != "tv") return
        val epKey = vodEpisodeWatchlistKeyForSeriesKey(mediaKey, episode.seasonNumber, episode.episodeNumber)
        viewModelScope.launch {
            val currentlySaved = vodFavoriteDao.getByMediaKey(epKey) != null
            if (currentlySaved) {
                vodFavoriteDao.deleteByMediaKey(epKey)
                showStatusMessage("Removed S${episode.seasonNumber} E${episode.episodeNumber} from Watchlist")
            } else {
                val epTag = "S${episode.seasonNumber} E${episode.episodeNumber}"
                val epTitle = if (episode.name.isNotBlank()) {
                    "${detail.title} • $epTag • ${episode.name}"
                } else {
                    "${detail.title} • $epTag"
                }
                vodFavoriteDao.upsert(
                    VodFavoriteEntity(
                        mediaKey = epKey,
                        tmdbId = detail.tmdbId,
                        mediaType = "tv",
                        title = epTitle,
                        posterUrl = detail.posterUrl,
                        backdropUrl = episode.stillUrl ?: detail.backdropUrl,
                        releaseYear = extractReleaseYear(episode.airDate) ?: detail.releaseYear,
                        rating = detail.rawRating,
                        addedAtEpoch = System.currentTimeMillis(),
                    ),
                )
                showStatusMessage("Saved $epTag to Watchlist")
            }
        }
    }

    fun toggleFavorite() {
        val key = mediaKey
        viewModelScope.launch {
            vaultRepository.updatePlaybackPrefs { prefs ->
                val updated = prefs.favoriteVodKeys.toMutableSet()
                if (!updated.add(key)) {
                    updated.remove(key)
                }
                prefs.copy(favoriteVodKeys = updated)
            }
        }
    }

    fun toggleMovieWatched() {
        val repo = watchTrackingRepository ?: return
        val id = (_uiState.value.detail?.tmdbId ?: tmdbId).takeIf { it > 0L } ?: return
        viewModelScope.launch {
            repo.toggleMovieWatched(id.toInt())
        }
    }

    fun toggleEpisodeWatched(episode: VodEpisodeUi) {
        val repo = watchTrackingRepository ?: return
        val id = (_uiState.value.detail?.tmdbId ?: tmdbId).takeIf { it > 0L } ?: return
        viewModelScope.launch {
            repo.toggleEpisodeWatched(
                tmdbId = id.toInt(),
                season = episode.seasonNumber,
                episode = episode.episodeNumber,
            )
        }
    }

    fun findStreamsPrimary() {
        val state = _uiState.value
        val detail = state.detail ?: return
        if (detail.mediaType == "tv") {
            val targetEpisode = state.primaryEpisodeTarget ?: state.episodes.firstOrNull()
            if (targetEpisode != null) {
                findStreamsForEpisode(targetEpisode)
            } else {
                _uiState.update {
                    it.copy(
                        streamPicker = StreamPickerState(
                            isOpen = true,
                            queryTitle = detail.title,
                            playbackTitle = detail.title,
                            playbackMediaKey = mediaKey,
                            errorMessage = "Select an episode below to resolve streams for that episode.",
                        ),
                    )
                }
            }
            return
        }
        fetchStreamsInternal(
            addonType = "movie",
            imdbId = detail.imdbId,
            season = null,
            episode = null,
            queryTitle = detail.title,
            playbackTitle = detail.title,
            playbackMediaKey = "movie:${detail.tmdbId}",
        )
    }

    fun smartPlayPrimary() {
        val state = _uiState.value
        val detail = state.detail ?: return
        if (!state.smartPlayEnabled) {
            findStreamsPrimary()
            return
        }
        if (detail.mediaType == "tv") {
            val targetEpisode = state.primaryEpisodeTarget ?: state.episodes.firstOrNull()
            if (targetEpisode != null) {
                smartPlayEpisode(targetEpisode)
            } else {
                findStreamsPrimary()
            }
            return
        }
        smartPlayInternal(
            addonType = "movie",
            imdbId = detail.imdbId,
            season = null,
            episode = null,
            queryTitle = detail.title,
            playbackTitle = detail.title,
            playbackSubtitle = null,
            playbackMediaKey = "movie:${detail.tmdbId}",
            resumePositionMs = state.movieResumePositionMs,
            backdropUrl = detail.backdropUrl,
            nextEpisodeHint = null,
        )
    }

    fun startOverPrimary() {
        val state = _uiState.value
        val detail = state.detail ?: return
        if (detail.mediaType == "tv") {
            val targetEpisode = state.primaryEpisodeTarget ?: state.episodes.firstOrNull()
            if (targetEpisode != null) {
                smartPlayEpisode(targetEpisode, startFromBeginning = true)
            } else {
                findStreamsPrimary()
            }
            return
        }
        smartPlayInternal(
            addonType = "movie",
            imdbId = detail.imdbId,
            season = null,
            episode = null,
            queryTitle = detail.title,
            playbackTitle = detail.title,
            playbackSubtitle = null,
            playbackMediaKey = "movie:${detail.tmdbId}",
            resumePositionMs = 0L,
            backdropUrl = detail.backdropUrl,
            nextEpisodeHint = null,
        )
    }

    fun smartPlayEpisode(
        episode: VodEpisodeUi,
        startFromBeginning: Boolean = false,
    ) {
        val state = _uiState.value
        val detail = state.detail ?: return
        recordRememberedSeason(episode.seasonNumber)
        if (!state.smartPlayEnabled) {
            findStreamsForEpisode(episode)
            return
        }
        val episodeTag = "S%02dE%02d".format(episode.seasonNumber, episode.episodeNumber)
        val displayTitle = "${detail.title} • $episodeTag"
        val episodePlaybackTitle = if (episode.name.isNotBlank()) {
            "$displayTitle • ${episode.name}"
        } else {
            displayTitle
        }
        val seasonEpisodes = seasonCache[episode.seasonNumber] ?: state.episodes
        val followingEpisodes = seasonEpisodes
            .filter { it.seasonNumber == episode.seasonNumber && it.episodeNumber > episode.episodeNumber }
            .sortedBy { it.episodeNumber }
        val nextEpisodeHint = buildNextEpisodeHint(
            detail = detail,
            followingEpisodes = followingEpisodes,
        )
        val resumeMs = if (startFromBeginning) {
            0L
        } else {
            episodeProgressMsByCoord[episode.seasonNumber to episode.episodeNumber] ?: 0L
        }
        smartPlayInternal(
            addonType = "series",
            imdbId = detail.imdbId,
            season = episode.seasonNumber,
            episode = episode.episodeNumber,
            queryTitle = displayTitle,
            playbackTitle = episodePlaybackTitle,
            playbackSubtitle = "S${episode.seasonNumber} E${episode.episodeNumber} • ${episode.name}",
            playbackMediaKey = "tv:${detail.tmdbId}:s${episode.seasonNumber}:e${episode.episodeNumber}",
            resumePositionMs = resumeMs,
            backdropUrl = detail.backdropUrl ?: episode.stillUrl,
            nextEpisodeHint = nextEpisodeHint,
        )
    }

    fun cancelSmartPlay() {
        smartPlayJob?.cancel()
        smartPlayJob = null
        _uiState.update { it.copy(smartPlayCurtain = null) }
    }

    private fun smartPlayInternal(
        addonType: String,
        imdbId: String?,
        season: Int?,
        episode: Int?,
        queryTitle: String,
        playbackTitle: String,
        playbackSubtitle: String?,
        playbackMediaKey: String,
        resumePositionMs: Long,
        backdropUrl: String?,
        nextEpisodeHint: NextEpisodeHint?,
    ) {
        val detail = _uiState.value.detail ?: return
        smartPlayJob?.cancel()
        streamJob?.cancel()
        resolveJob?.cancel()

        smartPlayJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    streamPicker = StreamPickerState(),
                    smartPlayCurtain = SmartPlayCurtainUi(
                        title = detail.title,
                        subtitle = playbackSubtitle,
                        backdropUrl = backdropUrl ?: detail.backdropUrl,
                        clearLogoUrl = detail.clearLogoUrl,
                        stage = CurtainLoadStage.FINDING_BEST_SOURCE,
                    ),
                )
            }

            val enabledAddons = addonDao.getEnabledOnce()
            if (enabledAddons.isEmpty()) {
                _uiState.update {
                    it.copy(
                        smartPlayCurtain = null,
                        streamPicker = StreamPickerState(
                            isOpen = true,
                            queryTitle = queryTitle,
                            playbackTitle = playbackTitle,
                            playbackMediaKey = playbackMediaKey,
                            playbackSeasonNumber = season,
                            playbackEpisodeNumber = episode,
                            needsAddonsSetup = true,
                            errorMessage = "No enabled BYO Stremio add-ons configured. Add or enable a manifest in Settings.",
                            nextEpisodeHint = nextEpisodeHint,
                        ),
                    )
                }
                return@launch
            }

            val cleanImdb = imdbId?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanImdb == null) {
                _uiState.update {
                    it.copy(
                        smartPlayCurtain = null,
                        streamPicker = StreamPickerState(
                            isOpen = true,
                            queryTitle = queryTitle,
                            playbackTitle = playbackTitle,
                            playbackMediaKey = playbackMediaKey,
                            playbackSeasonNumber = season,
                            playbackEpisodeNumber = episode,
                            errorMessage = "IMDb ID missing in TMDB metadata for this title, so add-on streams cannot be queried.",
                            nextEpisodeHint = nextEpisodeHint,
                        ),
                    )
                }
                return@launch
            }

            val stremioId = if (addonType == "series" && season != null && episode != null) {
                "$cleanImdb:$season:$episode"
            } else {
                cleanImdb
            }
            val addonOrderById = enabledAddons.withIndex().associate { (idx, addon) -> addon.id to idx }
            val prefs = vaultRepository.playbackPrefs.first()
            var rankedOptions: List<VodStreamOption> = emptyList()
            var mappedSubtitles: List<SubtitleTrackOption> = emptyList()
            var warnings: List<String> = emptyList()

            try {
                val (aggregated, externalSubs) = supervisorScope {
                    val streamsDeferred = async { addonRepository.fetchAggregatedStreams(addonType, stremioId) }
                    val subtitlesDeferred = async {
                        runCatching { addonRepository.fetchAggregatedSubtitles(addonType, stremioId) }
                            .getOrDefault(emptyList())
                    }
                    streamsDeferred.await() to subtitlesDeferred.await()
                }
                warnings = aggregated.errors.map { err -> "${err.addonName}: ${err.message}" }
                mappedSubtitles = externalSubs.mapIndexed { idx, sub ->
                    val rawLang = sub.lang.trim()
                    val displayLang = rawLang.takeIf { it.isNotEmpty() }?.let { code ->
                        runCatching {
                            Locale.forLanguageTag(code).displayLanguage.takeIf {
                                it.isNotBlank() && !it.equals(code, ignoreCase = true)
                            } ?: code.uppercase()
                        }.getOrElse { code.uppercase() }
                    } ?: "External Subtitle #${idx + 1}"
                    SubtitleTrackOption(
                        url = sub.url.trim(),
                        language = rawLang.ifBlank { "und" },
                        label = displayLang,
                    )
                }

                val entries = aggregated.groups.flatMap { group ->
                    val sortOrder = addonOrderById[group.addonId] ?: 50
                    group.streams.mapIndexed { idx, stream ->
                        SmartStreamEntry(
                            id = "${group.addonId}:$idx",
                            addonId = group.addonId,
                            addonName = group.addonName,
                            addonSortOrder = sortOrder,
                            stream = stream,
                        )
                    }
                }
                val ranked = SmartStreamSelector.rank(entries, prefs)
                rankedOptions = ranked.mapNotNull { item ->
                    item.entry.stream.toStreamOption(
                        id = item.entry.id,
                        addonName = item.entry.addonName,
                        season = season,
                        episode = episode,
                    )
                }

                if (rankedOptions.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            smartPlayCurtain = null,
                            streamPicker = StreamPickerState(
                                isOpen = true,
                                queryTitle = queryTitle,
                                playbackTitle = playbackTitle,
                                playbackMediaKey = playbackMediaKey,
                                playbackSeasonNumber = season,
                                playbackEpisodeNumber = episode,
                                externalSubtitles = mappedSubtitles,
                                nonFatalWarnings = warnings,
                                errorMessage = "No playable streams returned by ${enabledAddons.size} enabled add-on(s).",
                                nextEpisodeHint = nextEpisodeHint,
                            ),
                        )
                    }
                    return@launch
                }

                val allCandidates = rankedOptions.map { it.candidate }
                val firstOption = rankedOptions.first()
                if (firstOption.sourceKind == StreamSourceKind.DIRECT_HTTPS &&
                    !firstOption.candidate.directUrl.isNullOrBlank()
                ) {
                    _uiState.update {
                        it.copy(
                            smartPlayCurtain = it.smartPlayCurtain?.copy(stage = CurtainLoadStage.PREPARING_VIDEO),
                        )
                    }
                    _uiState.update {
                        it.copy(
                            smartPlayCurtain = it.smartPlayCurtain?.copy(stage = CurtainLoadStage.CONNECTING),
                            pendingPlaybackRequest = PlaybackRequest.VodStream(
                                mediaKey = playbackMediaKey,
                                title = playbackTitle,
                                streamUrl = firstOption.candidate.directUrl.orEmpty(),
                                posterUrl = detail.posterUrl,
                                backdropUrl = backdropUrl ?: detail.backdropUrl,
                                clearLogoUrl = detail.clearLogoUrl,
                                tmdbId = detail.tmdbId.takeIf { id -> id > 0L },
                                imdbId = detail.imdbId,
                                seasonNumber = season,
                                episodeNumber = episode,
                                resumePositionMs = resumePositionMs,
                                mediaType = detail.mediaType,
                                fallbackCandidates = allCandidates.drop(1),
                                externalSubtitles = mappedSubtitles,
                                nextEpisodeHint = nextEpisodeHint,
                            ),
                        )
                    }
                    return@launch
                }

                val rdToken = vaultRepository.currentSecrets().realDebridToken.trim()
                if (rdToken.isEmpty()) {
                    val directIdx = rankedOptions.indexOfFirst {
                        it.sourceKind == StreamSourceKind.DIRECT_HTTPS && !it.candidate.directUrl.isNullOrBlank()
                    }
                    if (directIdx >= 0) {
                        val directOpt = rankedOptions[directIdx]
                        _uiState.update {
                            it.copy(
                                smartPlayCurtain = it.smartPlayCurtain?.copy(stage = CurtainLoadStage.CONNECTING),
                                pendingPlaybackRequest = PlaybackRequest.VodStream(
                                    mediaKey = playbackMediaKey,
                                    title = playbackTitle,
                                    streamUrl = directOpt.candidate.directUrl.orEmpty(),
                                    posterUrl = detail.posterUrl,
                                    backdropUrl = backdropUrl ?: detail.backdropUrl,
                                    clearLogoUrl = detail.clearLogoUrl,
                                    tmdbId = detail.tmdbId.takeIf { id -> id > 0L },
                                    imdbId = detail.imdbId,
                                    seasonNumber = season,
                                    episodeNumber = episode,
                                    resumePositionMs = resumePositionMs,
                                    mediaType = detail.mediaType,
                                    fallbackCandidates = allCandidates.drop(directIdx + 1),
                                    externalSubtitles = mappedSubtitles,
                                    nextEpisodeHint = nextEpisodeHint,
                                ),
                            )
                        }
                        return@launch
                    }
                    _uiState.update {
                        it.copy(
                            smartPlayCurtain = null,
                            streamPicker = StreamPickerState(
                                isOpen = true,
                                queryTitle = queryTitle,
                                playbackTitle = playbackTitle,
                                playbackMediaKey = playbackMediaKey,
                                playbackSeasonNumber = season,
                                playbackEpisodeNumber = episode,
                                options = rankedOptions,
                                externalSubtitles = mappedSubtitles,
                                nonFatalWarnings = warnings,
                                needsRealDebridSetup = true,
                                errorMessage = "Real-Debrid token is required for torrent/magnet streams. Configure it in Settings.",
                                nextEpisodeHint = nextEpisodeHint,
                            ),
                        )
                    }
                    return@launch
                }

                _uiState.update {
                    it.copy(
                        smartPlayCurtain = it.smartPlayCurtain?.copy(stage = CurtainLoadStage.CONNECTING_DEBRID),
                    )
                }
                val resolved = realDebridResolver.resolveFirstPlayable(
                    token = rdToken,
                    candidates = allCandidates,
                    instantOnly = true,
                )
                val usedIdx = allCandidates.indexOf(resolved.sourceCandidate).coerceAtLeast(0)
                _uiState.update {
                    it.copy(
                        smartPlayCurtain = it.smartPlayCurtain?.copy(stage = CurtainLoadStage.CONNECTING),
                        pendingPlaybackRequest = PlaybackRequest.VodStream(
                            mediaKey = playbackMediaKey,
                            title = playbackTitle,
                            streamUrl = resolved.playbackUrl,
                            posterUrl = detail.posterUrl,
                            backdropUrl = backdropUrl ?: detail.backdropUrl,
                            clearLogoUrl = detail.clearLogoUrl,
                            tmdbId = detail.tmdbId.takeIf { id -> id > 0L },
                            imdbId = detail.imdbId,
                            seasonNumber = season,
                            episodeNumber = episode,
                            resumePositionMs = resumePositionMs,
                            mediaType = detail.mediaType,
                            fallbackCandidates = allCandidates.drop(usedIdx + 1),
                            externalSubtitles = mappedSubtitles,
                            nextEpisodeHint = nextEpisodeHint,
                        ),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (auth: RealDebridError.Unauthorized) {
                _uiState.update {
                    it.copy(
                        smartPlayCurtain = null,
                        streamPicker = StreamPickerState(
                            isOpen = true,
                            queryTitle = queryTitle,
                            playbackTitle = playbackTitle,
                            playbackMediaKey = playbackMediaKey,
                            playbackSeasonNumber = season,
                            playbackEpisodeNumber = episode,
                            options = rankedOptions,
                            externalSubtitles = mappedSubtitles,
                            nonFatalWarnings = warnings,
                            needsRealDebridSetup = true,
                            errorMessage = SafeNetworkError.sanitizeMessage(auth.detail),
                            nextEpisodeHint = nextEpisodeHint,
                        ),
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        smartPlayCurtain = null,
                        streamPicker = StreamPickerState(
                            isOpen = true,
                            queryTitle = queryTitle,
                            playbackTitle = playbackTitle,
                            playbackMediaKey = playbackMediaKey,
                            playbackSeasonNumber = season,
                            playbackEpisodeNumber = episode,
                            options = rankedOptions,
                            externalSubtitles = mappedSubtitles,
                            nonFatalWarnings = warnings,
                            errorMessage = SafeNetworkError.summarize(t),
                            nextEpisodeHint = nextEpisodeHint,
                        ),
                    )
                }
            }
        }
    }

    private fun applyWatchProgressSnapshot(list: List<WatchProgressEntity>) {
        if (mediaType == "movie") {
            val movieKey = "movie:$tmdbId"
            val tmdbMovieKey = "tmdb:movie:$tmdbId"
            val match = list.firstOrNull {
                !it.isCompleted && (it.mediaKey == movieKey || it.mediaKey == tmdbMovieKey)
            }
            val posMs = match?.positionMs?.coerceAtLeast(0L) ?: 0L
            _uiState.update { it.copy(movieResumePositionMs = posMs) }
        } else if (mediaType == "tv") {
            episodeProgressMsByCoord.clear()
            var latestEntry: Pair<Triple<Int, Int, Int>, Long>? = null
            for (entity in list) {
                if (entity.isCompleted || entity.positionMs <= 0L) continue
                val coords = WatchTrackingKeys.parseEpisodeCoords(entity.mediaKey) ?: continue
                if (coords.first == tmdbId.toInt()) {
                    episodeProgressMsByCoord[coords.second to coords.third] = entity.positionMs
                    if (latestEntry == null) {
                        latestEntry = coords to entity.positionMs
                    }
                }
            }
            _uiState.update {
                it.copy(
                    inProgressEpisodeSeason = latestEntry?.first?.second,
                    inProgressEpisodeNumber = latestEntry?.first?.third,
                    inProgressEpisodePositionMs = latestEntry?.second ?: 0L,
                    episodeProgressMs = episodeProgressMsByCoord.toMap(),
                )
            }
            val activeDetail = _uiState.value.detail
            val targetSeason = latestEntry?.first?.second
            if (!autoSelectedInitialSeason && activeDetail != null && targetSeason != null &&
                activeDetail.seasons.any { it.seasonNumber == targetSeason } &&
                _uiState.value.selectedSeasonNumber != targetSeason
            ) {
                autoSelectedInitialSeason = true
                selectSeason(targetSeason, persistMemory = false)
            }
        }
    }

    fun findStreamsForEpisode(episode: VodEpisodeUi) {
        val detail = _uiState.value.detail ?: return
        recordRememberedSeason(episode.seasonNumber)
        val episodeTag = "S%02dE%02d".format(episode.seasonNumber, episode.episodeNumber)
        val displayTitle = "${detail.title} • $episodeTag"
        val episodePlaybackTitle = if (episode.name.isNotBlank()) {
            "$displayTitle • ${episode.name}"
        } else {
            displayTitle
        }
        val seasonEpisodes = seasonCache[episode.seasonNumber] ?: _uiState.value.episodes
        val followingEpisodes = seasonEpisodes
            .filter { it.seasonNumber == episode.seasonNumber && it.episodeNumber > episode.episodeNumber }
            .sortedBy { it.episodeNumber }
        val nextEpisodeHint = buildNextEpisodeHint(
            detail = detail,
            followingEpisodes = followingEpisodes,
        )
        fetchStreamsInternal(
            addonType = "series",
            imdbId = detail.imdbId,
            season = episode.seasonNumber,
            episode = episode.episodeNumber,
            queryTitle = displayTitle,
            playbackTitle = episodePlaybackTitle,
            playbackMediaKey = "tv:${detail.tmdbId}:s${episode.seasonNumber}:e${episode.episodeNumber}",
            nextEpisodeHint = nextEpisodeHint,
        )
    }

    fun selectStreamOption(optionIndex: Int) {
        val currentPicker = _uiState.value.streamPicker
        if (!currentPicker.isOpen || currentPicker.resolvingOptionId != null) return
        val selected = currentPicker.options.getOrNull(optionIndex) ?: return
        val detail = _uiState.value.detail ?: return

        if (selected.sourceKind == StreamSourceKind.DIRECT_HTTPS) {
            val directUrl = selected.candidate.directUrl.orEmpty()
            if (directUrl.isNotBlank()) {
                currentPicker.playbackSeasonNumber?.let(::recordRememberedSeason)
                val remaining = currentPicker.options
                    .drop(optionIndex + 1)
                    .map { it.candidate }
                _uiState.update {
                    it.copy(
                        streamPicker = StreamPickerState(),
                        pendingPlaybackRequest = PlaybackRequest.VodStream(
                            mediaKey = currentPicker.playbackMediaKey,
                            title = currentPicker.playbackTitle,
                            streamUrl = directUrl,
                            posterUrl = detail.posterUrl,
                            backdropUrl = detail.backdropUrl,
                            clearLogoUrl = detail.clearLogoUrl,
                            tmdbId = detail.tmdbId.takeIf { it > 0L },
                            imdbId = detail.imdbId,
                            seasonNumber = currentPicker.playbackSeasonNumber,
                            episodeNumber = currentPicker.playbackEpisodeNumber,
                            resumePositionMs = 0L,
                            mediaType = detail.mediaType,
                            fallbackCandidates = remaining,
                            externalSubtitles = currentPicker.externalSubtitles,
                            nextEpisodeHint = currentPicker.nextEpisodeHint,
                        ),
                    )
                }
                return
            }
        }

        resolveJob?.cancel()
        resolveJob = viewModelScope.launch {
            val rdToken = vaultRepository.currentSecrets().realDebridToken.trim()
            if (rdToken.isEmpty()) {
                _uiState.update {
                    it.copy(
                        streamPicker = it.streamPicker.copy(
                            needsRealDebridSetup = true,
                            errorMessage = "Real-Debrid token is required for torrent/magnet streams. Configure it in Settings.",
                        ),
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    streamPicker = it.streamPicker.copy(
                        resolvingOptionId = selected.id,
                        errorMessage = null,
                        needsRealDebridSetup = false,
                    ),
                )
            }

            val failoverQueue = currentPicker.options
                .drop(optionIndex)
                .map { it.candidate }

            try {
                val resolved = realDebridResolver.resolveFirstPlayable(
                    token = rdToken,
                    candidates = failoverQueue,
                    instantOnly = true,
                )
                val usedIdx = failoverQueue.indexOf(resolved.sourceCandidate).coerceAtLeast(0)
                val remainingFallbacks = failoverQueue.drop(usedIdx + 1)
                currentPicker.playbackSeasonNumber?.let(::recordRememberedSeason)
                _uiState.update {
                    it.copy(
                        streamPicker = StreamPickerState(),
                        pendingPlaybackRequest = PlaybackRequest.VodStream(
                            mediaKey = currentPicker.playbackMediaKey,
                            title = currentPicker.playbackTitle,
                            streamUrl = resolved.playbackUrl,
                            posterUrl = detail.posterUrl,
                            backdropUrl = detail.backdropUrl,
                            clearLogoUrl = detail.clearLogoUrl,
                            tmdbId = detail.tmdbId.takeIf { it > 0L },
                            imdbId = detail.imdbId,
                            seasonNumber = currentPicker.playbackSeasonNumber,
                            episodeNumber = currentPicker.playbackEpisodeNumber,
                            resumePositionMs = 0L,
                            mediaType = detail.mediaType,
                            fallbackCandidates = remainingFallbacks,
                            externalSubtitles = currentPicker.externalSubtitles,
                            nextEpisodeHint = currentPicker.nextEpisodeHint,
                        ),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (auth: RealDebridError.Unauthorized) {
                _uiState.update {
                    it.copy(
                        streamPicker = it.streamPicker.copy(
                            resolvingOptionId = null,
                            needsRealDebridSetup = true,
                            errorMessage = SafeNetworkError.sanitizeMessage(auth.detail),
                        ),
                    )
                }
            } catch (ex: RealDebridResolutionException) {
                val countLabel = if (ex.skippedReasons.size > 1) {
                    " (${ex.skippedReasons.size} candidates tried)"
                } else {
                    ""
                }
                _uiState.update {
                    it.copy(
                        streamPicker = it.streamPicker.copy(
                            resolvingOptionId = null,
                            errorMessage = "${SafeNetworkError.sanitizeMessage(ex.message)}$countLabel",
                        ),
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        streamPicker = it.streamPicker.copy(
                            resolvingOptionId = null,
                            errorMessage = SafeNetworkError.summarize(t),
                        ),
                    )
                }
            }
        }
    }

    fun closeStreamPicker() {
        streamJob?.cancel()
        resolveJob?.cancel()
        _uiState.update { it.copy(streamPicker = StreamPickerState()) }
    }

    fun consumePlaybackRequest() {
        _uiState.update { it.copy(pendingPlaybackRequest = null, smartPlayCurtain = null) }
    }

    fun openActorFilmography(member: VodCastMemberUi) {
        if (member.id <= 0L) return
        filmographyJob?.cancel()
        _uiState.update {
            it.copy(
                actorFilmography = ActorFilmographyState(
                    isOpen = true,
                    personId = member.id,
                    name = member.name,
                    profileUrl = member.profileUrl,
                    initials = member.initials,
                    isLoading = true,
                ),
            )
        }
        val apiKey = cachedTmdbKey
        if (apiKey.isEmpty()) {
            _uiState.update {
                it.copy(
                    actorFilmography = it.actorFilmography.copy(
                        isLoading = false,
                        errorMessage = "TMDB API key is required to load actor filmography.",
                    ),
                )
            }
            return
        }
        filmographyJob = viewModelScope.launch {
            val person = try {
                tmdbApiClient.getPersonFilmography(apiKeyOrToken = apiKey, personId = member.id)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
            if (person == null) {
                _uiState.update {
                    it.copy(
                        actorFilmography = it.actorFilmography.copy(
                            isLoading = false,
                            errorMessage = "Unable to load credits for ${member.name}.",
                        ),
                    )
                }
                return@launch
            }
            val credits = TmdbDetailEnrichment.dedupeAndSortPersonFilmography(person.combinedCredits)
                .map { credit ->
                    VodPosterItem(
                        tmdbId = credit.id,
                        mediaType = credit.normalizedMediaType,
                        title = credit.displayTitle.ifBlank { "Untitled" },
                        posterUrl = credit.posterUrl,
                        backdropUrl = credit.backdropUrl,
                        yearLabel = extractReleaseYear(credit.releaseDate ?: credit.firstAirDate),
                        ratingLabel = formatTmdbRating(credit.voteAverage),
                        rawRating = credit.voteAverage.takeIf { it > 0.0 },
                    )
                }
            _uiState.update { current ->
                if (current.actorFilmography.personId != member.id) return@update current
                current.copy(
                    actorFilmography = current.actorFilmography.copy(
                        name = person.name.ifBlank { member.name },
                        profileUrl = person.profileUrl ?: member.profileUrl,
                        initials = TmdbDetailEnrichment.computeInitials(person.name.ifBlank { member.name }),
                        biography = person.biography?.trim()?.takeIf { it.isNotEmpty() },
                        knownForDepartment = person.knownForDepartment?.trim()?.takeIf { it.isNotEmpty() },
                        isLoading = false,
                        errorMessage = null,
                        items = credits,
                    ),
                )
            }
        }
    }

    fun selectActorFilmographyFilter(filter: ActorFilmographyFilter) {
        _uiState.update { current ->
            current.copy(
                actorFilmography = current.actorFilmography.copy(selectedFilter = filter),
            )
        }
    }

    fun closeActorFilmography() {
        filmographyJob?.cancel()
        filmographyJob = null
        _uiState.update { it.copy(actorFilmography = ActorFilmographyState()) }
    }

    fun showStatusMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun loadDetailsFromStremio(targetStremioId: String) {
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingDetail = true,
                    needsTmdbSetup = false,
                    errorMessage = null,
                )
            }
            try {
                val addonType = if (mediaType == "tv") "series" else "movie"
                val meta = addonRepository.fetchMetaFallback(
                    type = addonType,
                    id = targetStremioId,
                    preferredAddonId = stremioAddonId,
                )
                if (meta == null) {
                    _uiState.update {
                        it.copy(
                            isLoadingDetail = false,
                            errorMessage = "Unable to load metadata from configured Stremio add-ons.",
                        )
                    }
                    return@launch
                }
                val content = meta.toDetailContent(mediaType = mediaType, fallbackImdbId = targetStremioId)
                if (mediaType == "tv" && meta.videos.isNotEmpty()) {
                    seasonCache.clear()
                    meta.videos
                        .groupBy { it.season ?: 1 }
                        .forEach { (seasonNum, videos) ->
                            seasonCache[seasonNum] = videos
                                .sortedBy { it.episode ?: 0 }
                                .mapIndexed { idx, video ->
                                    VodEpisodeUi(
                                        id = (seasonNum.toLong() * 1000L) + (video.episode ?: (idx + 1)),
                                        seasonNumber = seasonNum,
                                        episodeNumber = video.episode ?: (idx + 1),
                                        name = video.title.ifBlank { "Episode ${video.episode ?: (idx + 1)}" },
                                        overview = TmdbDetailEnrichment.normalizeEpisodeOverview(video.overview),
                                        airDate = video.released?.takeIf { it.isNotBlank() },
                                        runtimeMinutes = null,
                                        stillUrl = video.thumbnail?.takeIf { it.isNotBlank() },
                                    )
                                }
                        }
                }
                val availableSeasons = content.seasons.map { it.seasonNumber }
                val rememberedSeason = if (mediaType == "tv" && content.tmdbId > 0L) {
                    withContext(Dispatchers.IO) { seriesSeasonMemoryStore?.getLastSeason(content.tmdbId) }
                } else {
                    null
                }
                val initialSeason = resolveInitialSeriesSeason(
                    availableSeasonNumbers = availableSeasons,
                    rememberedSeason = rememberedSeason,
                    continueWatchingSeason = _uiState.value.inProgressEpisodeSeason,
                )
                if (rememberedSeason != null) {
                    autoSelectedInitialSeason = true
                }
                _uiState.update {
                    it.copy(
                        isLoadingDetail = false,
                        errorMessage = null,
                        detail = content,
                        selectedSeasonNumber = initialSeason,
                        episodes = seasonCache[initialSeason].orEmpty(),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoadingDetail = false,
                        errorMessage = SafeNetworkError.summarize(t),
                    )
                }
            }
        }
    }

    private fun StremioMetaDetail.toDetailContent(
        mediaType: String,
        fallbackImdbId: String,
    ): VodDetailContent {
        val parsedRating = imdbRating?.trim()?.toDoubleOrNull()?.takeIf { it > 0.0 }
        val year = releaseInfo?.trim()?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }
            ?: releaseInfo?.trim()?.takeIf { it.isNotEmpty() }
        val seasonTabs = if (mediaType == "tv") {
            videos
                .groupBy { it.season ?: 1 }
                .entries
                .sortedBy { it.key }
                .map { (seasonNum, items) ->
                    VodSeasonTabUi(
                        seasonNumber = seasonNum,
                        label = "Season $seasonNum",
                        episodeCount = items.size,
                    )
                }
        } else {
            emptyList()
        }
        val cleanImdb = id.trim().takeIf { it.startsWith("tt", ignoreCase = true) } ?: fallbackImdbId
        val seasonLabel = when {
            seasonTabs.size == 1 -> "1 Season"
            seasonTabs.size > 1 -> "${seasonTabs.size} Seasons"
            else -> null
        }
        val extrasList = trailerKeys
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .mapIndexed { idx, key ->
                VodExtraVideoUi(
                    id = "stremio-tr-$idx-$key",
                    name = if (idx == 0) "Official Trailer" else "Trailer ${idx + 1}",
                    youtubeKey = key,
                    typeLabel = "Trailer",
                    official = idx == 0,
                )
            }
        return VodDetailContent(
            tmdbId = tmdbId.coerceAtLeast(0L),
            mediaType = mediaType,
            title = name.ifBlank { if (mediaType == "tv") "Untitled Series" else "Untitled Movie" },
            overview = description?.takeIf { it.isNotBlank() } ?: "Loaded from your BYO Stremio add-on catalog.",
            posterUrl = poster?.takeIf { it.isNotBlank() },
            backdropUrl = background?.takeIf { it.isNotBlank() },
            clearLogoUrl = logo?.takeIf { it.isNotBlank() },
            releaseYear = year,
            ratingLabel = parsedRating?.let(::formatTmdbRating),
            rawRating = parsedRating,
            durationOrSeasonsLabel = seasonLabel ?: runtime?.trim()?.takeIf { it.isNotEmpty() },
            genres = genres.filter { it.isNotBlank() }.take(4),
            imdbId = cleanImdb,
            seasons = seasonTabs,
            trailerKey = extrasList.firstOrNull()?.youtubeKey,
            extras = extrasList,
        )
    }

    private fun loadDetails(apiKey: String) {
        detailJob?.cancel()
        collectionJob?.cancel()
        detailJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingDetail = true,
                    needsTmdbSetup = false,
                    errorMessage = null,
                    collection = null,
                )
            }
            try {
                if (mediaType == "tv") {
                    val tv = tmdbApiClient.getTvDetail(apiKey, tmdbId, includeEnrichment = true)
                    val clearLogo = if (tv.images != null) {
                        TmdbDetailEnrichment.selectBestClearLogoUrl(tv.images)
                    } else {
                        runCatching { tmdbApiClient.getClearLogoUrl(apiKey, "tv", tmdbId) }.getOrNull()
                    }
                    val content = tv.toDetailContent().copy(clearLogoUrl = clearLogo)
                    val inProgSeason = _uiState.value.inProgressEpisodeSeason
                    val rememberedSeason = if (content.tmdbId > 0L) {
                        withContext(Dispatchers.IO) { seriesSeasonMemoryStore?.getLastSeason(content.tmdbId) }
                    } else {
                        null
                    }
                    val initialSeason = resolveInitialSeriesSeason(
                        availableSeasonNumbers = content.seasons.map { it.seasonNumber },
                        rememberedSeason = rememberedSeason,
                        continueWatchingSeason = inProgSeason,
                    )
                    if (rememberedSeason != null || inProgSeason != null) {
                        autoSelectedInitialSeason = true
                    }
                    _uiState.update {
                        it.copy(
                            isLoadingDetail = false,
                            errorMessage = null,
                            detail = content,
                            selectedSeasonNumber = initialSeason,
                        )
                    }
                    if (content.seasons.isNotEmpty()) {
                        loadSeasonEpisodes(apiKey = apiKey, seasonNumber = initialSeason)
                    } else if (autoOpenStreamPicker && !didAutoOpenPicker) {
                        didAutoOpenPicker = true
                        findStreamsPrimary()
                    }
                } else {
                    val movie = tmdbApiClient.getMovieDetail(apiKey, tmdbId, includeEnrichment = true)
                    val clearLogo = if (movie.images != null) {
                        TmdbDetailEnrichment.selectBestClearLogoUrl(movie.images)
                    } else {
                        runCatching { tmdbApiClient.getClearLogoUrl(apiKey, "movie", tmdbId) }.getOrNull()
                    }
                    val content = movie.toDetailContent().copy(clearLogoUrl = clearLogo)
                    _uiState.update {
                        it.copy(
                            isLoadingDetail = false,
                            errorMessage = null,
                            detail = content,
                        )
                    }
                    val collectionInfo = movie.belongsToCollection?.takeIf { it.id > 0L }
                    if (collectionInfo != null) {
                        loadCollection(
                            apiKey = apiKey,
                            collectionId = collectionInfo.id,
                            fallbackName = collectionInfo.name,
                        )
                    }
                    if (autoOpenStreamPicker && !didAutoOpenPicker) {
                        didAutoOpenPicker = true
                        findStreamsPrimary()
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoadingDetail = false,
                        errorMessage = SafeNetworkError.summarize(t),
                    )
                }
            }
        }
    }

    private fun loadCollection(
        apiKey: String,
        collectionId: Long,
        fallbackName: String,
    ) {
        collectionJob?.cancel()
        collectionJob = viewModelScope.launch {
            val dto = try {
                tmdbApiClient.getCollectionDetail(apiKeyOrToken = apiKey, collectionId = collectionId)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            } ?: return@launch

            val sortedParts = TmdbDetailEnrichment.sortCollectionParts(
                dto.parts.filter { it.id > 0L && !it.posterPath.isNullOrBlank() },
            ).map { part ->
                part.toVodPosterItem(forcedMediaType = "movie")
            }
            if (sortedParts.size >= 2) {
                _uiState.update { current ->
                    current.copy(
                        collection = VodCollectionUi(
                            id = dto.id.takeIf { it > 0L } ?: collectionId,
                            name = dto.name.ifBlank { fallbackName }.ifBlank { "Collection" },
                            parts = sortedParts,
                        ),
                    )
                }
            }
        }
    }

    private fun loadSeasonEpisodes(
        apiKey: String,
        seasonNumber: Int,
    ) {
        seasonJob?.cancel()
        seasonJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedSeasonNumber = seasonNumber,
                    isLoadingEpisodes = true,
                    episodesError = null,
                )
            }
            try {
                val seasonDto = tmdbApiClient.getSeasonDetail(
                    apiKeyOrToken = apiKey,
                    tvId = tmdbId,
                    seasonNumber = seasonNumber,
                )
                val mapped = seasonDto.episodes.map { it.toEpisodeUi() }
                seasonCache[seasonNumber] = mapped
                _uiState.update {
                    it.copy(
                        isLoadingEpisodes = false,
                        episodesError = null,
                        episodes = mapped,
                        focusedEpisodeId = if (it.selectedSeasonNumber == seasonNumber &&
                            it.focusedEpisodeId != null &&
                            mapped.any { ep -> ep.id == it.focusedEpisodeId }
                        ) {
                            it.focusedEpisodeId
                        } else {
                            mapped.firstOrNull()?.id
                        },
                    )
                }
                if (autoOpenStreamPicker && !didAutoOpenPicker) {
                    didAutoOpenPicker = true
                    findStreamsPrimary()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoadingEpisodes = false,
                        episodesError = SafeNetworkError.summarize(t),
                    )
                }
            }
        }
    }

    private fun fetchStreamsInternal(
        addonType: String,
        imdbId: String?,
        season: Int?,
        episode: Int?,
        queryTitle: String,
        playbackTitle: String,
        playbackMediaKey: String,
        nextEpisodeHint: NextEpisodeHint? = null,
    ) {
        streamJob?.cancel()
        resolveJob?.cancel()
        streamJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    streamPicker = StreamPickerState(
                        isOpen = true,
                        queryTitle = queryTitle,
                        playbackTitle = playbackTitle,
                        playbackMediaKey = playbackMediaKey,
                        playbackSeasonNumber = season,
                        playbackEpisodeNumber = episode,
                        isLoadingStreams = true,
                        nextEpisodeHint = nextEpisodeHint,
                    ),
                )
            }

            val enabledAddons = addonDao.getEnabledOnce()
            if (enabledAddons.isEmpty()) {
                _uiState.update {
                    it.copy(
                        streamPicker = it.streamPicker.copy(
                            isLoadingStreams = false,
                            needsAddonsSetup = true,
                            errorMessage = "No enabled BYO Stremio add-ons configured. Add or enable a manifest in Settings.",
                        ),
                    )
                }
                return@launch
            }

            val cleanImdb = imdbId?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanImdb == null) {
                _uiState.update {
                    it.copy(
                        streamPicker = it.streamPicker.copy(
                            isLoadingStreams = false,
                            errorMessage = "IMDb ID missing in TMDB metadata for this title, so add-on streams cannot be queried.",
                        ),
                    )
                }
                return@launch
            }

            val stremioId = if (addonType == "series" && season != null && episode != null) {
                "$cleanImdb:$season:$episode"
            } else {
                cleanImdb
            }

            try {
                val (aggregated, externalSubs) = supervisorScope {
                    val streamsDeferred = async {
                        addonRepository.fetchAggregatedStreams(
                            type = addonType,
                            id = stremioId,
                        )
                    }
                    val subtitlesDeferred = async {
                        runCatching {
                            addonRepository.fetchAggregatedSubtitles(
                                type = addonType,
                                id = stremioId,
                            )
                        }.getOrDefault(emptyList())
                    }
                    streamsDeferred.await() to subtitlesDeferred.await()
                }
                val options = aggregated.groups.flatMap { group ->
                    group.streams.mapIndexedNotNull { idx, stream ->
                        stream.toStreamOption(
                            id = "${group.addonId}:$idx",
                            addonName = group.addonName,
                            season = season,
                            episode = episode,
                        )
                    }
                }
                val mappedSubtitles = externalSubs.mapIndexed { idx, sub ->
                    val rawLang = sub.lang.trim()
                    val displayLang = rawLang.takeIf { it.isNotEmpty() }?.let { code ->
                        runCatching {
                            Locale.forLanguageTag(code).displayLanguage.takeIf { it.isNotBlank() && !it.equals(code, ignoreCase = true) }
                                ?: code.uppercase()
                        }.getOrElse { code.uppercase() }
                    } ?: "External Subtitle #${idx + 1}"
                    SubtitleTrackOption(
                        url = sub.url.trim(),
                        language = rawLang.ifBlank { "und" },
                        label = displayLang,
                    )
                }
                val warnings = aggregated.errors.map { err ->
                    "${err.addonName}: ${err.message}"
                }
                val emptyError = if (options.isEmpty()) {
                    "No playable streams returned by ${enabledAddons.size} enabled add-on(s)."
                } else {
                    null
                }
                _uiState.update {
                    it.copy(
                        streamPicker = it.streamPicker.copy(
                            isLoadingStreams = false,
                            options = options,
                            externalSubtitles = mappedSubtitles,
                            nonFatalWarnings = warnings,
                            errorMessage = emptyError,
                        ),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        streamPicker = it.streamPicker.copy(
                            isLoadingStreams = false,
                            errorMessage = SafeNetworkError.summarize(t),
                        ),
                    )
                }
            }
        }
    }

    private fun buildNextEpisodeHint(
        detail: VodDetailContent,
        followingEpisodes: List<VodEpisodeUi>,
    ): NextEpisodeHint? {
        if (followingEpisodes.isEmpty()) return null
        var tail = emptyList<NextEpisodeHint>()
        for (idx in followingEpisodes.indices.reversed()) {
            val ep = followingEpisodes[idx]
            val episodeTag = "S%02dE%02d".format(ep.seasonNumber, ep.episodeNumber)
            val displayTitle = "${detail.title} • $episodeTag"
            val streamTitle = if (ep.name.isNotBlank()) {
                "$displayTitle • ${ep.name}"
            } else {
                displayTitle
            }
            val hint = NextEpisodeHint(
                tmdbId = detail.tmdbId,
                imdbId = detail.imdbId,
                seasonNumber = ep.seasonNumber,
                episodeNumber = ep.episodeNumber,
                episodeTitle = ep.name,
                backdropUrl = detail.backdropUrl ?: ep.stillUrl,
                streamTitle = streamTitle,
                seriesTitle = detail.title,
                posterUrl = detail.posterUrl,
                clearLogoUrl = detail.clearLogoUrl,
                remainingEpisodesInSeason = tail,
            )
            tail = listOf(hint) + tail
        }
        return tail.firstOrNull()
    }

    private fun TmdbMovieDetailDto.toDetailContent(): VodDetailContent {
        val durationLabel = runtime?.takeIf { it > 0 }?.let { mins ->
            val hours = mins / 60
            val rem = mins % 60
            if (hours > 0) "${hours}h ${rem}m" else "${mins}m"
        }
        val cast = TmdbDetailEnrichment.extractTopCast(credits, maxCast = 15).map { member ->
            VodCastMemberUi(
                id = member.id,
                name = member.name.trim(),
                character = member.character?.trim()?.takeIf { it.isNotEmpty() },
                profileUrl = member.profileUrl,
                initials = TmdbDetailEnrichment.computeInitials(member.name),
            )
        }
        val moreLikeThis = TmdbDetailEnrichment.extractMoreLikeThis(
            recommendations = recommendations,
            similar = similar,
            currentTmdbId = id,
            fallbackMediaType = "movie",
        ).map { it.toVodPosterItem(forcedMediaType = it.mediaType ?: "movie") }
        val extras = TmdbDetailEnrichment.extractExtraVideos(videos).map { v ->
            VodExtraVideoUi(
                id = v.id.ifBlank { v.key },
                name = v.name.ifBlank { v.type.ifBlank { "Extra" } },
                youtubeKey = v.key.trim(),
                typeLabel = v.type.ifBlank { "Video" },
                official = v.official,
            )
        }
        return VodDetailContent(
            tmdbId = id,
            mediaType = "movie",
            title = title.ifBlank { "Untitled Movie" },
            overview = overview?.takeIf { it.isNotBlank() } ?: "No synopsis provided by TMDB.",
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            releaseYear = extractReleaseYear(releaseDate),
            ratingLabel = formatTmdbRating(voteAverage),
            rawRating = voteAverage.takeIf { it > 0.0 },
            durationOrSeasonsLabel = durationLabel,
            genres = genres.map { it.name }.filter { it.isNotBlank() }.take(4),
            imdbId = imdbId,
            seasons = emptyList(),
            trailerKey = TmdbDetailEnrichment.selectBestYouTubeTrailerKey(videos),
            directorOrCreatorLabel = TmdbDetailEnrichment.extractDirectorOrCreatorLabel(
                isSeries = false,
                credits = credits,
            ),
            cast = cast,
            moreLikeThis = moreLikeThis,
            collectionId = belongsToCollection?.id?.takeIf { it > 0L },
            collectionName = belongsToCollection?.name?.takeIf { it.isNotBlank() },
            networkLabel = productionCompanies.firstOrNull { it.name.isNotBlank() }?.name?.trim(),
            contentRating = TmdbDetailEnrichment.extractMovieCertification(releaseDates),
            extras = extras,
        )
    }

    private fun TmdbTvDetailDto.toDetailContent(): VodDetailContent {
        val regularSeasons = seasons
            .filter { it.seasonNumber > 0 }
            .ifEmpty { seasons }
            .sortedBy { it.seasonNumber }
            .map { season ->
                VodSeasonTabUi(
                    seasonNumber = season.seasonNumber,
                    label = season.name.ifBlank { "Season ${season.seasonNumber}" },
                    episodeCount = season.episodeCount,
                )
            }
        val count = if (numberOfSeasons > 0) numberOfSeasons else regularSeasons.size
        val seasonLabel = when {
            count == 1 -> "1 Season"
            count > 1 -> "$count Seasons"
            else -> null
        }
        val cast = TmdbDetailEnrichment.extractTopCast(credits, maxCast = 15).map { member ->
            VodCastMemberUi(
                id = member.id,
                name = member.name.trim(),
                character = member.character?.trim()?.takeIf { it.isNotEmpty() },
                profileUrl = member.profileUrl,
                initials = TmdbDetailEnrichment.computeInitials(member.name),
            )
        }
        val moreLikeThis = TmdbDetailEnrichment.extractMoreLikeThis(
            recommendations = recommendations,
            similar = similar,
            currentTmdbId = id,
            fallbackMediaType = "tv",
        ).map { it.toVodPosterItem(forcedMediaType = it.mediaType ?: "tv") }
        val extras = TmdbDetailEnrichment.extractExtraVideos(videos).map { v ->
            VodExtraVideoUi(
                id = v.id.ifBlank { v.key },
                name = v.name.ifBlank { v.type.ifBlank { "Extra" } },
                youtubeKey = v.key.trim(),
                typeLabel = v.type.ifBlank { "Video" },
                official = v.official,
            )
        }
        return VodDetailContent(
            tmdbId = id,
            mediaType = "tv",
            title = name.ifBlank { "Untitled Series" },
            overview = overview?.takeIf { it.isNotBlank() } ?: "No synopsis provided by TMDB.",
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            releaseYear = extractReleaseYear(firstAirDate),
            ratingLabel = formatTmdbRating(voteAverage),
            rawRating = voteAverage.takeIf { it > 0.0 },
            durationOrSeasonsLabel = seasonLabel,
            genres = genres.map { it.name }.filter { it.isNotBlank() }.take(4),
            imdbId = imdbId,
            seasons = regularSeasons,
            trailerKey = TmdbDetailEnrichment.selectBestYouTubeTrailerKey(videos),
            directorOrCreatorLabel = TmdbDetailEnrichment.extractDirectorOrCreatorLabel(
                isSeries = true,
                credits = credits,
                createdBy = createdBy,
            ),
            cast = cast,
            moreLikeThis = moreLikeThis,
            networkLabel = networks.firstOrNull { it.name.isNotBlank() }?.name?.trim(),
            contentRating = TmdbDetailEnrichment.extractTvContentRating(contentRatings),
            episodeRuntimeMinutes = episodeRunTime.firstOrNull { it > 0 },
            extras = extras,
        )
    }

    private fun TmdbEpisodeDto.toEpisodeUi(): VodEpisodeUi =
        VodEpisodeUi(
            id = id,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            name = name.ifBlank { "Episode $episodeNumber" },
            overview = TmdbDetailEnrichment.normalizeEpisodeOverview(overview),
            airDate = airDate?.takeIf { it.isNotBlank() },
            runtimeMinutes = runtime?.takeIf { it > 0 },
            stillUrl = stillUrl,
        )

    private fun StremioStream.toStreamOption(
        id: String,
        addonName: String,
        season: Int?,
        episode: Int?,
    ): VodStreamOption? {
        val candidate = toDebridCandidate(
            season = season,
            episode = episode,
            addonName = addonName,
        )
        if (candidate.directUrl == null && candidate.magnetUri == null && candidate.infoHash == null) {
            return null
        }
        val sourceKind = if (candidate.directUrl != null) {
            StreamSourceKind.DIRECT_HTTPS
        } else {
            StreamSourceKind.MAGNET_DEBRID
        }
        val rawHeading = listOf(name, title)
            .firstOrNull { it.isNotBlank() }
            ?: filename?.takeIf { it.isNotBlank() }
            ?: addonName
        val rawDetails = description
            .takeIf { it.isNotBlank() }
            ?: title.takeIf { it.isNotBlank() && it != rawHeading }
            ?: filename.orEmpty()

        return VodStreamOption(
            id = id,
            addonName = addonName,
            displayTitle = SafeNetworkError.sanitizeMessage(rawHeading),
            displaySubtitle = sanitizeStreamDescription(rawDetails),
            badges = badges,
            sizeLabel = videoSizeBytes?.let(::formatFileSizeBytes)?.takeIf { it.isNotEmpty() },
            sourceKind = sourceKind,
            candidate = candidate,
        )
    }

    private fun sanitizeStreamDescription(raw: String): String {
        val flattened = raw
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" • ")
        if (flattened.isEmpty()) return ""
        return SafeNetworkError.sanitizeMessage(flattened)
    }
}

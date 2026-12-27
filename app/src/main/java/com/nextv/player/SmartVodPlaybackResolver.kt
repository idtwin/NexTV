package com.nextv.player

import com.nextv.core.crypto.VaultRepository
import com.nextv.core.network.SafeNetworkError
import com.nextv.data.addons.AddonRepository
import com.nextv.data.addons.SmartStreamEntry
import com.nextv.data.addons.SmartStreamSelector
import com.nextv.data.db.dao.AddonDao
import com.nextv.data.db.dao.WatchProgressDao
import com.nextv.data.db.entity.normalizeVodMediaType
import com.nextv.data.debrid.DebridCandidate
import com.nextv.data.debrid.RealDebridError
import com.nextv.data.debrid.RealDebridResolutionException
import com.nextv.data.debrid.RealDebridResolver
import com.nextv.data.metadata.TmdbApiClient
import com.nextv.data.metadata.WatchTrackingKeys
import com.nextv.data.metadata.WatchTrackingRepository
import com.nextv.player.ui.CurtainLoadStage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.supervisorScope
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class SmartPlayCurtainUi(
    val title: String,
    val subtitle: String? = null,
    val backdropUrl: String? = null,
    val clearLogoUrl: String? = null,
    val stage: CurtainLoadStage = CurtainLoadStage.FINDING_BEST_SOURCE,
)

sealed interface SmartResolveOutcome {
    data class Ready(val request: PlaybackRequest.VodStream) : SmartResolveOutcome
    data class FallbackNeeded(
        val message: String,
        val needsAddonsSetup: Boolean = false,
        val needsRealDebridSetup: Boolean = false,
    ) : SmartResolveOutcome
}

/**
 * Resolves the best playable stream for a movie or TV spotlight item using
 * [SmartStreamSelector] + [RealDebridResolver], feeding all remaining ranked
 * streams into [PlaybackRequest.VodStream.fallbackCandidates].
 */
@Singleton
class SmartVodPlaybackResolver @Inject constructor(
    private val tmdbApiClient: TmdbApiClient,
    private val addonRepository: AddonRepository,
    private val addonDao: AddonDao,
    private val realDebridResolver: RealDebridResolver,
    private val vaultRepository: VaultRepository,
    private val watchProgressDao: WatchProgressDao,
    private val watchTrackingRepository: WatchTrackingRepository,
) {
    suspend fun isSmartPlayEnabled(): Boolean =
        runCatching { vaultRepository.playbackPrefs.first().smartPlayEnabled }.getOrDefault(true)

    suspend fun resolveForSpotlight(
        tmdbId: Long,
        mediaType: String,
        title: String,
        posterUrl: String?,
        backdropUrl: String?,
        stremioId: String? = null,
        preferredSeason: Int? = null,
        preferredEpisode: Int? = null,
        preferredResumeMs: Long? = null,
        onStage: (CurtainLoadStage) -> Unit,
    ): SmartResolveOutcome {
        val normalizedType = normalizeVodMediaType(mediaType)
        val secrets = vaultRepository.currentSecrets()
        val prefs = vaultRepository.playbackPrefs.first()
        val enabledAddons = addonDao.getEnabledOnce()
        if (enabledAddons.isEmpty()) {
            return SmartResolveOutcome.FallbackNeeded(
                message = "No enabled BYO Stremio add-ons configured.",
                needsAddonsSetup = true,
            )
        }

        val addonOrderById = enabledAddons.withIndex().associate { (idx, addon) -> addon.id to idx }
        val apiKey = secrets.tmdbApiKey.trim()
        onStage(CurtainLoadStage.FINDING_BEST_SOURCE)

        var resolvedImdbId = stremioId?.trim()?.takeIf { it.startsWith("tt", ignoreCase = true) }
        var resolvedClearLogo: String? = null
        var resolvedBackdrop: String? = backdropUrl
        var resolvedPoster: String? = posterUrl
        var targetSeason: Int? = null
        var targetEpisode: Int? = null
        var playbackTitle = title
        var playbackMediaKey = if (tmdbId > 0L) "$normalizedType:$tmdbId" else "stremio:$normalizedType:${stremioId.orEmpty()}"
        var resumePositionMs = 0L
        var nextEpisodeHint: NextEpisodeHint? = null

        try {
            if (tmdbId > 0L && apiKey.isNotEmpty()) {
                if (normalizedType == "tv") {
                    val (tvDetail, logo) = supervisorScope {
                        val tvDef = async { tmdbApiClient.getTvDetail(apiKey, tmdbId) }
                        val logoDef = async {
                            runCatching { tmdbApiClient.getClearLogoUrl(apiKey, "tv", tmdbId) }.getOrNull()
                        }
                        tvDef.await() to logoDef.await()
                    }
                    resolvedImdbId = tvDetail.imdbId?.trim()?.takeIf { it.isNotEmpty() } ?: resolvedImdbId
                    resolvedClearLogo = logo
                    resolvedBackdrop = tvDetail.backdropUrl ?: resolvedBackdrop
                    resolvedPoster = tvDetail.posterUrl ?: resolvedPoster

                    val recentProgress = runCatching { watchProgressDao.getRecent(50).first() }.getOrDefault(emptyList())
                    val inProgressEntry = recentProgress.firstOrNull { entry ->
                        !entry.isCompleted &&
                            WatchTrackingKeys.parseEpisodeCoords(entry.mediaKey)?.first == tmdbId.toInt()
                    }
                    val watchedKeys = runCatching {
                        watchTrackingRepository.observeWatchedEpisodeKeysForSeries(tmdbId.toInt()).first()
                    }.getOrDefault(emptySet())

                    val regularSeasons = tvDetail.seasons
                        .filter { it.seasonNumber > 0 }
                        .ifEmpty { tvDetail.seasons }
                        .sortedBy { it.seasonNumber }
                    val inProgCoords = inProgressEntry?.let { WatchTrackingKeys.parseEpisodeCoords(it.mediaKey) }
                    val desiredSeason = preferredSeason?.takeIf { it > 0 }
                        ?: inProgCoords?.second
                        ?: regularSeasons.firstOrNull()?.seasonNumber
                        ?: 1

                    val seasonDto = tmdbApiClient.getSeasonDetail(apiKey, tmdbId, desiredSeason)
                    val sortedEpisodes = seasonDto.episodes.sortedBy { it.episodeNumber }
                    val chosen = when {
                        preferredSeason != null && preferredEpisode != null ->
                            sortedEpisodes.firstOrNull { it.episodeNumber == preferredEpisode }
                        inProgCoords != null ->
                            sortedEpisodes.firstOrNull { it.episodeNumber == inProgCoords.third }
                        else -> sortedEpisodes.firstOrNull { ep ->
                            WatchTrackingKeys.episodeKey(tmdbId, ep.seasonNumber, ep.episodeNumber) !in watchedKeys
                        }
                    } ?: sortedEpisodes.firstOrNull()

                    if (chosen == null) {
                        return SmartResolveOutcome.FallbackNeeded("No episodes available for this series.")
                    }
                    targetSeason = chosen.seasonNumber
                    targetEpisode = chosen.episodeNumber
                    val epTag = "S%02dE%02d".format(chosen.seasonNumber, chosen.episodeNumber)
                    val epTitle = chosen.name.trim()
                    playbackTitle = if (epTitle.isNotEmpty()) "${tvDetail.name} • $epTag • $epTitle" else "${tvDetail.name} • $epTag"
                    playbackMediaKey = "tv:$tmdbId:s${chosen.seasonNumber}:e${chosen.episodeNumber}"
                    resumePositionMs = when {
                        preferredResumeMs != null -> preferredResumeMs.coerceAtLeast(0L)
                        inProgCoords != null &&
                            inProgCoords.second == chosen.seasonNumber &&
                            inProgCoords.third == chosen.episodeNumber ->
                            inProgressEntry.positionMs.coerceAtLeast(0L)
                        else -> 0L
                    }
                    val following = sortedEpisodes.filter { it.episodeNumber > chosen.episodeNumber }
                    var tail = emptyList<NextEpisodeHint>()
                    for (idx in following.indices.reversed()) {
                        val ep = following[idx]
                        val fTag = "S%02dE%02d".format(ep.seasonNumber, ep.episodeNumber)
                        val fName = ep.name.ifBlank { "Episode ${ep.episodeNumber}" }
                        val hint = NextEpisodeHint(
                            tmdbId = tmdbId,
                            imdbId = resolvedImdbId,
                            seasonNumber = ep.seasonNumber,
                            episodeNumber = ep.episodeNumber,
                            episodeTitle = fName,
                            backdropUrl = resolvedBackdrop ?: ep.stillUrl,
                            streamTitle = "${tvDetail.name} • $fTag • $fName",
                            seriesTitle = tvDetail.name,
                            posterUrl = resolvedPoster,
                            clearLogoUrl = resolvedClearLogo,
                            remainingEpisodesInSeason = tail,
                        )
                        tail = listOf(hint) + tail
                    }
                    nextEpisodeHint = tail.firstOrNull()
                } else {
                    val (movieDetail, logo) = supervisorScope {
                        val movDef = async { tmdbApiClient.getMovieDetail(apiKey, tmdbId) }
                        val logoDef = async {
                            runCatching { tmdbApiClient.getClearLogoUrl(apiKey, "movie", tmdbId) }.getOrNull()
                        }
                        movDef.await() to logoDef.await()
                    }
                    resolvedImdbId = movieDetail.imdbId?.trim()?.takeIf { it.isNotEmpty() } ?: resolvedImdbId
                    resolvedClearLogo = logo
                    resolvedBackdrop = movieDetail.backdropUrl ?: resolvedBackdrop
                    resolvedPoster = movieDetail.posterUrl ?: resolvedPoster
                    playbackTitle = movieDetail.title.ifBlank { title }
                    playbackMediaKey = "movie:$tmdbId"
                    resumePositionMs = if (preferredResumeMs != null) {
                        preferredResumeMs.coerceAtLeast(0L)
                    } else {
                        val saved = runCatching { watchProgressDao.getByMediaKey(playbackMediaKey) }.getOrNull()
                        saved?.takeUnless { it.isCompleted }?.positionMs ?: 0L
                    }
                }
            }

            val cleanImdb = resolvedImdbId?.takeIf { it.isNotBlank() }
                ?: return SmartResolveOutcome.FallbackNeeded("IMDb ID missing for this title.")

            val addonType = if (normalizedType == "tv") "series" else "movie"
            val queryId = if (addonType == "series" && targetSeason != null && targetEpisode != null) {
                "$cleanImdb:$targetSeason:$targetEpisode"
            } else {
                cleanImdb
            }

            val (aggregated, externalSubs) = supervisorScope {
                val streamsDef = async { addonRepository.fetchAggregatedStreams(addonType, queryId) }
                val subsDef = async {
                    runCatching { addonRepository.fetchAggregatedSubtitles(addonType, queryId) }.getOrDefault(emptyList())
                }
                streamsDef.await() to subsDef.await()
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
            if (ranked.isEmpty()) {
                return SmartResolveOutcome.FallbackNeeded("No playable streams returned by enabled add-ons.")
            }

            val candidates = ranked.map {
                it.entry.stream.toDebridCandidate(
                    season = targetSeason,
                    episode = targetEpisode,
                    addonName = it.entry.addonName,
                )
            }
            val mappedSubs = externalSubs.mapIndexed { idx, sub ->
                val rawLang = sub.lang.trim()
                val label = rawLang.takeIf { it.isNotEmpty() }?.let { code ->
                    runCatching {
                        Locale.forLanguageTag(code).displayLanguage.takeIf {
                            it.isNotBlank() && !it.equals(code, ignoreCase = true)
                        } ?: code.uppercase()
                    }.getOrElse { code.uppercase() }
                } ?: "External Subtitle #${idx + 1}"
                SubtitleTrackOption(
                    url = sub.url.trim(),
                    language = rawLang.ifBlank { "und" },
                    label = label,
                )
            }

            val topCandidate = candidates.first()
            if (!topCandidate.directUrl.isNullOrBlank()) {
                onStage(CurtainLoadStage.PREPARING_VIDEO)
                return SmartResolveOutcome.Ready(
                    PlaybackRequest.VodStream(
                        mediaKey = playbackMediaKey,
                        title = playbackTitle,
                        streamUrl = topCandidate.directUrl,
                        posterUrl = resolvedPoster,
                        backdropUrl = resolvedBackdrop,
                        clearLogoUrl = resolvedClearLogo,
                        tmdbId = tmdbId.takeIf { it > 0L },
                        imdbId = cleanImdb,
                        seasonNumber = targetSeason,
                        episodeNumber = targetEpisode,
                        resumePositionMs = resumePositionMs,
                        mediaType = normalizedType,
                        fallbackCandidates = candidates.drop(1),
                        externalSubtitles = mappedSubs,
                        nextEpisodeHint = nextEpisodeHint,
                    ),
                )
            }

            val rdToken = secrets.realDebridToken.trim()
            if (rdToken.isEmpty()) {
                val firstDirectIdx = candidates.indexOfFirst { !it.directUrl.isNullOrBlank() }
                if (firstDirectIdx >= 0) {
                    onStage(CurtainLoadStage.PREPARING_VIDEO)
                    return SmartResolveOutcome.Ready(
                        PlaybackRequest.VodStream(
                            mediaKey = playbackMediaKey,
                            title = playbackTitle,
                            streamUrl = candidates[firstDirectIdx].directUrl.orEmpty(),
                            posterUrl = resolvedPoster,
                            backdropUrl = resolvedBackdrop,
                            clearLogoUrl = resolvedClearLogo,
                            tmdbId = tmdbId.takeIf { it > 0L },
                            imdbId = cleanImdb,
                            seasonNumber = targetSeason,
                            episodeNumber = targetEpisode,
                            resumePositionMs = resumePositionMs,
                            mediaType = normalizedType,
                            fallbackCandidates = candidates.drop(firstDirectIdx + 1),
                            externalSubtitles = mappedSubs,
                            nextEpisodeHint = nextEpisodeHint,
                        ),
                    )
                }
                return SmartResolveOutcome.FallbackNeeded(
                    message = "Real-Debrid token is required for torrent/magnet streams.",
                    needsRealDebridSetup = true,
                )
            }

            onStage(CurtainLoadStage.CONNECTING_DEBRID)
            val resolved = realDebridResolver.resolveFirstPlayable(
                token = rdToken,
                candidates = candidates,
                instantOnly = true,
            )
            onStage(CurtainLoadStage.PREPARING_VIDEO)
            val usedIdx = candidates.indexOf(resolved.sourceCandidate).coerceAtLeast(0)
            val remaining = candidates.drop(usedIdx + 1)
            return SmartResolveOutcome.Ready(
                PlaybackRequest.VodStream(
                    mediaKey = playbackMediaKey,
                    title = playbackTitle,
                    streamUrl = resolved.playbackUrl,
                    posterUrl = resolvedPoster,
                    backdropUrl = resolvedBackdrop,
                    clearLogoUrl = resolvedClearLogo,
                    tmdbId = tmdbId.takeIf { it > 0L },
                    imdbId = cleanImdb,
                    seasonNumber = targetSeason,
                    episodeNumber = targetEpisode,
                    resumePositionMs = resumePositionMs,
                    mediaType = normalizedType,
                    fallbackCandidates = remaining,
                    externalSubtitles = mappedSubs,
                    nextEpisodeHint = nextEpisodeHint,
                ),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (auth: RealDebridError.Unauthorized) {
            return SmartResolveOutcome.FallbackNeeded(
                message = SafeNetworkError.sanitizeMessage(auth.detail),
                needsRealDebridSetup = true,
            )
        } catch (ex: RealDebridResolutionException) {
            return SmartResolveOutcome.FallbackNeeded(
                message = SafeNetworkError.sanitizeMessage(ex.message),
            )
        } catch (t: Throwable) {
            return SmartResolveOutcome.FallbackNeeded(
                message = SafeNetworkError.summarize(t),
            )
        }
    }
}

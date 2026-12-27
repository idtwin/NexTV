package com.nextv.data.metadata

import com.nextv.core.crypto.VaultRepository
import com.nextv.data.db.dao.SeriesEpisodeCacheDao
import com.nextv.data.db.dao.VodFavoriteDao
import com.nextv.data.db.dao.WatchProgressDao
import com.nextv.data.db.dao.WatchedItemDao
import com.nextv.data.db.entity.SeriesEpisodeCacheEntity
import com.nextv.data.db.entity.WatchedItemEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

data class AiredEpisodeStats(
    val totalAiredEpisodes: Int,
    val latestSeasonNumber: Int,
    val latestEpisodeNumber: Int,
)

object WatchTrackingKeys {
    fun movieKey(tmdbId: Int): String = "movie:$tmdbId"

    fun movieKey(tmdbId: Long): String = "movie:$tmdbId"

    fun seriesKey(tmdbId: Int): String = "tv:$tmdbId"

    fun seriesKey(tmdbId: Long): String = "tv:$tmdbId"

    fun episodeKey(tmdbId: Int, season: Int, episode: Int): String = "tv:$tmdbId:s$season:e$episode"

    fun episodeKey(tmdbId: Long, season: Int, episode: Int): String = "tv:$tmdbId:s$season:e$episode"

    fun parseMovieTmdbId(mediaKey: String): Int? {
        val parts = mediaKey.trim().split(':')
        return when {
            parts.size == 2 && parts[0].equals("movie", ignoreCase = true) ->
                parts[1].toIntOrNull()?.takeIf { it > 0 }
            parts.size == 3 && parts[0].equals("tmdb", ignoreCase = true) && parts[1].equals("movie", ignoreCase = true) ->
                parts[2].toIntOrNull()?.takeIf { it > 0 }
            else -> null
        }
    }

    fun parseSeriesTmdbId(mediaKey: String): Int? {
        val parts = mediaKey.trim().split(':')
        return when {
            parts.size >= 2 && (parts[0].equals("tv", ignoreCase = true) || parts[0].equals("series", ignoreCase = true)) ->
                parts[1].toIntOrNull()?.takeIf { it > 0 }
            parts.size >= 3 && parts[0].equals("tmdb", ignoreCase = true) &&
                (parts[1].equals("tv", ignoreCase = true) || parts[1].equals("series", ignoreCase = true)) ->
                parts[2].toIntOrNull()?.takeIf { it > 0 }
            else -> null
        }
    }

    /**
     * Parses `(tmdbId, season, episode)` from keys such as `tv:456:s1:e3` or `series:456:s2:e10`.
     */
    fun parseEpisodeCoords(mediaKey: String): Triple<Int, Int, Int>? {
        val parts = mediaKey.trim().split(':')
        val tmdbId = parseSeriesTmdbId(mediaKey) ?: return null
        var season: Int? = null
        var episode: Int? = null
        parts.forEach { part ->
            if (part.startsWith("s", ignoreCase = true) && part.length > 1) {
                season = season ?: part.substring(1).toIntOrNull()
            } else if (part.startsWith("e", ignoreCase = true) && part.length > 1) {
                episode = episode ?: part.substring(1).toIntOrNull()
            }
        }
        val s = season?.takeIf { it > 0 } ?: return null
        val e = episode?.takeIf { it > 0 } ?: return null
        return Triple(tmdbId, s, e)
    }

    fun computeAiredEpisodeStats(
        detail: TmdbTvDetailDto,
        todayIsoDate: String,
    ): AiredEpisodeStats {
        val regularSeasons = detail.seasons.filter { it.seasonNumber > 0 }
        val lastAired = detail.lastEpisodeToAir?.takeIf { it.seasonNumber > 0 && it.episodeNumber > 0 }

        if (lastAired != null) {
            var total = 0
            var foundLastSeason = false
            for (season in regularSeasons) {
                val airDate = season.airDate?.trim()
                if (!airDate.isNullOrEmpty() && airDate > todayIsoDate) {
                    continue
                }
                when {
                    season.seasonNumber < lastAired.seasonNumber -> {
                        total += season.episodeCount.coerceAtLeast(0)
                    }
                    season.seasonNumber == lastAired.seasonNumber -> {
                        foundLastSeason = true
                        val count = if (season.episodeCount > 0) {
                            minOf(season.episodeCount, lastAired.episodeNumber)
                        } else {
                            lastAired.episodeNumber
                        }
                        total += count.coerceAtLeast(0)
                    }
                    else -> {
                        // Future season beyond last_episode_to_air; skip.
                    }
                }
            }
            if (!foundLastSeason) {
                total += lastAired.episodeNumber
            }
            return AiredEpisodeStats(
                totalAiredEpisodes = total.coerceAtLeast(0),
                latestSeasonNumber = lastAired.seasonNumber,
                latestEpisodeNumber = lastAired.episodeNumber,
            )
        }

        if (regularSeasons.isNotEmpty()) {
            var total = 0
            var latestSeason = 0
            var latestEpisode = 0
            for (season in regularSeasons) {
                val airDate = season.airDate?.trim()
                if (airDate.isNullOrEmpty() || airDate > todayIsoDate) {
                    continue
                }
                val epCount = season.episodeCount.coerceAtLeast(0)
                total += epCount
                if (season.seasonNumber > latestSeason) {
                    latestSeason = season.seasonNumber
                    latestEpisode = epCount
                }
            }
            return AiredEpisodeStats(
                totalAiredEpisodes = total.coerceAtLeast(0),
                latestSeasonNumber = latestSeason,
                latestEpisodeNumber = latestEpisode,
            )
        }

        return AiredEpisodeStats(
            totalAiredEpisodes = detail.numberOfEpisodes.coerceAtLeast(0),
            latestSeasonNumber = detail.numberOfSeasons.coerceAtLeast(0),
            latestEpisodeNumber = 0,
        )
    }
}

@Singleton
class WatchTrackingRepository internal constructor(
    private val watchedItemDao: WatchedItemDao,
    private val seriesEpisodeCacheDao: SeriesEpisodeCacheDao,
    private val vodFavoriteDao: VodFavoriteDao,
    private val watchProgressDao: WatchProgressDao,
    private val tmdbApiClient: TmdbApiClient,
    private val vaultRepository: VaultRepository,
    private val nowProvider: () -> Long,
    private val todayIsoDateProvider: () -> String,
    private val ioDispatcher: CoroutineDispatcher,
) {
    @Inject
    constructor(
        watchedItemDao: WatchedItemDao,
        seriesEpisodeCacheDao: SeriesEpisodeCacheDao,
        vodFavoriteDao: VodFavoriteDao,
        watchProgressDao: WatchProgressDao,
        tmdbApiClient: TmdbApiClient,
        vaultRepository: VaultRepository,
    ) : this(
        watchedItemDao = watchedItemDao,
        seriesEpisodeCacheDao = seriesEpisodeCacheDao,
        vodFavoriteDao = vodFavoriteDao,
        watchProgressDao = watchProgressDao,
        tmdbApiClient = tmdbApiClient,
        vaultRepository = vaultRepository,
        nowProvider = System::currentTimeMillis,
        todayIsoDateProvider = { LocalDate.now().toString() },
        ioDispatcher = Dispatchers.IO,
    )

    suspend fun markMovieWatched(tmdbId: Int) {
        if (tmdbId <= 0) return
        watchedItemDao.upsert(
            WatchedItemEntity(
                mediaKey = WatchTrackingKeys.movieKey(tmdbId),
                tmdbId = tmdbId,
                mediaType = "movie",
                watchedAtEpoch = nowProvider(),
            ),
        )
    }

    suspend fun unmarkMovieWatched(tmdbId: Int) {
        if (tmdbId <= 0) return
        watchedItemDao.deleteByMediaKey(WatchTrackingKeys.movieKey(tmdbId))
    }

    suspend fun toggleMovieWatched(tmdbId: Int): Boolean {
        if (tmdbId <= 0) return false
        val key = WatchTrackingKeys.movieKey(tmdbId)
        val existing = watchedItemDao.getByMediaKey(key)
        return if (existing != null) {
            watchedItemDao.deleteByMediaKey(key)
            false
        } else {
            markMovieWatched(tmdbId)
            true
        }
    }

    suspend fun toggleSeriesWatched(tmdbId: Int): Boolean {
        if (tmdbId <= 0) return false
        val key = WatchTrackingKeys.seriesKey(tmdbId)
        val existing = watchedItemDao.getByMediaKey(key)
        return if (existing != null) {
            watchedItemDao.deleteByMediaKey(key)
            false
        } else {
            watchedItemDao.upsert(
                WatchedItemEntity(
                    mediaKey = key,
                    tmdbId = tmdbId,
                    mediaType = "tv",
                    seasonNumber = null,
                    episodeNumber = null,
                    watchedAtEpoch = nowProvider(),
                ),
            )
            true
        }
    }

    suspend fun markEpisodeWatched(tmdbId: Int, season: Int, episode: Int) {
        if (tmdbId <= 0 || season <= 0 || episode <= 0) return
        watchedItemDao.upsert(
            WatchedItemEntity(
                mediaKey = WatchTrackingKeys.episodeKey(tmdbId, season, episode),
                tmdbId = tmdbId,
                mediaType = "tv",
                seasonNumber = season,
                episodeNumber = episode,
                watchedAtEpoch = nowProvider(),
            ),
        )
    }

    suspend fun unmarkEpisodeWatched(tmdbId: Int, season: Int, episode: Int) {
        if (tmdbId <= 0 || season <= 0 || episode <= 0) return
        watchedItemDao.deleteByMediaKey(WatchTrackingKeys.episodeKey(tmdbId, season, episode))
    }

    suspend fun toggleEpisodeWatched(tmdbId: Int, season: Int, episode: Int): Boolean {
        if (tmdbId <= 0 || season <= 0 || episode <= 0) return false
        val key = WatchTrackingKeys.episodeKey(tmdbId, season, episode)
        val existing = watchedItemDao.getByMediaKey(key)
        return if (existing != null) {
            watchedItemDao.deleteByMediaKey(key)
            false
        } else {
            markEpisodeWatched(tmdbId, season, episode)
            true
        }
    }

    suspend fun markSeasonWatched(tmdbId: Int, season: Int, episodeNumbers: List<Int>) {
        if (tmdbId <= 0 || season <= 0) return
        val now = nowProvider()
        val entities = episodeNumbers
            .filter { it > 0 }
            .distinct()
            .map { ep ->
                WatchedItemEntity(
                    mediaKey = WatchTrackingKeys.episodeKey(tmdbId, season, ep),
                    tmdbId = tmdbId,
                    mediaType = "tv",
                    seasonNumber = season,
                    episodeNumber = ep,
                    watchedAtEpoch = now,
                )
            }
        if (entities.isNotEmpty()) {
            watchedItemDao.upsertAll(entities)
        }
    }

    fun observeWatchedKeys(): Flow<Set<String>> =
        watchedItemDao.observeAllKeys().map { it.toSet() }

    fun observeWatchedEpisodeKeysForSeries(tmdbId: Int): Flow<Set<String>> =
        watchedItemDao.observeWatchedEpisodeKeysForSeries(tmdbId).map { it.toSet() }

    fun observeUnwatchedEpisodeCounts(): Flow<Map<Int, Int>> = combine(
        vodFavoriteDao.getAll(),
        watchProgressDao.getRecent(MAX_TRACKED_PROGRESS),
        seriesEpisodeCacheDao.observeAll(),
        watchedItemDao.observeAll(),
    ) { favorites, progressList, cachedRows, watchedRows ->
        val trackedIds = buildSet {
            favorites.forEach { fav ->
                if (fav.mediaType.equals("tv", ignoreCase = true) && fav.tmdbId > 0L) {
                    add(fav.tmdbId.toInt())
                }
            }
            progressList.forEach { prog ->
                if (!prog.isCompleted &&
                    (prog.mediaType.equals("tv", ignoreCase = true) || prog.mediaType.equals("series", ignoreCase = true))
                ) {
                    WatchTrackingKeys.parseSeriesTmdbId(prog.mediaKey)?.let { add(it) }
                }
            }
        }
        if (trackedIds.isEmpty()) return@combine emptyMap()

        val cacheById = cachedRows.associateBy { it.tmdbId }
        val watchedCountById = HashMap<Int, Int>()
        watchedRows.forEach { row ->
            if (row.mediaType.equals("tv", ignoreCase = true) &&
                (row.seasonNumber ?: 0) > 0 &&
                (row.episodeNumber ?: 0) > 0 &&
                row.tmdbId in trackedIds
            ) {
                watchedCountById[row.tmdbId] = (watchedCountById[row.tmdbId] ?: 0) + 1
            }
        }

        buildMap {
            trackedIds.forEach { id ->
                val cache = cacheById[id] ?: return@forEach
                val watchedCount = watchedCountById[id] ?: 0
                put(id, (cache.totalAiredEpisodes - watchedCount).coerceAtLeast(0))
            }
        }
    }

    suspend fun refreshSeriesEpisodeCounts(
        tmdbIds: Collection<Int>,
        force: Boolean = false,
    ) {
        val uniqueIds = tmdbIds.filter { it > 0 }.distinct()
        if (uniqueIds.isEmpty()) return
        val apiKey = runCatching { vaultRepository.currentSecrets().tmdbApiKey.trim() }.getOrDefault("")
        if (apiKey.isEmpty()) return

        withContext(ioDispatcher) {
            val now = nowProvider()
            val todayIso = todayIsoDateProvider()
            val existingById = seriesEpisodeCacheDao.getByTmdbIds(uniqueIds).associateBy { it.tmdbId }
            val staleIds = uniqueIds.filter { id ->
                if (force) return@filter true
                val existing = existingById[id] ?: return@filter true
                (now - existing.lastSyncedEpoch) >= CACHE_TTL_MS
            }
            if (staleIds.isEmpty()) return@withContext

            staleIds.chunked(BATCH_SIZE).forEach { batch ->
                val updated = supervisorScope {
                    batch.map { tmdbId ->
                        async {
                            try {
                                val detail = tmdbApiClient.getTvDetail(
                                    apiKeyOrToken = apiKey,
                                    tvId = tmdbId.toLong(),
                                    includeEnrichment = false,
                                )
                                val stats = WatchTrackingKeys.computeAiredEpisodeStats(detail, todayIso)
                                SeriesEpisodeCacheEntity(
                                    tmdbId = tmdbId,
                                    totalAiredEpisodes = stats.totalAiredEpisodes,
                                    latestSeasonNumber = stats.latestSeasonNumber,
                                    latestEpisodeNumber = stats.latestEpisodeNumber,
                                    lastSyncedEpoch = nowProvider(),
                                )
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: Throwable) {
                                null
                            }
                        }
                    }.awaitAll().filterNotNull()
                }
                if (updated.isNotEmpty()) {
                    seriesEpisodeCacheDao.upsertAll(updated)
                }
            }
        }
    }

    suspend fun recordCompletedPlayback(
        mediaKey: String,
        mediaType: String,
        tmdbId: Long? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
    ) {
        val normalizedType = mediaType.lowercase()
        val parsedEpisode = WatchTrackingKeys.parseEpisodeCoords(mediaKey)
        val resolvedTmdbId = tmdbId?.takeIf { it > 0L }?.toInt()
            ?: parsedEpisode?.first
            ?: WatchTrackingKeys.parseSeriesTmdbId(mediaKey)
            ?: WatchTrackingKeys.parseMovieTmdbId(mediaKey)

        if (resolvedTmdbId != null && resolvedTmdbId > 0) {
            if (normalizedType == "tv" || normalizedType == "series" || parsedEpisode != null) {
                val season = seasonNumber?.takeIf { it > 0 } ?: parsedEpisode?.second
                val episode = episodeNumber?.takeIf { it > 0 } ?: parsedEpisode?.third
                if (season != null && episode != null) {
                    markEpisodeWatched(resolvedTmdbId, season, episode)
                }
            } else {
                markMovieWatched(resolvedTmdbId)
            }
        }
        watchProgressDao.deleteByMediaKey(mediaKey)
    }

    companion object {
        const val CACHE_TTL_MS = 6L * 60L * 60L * 1_000L
        private const val BATCH_SIZE = 4
        private const val MAX_TRACKED_PROGRESS = 50
    }
}

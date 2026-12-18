package com.nextv.data.debrid

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class DebridCandidate(
    val label: String = "",
    val directUrl: String? = null,
    val magnetUri: String? = null,
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val unrestrictDirectUrl: Boolean = false,
    val addonName: String? = null,
)

data class ResolvedStream(
    val playbackUrl: String,
    val filename: String,
    val fileSizeBytes: Long = 0L,
    val mimeType: String? = null,
    val sourceCandidate: DebridCandidate,
    val skippedReasons: List<String> = emptyList(),
)

class RealDebridResolutionException(
    val skippedReasons: List<String>,
) : Exception(
    skippedReasons.lastOrNull() ?: "No playable Real-Debrid source found.",
)

/**
 * Resolves ordered playback candidates into direct Real-Debrid HTTPS stream URLs,
 * cleaning up rejected or uncached torrents and automatically failing over to the next candidate.
 */
@Singleton
class RealDebridResolver internal constructor(
    private val apiClient: RealDebridApiClient,
    private val pollDelayMillis: Long = DEFAULT_POLL_DELAY_MILLIS,
    private val maxPollAttempts: Int = DEFAULT_MAX_POLL_ATTEMPTS,
    private val delayFn: suspend (Long) -> Unit = { delay(it) },
) {
    @Inject
    constructor(apiClient: RealDebridApiClient) : this(
        apiClient = apiClient,
        pollDelayMillis = DEFAULT_POLL_DELAY_MILLIS,
        maxPollAttempts = DEFAULT_MAX_POLL_ATTEMPTS,
        delayFn = { delay(it) },
    )

    suspend fun resolveFirstPlayable(
        token: String,
        candidates: List<DebridCandidate>,
        instantOnly: Boolean = true,
    ): ResolvedStream {
        if (candidates.isEmpty()) {
            throw RealDebridResolutionException(listOf("No stream candidates provided."))
        }

        val skippedReasons = mutableListOf<String>()

        for (candidate in candidates) {
            val direct = candidate.directUrl?.trim()?.takeIf {
                it.startsWith("http://", ignoreCase = true) ||
                    it.startsWith("https://", ignoreCase = true)
            }
            if (direct != null) {
                if (!candidate.unrestrictDirectUrl) {
                    val fallbackName = candidate.label.ifBlank {
                        direct.substringBefore('?').substringAfterLast('/').ifBlank { "Stream" }
                    }
                    return ResolvedStream(
                        playbackUrl = direct,
                        filename = fallbackName,
                        sourceCandidate = candidate,
                        skippedReasons = skippedReasons.toList(),
                    )
                }
                val cleanToken = token.trim()
                val unrestricted = apiClient.unrestrictLink(cleanToken, direct)
                return ResolvedStream(
                    playbackUrl = unrestricted.download.ifBlank { direct },
                    filename = unrestricted.filename.ifBlank { candidate.label.ifBlank { "Stream" } },
                    fileSizeBytes = unrestricted.filesize,
                    mimeType = unrestricted.mimeType,
                    sourceCandidate = candidate,
                    skippedReasons = skippedReasons.toList(),
                )
            }

            val magnetUri = buildMagnetUri(candidate)
            if (magnetUri == null) {
                skippedReasons.add("${candidateLabel(candidate)}: Missing magnet or direct URL")
                continue
            }

            var addedTorrentId: String? = null
            try {
                val added = apiClient.addMagnet(token = token, magnetUri = magnetUri)
                addedTorrentId = added.id

                var info = apiClient.getTorrentInfo(
                    token = token,
                    torrentId = added.id,
                    bypassCache = true,
                )

                val needsFileSelection = info.status != STATUS_DOWNLOADED && info.files.isNotEmpty()
                val targetFile = selectTargetFile(
                    files = info.files,
                    preferredFileIdx = candidate.fileIdx,
                    season = candidate.season,
                    episode = candidate.episode,
                )
                if (needsFileSelection && targetFile != null) {
                    apiClient.selectFiles(
                        token = token,
                        torrentId = added.id,
                        fileIds = listOf(targetFile.id),
                    )
                    info = awaitTorrentReadiness(
                        token = token,
                        torrentId = added.id,
                        instantOnly = instantOnly,
                    )
                } else if (info.status != STATUS_DOWNLOADED) {
                    info = awaitTorrentReadiness(
                        token = token,
                        torrentId = added.id,
                        instantOnly = instantOnly,
                    )
                }

                if (info.status == STATUS_DOWNLOADED && info.links.isNotEmpty()) {
                    val unrestricted = apiClient.unrestrictLink(
                        token = token,
                        link = info.links.first(),
                    )
                    val playbackUrl = unrestricted.download.trim()
                    if (playbackUrl.isNotEmpty()) {
                        return ResolvedStream(
                            playbackUrl = playbackUrl,
                            filename = unrestricted.filename.ifBlank {
                                targetFile?.path?.substringAfterLast('/')
                                    ?: info.filename.ifBlank { candidateLabel(candidate) }
                            },
                            fileSizeBytes = if (unrestricted.filesize > 0L) {
                                unrestricted.filesize
                            } else {
                                targetFile?.bytes ?: info.bytes
                            },
                            mimeType = unrestricted.mimeType,
                            sourceCandidate = candidate,
                            skippedReasons = skippedReasons.toList(),
                        )
                    }
                }

                safeDeleteTorrent(token, added.id)
                skippedReasons.add(
                    "${candidateLabel(candidate)}: Torrent not cached or unavailable (status=${info.status})",
                )
            } catch (ce: CancellationException) {
                addedTorrentId?.let { id ->
                    withContext(NonCancellable) { safeDeleteTorrent(token, id) }
                }
                throw ce
            } catch (auth: RealDebridError.Unauthorized) {
                addedTorrentId?.let { id -> safeDeleteTorrent(token, id) }
                throw auth
            } catch (rate: RealDebridError.RateLimited) {
                addedTorrentId?.let { id -> safeDeleteTorrent(token, id) }
                throw rate
            } catch (error: RealDebridError) {
                addedTorrentId?.let { id -> safeDeleteTorrent(token, id) }
                skippedReasons.add("${candidateLabel(candidate)}: ${error.message ?: "Rejected"}")
            }
        }

        throw RealDebridResolutionException(skippedReasons.toList())
    }

    internal fun selectTargetFile(
        files: List<RealDebridTorrentFileDto>,
        preferredFileIdx: Int?,
        season: Int?,
        episode: Int?,
    ): RealDebridTorrentFileDto? {
        if (files.isEmpty()) return null

        if (preferredFileIdx != null) {
            val byIndex = files.getOrNull(preferredFileIdx)?.takeIf { isVideoFile(it.path) }
            if (byIndex != null) return byIndex

            val byId = files.firstOrNull { it.id == preferredFileIdx && isVideoFile(it.path) }
            if (byId != null) return byId
        }

        val videoFiles = files.filter { isVideoFile(it.path) }
        val nonSampleVideos = videoFiles.filterNot { isSampleFile(it.path) }
        val pool = nonSampleVideos.ifEmpty { videoFiles }

        if (season != null && episode != null && pool.isNotEmpty()) {
            val episodeRegex = Regex(
                "\\b(?:s0?${season}[ ._-]?e0?${episode}|${season}x0?${episode})(?!\\d)",
                RegexOption.IGNORE_CASE,
            )
            val episodeMatch = pool
                .filter { episodeRegex.containsMatchIn(it.path.substringAfterLast('/')) }
                .maxByOrNull { it.bytes }
            if (episodeMatch != null) return episodeMatch
        }

        return pool.maxByOrNull { it.bytes } ?: files.maxByOrNull { it.bytes }
    }

    private suspend fun awaitTorrentReadiness(
        token: String,
        torrentId: String,
        instantOnly: Boolean,
    ): RealDebridTorrentInfoDto {
        var latest = apiClient.getTorrentInfo(
            token = token,
            torrentId = torrentId,
            bypassCache = true,
        )
        if (latest.status == STATUS_DOWNLOADED && latest.links.isNotEmpty()) {
            return latest
        }
        if (latest.status in TERMINAL_FAILURE_STATUSES) {
            return latest
        }

        val attempts = if (instantOnly) maxPollAttempts.coerceAtLeast(0) else maxPollAttempts.coerceAtLeast(1)
        repeat(attempts) {
            delayFn(pollDelayMillis)
            latest = apiClient.getTorrentInfo(
                token = token,
                torrentId = torrentId,
                bypassCache = true,
            )
            if ((latest.status == STATUS_DOWNLOADED && latest.links.isNotEmpty()) ||
                latest.status in TERMINAL_FAILURE_STATUSES
            ) {
                return latest
            }
        }
        return latest
    }

    private suspend fun safeDeleteTorrent(
        token: String,
        torrentId: String,
    ) {
        runCatching {
            apiClient.deleteTorrent(token = token, torrentId = torrentId)
        }
    }

    private fun buildMagnetUri(candidate: DebridCandidate): String? {
        val rawMagnet = candidate.magnetUri?.trim()?.takeIf { it.isNotEmpty() }
        if (rawMagnet != null) return rawMagnet

        val hash = candidate.infoHash?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return "magnet:?xt=urn:btih:$hash"
    }

    private fun isVideoFile(path: String): Boolean {
        val ext = path.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        return ext in VIDEO_EXTENSIONS
    }

    private fun isSampleFile(path: String): Boolean =
        SAMPLE_REGEX.containsMatchIn(path.substringAfterLast('/'))

    private fun candidateLabel(candidate: DebridCandidate): String =
        candidate.label.ifBlank { candidate.addonName ?: "Candidate" }

    companion object {
        private const val DEFAULT_POLL_DELAY_MILLIS = 1_000L
        private const val DEFAULT_MAX_POLL_ATTEMPTS = 2
        private const val STATUS_DOWNLOADED = "downloaded"
        private val TERMINAL_FAILURE_STATUSES = setOf("magnet_error", "error", "virus", "dead")
        private val VIDEO_EXTENSIONS = setOf("mkv", "mp4", "avi", "mov", "webm", "m4v", "ts")
        private val SAMPLE_REGEX = Regex("\\b(sample|trailer|featurette|extras|bonus)\\b", RegexOption.IGNORE_CASE)
    }
}

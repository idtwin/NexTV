package com.nextv.data.addons

import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.SmartQualityPref

data class SmartStreamEntry(
    val id: String,
    val addonId: String,
    val addonName: String,
    val addonSortOrder: Int,
    val stream: StremioStream,
)

data class RankedSmartStream(
    val entry: SmartStreamEntry,
    val score: Int,
    val parsedSizeGb: Double?,
    val isCamRip: Boolean,
    val isInstantOrDirect: Boolean,
)

/**
 * Pure, deterministic stream ranker for Smart 1-Click Play and Auto-Play Next.
 * Filters CAM/TS rips and oversized files (with safe fallbacks so playback never fails
 * solely due to overly strict filters), then scores by direct/cached availability,
 * target quality/HDR, modern audio/video codecs, and add-on priority.
 */
object SmartStreamSelector {

    private const val BYTES_PER_GIB = 1_073_741_824.0

    private val RegexTrailingExtension = Regex(
        "\\.(mkv|mp4|avi|mov|wmv|flv|webm|m4v|m3u8|ts|mpg|mpeg)(?=\\s|$|[^a-zA-Z0-9])",
        RegexOption.IGNORE_CASE,
    )
    private val RegexCamRip = Regex(
        "\\b(hdcam|hd-cam|camrip|cam|hdts|hd-ts|telesync|telecine|ts|tc|dvdscr|bdscr|scr|screener|workprint)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val RegexFileSize = Regex(
        "(\\d+(?:[.,]\\d+)?)\\s*(tib|tb|gib|gb|mib|mb)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val RegexCachedIndicator = Regex(
        "(⚡|\\[\\s*(rd|ad|pm|tb|dl|oc)\\+\\s*\\]|\\(\\s*(rd|ad|pm|tb|dl|oc)\\+\\s*\\)|\\b(rd|ad|pm|tb)\\+|\\bcached\\b|\\binstant\\b)",
        RegexOption.IGNORE_CASE,
    )
    private val RegexUncachedIndicator = Regex(
        "(⏳|\\buncached\\b|\\bdownload\\s*to\\s*debrid\\b)",
        RegexOption.IGNORE_CASE,
    )

    private val Regex4K = Regex("\\b(2160p|4k|uhd)\\b", RegexOption.IGNORE_CASE)
    private val Regex1080 = Regex("\\b1080p\\b", RegexOption.IGNORE_CASE)
    private val Regex720 = Regex("\\b720p\\b", RegexOption.IGNORE_CASE)
    private val Regex480 = Regex("\\b(480p|sd)\\b", RegexOption.IGNORE_CASE)

    private val RegexDv = Regex("\\b(dolby\\s*vision|dovi|dv)\\b", RegexOption.IGNORE_CASE)
    private val RegexHdr10Plus = Regex("\\bhdr10\\+", RegexOption.IGNORE_CASE)
    private val RegexHdr = Regex("\\bhdr(?:10)?\\b", RegexOption.IGNORE_CASE)

    private val RegexAtmos = Regex("\\batmos\\b", RegexOption.IGNORE_CASE)
    private val RegexTrueHd = Regex("\\btruehd\\b", RegexOption.IGNORE_CASE)
    private val RegexDtsHd = Regex("\\b(dts[- ]?hd|dts:?x)\\b", RegexOption.IGNORE_CASE)
    private val RegexDdPlus = Regex("\\b(dd\\+|ddp|eac3|e-ac-3)\\b", RegexOption.IGNORE_CASE)
    private val RegexAc3 = Regex("\\b(ac3|dd5\\.?1)\\b", RegexOption.IGNORE_CASE)

    private val RegexHevc = Regex("\\b(hevc|h\\.?265|x265)\\b", RegexOption.IGNORE_CASE)
    private val RegexAv1 = Regex("\\bav1\\b", RegexOption.IGNORE_CASE)
    private val RegexH264 = Regex("\\b(h\\.?264|x264|avc)\\b", RegexOption.IGNORE_CASE)

    fun rank(
        entries: List<SmartStreamEntry>,
        prefs: PlaybackPrefs = PlaybackPrefs(),
    ): List<RankedSmartStream> {
        val playable = entries.mapIndexedNotNull { index, entry ->
            val hasDirect = !entry.stream.url.isNullOrBlank()
            val hasHash = !entry.stream.infoHash.isNullOrBlank()
            if (!hasDirect && !hasHash) return@mapIndexedNotNull null
            IndexedCandidate(
                originalIndex = index,
                entry = entry,
                parsedSizeGb = parseFileSizeGb(entry.stream),
                isCamRip = isCamRip(entry.stream),
            )
        }
        if (playable.isEmpty()) return emptyList()

        // 1. CAM/TS exclusion (fall back safely if every stream is a CAM rip)
        val afterCam = if (prefs.excludeCamRips) {
            val clean = playable.filterNot { it.isCamRip }
            clean.ifEmpty { playable }
        } else {
            playable
        }

        // 2. Max file size cap (fall back to smallest available if all exceed cap)
        val maxGb = prefs.maxFileSizeGb.toDouble()
        val fellBackFromSizeCap: Boolean
        val afterSize = if (maxGb > 0.0) {
            val withinCap = afterCam.filter { it.parsedSizeGb == null || it.parsedSizeGb <= maxGb }
            if (withinCap.isNotEmpty()) {
                fellBackFromSizeCap = false
                withinCap
            } else {
                fellBackFromSizeCap = true
                afterCam
            }
        } else {
            fellBackFromSizeCap = false
            afterCam
        }

        // 3. Score deterministically
        val scored = afterSize.map { candidate ->
            val scoreResult = computeScore(candidate.entry, prefs.preferredQuality)
            candidate to scoreResult
        }

        val sorted = if (fellBackFromSizeCap) {
            scored.sortedWith(
                compareBy<Pair<IndexedCandidate, ScoreResult>>(
                    { it.first.parsedSizeGb ?: Double.MAX_VALUE },
                )
                    .thenByDescending { it.second.score }
                    .thenBy { it.first.entry.addonSortOrder }
                    .thenBy { it.first.originalIndex },
            )
        } else {
            scored.sortedWith(
                compareByDescending<Pair<IndexedCandidate, ScoreResult>> { it.second.score }
                    .thenBy { it.first.entry.addonSortOrder }
                    .thenBy { it.first.originalIndex },
            )
        }

        return sorted.map { (candidate, result) ->
            RankedSmartStream(
                entry = candidate.entry,
                score = result.score,
                parsedSizeGb = candidate.parsedSizeGb,
                isCamRip = candidate.isCamRip,
                isInstantOrDirect = result.isInstantOrDirect,
            )
        }
    }

    fun isCamRip(stream: StremioStream): Boolean {
        val raw = combinedStreamText(stream)
        if (raw.isBlank()) return false
        val stripped = RegexTrailingExtension.replace(raw, " ")
        return RegexCamRip.containsMatchIn(stripped)
    }

    fun parseFileSizeGb(stream: StremioStream): Double? {
        val bytes = stream.videoSizeBytes
        if (bytes != null && bytes > 0L) {
            return bytes.toDouble() / BYTES_PER_GIB
        }
        val text = combinedStreamText(stream)
        if (text.isBlank()) return null
        val match = RegexFileSize.find(text) ?: return null
        val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        if (value <= 0.0) return null
        return when (match.groupValues[2].lowercase()) {
            "tb", "tib" -> value * 1024.0
            "gb", "gib" -> value
            "mb", "mib" -> value / 1024.0
            else -> null
        }
    }

    private fun computeScore(
        entry: SmartStreamEntry,
        preferredQuality: SmartQualityPref,
    ): ScoreResult {
        val stream = entry.stream
        val text = combinedStreamText(stream)
        var score = 0

        val trimmedUrl = stream.url?.trim().orEmpty()
        val isDirectHttp = trimmedUrl.startsWith("https://", ignoreCase = true) ||
            trimmedUrl.startsWith("http://", ignoreCase = true)
        val hasCachedSignal = RegexCachedIndicator.containsMatchIn(text)
        val hasUncachedSignal = RegexUncachedIndicator.containsMatchIn(text) && !hasCachedSignal

        val isInstantOrDirect = isDirectHttp || hasCachedSignal
        when {
            isDirectHttp -> score += 10_000
            hasCachedSignal -> score += 9_000
            hasUncachedSignal -> score -= 2_000
        }

        // Resolution + HDR/DV matching preferred quality
        val is4K = Regex4K.containsMatchIn(text)
        val is1080 = !is4K && Regex1080.containsMatchIn(text)
        val is720 = !is4K && !is1080 && Regex720.containsMatchIn(text)
        val is480 = !is4K && !is1080 && !is720 && Regex480.containsMatchIn(text)

        val hasDv = RegexDv.containsMatchIn(text)
        val hasHdr10Plus = RegexHdr10Plus.containsMatchIn(text)
        val hasHdr = RegexHdr.containsMatchIn(text)

        when (preferredQuality) {
            SmartQualityPref.UHD_4K_HDR -> {
                score += when {
                    is4K -> 4_000
                    is1080 -> 2_500
                    is720 -> 1_200
                    is480 -> 400
                    else -> 600
                }
                if (is4K) {
                    if (hasDv) score += 500
                    if (hasHdr10Plus) score += 350 else if (hasHdr) score += 250
                } else if (is1080 && (hasDv || hasHdr10Plus || hasHdr)) {
                    score += 150
                }
            }

            SmartQualityPref.FHD_1080P -> {
                score += when {
                    is1080 -> 4_000
                    is720 -> 2_200
                    is4K -> 1_800
                    is480 -> 600
                    else -> 800
                }
                if (is1080 && (hasDv || hasHdr10Plus || hasHdr)) {
                    score += 200
                }
            }
        }

        // Audio / codec signals
        when {
            RegexAtmos.containsMatchIn(text) -> score += 350
            RegexTrueHd.containsMatchIn(text) -> score += 280
            RegexDtsHd.containsMatchIn(text) -> score += 240
            RegexDdPlus.containsMatchIn(text) -> score += 200
            RegexAc3.containsMatchIn(text) -> score += 100
        }
        when {
            RegexHevc.containsMatchIn(text) -> score += 180
            RegexAv1.containsMatchIn(text) -> score += 160
            RegexH264.containsMatchIn(text) -> score += 80
        }

        // Add-on priority tiebreaker (lower sortOrder = higher priority)
        score += (50 - entry.addonSortOrder.coerceIn(0, 50)) * 5

        return ScoreResult(score = score, isInstantOrDirect = isInstantOrDirect)
    }

    private fun combinedStreamText(stream: StremioStream): String =
        listOf(stream.name, stream.title, stream.description, stream.filename.orEmpty())
            .filter { it.isNotBlank() }
            .joinToString(" ")

    private data class IndexedCandidate(
        val originalIndex: Int,
        val entry: SmartStreamEntry,
        val parsedSizeGb: Double?,
        val isCamRip: Boolean,
    )

    private data class ScoreResult(
        val score: Int,
        val isInstantOrDirect: Boolean,
    )
}

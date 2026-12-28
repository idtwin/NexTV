package com.nextv.data.addons

import com.nextv.data.debrid.DebridCandidate
import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
data class StremioCatalogExtra(
    val name: String,
    val isRequired: Boolean = false,
    val options: List<String> = emptyList(),
)

@Serializable
data class StremioCatalogDescriptor(
    val type: String,
    val id: String,
    val name: String? = null,
    val extra: List<StremioCatalogExtra> = emptyList(),
)

data class StremioManifest(
    val id: String,
    val name: String,
    val version: String,
    val description: String? = null,
    val resources: List<String> = emptyList(),
    val types: List<String> = emptyList(),
    val catalogs: List<StremioCatalogDescriptor> = emptyList(),
    val idPrefixes: List<String> = emptyList(),
)

data class StremioMetaPreview(
    val id: String,
    val type: String,
    val name: String,
    val poster: String? = null,
    val background: String? = null,
    val description: String? = null,
    val releaseInfo: String? = null,
    val imdbRating: String? = null,
)

data class StremioVideoItem(
    val id: String,
    val title: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    val released: String? = null,
    val overview: String? = null,
    val thumbnail: String? = null,
)

data class StremioMetaDetail(
    val id: String,
    val type: String,
    val name: String,
    val poster: String? = null,
    val background: String? = null,
    val description: String? = null,
    val releaseInfo: String? = null,
    val imdbRating: String? = null,
    val genres: List<String> = emptyList(),
    val videos: List<StremioVideoItem> = emptyList(),
    val logo: String? = null,
    val runtime: String? = null,
    val trailerKeys: List<String> = emptyList(),
)

data class StremioStream(
    val name: String = "",
    val title: String = "",
    val description: String = "",
    val url: String? = null,
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val bingeGroup: String? = null,
    val filename: String? = null,
    val videoSizeBytes: Long? = null,
    val badges: List<String> = emptyList(),
) {
    fun toDebridCandidate(
        season: Int? = null,
        episode: Int? = null,
        addonName: String? = null,
    ): DebridCandidate {
        val cleanLabel = listOf(name, title, description)
            .firstOrNull { it.isNotBlank() }
            ?.lineSequence()
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        val trimmedUrl = url?.trim()?.takeIf { it.isNotEmpty() }
        val directHttp = trimmedUrl?.takeIf {
            it.startsWith("http://", ignoreCase = true) ||
                it.startsWith("https://", ignoreCase = true)
        }
        val magnet = trimmedUrl?.takeIf { it.startsWith("magnet:", ignoreCase = true) }

        return DebridCandidate(
            label = cleanLabel,
            directUrl = directHttp,
            magnetUri = magnet,
            infoHash = infoHash?.trim()?.takeIf { it.isNotEmpty() },
            fileIdx = fileIdx,
            season = season,
            episode = episode,
            unrestrictDirectUrl = false,
            addonName = addonName,
        )
    }
}

data class StremioSubtitle(
    val id: String = "",
    val url: String,
    val lang: String = "",
    val addonId: String = "",
    val addonName: String = "",
)

/**
 * Pure validation, language display formatting, and English-first ordering helpers
 * for external subtitles returned by BYO Stremio add-ons.
 */
object StremioSubtitleUtils {
    private val ISO_3_TO_DISPLAY = mapOf(
        "eng" to "English",
        "spa" to "Spanish",
        "fre" to "French",
        "fra" to "French",
        "ger" to "German",
        "deu" to "German",
        "ita" to "Italian",
        "por" to "Portuguese",
        "pob" to "Portuguese (Brazil)",
        "dut" to "Dutch",
        "nld" to "Dutch",
        "pol" to "Polish",
        "rus" to "Russian",
        "ukr" to "Ukrainian",
        "tur" to "Turkish",
        "ara" to "Arabic",
        "heb" to "Hebrew",
        "hin" to "Hindi",
        "jpn" to "Japanese",
        "kor" to "Korean",
        "zho" to "Chinese",
        "chi" to "Chinese",
        "vie" to "Vietnamese",
        "tha" to "Thai",
        "ind" to "Indonesian",
        "msa" to "Malay",
        "swe" to "Swedish",
        "nor" to "Norwegian",
        "dan" to "Danish",
        "fin" to "Finnish",
        "ces" to "Czech",
        "cze" to "Czech",
        "hun" to "Hungarian",
        "ron" to "Romanian",
        "rum" to "Romanian",
        "ell" to "Greek",
        "gre" to "Greek",
    )

    fun isValidSubtitleUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) return false
        val schemeEnd = when {
            trimmed.startsWith("https://", ignoreCase = true) -> 8
            trimmed.startsWith("http://", ignoreCase = true) -> 7
            else -> return false
        }
        val afterScheme = trimmed.substring(schemeEnd)
        val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val host = authority.substringBefore(':').trim()
        return host.isNotEmpty() &&
            !host.startsWith('.') &&
            (host.contains('.') || host.equals("localhost", ignoreCase = true))
    }

    fun isEnglishLanguage(rawLang: String): Boolean {
        val normalized = rawLang.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return false
        return normalized == "en" ||
            normalized == "eng" ||
            normalized == "english" ||
            normalized.startsWith("en-") ||
            normalized.startsWith("en_")
    }

    fun displayLanguageName(rawLang: String): String {
        val clean = rawLang.trim()
        if (clean.isEmpty()) return "Unknown"
        val lower = clean.lowercase(Locale.ROOT)
        ISO_3_TO_DISPLAY[lower]?.let { return it }
        if (lower == "en" || lower.startsWith("en-") || lower.startsWith("en_")) {
            val tag = clean.replace('_', '-')
            val locale = Locale.forLanguageTag(tag)
            val display = locale.displayName.takeIf { it.isNotBlank() && !it.equals(tag, ignoreCase = true) }
            return if (display != null && tag.contains('-')) display else "English"
        }
        val tag = clean.replace('_', '-')
        val locale = Locale.forLanguageTag(tag)
        val display = locale.displayLanguage
            .takeIf { it.isNotBlank() && !it.equals(clean, ignoreCase = true) && !it.equals(tag, ignoreCase = true) }
        return display?.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
        } ?: clean.uppercase(Locale.ROOT)
    }

    fun filterAndPrioritize(subtitles: List<StremioSubtitle>): List<StremioSubtitle> =
        subtitles
            .filter { isValidSubtitleUrl(it.url) }
            .distinctBy { it.url.trim() }
            .sortedWith(
                compareBy<StremioSubtitle>(
                    { if (isEnglishLanguage(it.lang)) 0 else 1 },
                    { displayLanguageName(it.lang).lowercase(Locale.ROOT) },
                    { it.addonName.lowercase(Locale.ROOT) },
                    { it.id.lowercase(Locale.ROOT) },
                ),
            )
}

/**
 * Extracts honest technical badges from add-on stream labels without fabricating cache status.
 */
object StreamBadgeExtractor {
    private val Regex4K = Regex("\\b(2160p|4k|uhd)\\b", RegexOption.IGNORE_CASE)
    private val Regex1080 = Regex("\\b1080p\\b", RegexOption.IGNORE_CASE)
    private val Regex720 = Regex("\\b720p\\b", RegexOption.IGNORE_CASE)
    private val RegexDv = Regex("\\b(dolby\\s*vision|dovi|dv)\\b", RegexOption.IGNORE_CASE)
    private val RegexHdr10Plus = Regex("\\bhdr10\\+", RegexOption.IGNORE_CASE)
    private val RegexHdr = Regex("\\bhdr(?:10)?\\b", RegexOption.IGNORE_CASE)
    private val RegexHevc = Regex("\\b(hevc|h\\.?265|x265)\\b", RegexOption.IGNORE_CASE)
    private val RegexAv1 = Regex("\\bav1\\b", RegexOption.IGNORE_CASE)
    private val RegexH264 = Regex("\\b(h\\.?264|x264|avc)\\b", RegexOption.IGNORE_CASE)
    private val RegexAtmos = Regex("\\batmos\\b", RegexOption.IGNORE_CASE)
    private val RegexTrueHd = Regex("\\btruehd\\b", RegexOption.IGNORE_CASE)
    private val RegexDtsHd = Regex("\\bdts[- ]?hd\\b", RegexOption.IGNORE_CASE)
    private val RegexDdPlus = Regex("\\b(dd\\+|eac3|e-ac-3|ddp)\\b", RegexOption.IGNORE_CASE)

    fun extract(rawText: String): List<String> {
        if (rawText.isBlank()) return emptyList()
        val badges = mutableListOf<String>()

        when {
            Regex4K.containsMatchIn(rawText) -> badges.add("4K")
            Regex1080.containsMatchIn(rawText) -> badges.add("1080p")
            Regex720.containsMatchIn(rawText) -> badges.add("720p")
        }

        if (RegexDv.containsMatchIn(rawText)) badges.add("DV")
        when {
            RegexHdr10Plus.containsMatchIn(rawText) -> badges.add("HDR10+")
            RegexHdr.containsMatchIn(rawText) -> badges.add("HDR")
        }

        when {
            RegexHevc.containsMatchIn(rawText) -> badges.add("HEVC")
            RegexAv1.containsMatchIn(rawText) -> badges.add("AV1")
            RegexH264.containsMatchIn(rawText) -> badges.add("H.264")
        }

        when {
            RegexAtmos.containsMatchIn(rawText) -> badges.add("Atmos")
            RegexTrueHd.containsMatchIn(rawText) -> badges.add("TrueHD")
            RegexDtsHd.containsMatchIn(rawText) -> badges.add("DTS-HD")
            RegexDdPlus.containsMatchIn(rawText) -> badges.add("DD+")
        }

        return badges.distinct()
    }
}

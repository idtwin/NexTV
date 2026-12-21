package com.nextv.data.addons

import com.nextv.data.debrid.DebridCandidate
import kotlinx.serialization.Serializable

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
)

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

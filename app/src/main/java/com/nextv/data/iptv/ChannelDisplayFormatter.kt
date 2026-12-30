package com.nextv.data.iptv

/**
 * Display-only formatted representation of a Live TV channel name and extracted quality/codec badges.
 * Never persisted back into Room or used to alter EPG matching identifiers.
 */
data class FormattedChannelDisplay(
    val displayName: String,
    val qualityBadges: List<String>,
)

/**
 * Pure, deterministic display-only channel name cleaner and quality badge extractor.
 *
 * Strips noisy provider prefixes/wrappers (`US |`, `UK:`, `USA -`, `VIP |`, `RAW |`, `[HD]`, `(FHD)`)
 * while safeguarding real channel titles (never returns blank — falls back to the raw trimmed name).
 * Also exposes [normalizedCoreName] for matching backup/alternate feeds across quality/tier variants.
 */
object ChannelDisplayFormatter {

    private val KNOWN_PREFIX_TOKENS: Set<String> = setOf(
        // Countries / regions / languages
        "US", "USA", "UK", "GB", "CA", "CAN", "AU", "AUS", "NZ", "IE",
        "DE", "GER", "FR", "FRA", "ES", "ESP", "IT", "ITA", "PT", "POR",
        "NL", "BE", "CH", "AT", "SE", "NO", "DK", "FI", "PL", "TR", "GR",
        "RU", "UA", "BR", "MX", "AR", "CO", "CL", "LATAM", "IN", "IND",
        "PK", "AE", "SA", "ARAB", "ARABIC", "JP", "KR", "CN", "HK", "TW",
        "SG", "MY", "PH", "ID", "TH", "VN", "ZA", "EN", "ENG", "EU", "EUR",
        "INT", "INTL", "WORLD", "NA", "AF", "AS",
        // Tier / quality / codec / backup tags
        "VIP", "RAW", "PRO", "PLUS", "PREM", "PREMIUM", "MAIN",
        "4K", "UHD", "2160P", "FHD", "FULLHD", "1080P", "HD", "720P", "SD",
        "HEVC", "H265", "H.265", "X265", "50FPS", "60FPS",
        "BACKUP", "BK", "ALT", "MULTI", "SUB",
    )

    private val LEADING_BRACKET_REGEX = Regex("^\\s*[\\[(|]([^\\])|]{1,20})[\\])|]\\s*")
    private val LEADING_PIPE_PREFIX_REGEX = Regex("^\\s*([^|]{1,18})\\|\\s*")
    private val LEADING_COLON_OR_DASH_PREFIX_REGEX = Regex("^\\s*([^:–—-]{1,22}?)\\s*(?::|–|—|-)\\s+")

    private val QUALITY_4K_REGEX = Regex("(?<![A-Za-z0-9])(?:4K|UHD|2160P)(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
    private val QUALITY_FHD_REGEX = Regex("(?<![A-Za-z0-9])(?:FHD|FULL[\\s._-]*HD|1080P)(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
    private val QUALITY_HD_REGEX = Regex("(?<![A-Za-z0-9])(?:HD|720P)(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
    private val CODEC_HEVC_REGEX = Regex("(?<![A-Za-z0-9])(?:HEVC|H\\.?265|X265)(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)

    // Remove quality/codec/fps/tier wrappers and standalone tags from the display name.
    private val WRAPPED_QUALITY_TAG_REGEX = Regex(
        "\\s*[\\[(]\\s*(?:4K|UHD|2160P|FULL[\\s._-]*HD|FHD|1080P|HD|720P|HEVC|H\\.?265|X265|60\\s*FPS|50\\s*FPS|RAW|VIP)(?:[\\s/+._-]+(?:4K|UHD|2160P|FULL[\\s._-]*HD|FHD|1080P|HD|720P|HEVC|H\\.?265|X265|60\\s*FPS|50\\s*FPS|RAW|VIP))*\\s*[\\])]\\s*",
        RegexOption.IGNORE_CASE,
    )
    private val STANDALONE_QUALITY_TAG_REGEX = Regex(
        "(?<![A-Za-z0-9])(?:4K|UHD|2160P|FULL[\\s._-]*HD|FHD|1080P|HD|720P|HEVC|H\\.?265|X265|60\\s*FPS|50\\s*FPS)(?![A-Za-z0-9])",
        RegexOption.IGNORE_CASE,
    )

    private val EMPTY_WRAPPERS_REGEX = Regex("\\(\\s*\\)|\\[\\s*\\]|\\|\\s*\\|")
    private val EDGE_SEPARATORS_REGEX = Regex("^[\\s|:–—\\-/•·.,]+|[\\s|:–—\\-/•·.,]+$")
    private val MULTI_SPACE_REGEX = Regex("\\s{2,}")

    private val CORE_LEADING_NUMBER_REGEX = Regex("^\\s*\\d{1,5}\\s*(?:[.:\\-–—|]+\\s*|\\s+)")
    private val CORE_NOISE_WRAPPERS_REGEX = Regex("\\s*[\\[(]\\s*\\d{1,3}\\s*[\\])]\\s*|\\s*#\\d+\\b")
    private val CORE_NOISE_TOKENS_REGEX = Regex(
        "(?<![A-Za-z0-9])(?:BACKUP|BK\\d*|ALT\\d*|MIRROR|SERVER|SRV\\d*|FEED|STREAM|RAW|VIP|SD)(?![A-Za-z0-9])",
        RegexOption.IGNORE_CASE,
    )
    private val NON_ALNUM_SEP_REGEX = Regex("[^a-z0-9]+")

    fun format(rawName: String): FormattedChannelDisplay {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) {
            return FormattedChannelDisplay(displayName = "", qualityBadges = emptyList())
        }

        val badges = extractQualityBadges(trimmed)

        var working = trimmed
        // Iteratively strip leading provider/country/tier wrappers & prefixes.
        repeat(6) {
            val previous = working
            working = stripSingleLeadingNoise(working)
            if (working == previous) return@repeat
        }

        // Remove wrapped quality/codec/fps/tier tags like [HD], (FHD), (HEVC), [RAW].
        working = WRAPPED_QUALITY_TAG_REGEX.replace(working, " ")
        // Remove standalone duplicate quality/codec/fps tags (e.g., "ESPN FHD", "Sky Sports 4K UHD").
        working = STANDALONE_QUALITY_TAG_REGEX.replace(working, " ")
        // Clean up empty brackets and dangling edge separators.
        working = EMPTY_WRAPPERS_REGEX.replace(working, " ")
        working = MULTI_SPACE_REGEX.replace(working, " ").trim()
        working = EDGE_SEPARATORS_REGEX.replace(working, "").trim()
        // If stripping revealed another leading noise wrapper (e.g. "US | [VIP] HBO" -> "HBO"), run once more.
        if (working.isNotEmpty()) {
            working = stripSingleLeadingNoise(working)
            working = EDGE_SEPARATORS_REGEX.replace(working, "").trim()
            working = MULTI_SPACE_REGEX.replace(working, " ").trim()
        }

        val finalName = if (working.isBlank()) trimmed else working
        return FormattedChannelDisplay(
            displayName = finalName,
            qualityBadges = badges,
        )
    }

    /**
     * Produces a normalized core channel identifier stripping country, VIP, quality,
     * backup, and channel-number noise for matching backup/alternate feeds.
     */
    fun normalizedCoreName(rawName: String): String {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return ""
        var core = format(trimmed).displayName
        core = CORE_LEADING_NUMBER_REGEX.replace(core, "")
        core = CORE_NOISE_WRAPPERS_REGEX.replace(core, " ")
        core = CORE_NOISE_TOKENS_REGEX.replace(core, " ")
        core = NON_ALNUM_SEP_REGEX.replace(core.lowercase(), " ").trim()
        if (core.isEmpty()) {
            core = NON_ALNUM_SEP_REGEX.replace(trimmed.lowercase(), " ").trim()
        }
        return core
    }

    private fun extractQualityBadges(raw: String): List<String> = buildList {
        // Pick the highest recognized resolution tier so e.g. "FHD" or "UHD" never emit a duplicate "HD".
        when {
            QUALITY_4K_REGEX.containsMatchIn(raw) -> add("4K")
            QUALITY_FHD_REGEX.containsMatchIn(raw) -> add("FHD")
            QUALITY_HD_REGEX.containsMatchIn(raw) -> add("HD")
        }
        if (CODEC_HEVC_REGEX.containsMatchIn(raw)) {
            add("HEVC")
        }
    }

    private fun stripSingleLeadingNoise(input: String): String {
        val trimmed = input.trimStart()
        if (trimmed.isEmpty()) return ""

        // 1. Leading bracketed/parenthesized/pipe-wrapped tag like "[US]", "(FHD)", "[VIP]", "|RAW|"
        LEADING_BRACKET_REGEX.find(trimmed)?.let { match ->
            val inner = match.groupValues[1].trim()
            if (isKnownPrefixPhrase(inner)) {
                val remainder = trimmed.substring(match.range.last + 1).trimStart()
                if (remainder.isNotEmpty()) {
                    return EDGE_SEPARATORS_REGEX.replace(remainder, "").trim()
                }
            }
        }

        // 2. Leading short pipe prefix like "US |", "VIP |", "RAW |", "UK FHD |"
        LEADING_PIPE_PREFIX_REGEX.find(trimmed)?.let { match ->
            val prefix = match.groupValues[1].trim()
            val remainder = trimmed.substring(match.range.last + 1).trimStart()
            if (prefix.isNotEmpty() && remainder.isNotEmpty() && isPipeProviderPrefix(prefix)) {
                return remainder
            }
        }

        // 3. Leading colon or dash prefix ONLY when every word is a known country/tier/quality token
        //    so real names like "BBC One: London" or "24/7 Headlines" remain untouched.
        LEADING_COLON_OR_DASH_PREFIX_REGEX.find(trimmed)?.let { match ->
            val prefix = match.groupValues[1].trim()
            val remainder = trimmed.substring(match.range.last + 1).trimStart()
            if (prefix.isNotEmpty() && remainder.isNotEmpty() && isKnownPrefixPhrase(prefix)) {
                return remainder
            }
        }

        return trimmed
    }

    private fun isPipeProviderPrefix(prefix: String): Boolean {
        val tokens = prefix.split(Regex("[\\s/_]+")).filter { it.isNotBlank() }
        if (tokens.isEmpty() || tokens.size > 3) return false
        return tokens.all { isKnownPrefixToken(it) } ||
            (prefix.length <= 4 && prefix.all { it.isUpperCase() || it.isDigit() })
    }

    private fun isKnownPrefixPhrase(phrase: String): Boolean {
        val tokens = phrase.split(Regex("[\\s/_+,·•-]+")).filter { it.isNotBlank() }
        if (tokens.isEmpty() || tokens.size > 4) return false
        return tokens.all { isKnownPrefixToken(it) }
    }

    private fun isKnownPrefixToken(token: String): Boolean {
        val upper = token.trim().uppercase()
        if (upper.isEmpty()) return false
        return upper in KNOWN_PREFIX_TOKENS ||
            (upper.length == 2 && upper.all { it in 'A'..'Z' } && upper != "TV" && upper != "FX" && upper != "E!" && upper != "RT")
    }
}

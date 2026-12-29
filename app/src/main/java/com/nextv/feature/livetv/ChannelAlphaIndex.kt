package com.nextv.feature.livetv

/**
 * Single A-Z / '#' bucket entry inside the right-edge fast-jump rail.
 */
data class AlphaBucket(
    val label: String,
    val firstChannelIndex: Int?,
    val count: Int,
) {
    val isEnabled: Boolean
        get() = firstChannelIndex != null
}

data class ChannelAlphaIndex(
    val buckets: List<AlphaBucket>,
    val firstIndexByBucket: Map<String, Int>,
) {
    val enabledBuckets: List<AlphaBucket>
        get() = buckets.filter { it.isEnabled }

    /**
     * Strictly resolves a bucket label to its first channel index.
     * Returns `null` for blank or unpopulated buckets (never falls back to another letter).
     */
    fun findIndexForBucket(bucketLabel: String): Int? {
        val normalized = bucketLabel.trim().uppercase()
        if (normalized.isEmpty()) return null
        return firstIndexByBucket[normalized]
    }

    /**
     * Strictly resolves an [AlphaBucket] click/OK action.
     * Empty/disabled buckets always return `null` as a no-op.
     */
    fun resolveBucketJump(bucket: AlphaBucket): Int? =
        if (bucket.isEnabled) findIndexForBucket(bucket.label) else null
}

/**
 * Pure-Kotlin A-Z / '#' indexer for Live TV and EPG channel lists.
 * Strips common IPTV prefixes (brackets, explicit country/region/tier codes like `US:` / `UK -`,
 * and leading numeric prefixes like `101 - `) before bucketing by the core name.
 */
object ChannelAlphaIndexer {
    val ALL_BUCKETS: List<String> = listOf("#") + ('A'..'Z').map { it.toString() }

    private val LeadingBracketTagRegex = Regex("""^\s*(\[[^\]]*\]|\([^)]*\)|\|[^|]*\|)\s*""")
    private val LeadingCountryPrefixRegex = Regex(
        """^\s*(?:US|USA|UK|GB|GBR|CA|CAN|AU|AUS|NZ|IE|IRE|DE|GER|AT|AUT|CH|CHE|FR|FRA|BE|BEL|NL|NLD|ES|ESP|PT|PRT|IT|ITA|SE|SWE|NO|NOR|DK|DNK|FI|FIN|PL|POL|CZ|CZE|SK|SVK|HU|HUN|RO|ROU|BG|BGR|GR|GRC|TR|TUR|RU|RUS|UA|UKR|HR|HRV|RS|SRB|BR|BRA|MX|MEX|AR|ARG|CL|CHL|CO|COL|PE|PER|LA|LAT|IN|IND|PK|PAK|JP|JPN|KR|KOR|CN|CHN|HK|HKG|TW|TWN|SG|SGP|MY|MYS|TH|THA|VN|VNM|ID|IDN|PH|PHL|ZA|ZAF|AE|UAE|SA|KSA|EG|EGY|IL|ISR|INT|EU|EUR|VIP|RAW|HD|FHD|UHD|SD|4K)\s*[:|\-–—]\s*""",
        RegexOption.IGNORE_CASE,
    )
    private val BareQualityOrFeedTokenRegex = Regex(
        """^(?:HD|FHD|UHD|SD|4K|HEVC|H265|RAW|VIP|EAST|WEST|PACIFIC|\+1)$""",
        RegexOption.IGNORE_CASE,
    )
    private val LeadingNumberPrefixRegex = Regex("""^\s*\d{1,5}\s*[:.\-|–—]\s*""")
    private val LeadingSeparatorRegex = Regex("""^[\s:|•\-–—._/\\]+""")

    fun stripLeadingNoise(rawName: String): String {
        var current = rawName.trim()
        var iterations = 0
        while (iterations < 6 && current.isNotEmpty()) {
            val previous = current
            current = current.replaceFirst(LeadingBracketTagRegex, "")
            current = current.replaceFirst(LeadingNumberPrefixRegex, "")
            val withoutCountry = current.replaceFirst(LeadingCountryPrefixRegex, "").trim()
            if (withoutCountry != current &&
                withoutCountry.isNotEmpty() &&
                !BareQualityOrFeedTokenRegex.matches(withoutCountry)
            ) {
                current = withoutCountry
            }
            current = current.replaceFirst(LeadingSeparatorRegex, "")
            if (current == previous) break
            iterations += 1
        }
        return current.trim()
    }

    fun bucketForChannelName(rawName: String): String {
        val core = stripLeadingNoise(rawName)
        val candidate = core.ifEmpty { rawName.trim() }
        val firstAlnum = candidate.firstOrNull { it.isLetterOrDigit() } ?: return "#"
        return if (firstAlnum.isLetter()) {
            firstAlnum.uppercaseChar().toString()
        } else {
            "#"
        }
    }

    fun buildIndex(channelNames: List<String>): ChannelAlphaIndex {
        val firstIndexByBucket = LinkedHashMap<String, Int>()
        val counts = HashMap<String, Int>()

        channelNames.forEachIndexed { index, name ->
            val bucket = bucketForChannelName(name)
            firstIndexByBucket.putIfAbsent(bucket, index)
            counts[bucket] = (counts[bucket] ?: 0) + 1
        }

        val buckets = ALL_BUCKETS.map { label ->
            AlphaBucket(
                label = label,
                firstChannelIndex = firstIndexByBucket[label],
                count = counts[label] ?: 0,
            )
        }
        return ChannelAlphaIndex(
            buckets = buckets,
            firstIndexByBucket = firstIndexByBucket,
        )
    }

    fun activeBucketForIndex(channelNames: List<String>, index: Int): String? {
        val name = channelNames.getOrNull(index) ?: return null
        return bucketForChannelName(name)
    }
}

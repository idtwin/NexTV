package com.nextv.data.iptv

import com.nextv.data.db.entity.ChannelEntity

data class RegionalEpgFeed(
    val regionCode: String,
    val label: String,
    val primaryUrl: String,
    val mirrorUrls: List<String> = emptyList(),
)

data class ChannelRegionHint(
    val name: String,
    val groupTitle: String? = null,
    val tvgId: String? = null,
)

/**
 * Verified daily compact `.xml.gz` regional EPG feed catalog and delimiter-aware playlist
 * region auto-detector capped to the top dominant unmatched regions per sync.
 */
object AutoEpgCatalog {
    const val DEFAULT_MAX_REGIONS = 3

    val FEEDS_BY_REGION: Map<String, RegionalEpgFeed> = linkedMapOf(
        "US" to RegionalEpgFeed(
            regionCode = "US",
            label = "United States",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_US2.xml.gz",
        ),
        "SPORTS" to RegionalEpgFeed(
            regionCode = "SPORTS",
            label = "Sports (US)",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_US_SPORTS1.xml.gz",
        ),
        "UK" to RegionalEpgFeed(
            regionCode = "UK",
            label = "United Kingdom",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_UK1.xml.gz",
        ),
        "CA" to RegionalEpgFeed(
            regionCode = "CA",
            label = "Canada",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_CA2.xml.gz",
            mirrorUrls = listOf("https://www.open-epg.com/files/canada.xml.gz"),
        ),
        "AU" to RegionalEpgFeed(
            regionCode = "AU",
            label = "Australia",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_AU1.xml.gz",
            mirrorUrls = listOf("https://www.open-epg.com/files/australia.xml.gz"),
        ),
        "ID" to RegionalEpgFeed(
            regionCode = "ID",
            label = "Indonesia",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_ID1.xml.gz",
            mirrorUrls = listOf("https://www.open-epg.com/files/indonesia.xml.gz"),
        ),
        "DE" to RegionalEpgFeed(
            regionCode = "DE",
            label = "Germany",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_DE1.xml.gz",
            mirrorUrls = listOf("https://www.open-epg.com/files/germany.xml.gz"),
        ),
        "FR" to RegionalEpgFeed(
            regionCode = "FR",
            label = "France",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_FR1.xml.gz",
            mirrorUrls = listOf("https://www.open-epg.com/files/france.xml.gz"),
        ),
        "ES" to RegionalEpgFeed(
            regionCode = "ES",
            label = "Spain",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_ES1.xml.gz",
            mirrorUrls = listOf("https://www.open-epg.com/files/spain.xml.gz"),
        ),
        "IT" to RegionalEpgFeed(
            regionCode = "IT",
            label = "Italy",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_IT1.xml.gz",
            mirrorUrls = listOf("https://www.open-epg.com/files/italy.xml.gz"),
        ),
        "NL" to RegionalEpgFeed(
            regionCode = "NL",
            label = "Netherlands",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_NL1.xml.gz",
            mirrorUrls = listOf("https://www.open-epg.com/files/netherlands.xml.gz"),
        ),
        "IN" to RegionalEpgFeed(
            regionCode = "IN",
            label = "India",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_IN1.xml.gz",
            mirrorUrls = listOf("https://www.open-epg.com/files/india.xml.gz"),
        ),
        "JP" to RegionalEpgFeed(
            regionCode = "JP",
            label = "Japan",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_JP2.xml.gz",
            mirrorUrls = listOf("https://www.open-epg.com/files/japan.xml.gz"),
        ),
        "KR" to RegionalEpgFeed(
            regionCode = "KR",
            label = "South Korea",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_KR1.xml.gz",
        ),
        "MY" to RegionalEpgFeed(
            regionCode = "MY",
            label = "Malaysia",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_MY1.xml.gz",
        ),
        "PH" to RegionalEpgFeed(
            regionCode = "PH",
            label = "Philippines",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_PH1.xml.gz",
        ),
        "BR" to RegionalEpgFeed(
            regionCode = "BR",
            label = "Brazil",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_BR1.xml.gz",
        ),
        "MX" to RegionalEpgFeed(
            regionCode = "MX",
            label = "Mexico",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_MX1.xml.gz",
        ),
        "NZ" to RegionalEpgFeed(
            regionCode = "NZ",
            label = "New Zealand",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_NZ1.xml.gz",
        ),
        "AE" to RegionalEpgFeed(
            regionCode = "AE",
            label = "United Arab Emirates",
            primaryUrl = "https://epgshare01.online/epgshare01/epg_ripper_AE1.xml.gz",
        ),
    )

    private val REGION_ALIASES: Map<String, String> = mapOf(
        "US" to "US",
        "USA" to "US",
        "UK" to "UK",
        "GB" to "UK",
        "GBR" to "UK",
        "CA" to "CA",
        "CAN" to "CA",
        "AU" to "AU",
        "AUS" to "AU",
        "ID" to "ID",
        "IDN" to "ID",
        "INA" to "ID",
        "DE" to "DE",
        "GER" to "DE",
        "FR" to "FR",
        "FRA" to "FR",
        "ES" to "ES",
        "ESP" to "ES",
        "IT" to "IT",
        "ITA" to "IT",
        "NL" to "NL",
        "NLD" to "NL",
        "IN" to "IN",
        "IND" to "IN",
        "JP" to "JP",
        "JPN" to "JP",
        "KR" to "KR",
        "KOR" to "KR",
        "MY" to "MY",
        "MYS" to "MY",
        "PH" to "PH",
        "PHL" to "PH",
        "BR" to "BR",
        "BRA" to "BR",
        "MX" to "MX",
        "MEX" to "MX",
        "NZ" to "NZ",
        "NZL" to "NZ",
        "AE" to "AE",
        "UAE" to "AE",
    )

    private val COUNTRY_NAME_PATTERNS: List<Pair<Regex, String>> = listOf(
        Regex("\\bunited\\s+states\\b|\\bamerica\\b", RegexOption.IGNORE_CASE) to "US",
        Regex("\\bunited\\s+kingdom\\b|\\bbritish\\b|\\bengland\\b", RegexOption.IGNORE_CASE) to "UK",
        Regex("\\bcanada\\b|\\bcanadian\\b", RegexOption.IGNORE_CASE) to "CA",
        Regex("\\baustralia\\b|\\baussie\\b", RegexOption.IGNORE_CASE) to "AU",
        Regex("\\bindonesia\\b|\\bnusantara\\b", RegexOption.IGNORE_CASE) to "ID",
        Regex("\\bgermany\\b|\\bdeutschland\\b|\\bgerman\\b", RegexOption.IGNORE_CASE) to "DE",
        Regex("\\bfrance\\b|\\bfrench\\b", RegexOption.IGNORE_CASE) to "FR",
        Regex("\\bspain\\b|\\bespa[nñ]a\\b|\\bspanish\\b", RegexOption.IGNORE_CASE) to "ES",
        Regex("\\bitaly\\b|\\bitalia\\b|\\bitalian\\b", RegexOption.IGNORE_CASE) to "IT",
        Regex("\\bnetherlands\\b|\\bnederland\\b|\\bdutch\\b|\\bholland\\b", RegexOption.IGNORE_CASE) to "NL",
        Regex("\\bindia\\b|\\bhindi\\b", RegexOption.IGNORE_CASE) to "IN",
        Regex("\\bjapan\\b|\\bjapanese\\b", RegexOption.IGNORE_CASE) to "JP",
        Regex("\\bkorea\\b|\\bkorean\\b", RegexOption.IGNORE_CASE) to "KR",
        Regex("\\bmalaysia\\b|\\bmalay\\b", RegexOption.IGNORE_CASE) to "MY",
        Regex("\\bphilippines\\b|\\bpinoy\\b", RegexOption.IGNORE_CASE) to "PH",
        Regex("\\bbrazil\\b|\\bbrasil\\b", RegexOption.IGNORE_CASE) to "BR",
        Regex("\\bmexico\\b|\\bm[eé]xico\\b", RegexOption.IGNORE_CASE) to "MX",
        Regex("\\bnew\\s+zealand\\b", RegexOption.IGNORE_CASE) to "NZ",
        Regex("\\buae\\b|\\bdubai\\b|\\babu\\s+dhabi\\b|\\bemirates\\b", RegexOption.IGNORE_CASE) to "AE",
    )

    private val TVG_ID_SUFFIX_REGEX = Regex(
        """\.([a-z]{2,3})\d?(?:@[^.\s]+)?$""",
        RegexOption.IGNORE_CASE,
    )

    private val NAME_PREFIX_REGION_REGEX = Regex(
        """^\s*(?:[\[(]([A-Z]{2,3})[\])]|([A-Z]{2,3})\s*(?:\||:| -|–|—|/))\s*""",
        RegexOption.IGNORE_CASE,
    )

    private val BRACKETED_REGION_REGEX = Regex(
        """[\[(]\s*([A-Z]{2,3})\s*[\])]""",
        RegexOption.IGNORE_CASE,
    )

    private val GROUP_CODE_TOKEN_REGEX = Regex(
        """(?:^|[\s|:/\-–—(\[])([A-Z]{2,3})(?:$|[\s|:/\-–—)\]])""",
    )

    private val SPORTS_NETWORK_REGEX = Regex(
        """\b(?:espn\d*|nba\s*tv|nfl\s*(?:network|redzone)|mlb\s*network|nhl\s*network|ufc\s*fight|dazn|fox\s*sports|cbs\s*sports|tnt\s*sports|sky\s*sports|bein\s*sports?|fs[12]|tsn\s*\d*|sportsnet|sec\s*network|acc\s*network|big\s*ten\s*network|golf\s*channel|tennis\s*channel|f1\s*tv|premier\s*sports|eurosport)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun getFeed(regionCode: String): RegionalEpgFeed? =
        FEEDS_BY_REGION[normalizeRegionCode(regionCode)]

    fun getUrlsForRegion(regionCode: String): List<String> {
        val feed = getFeed(regionCode) ?: return emptyList()
        return listOf(feed.primaryUrl) + feed.mirrorUrls
    }

    fun normalizeRegionCode(raw: String?): String? {
        val clean = raw?.trim()?.uppercase() ?: return null
        return REGION_ALIASES[clean] ?: clean.takeIf { it == "SPORTS" }
    }

    fun extractRegionCode(
        name: String,
        tvgId: String? = null,
        groupTitle: String? = null,
    ): String? {
        // 1. Delimiter-aware tvg-id suffix (e.g. "ESPN2.us", "BBC1.uk@HD")
        if (!tvgId.isNullOrBlank()) {
            val suffixMatch = TVG_ID_SUFFIX_REGEX.find(tvgId.trim())
            val code = suffixMatch?.groupValues?.getOrNull(1)?.let { normalizeRegionCode(it) }
            if (code != null && code in FEEDS_BY_REGION) {
                return code
            }
        }

        // 2. Leading delimited prefix on channel name (e.g. "US| ESPN 2", "UK: BBC One", "ID - RCTI", "[AU] Nine")
        val trimmedName = name.trim()
        if (trimmedName.isNotEmpty()) {
            val prefixMatch = NAME_PREFIX_REGION_REGEX.find(trimmedName)
            if (prefixMatch != null) {
                val rawCode = prefixMatch.groupValues[1].ifBlank { prefixMatch.groupValues[2] }
                val code = normalizeRegionCode(rawCode)
                if (code != null && code in FEEDS_BY_REGION) {
                    return code
                }
            }
            for (match in BRACKETED_REGION_REGEX.findAll(trimmedName)) {
                val code = normalizeRegionCode(match.groupValues[1])
                if (code != null && code in FEEDS_BY_REGION) {
                    return code
                }
            }
        }

        // 3. Explicit country name or uppercase delimited code in groupTitle
        if (!groupTitle.isNullOrBlank()) {
            val group = groupTitle.trim()
            for ((regex, code) in COUNTRY_NAME_PATTERNS) {
                if (regex.containsMatchIn(group)) {
                    return code
                }
            }
            // Match uppercase codes only in group titles to avoid colliding with English words like "in", "it", "id", "us"
            for (match in GROUP_CODE_TOKEN_REGEX.findAll(group)) {
                val rawToken = match.groupValues[1]
                // Skip ambiguous short codes unless clearly uppercase
                val code = normalizeRegionCode(rawToken)
                if (code != null && code in FEEDS_BY_REGION) {
                    return code
                }
            }
        }

        return null
    }

    fun detectPlaylistRegions(
        channels: List<ChannelRegionHint>,
        maxRegions: Int = DEFAULT_MAX_REGIONS,
    ): List<String> {
        if (channels.isEmpty() || maxRegions <= 0) return emptyList()
        val votes = LinkedHashMap<String, Int>()

        for (channel in channels) {
            val region = extractRegionCode(
                name = channel.name,
                tvgId = channel.tvgId,
                groupTitle = channel.groupTitle,
            )
            if (region != null && region in FEEDS_BY_REGION) {
                votes[region] = (votes[region] ?: 0) + 2
            }

            // Explicit major sports network detection (avoids generic "Sports Live" false positives)
            val sportsTarget = channel.name
            if (SPORTS_NETWORK_REGEX.containsMatchIn(sportsTarget)) {
                votes["SPORTS"] = (votes["SPORTS"] ?: 0) + 1
            }
        }

        if (votes.isEmpty()) return emptyList()

        return votes.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(maxRegions)
            .map { it.key }
    }

    fun detectPlaylistRegions(
        channels: List<ChannelEntity>,
        categoryNamesById: Map<Long, String>,
        maxRegions: Int = DEFAULT_MAX_REGIONS,
    ): List<String> = detectPlaylistRegions(
        channels = channels.map { ch ->
            ChannelRegionHint(
                name = ch.effectiveName,
                groupTitle = ch.categoryId?.let { categoryNamesById[it] },
                tvgId = ch.epgChannelId,
            )
        },
        maxRegions = maxRegions,
    )
}

package com.nextv.data.iptv

import kotlin.math.max

data class XmltvChannelEntry(
    val id: String,
    val displayNames: List<String> = emptyList(),
)

data class EpgMatchCandidate(
    val channelKey: String,
    val channelId: Long = 0L,
    val name: String,
    val tvgId: String? = null,
    val customEpgChannelId: String? = null,
    val groupTitle: String? = null,
)

enum class EpgMatchPass {
    MANUAL_OVERRIDE,
    EXACT_TVG_ID,
    NORMALIZED_NAME,
    FUZZY_ALIAS,
}

enum class FeedVariant {
    EAST,
    WEST,
    PACIFIC,
    PLUS_1,
}

data class EpgChannelMatch(
    val channelKey: String,
    val channelId: Long,
    val xmltvChannelId: String,
    val pass: EpgMatchPass,
    val score: Double,
)

data class EpgMatchResult(
    val matchesByChannelKey: Map<String, EpgChannelMatch>,
    val channelKeysByXmltvId: Map<String, List<String>>,
)

data class NormalizedChannelDescriptor(
    val coreName: String,
    val compactName: String,
    val tokens: Set<String>,
    val digitTokens: List<String>,
    val regionCode: String?,
    val feedVariant: FeedVariant?,
)

/**
 * Pure-Kotlin 4-pass deterministic EPG channel matcher:
 * - Pass 0: Sticky manual override (`customEpgChannelId`)
 * - Pass 1: Case-insensitive exact `tvg-id`
 * - Pass 2: Noise-stripped normalized name match with strict region & feed-variant tie-breakers
 * - Pass 3: Broadcast alias expansion + token/Levenshtein similarity (>= 0.88)
 */
object EpgChannelMatcher {
    const val FUZZY_THRESHOLD = 0.88
    internal const val MAX_TOKEN_BUCKET_SIZE = 120
    internal const val MAX_FUZZY_POOL_SIZE = 80
    internal const val MAX_FUZZY_MATCH_CHANNELS = 4_000

    private val LEADING_REGION_PREFIX_REGEX = Regex(
        """^\s*(?:[\[(]([A-Za-z]{2,3})[\])]|([A-Za-z]{2,3})\s*(?:\||:| -|–|—|/))\s*""",
    )
    private val BRACKETED_TAG_REGEX = Regex("""[\[(][^\])]*[\])]""")
    private val PLUS_ONE_REGEX = Regex("""(?:\+\s*1\b|\bplus\s*1\b)""", RegexOption.IGNORE_CASE)
    private val EAST_REGEX = Regex("""\b(?:east|est)\b""", RegexOption.IGNORE_CASE)
    private val WEST_REGEX = Regex("""\b(?:west|pst)\b""", RegexOption.IGNORE_CASE)
    private val PACIFIC_REGEX = Regex("""\bpacific\b""", RegexOption.IGNORE_CASE)
    private val XMLTV_SUFFIX_REGEX = Regex("""\.([a-z]{2,3})\d?(?:@[^.\s]+)?$""", RegexOption.IGNORE_CASE)
    private val NOISE_TOKEN_REGEX = Regex(
        """\b(?:4k|uhd|fhd|hd|sd|hevc|h\.?265|h\.?264|x265|x264|60fps|50fps|30fps|raw|vip|backup|bkp|alt|multi[- ]?sub|multisub|hdr10\+?|hdr|dolby|atmos|aac|1080p|1080i|720p|480p|2160p|feed|stream)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val TRAILING_DOT_REGION_REGEX = Regex(
        """\.(us|usa|uk|gb|gbr|ca|can|au|aus|id|idn|ina|de|ger|fr|fra|es|esp|it|ita|nl|nld|in|ind|jp|jpn|kr|kor|my|mys|ph|phl|br|bra|mx|mex|nz|nzl|ae|uae)\d?\b""",
        RegexOption.IGNORE_CASE,
    )
    private val PUNCT_REGEX = Regex("""[^a-z0-9\s]+""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val DIGIT_TOKEN_REGEX = Regex("""\d+""")

    private val BROADCAST_ALIAS_GROUPS: List<List<String>> = listOf(
        listOf("bbc1", "bbc 1", "bbc one"),
        listOf("bbc2", "bbc 2", "bbc two"),
        listOf("bbc3", "bbc 3", "bbc three"),
        listOf("bbc4", "bbc 4", "bbc four"),
        listOf("cnni", "cnn international", "cnn intl"),
        listOf("espn2", "espn 2"),
        listOf("espn3", "espn 3"),
        listOf("espnu", "espn u"),
        listOf("hbo2", "hbo 2"),
        listOf("hbosig", "hbo signature"),
        listOf("fxm", "fx movie channel", "fx movies"),
        listOf("fs1", "fox sports 1", "foxsports1"),
        listOf("fs2", "fox sports 2", "foxsports2"),
        listOf("natgeo", "nat geo", "national geographic"),
        listOf("natgeowild", "nat geo wild", "national geographic wild"),
        listOf("tcm", "turner classic movies"),
        listOf("syfy", "sci fi", "scifi"),
        listOf("itv1", "itv 1", "itv"),
        listOf("ch4", "channel 4", "channel4"),
        listOf("ch5", "channel 5", "channel5"),
        listOf("cbssn", "cbs sports network"),
        listOf("nbcsn", "nbc sports network"),
        listOf("nfln", "nfl network"),
        listOf("mlbn", "mlb network"),
        listOf("nhln", "nhl network"),
        listOf("transtv", "trans tv"),
        listOf("trans7", "trans 7"),
        listOf("mnctv", "mnc tv"),
        listOf("kompastv", "kompas tv"),
        listOf("metrotv", "metro tv"),
        listOf("inews", "inews tv"),
        listOf("indosiar", "indosiar tv"),
        listOf("sctv", "surya citra tv"),
        listOf("rcti", "rajawali citra televisi"),
    )

    private val ALIAS_CANONICAL_MAP: Map<String, String> = buildMap {
        BROADCAST_ALIAS_GROUPS.forEachIndexed { idx, group ->
            val canonical = "alias_$idx"
            group.forEach { term ->
                val normalized = term.lowercase().replace(WHITESPACE_REGEX, " ").trim()
                put(normalized, canonical)
                put(normalized.replace(" ", ""), canonical)
            }
        }
    }

    private data class IndexedXmltvEntry(
        val entry: XmltvChannelEntry,
        val descriptors: List<NormalizedChannelDescriptor>,
        val regionCode: String?,
        val feedVariant: FeedVariant?,
        val aliasKeys: Set<String>,
    )

    fun match(
        candidates: List<EpgMatchCandidate>,
        xmltvChannels: List<XmltvChannelEntry>,
        fuzzyThreshold: Double = FUZZY_THRESHOLD,
    ): EpgMatchResult {
        if (candidates.isEmpty() || xmltvChannels.isEmpty()) {
            return EpgMatchResult(emptyMap(), emptyMap())
        }

        val xmltvByIdLower = LinkedHashMap<String, XmltvChannelEntry>(xmltvChannels.size)
        for (entry in xmltvChannels) {
            val cleanId = entry.id.trim()
            if (cleanId.isEmpty()) continue
            xmltvByIdLower.putIfAbsent(cleanId.lowercase(), entry.copy(id = cleanId))
        }

        val indexedEntries = xmltvByIdLower.values.map { indexXmltvEntry(it) }
        val byCoreName = HashMap<String, MutableList<IndexedXmltvEntry>>()
        val byCompactName = HashMap<String, MutableList<IndexedXmltvEntry>>()
        val byAliasKey = HashMap<String, MutableList<IndexedXmltvEntry>>()
        val byToken = HashMap<String, MutableList<IndexedXmltvEntry>>()
        val byFirstChar = HashMap<Char, MutableList<IndexedXmltvEntry>>()

        for (indexed in indexedEntries) {
            val seenTokens = HashSet<String>()
            val seenFirstChars = HashSet<Char>()
            for (desc in indexed.descriptors) {
                if (desc.coreName.isNotEmpty()) {
                    byCoreName.getOrPut(desc.coreName) { mutableListOf() }.add(indexed)
                }
                if (desc.compactName.isNotEmpty()) {
                    byCompactName.getOrPut(desc.compactName) { mutableListOf() }.add(indexed)
                    val ch0 = desc.compactName[0]
                    if (seenFirstChars.add(ch0)) {
                        byFirstChar.getOrPut(ch0) { mutableListOf() }.add(indexed)
                    }
                }
                val isSingleToken = desc.tokens.size == 1
                for (token in desc.tokens) {
                    if ((token.length >= 2 || isSingleToken) && seenTokens.add(token)) {
                        byToken.getOrPut(token) { mutableListOf() }.add(indexed)
                    }
                }
            }
            for (alias in indexed.aliasKeys) {
                byAliasKey.getOrPut(alias) { mutableListOf() }.add(indexed)
            }
        }

        val matchesByKey = LinkedHashMap<String, EpgChannelMatch>()
        val keysByXmltvId = LinkedHashMap<String, MutableList<String>>()

        fun recordMatch(candidate: EpgMatchCandidate, xmltvId: String, pass: EpgMatchPass, score: Double) {
            val match = EpgChannelMatch(
                channelKey = candidate.channelKey,
                channelId = candidate.channelId,
                xmltvChannelId = xmltvId,
                pass = pass,
                score = score,
            )
            matchesByKey[candidate.channelKey] = match
            keysByXmltvId.getOrPut(xmltvId) { mutableListOf() }.add(candidate.channelKey)
        }

        val remaining = ArrayList<EpgMatchCandidate>()

        // Pass 0: Sticky manual override (never let auto-match overwrite a pinned override)
        for (candidate in candidates) {
            val overrideId = candidate.customEpgChannelId?.trim().orEmpty()
            if (overrideId.isNotEmpty()) {
                val found = xmltvByIdLower[overrideId.lowercase()]
                if (found != null) {
                    recordMatch(candidate, found.id, EpgMatchPass.MANUAL_OVERRIDE, 1.0)
                }
                // Even if absent in this feed, keep override sticky by skipping Passes 1-3.
            } else {
                remaining.add(candidate)
            }
        }

        // Pass 1: Case-insensitive exact tvg-id
        val afterPass1 = ArrayList<EpgMatchCandidate>()
        for (candidate in remaining) {
            val tvgId = candidate.tvgId?.trim().orEmpty()
            val found = if (tvgId.isNotEmpty()) xmltvByIdLower[tvgId.lowercase()] else null
            if (found != null) {
                recordMatch(candidate, found.id, EpgMatchPass.EXACT_TVG_ID, 1.0)
            } else {
                afterPass1.add(candidate)
            }
        }

        // Pass 2: Normalized name match with strict region & feed-variant tie-breakers
        // Cache normalized descriptors so Pass 3 never re-normalizes any candidate.
        val afterPass2 = ArrayList<Pair<EpgMatchCandidate, NormalizedChannelDescriptor>>()
        for (candidate in afterPass1) {
            val candDesc = normalizeChannelName(
                rawName = candidate.name,
                rawTvgId = candidate.tvgId,
                rawGroupTitle = candidate.groupTitle,
            )
            if (candDesc.compactName.isEmpty()) {
                continue
            }
            val exactPool = LinkedHashSet<IndexedXmltvEntry>()
            byCoreName[candDesc.coreName]?.let { exactPool.addAll(it) }
            byCompactName[candDesc.compactName]?.let { exactPool.addAll(it) }

            val best = pickBestExactMatch(candDesc, exactPool)
            if (best != null) {
                recordMatch(candidate, best.entry.id, EpgMatchPass.NORMALIZED_NAME, 0.97)
            } else {
                afterPass2.add(candidate to candDesc)
            }
        }

        // Pass 3: Broadcast alias match (O(1) for all channels) & bounded fuzzy Levenshtein
        val runLevenshtein = afterPass2.size <= MAX_FUZZY_MATCH_CHANNELS
        val scratchPrev = ScratchIntBuffer()
        val scratchCurr = ScratchIntBuffer()
        for ((candidate, candDesc) in afterPass2) {
            val candAliases = resolveAliasKeys(candDesc)
            if (candAliases.isNotEmpty()) {
                val aliasPool = LinkedHashSet<IndexedXmltvEntry>()
                candAliases.forEach { alias ->
                    byAliasKey[alias]?.let { aliasPool.addAll(it) }
                }
                val bestAlias = pickBestExactMatch(candDesc, aliasPool)
                if (bestAlias != null) {
                    recordMatch(candidate, bestAlias.entry.id, EpgMatchPass.FUZZY_ALIAS, 0.94)
                    continue
                }
            }

            if (!runLevenshtein) continue

            // Build focused candidate pool via bounded inverted token index + single-word fallback
            val fuzzyPool = LinkedHashSet<IndexedXmltvEntry>()
            val candSingleToken = candDesc.tokens.size == 1
            for (token in candDesc.tokens) {
                if (fuzzyPool.size >= MAX_FUZZY_POOL_SIZE) break
                if (token.length >= 2 || candSingleToken) {
                    val bucket = byToken[token] ?: continue
                    if (bucket.size > MAX_TOKEN_BUCKET_SIZE) continue
                    for (entry in bucket) {
                        fuzzyPool.add(entry)
                        if (fuzzyPool.size >= MAX_FUZZY_POOL_SIZE) break
                    }
                }
            }
            if ((candDesc.tokens.size <= 1 || fuzzyPool.isEmpty()) && fuzzyPool.size < MAX_FUZZY_POOL_SIZE) {
                val bucket = byFirstChar[candDesc.compactName[0]]
                if (bucket != null && bucket.size <= MAX_TOKEN_BUCKET_SIZE) {
                    for (entry in bucket) {
                        fuzzyPool.add(entry)
                        if (fuzzyPool.size >= MAX_FUZZY_POOL_SIZE) break
                    }
                }
            }
            if (fuzzyPool.isEmpty()) continue

            var bestEntry: IndexedXmltvEntry? = null
            var bestScore = 0.0
            var bestTieBreak = -1

            for (indexed in fuzzyPool) {
                if (!areRegionsCompatible(candDesc.regionCode, indexed.regionCode)) continue
                if (!areVariantsCompatible(candDesc.feedVariant, indexed.feedVariant)) continue

                var entryBestScore = 0.0
                for (targetDesc in indexed.descriptors) {
                    if (targetDesc.compactName.isEmpty()) continue
                    if (candDesc.digitTokens.isNotEmpty() && targetDesc.digitTokens.isNotEmpty() &&
                        candDesc.digitTokens != targetDesc.digitTokens
                    ) {
                        continue
                    }
                    if (candDesc.digitTokens.size != targetDesc.digitTokens.size &&
                        max(candDesc.compactName.length, targetDesc.compactName.length) <= 8
                    ) {
                        continue
                    }
                    val sim = computeSimilarityPruned(
                        a = candDesc,
                        b = targetDesc,
                        threshold = max(fuzzyThreshold, bestScore),
                        prevBuf = scratchPrev,
                        currBuf = scratchCurr,
                    )
                    if (sim > entryBestScore) {
                        entryBestScore = sim
                    }
                }
                if (entryBestScore < fuzzyThreshold) continue

                val tieBreak = computeCompatibilityTieBreak(candDesc, indexed)
                if (entryBestScore > bestScore + 1e-6 ||
                    (kotlin.math.abs(entryBestScore - bestScore) <= 1e-6 && tieBreak > bestTieBreak)
                ) {
                    bestScore = entryBestScore
                    bestEntry = indexed
                    bestTieBreak = tieBreak
                }
            }

            if (bestEntry != null) {
                recordMatch(candidate, bestEntry.entry.id, EpgMatchPass.FUZZY_ALIAS, bestScore)
            }
        }

        return EpgMatchResult(
            matchesByChannelKey = matchesByKey,
            channelKeysByXmltvId = keysByXmltvId,
        )
    }

    fun normalizeChannelName(
        rawName: String,
        rawTvgId: String? = null,
        rawGroupTitle: String? = null,
    ): NormalizedChannelDescriptor {
        val detectedRegion = AutoEpgCatalog.extractRegionCode(
            name = rawName,
            tvgId = rawTvgId,
            groupTitle = rawGroupTitle,
        ) ?: rawTvgId?.let { extractXmltvIdRegion(it) }

        val feedVariant = detectFeedVariant(rawName) ?: rawTvgId?.let { detectFeedVariant(it) }

        var cleaned = rawName.trim()
        // Strip leading delimited region prefix (e.g., "US| ", "UK: ", "ID - ")
        val prefixMatch = LEADING_REGION_PREFIX_REGEX.find(cleaned)
        if (prefixMatch != null) {
            val maybeCode = prefixMatch.groupValues[1].ifBlank { prefixMatch.groupValues[2] }
            if (AutoEpgCatalog.normalizeRegionCode(maybeCode) != null) {
                cleaned = cleaned.substring(prefixMatch.range.last + 1)
            }
        }
        // Strip bracketed tags such as [Multi-Sub], [4K], (Backup)
        cleaned = BRACKETED_TAG_REGEX.replace(cleaned, " ")
        // Strip trailing region dot suffix (e.g., ".us", ".uk")
        cleaned = TRAILING_DOT_REGION_REGEX.replace(cleaned, " ")
        // Strip feed variant markers after capturing them
        cleaned = PLUS_ONE_REGEX.replace(cleaned, " ")
        cleaned = EAST_REGEX.replace(cleaned, " ")
        cleaned = WEST_REGEX.replace(cleaned, " ")
        cleaned = PACIFIC_REGEX.replace(cleaned, " ")
        // Strip quality / codec / provider noise tokens
        cleaned = NOISE_TOKEN_REGEX.replace(cleaned, " ")
        // Normalize punctuation and spacing
        cleaned = cleaned.lowercase()
            .replace('&', ' ')
            .let { PUNCT_REGEX.replace(it, " ") }
            .let { WHITESPACE_REGEX.replace(it, " ").trim() }

        // If stripping noise removed everything, keep basic alphanumeric fallback
        if (cleaned.isEmpty()) {
            cleaned = PUNCT_REGEX.replace(rawName.lowercase(), " ")
                .let { WHITESPACE_REGEX.replace(it, " ").trim() }
        }

        val tokenList = cleaned.split(' ').filter { it.isNotEmpty() }
        val compact = cleaned.replace(" ", "")
        val digits = DIGIT_TOKEN_REGEX.findAll(cleaned).map { it.value }.toList()

        return NormalizedChannelDescriptor(
            coreName = cleaned,
            compactName = compact,
            tokens = tokenList.toSet(),
            digitTokens = digits,
            regionCode = detectedRegion,
            feedVariant = feedVariant,
        )
    }

    private class ScratchIntBuffer(var data: IntArray = IntArray(64)) {
        fun ensureCapacity(minSize: Int): IntArray {
            if (data.size < minSize) {
                data = IntArray(max(minSize, data.size * 2))
            }
            return data
        }
    }

    private fun computeSimilarityPruned(
        a: NormalizedChannelDescriptor,
        b: NormalizedChannelDescriptor,
        threshold: Double,
        prevBuf: ScratchIntBuffer,
        currBuf: ScratchIntBuffer,
    ): Double {
        if (a.compactName.isEmpty() || b.compactName.isEmpty()) return 0.0
        if (a.compactName == b.compactName) return 1.0

        val compactMax = max(a.compactName.length, b.compactName.length)
        val compactMin = minOf(a.compactName.length, b.compactName.length)
        val maxCompactRatio = compactMin.toDouble() / compactMax.toDouble()

        val coreMax = max(a.coreName.length, b.coreName.length)
        val coreMin = minOf(a.coreName.length, b.coreName.length)
        val maxCoreRatio = if (coreMax == 0) 0.0 else coreMin.toDouble() / coreMax.toDouble()

        // Zero-allocation Jaccard token overlap
        var sharedTokens = 0
        if (a.tokens.isNotEmpty() && b.tokens.isNotEmpty()) {
            val smaller = if (a.tokens.size <= b.tokens.size) a.tokens else b.tokens
            val larger = if (a.tokens.size <= b.tokens.size) b.tokens else a.tokens
            for (token in smaller) {
                if (token in larger) sharedTokens++
            }
        }
        val jaccard = if (sharedTokens == 0) {
            0.0
        } else {
            val unionCount = a.tokens.size + b.tokens.size - sharedTokens
            if (unionCount == 0) 0.0 else sharedTokens.toDouble() / unionCount.toDouble()
        }

        val maxWeighted = (maxCompactRatio * 0.65) + (jaccard * 0.35)
        if (maxCompactRatio < threshold && maxCoreRatio < threshold && maxWeighted < threshold) {
            return 0.0
        }

        // Exact Levenshtein with upper-bound check — note maxCompactRatio >= levCompact
        val levCompact = if (maxCompactRatio >= threshold || (maxWeighted >= threshold)) {
            normalizedLevenshteinBuffered(a.compactName, b.compactName, prevBuf, currBuf)
        } else {
            0.0
        }
        val levCore = if (maxCoreRatio >= threshold && levCompact < maxCoreRatio) {
            normalizedLevenshteinBuffered(a.coreName, b.coreName, prevBuf, currBuf)
        } else {
            0.0
        }
        return max(max(levCompact, levCore), (levCompact * 0.65) + (jaccard * 0.35))
    }

    internal fun computeSimilarity(
        a: NormalizedChannelDescriptor,
        b: NormalizedChannelDescriptor,
    ): Double {
        if (a.compactName.isEmpty() || b.compactName.isEmpty()) return 0.0
        if (a.compactName == b.compactName) return 1.0
        val levCompact = normalizedLevenshtein(a.compactName, b.compactName)
        val levCore = normalizedLevenshtein(a.coreName, b.coreName)
        var sharedTokens = 0
        if (a.tokens.isNotEmpty() && b.tokens.isNotEmpty()) {
            val smaller = if (a.tokens.size <= b.tokens.size) a.tokens else b.tokens
            val larger = if (a.tokens.size <= b.tokens.size) b.tokens else a.tokens
            for (token in smaller) {
                if (token in larger) sharedTokens++
            }
        }
        val jaccard = if (sharedTokens == 0) {
            0.0
        } else {
            val unionCount = a.tokens.size + b.tokens.size - sharedTokens
            if (unionCount == 0) 0.0 else sharedTokens.toDouble() / unionCount.toDouble()
        }
        return max(max(levCompact, levCore), (levCompact * 0.65) + (jaccard * 0.35))
    }

    internal fun normalizedLevenshtein(a: String, b: String): Double {
        if (a == b) return 1.0
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1.0
        val dist = levenshteinDistance(a, b)
        return (1.0 - dist.toDouble() / maxLen.toDouble()).coerceIn(0.0, 1.0)
    }

    private fun normalizedLevenshteinBuffered(
        a: String,
        b: String,
        prevBuf: ScratchIntBuffer,
        currBuf: ScratchIntBuffer,
    ): Double {
        if (a == b) return 1.0
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1.0
        val dist = levenshteinDistanceBuffered(a, b, prevBuf, currBuf)
        return (1.0 - dist.toDouble() / maxLen.toDouble()).coerceIn(0.0, 1.0)
    }

    private fun levenshteinDistanceBuffered(
        a: String,
        b: String,
        prevBuf: ScratchIntBuffer,
        currBuf: ScratchIntBuffer,
    ): Int {
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val needed = b.length + 1
        var prev = prevBuf.ensureCapacity(needed)
        var curr = currBuf.ensureCapacity(needed)
        for (j in 0..b.length) {
            prev[j] = j
        }
        for (i in 1..a.length) {
            curr[0] = i
            val ca = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (ca == b[j - 1]) 0 else 1
                curr[j] = minOf(
                    curr[j - 1] + 1,
                    prev[j] + 1,
                    prev[j - 1] + cost,
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }

    private fun levenshteinDistance(a: String, b: String): Int {
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            val ca = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (ca == b[j - 1]) 0 else 1
                curr[j] = minOf(
                    curr[j - 1] + 1,
                    prev[j] + 1,
                    prev[j - 1] + cost,
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }

    private fun indexXmltvEntry(entry: XmltvChannelEntry): IndexedXmltvEntry {
        val idRegion = extractXmltvIdRegion(entry.id)
        val idVariant = detectFeedVariant(entry.id)
        val descriptors = ArrayList<NormalizedChannelDescriptor>(entry.displayNames.size + 1)

        var resolvedRegion = idRegion
        var resolvedVariant = idVariant
        for (displayName in entry.displayNames) {
            val trimmed = displayName.trim()
            if (trimmed.isEmpty()) continue
            val desc = normalizeChannelName(
                rawName = trimmed,
                rawTvgId = entry.id,
            )
            descriptors.add(desc)
            if (resolvedRegion == null && desc.regionCode != null) {
                resolvedRegion = desc.regionCode
            }
            if (resolvedVariant == null && desc.feedVariant != null) {
                resolvedVariant = desc.feedVariant
            }
        }
        val idBase = entry.id.substringBefore('@').let { TRAILING_DOT_REGION_REGEX.replace(it, "") }
        val idDesc = normalizeChannelName(rawName = idBase, rawTvgId = entry.id)
        if (idDesc.compactName.isNotEmpty()) {
            descriptors.add(idDesc)
        }

        val aliases = LinkedHashSet<String>()
        descriptors.forEach { aliases.addAll(resolveAliasKeys(it)) }

        return IndexedXmltvEntry(
            entry = entry,
            descriptors = descriptors.distinctBy { it.coreName to it.compactName },
            regionCode = resolvedRegion,
            feedVariant = resolvedVariant,
            aliasKeys = aliases,
        )
    }

    private fun pickBestExactMatch(
        candDesc: NormalizedChannelDescriptor,
        pool: Collection<IndexedXmltvEntry>,
    ): IndexedXmltvEntry? {
        var best: IndexedXmltvEntry? = null
        var bestTieBreak = -1
        for (indexed in pool) {
            if (!areRegionsCompatible(candDesc.regionCode, indexed.regionCode)) continue
            if (!areVariantsCompatible(candDesc.feedVariant, indexed.feedVariant)) continue
            val tieBreak = computeCompatibilityTieBreak(candDesc, indexed)
            if (best == null || tieBreak > bestTieBreak) {
                best = indexed
                bestTieBreak = tieBreak
            }
        }
        return best
    }

    private fun areRegionsCompatible(candidateRegion: String?, targetRegion: String?): Boolean {
        if (candidateRegion == null || targetRegion == null) return true
        return candidateRegion.equals(targetRegion, ignoreCase = true)
    }

    private fun areVariantsCompatible(candidateVariant: FeedVariant?, targetVariant: FeedVariant?): Boolean {
        if (candidateVariant == null && targetVariant == null) return true
        if (candidateVariant == targetVariant) return true
        // Treat WEST and PACIFIC as compatible when matching North American feeds
        if ((candidateVariant == FeedVariant.WEST && targetVariant == FeedVariant.PACIFIC) ||
            (candidateVariant == FeedVariant.PACIFIC && targetVariant == FeedVariant.WEST)
        ) {
            return true
        }
        // Reject explicit East vs West/Pacific or +1 vs non-+1 mismatch
        if (candidateVariant == FeedVariant.PLUS_1 || targetVariant == FeedVariant.PLUS_1) {
            return false
        }
        if (candidateVariant != null && targetVariant != null) {
            return false
        }
        return true
    }

    private fun computeCompatibilityTieBreak(
        candDesc: NormalizedChannelDescriptor,
        target: IndexedXmltvEntry,
    ): Int {
        var score = 0
        if (candDesc.regionCode != null && target.regionCode != null &&
            candDesc.regionCode.equals(target.regionCode, ignoreCase = true)
        ) {
            score += 20
        } else if (candDesc.regionCode == null && target.regionCode == null) {
            score += 5
        }
        if (candDesc.feedVariant == target.feedVariant) {
            score += 10
        } else if (target.feedVariant == null) {
            score += 4
        }
        return score
    }

    private fun resolveAliasKeys(desc: NormalizedChannelDescriptor): Set<String> {
        val keys = LinkedHashSet<String>()
        ALIAS_CANONICAL_MAP[desc.coreName]?.let { keys.add(it) }
        ALIAS_CANONICAL_MAP[desc.compactName]?.let { keys.add(it) }
        return keys
    }

    private fun extractXmltvIdRegion(rawId: String): String? {
        val match = XMLTV_SUFFIX_REGEX.find(rawId.trim()) ?: return null
        return AutoEpgCatalog.normalizeRegionCode(match.groupValues[1])
            ?.takeIf { it in AutoEpgCatalog.FEEDS_BY_REGION }
    }

    private fun detectFeedVariant(raw: String): FeedVariant? {
        return when {
            PLUS_ONE_REGEX.containsMatchIn(raw) -> FeedVariant.PLUS_1
            PACIFIC_REGEX.containsMatchIn(raw) -> FeedVariant.PACIFIC
            WEST_REGEX.containsMatchIn(raw) -> FeedVariant.WEST
            EAST_REGEX.containsMatchIn(raw) -> FeedVariant.EAST
            else -> null
        }
    }
}

package com.nextv.data.iptv

/**
 * Pure Kotlin helper that scans IPTV provider category names to surface frequent regional or
 * genre prefix chips (e.g., `US`, `UK`, `CA`, `ID`, `SPORTS`, `NEWS`) for fast 50k whitelisting.
 */
data class CategoryPrefixChip(
    val prefix: String,
    val groupCount: Int,
)

object CategoryPrefixExtractor {
    private val BRACKETED_LEADING_REGEX = Regex("^\\s*[\\[(|]\\s*([^\\])|]+?)\\s*[\\])|]\\s*.*$")
    private val DELIMITER_SPLIT_REGEX = Regex("\\s*(?:\\||:|\\s-\\s|\\s–\\s|\\s—\\s|/|•|>)\\s*")
    private val WHITESPACE_SPLIT_REGEX = Regex("\\s+")
    private val EDGE_PUNCTUATION_REGEX = Regex("^[^A-Za-z0-9]+|[^A-Za-z0-9]+$")
    private val WORD_TAG_REGEX = Regex("^[A-Za-z0-9]{2,12}$")

    fun extractPrefix(categoryName: String): String? {
        val trimmed = categoryName.trim()
        if (trimmed.isEmpty()) return null

        val bracketMatch = BRACKETED_LEADING_REGEX.matchEntire(trimmed)
        if (bracketMatch != null) {
            normalizeToken(bracketMatch.groupValues[1])?.let { return it }
        }

        val delimiterParts = trimmed.split(DELIMITER_SPLIT_REGEX, limit = 2)
        if (delimiterParts.size >= 2) {
            normalizeToken(delimiterParts[0])?.let { return it }
        }

        val words = trimmed.split(WHITESPACE_SPLIT_REGEX).filter { it.isNotBlank() }
        if (words.size >= 2) {
            val first = words[0].replace(EDGE_PUNCTUATION_REGEX, "")
            if (WORD_TAG_REGEX.matches(first)) {
                normalizeToken(first)?.let { return it }
            }
        }
        return null
    }

    fun extractPrefixes(
        categoryNames: List<String>,
        minGroupCount: Int = 2,
        maxChips: Int = 14,
    ): List<CategoryPrefixChip> {
        if (categoryNames.isEmpty() || maxChips <= 0) return emptyList()
        val counts = LinkedHashMap<String, Int>()
        for (name in categoryNames) {
            val prefix = extractPrefix(name) ?: continue
            counts[prefix] = (counts[prefix] ?: 0) + 1
        }
        return counts.entries
            .asSequence()
            .filter { it.value >= minGroupCount }
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenBy { it.key },
            )
            .take(maxChips)
            .map { CategoryPrefixChip(prefix = it.key, groupCount = it.value) }
            .toList()
    }

    fun matchesPrefix(
        categoryName: String,
        prefix: String?,
    ): Boolean {
        val cleanPrefix = prefix?.trim()?.uppercase().orEmpty()
        if (cleanPrefix.isEmpty() || cleanPrefix == "ALL") return true
        val extracted = extractPrefix(categoryName)
        if (extracted == cleanPrefix) return true

        val upperName = categoryName.trim().uppercase()
        return upperName == cleanPrefix ||
            upperName.startsWith("$cleanPrefix ") ||
            upperName.startsWith("$cleanPrefix|") ||
            upperName.startsWith("$cleanPrefix:") ||
            upperName.startsWith("$cleanPrefix-") ||
            upperName.startsWith("$cleanPrefix -") ||
            upperName.startsWith("$cleanPrefix/") ||
            upperName.startsWith("[$cleanPrefix]") ||
            upperName.startsWith("($cleanPrefix)") ||
            upperName.startsWith("|$cleanPrefix|")
    }

    private fun normalizeToken(raw: String): String? {
        val cleaned = raw
            .trim()
            .replace(EDGE_PUNCTUATION_REGEX, "")
            .trim()
            .uppercase()
        if (cleaned.length !in 2..14) return null
        if (cleaned == "ALL") return null
        if (cleaned.none { it in 'A'..'Z' }) return null
        return cleaned
    }
}

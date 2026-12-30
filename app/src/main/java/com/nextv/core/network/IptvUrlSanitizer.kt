package com.nextv.core.network

/**
 * Cleans user-pasted IPTV URLs (M3U, XMLTV, Xtream server URLs) copied from messaging apps,
 * markdown blocks, or web portals so Ktor's strict RFC-3986 parser never fails on wrapper
 * punctuation, zero-width characters, HTML-escaped ampersands, or raw spaces.
 */
object IptvUrlSanitizer {
    private val MARKDOWN_LINK_REGEX = Regex("""^\[[^\]]*]\(\s*([^)]+?)\s*\)$""")
    private val ZERO_WIDTH_AND_CONTROL_REGEX = Regex("""[\u200B\u200C\u200D\uFEFF\u2060\r\n\t]""")
    private val WRAPPER_CHARS = setOf('`', '"', '\'', '“', '”', '‘', '’', '<', '>')

    fun sanitize(raw: String, defaultScheme: String = "http"): String {
        var value = ZERO_WIDTH_AND_CONTROL_REGEX.replace(raw, "")
            .replace('\u00A0', ' ')
            .trim()
        if (value.isEmpty()) return ""

        // Extract inner URL if pasted as markdown link: [Playlist](http://...)
        MARKDOWN_LINK_REGEX.matchEntire(value)?.let { match ->
            value = match.groupValues[1].trim()
        }

        // Strip matching or stray leading/trailing backticks, quotes, angle brackets, and whitespace.
        value = stripWrapperPunctuation(value)

        // Decode common HTML entity copied from web portals/emails.
        value = value.replace("&amp;", "&", ignoreCase = true)

        value = stripWrapperPunctuation(value)
        if (value.isEmpty()) return ""

        if (!value.startsWith("http://", ignoreCase = true) &&
            !value.startsWith("https://", ignoreCase = true)
        ) {
            value = "$defaultScheme://$value"
        }

        return encodeUnsafeUrlChars(value)
    }

    private fun stripWrapperPunctuation(input: String): String {
        var start = 0
        var end = input.length
        while (start < end && (input[start].isWhitespace() || input[start] in WRAPPER_CHARS)) {
            start++
        }
        while (end > start && (input[end - 1].isWhitespace() || input[end - 1] in WRAPPER_CHARS)) {
            end--
        }
        return if (start == 0 && end == input.length) input else input.substring(start, end)
    }

    private fun encodeUnsafeUrlChars(url: String): String {
        val out = StringBuilder(url.length + 16)
        for (ch in url) {
            when (ch) {
                ' ' -> out.append("%20")
                '[' -> out.append("%5B")
                ']' -> out.append("%5D")
                '{' -> out.append("%7B")
                '}' -> out.append("%7D")
                '|' -> out.append("%7C")
                '^' -> out.append("%5E")
                '`' -> out.append("%60")
                '\\' -> out.append("%5C")
                '<' -> out.append("%3C")
                '>' -> out.append("%3E")
                '"' -> out.append("%22")
                else -> out.append(ch)
            }
        }
        return out.toString()
    }
}

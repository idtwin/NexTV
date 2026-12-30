package com.nextv.data.iptv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import javax.inject.Inject
import javax.inject.Singleton

data class ParsedM3uChannel(
    val name: String,
    val streamUrl: String,
    val tvgId: String? = null,
    val tvgName: String? = null,
    val logoUrl: String? = null,
    val groupTitle: String? = null,
    val channelNumber: Int? = null,
)

/**
 * Streams M3U / M3U_PLUS playlists line-by-line on [Dispatchers.IO] without buffering
 * full playlist files in memory, emitting bounded batches via [onBatch].
 */
@Singleton
class M3uStreamingParser @Inject constructor() {

    private data class PendingExtInf(
        val name: String,
        val tvgId: String?,
        val tvgName: String?,
        val logoUrl: String?,
        val groupTitle: String?,
        val channelNumber: Int?,
    )

    suspend fun parse(
        inputStream: InputStream,
        batchSize: Int = DEFAULT_BATCH_SIZE,
        onHeaderEpgUrls: ((List<String>) -> Unit)? = null,
        onBatch: suspend (List<ParsedM3uChannel>) -> Unit,
    ): Int = withContext(Dispatchers.IO) {
        parseOnCurrentContext(
            inputStream = inputStream,
            batchSize = batchSize,
            onHeaderEpgUrls = onHeaderEpgUrls,
            onBatch = onBatch,
        )
    }

    /**
     * Parses an M3U / M3U_PLUS stream on the caller's coroutine dispatcher so callers running
     * inside Room's `database.withTransaction { ... }` never hop off the pinned transaction thread.
     */
    suspend fun parseOnCurrentContext(
        inputStream: InputStream,
        batchSize: Int = DEFAULT_BATCH_SIZE,
        onHeaderEpgUrls: ((List<String>) -> Unit)? = null,
        onBatch: suspend (List<ParsedM3uChannel>) -> Unit,
    ): Int {
        require(batchSize > 0) { "batchSize must be > 0" }

        val decompressed = GzipStreamDetector.wrapIfGzipped(inputStream)
        val batch = ArrayList<ParsedM3uChannel>(batchSize)
        var totalCount = 0
        var pendingExtInf: PendingExtInf? = null
        var pendingExtGrp: String? = null
        var isFirstLine = true

        BufferedReader(InputStreamReader(decompressed, Charsets.UTF_8)).use { reader ->
            while (true) {
                currentCoroutineContext().ensureActive()
                var line = reader.readLine() ?: break
                if (isFirstLine) {
                    isFirstLine = false
                    line = line.removePrefix(UTF8_BOM)
                }
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue

                when {
                    trimmed.startsWith(EXTM3U_PREFIX, ignoreCase = true) -> {
                        if (onHeaderEpgUrls != null) {
                            val urls = extractHeaderEpgUrls(trimmed)
                            if (urls.isNotEmpty()) {
                                onHeaderEpgUrls(urls)
                            }
                        }
                    }
                    trimmed.startsWith(EXTINF_PREFIX, ignoreCase = true) -> {
                        pendingExtInf = parseExtInfLine(trimmed.substring(EXTINF_PREFIX.length))
                    }
                    trimmed.startsWith(EXTGRP_PREFIX, ignoreCase = true) -> {
                        val grp = trimmed.substring(EXTGRP_PREFIX.length).trim()
                        if (grp.isNotEmpty()) {
                            pendingExtGrp = grp
                        }
                    }
                    trimmed.startsWith('#') -> Unit
                    else -> {
                        val meta = pendingExtInf
                        val resolvedGroup = meta?.groupTitle?.takeIf { it.isNotBlank() } ?: pendingExtGrp
                        val resolvedName = meta?.name?.takeIf { it.isNotBlank() }
                            ?: meta?.tvgName?.takeIf { it.isNotBlank() }
                            ?: fallbackNameFromUrl(trimmed)

                        val sequentialNumber = totalCount + 1
                        val resolvedNumber = meta?.channelNumber?.takeIf { it > 0 } ?: sequentialNumber

                        batch.add(
                            ParsedM3uChannel(
                                name = resolvedName,
                                streamUrl = trimmed,
                                tvgId = meta?.tvgId,
                                tvgName = meta?.tvgName,
                                logoUrl = meta?.logoUrl,
                                groupTitle = resolvedGroup,
                                channelNumber = resolvedNumber,
                            ),
                        )
                        totalCount++
                        pendingExtInf = null
                        pendingExtGrp = null

                        if (batch.size >= batchSize) {
                            onBatch(batch.toList())
                            batch.clear()
                        }
                    }
                }
            }
        }

        if (batch.isNotEmpty()) {
            onBatch(batch.toList())
            batch.clear()
        }

        return totalCount
    }

    fun extractHeaderEpgUrls(extM3uLine: String): List<String> {
        val clean = extM3uLine.removePrefix(UTF8_BOM).trim()
        if (!clean.startsWith(EXTM3U_PREFIX, ignoreCase = true)) return emptyList()
        val attrs = parseAttributes(clean.substring(EXTM3U_PREFIX.length))
        val rawValues = listOfNotNull(
            attrs["url-tvg"],
            attrs["x-tvg-url"],
            attrs["tvg-url"],
        )
        return rawValues
            .flatMap { it.split(',') }
            .map { it.trim() }
            .filter {
                it.startsWith("http://", ignoreCase = true) ||
                    it.startsWith("https://", ignoreCase = true)
            }
            .distinct()
    }

    private fun parseExtInfLine(payload: String): PendingExtInf {
        val splitIndex = findFinalUnquotedComma(payload)
        val header = if (splitIndex >= 0) payload.substring(0, splitIndex) else payload
        val trailingName = if (splitIndex >= 0) payload.substring(splitIndex + 1).trim() else ""

        val attrs = parseAttributes(header)
        val tvgId = attrs["tvg-id"]
        val tvgName = attrs["tvg-name"]
        val logoUrl = attrs["tvg-logo"]
        val groupTitle = attrs["group-title"]
        val channelNumber = (attrs["tvg-chno"] ?: attrs["channel-number"])
            ?.toIntOrNull()
            ?.takeIf { it > 0 }

        return PendingExtInf(
            name = trailingName.ifBlank { tvgName.orEmpty() },
            tvgId = tvgId,
            tvgName = tvgName,
            logoUrl = logoUrl,
            groupTitle = groupTitle,
            channelNumber = channelNumber,
        )
    }

    private fun findFinalUnquotedComma(input: String): Int {
        var activeQuote: Char? = null
        var lastCommaIndex = -1
        for (index in input.indices) {
            val ch = input[index]
            if (activeQuote == null) {
                when (ch) {
                    '"', '\'' -> activeQuote = ch
                    ',' -> lastCommaIndex = index
                }
            } else if (ch == activeQuote) {
                activeQuote = null
            }
        }
        return lastCommaIndex
    }

    private fun parseAttributes(header: String): Map<String, String> {
        val result = HashMap<String, String>()
        var index = 0
        val length = header.length

        while (index < length) {
            while (index < length && header[index].isWhitespace()) {
                index++
            }
            if (index >= length) break

            val keyStart = index
            while (index < length && header[index] != '=' && !header[index].isWhitespace()) {
                index++
            }
            if (index >= length || header[index] != '=') {
                continue
            }

            val key = header.substring(keyStart, index).trim().lowercase()
            index++ // skip '='
            if (index >= length) break

            val value: String
            val quote = header[index]
            if (quote == '"' || quote == '\'') {
                index++
                val valueStart = index
                while (index < length && header[index] != quote) {
                    index++
                }
                value = header.substring(valueStart, index).trim()
                if (index < length && header[index] == quote) {
                    index++
                }
            } else {
                val valueStart = index
                while (index < length && !header[index].isWhitespace()) {
                    index++
                }
                value = header.substring(valueStart, index).trim()
            }

            if (key.isNotEmpty() && value.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }

    private fun fallbackNameFromUrl(url: String): String {
        val candidate = url
            .substringBefore('?')
            .substringBefore('#')
            .trimEnd('/')
            .substringAfterLast('/')
            .trim()
        return candidate.ifBlank { "Live Channel" }
    }

    companion object {
        const val DEFAULT_BATCH_SIZE = 500
        private const val UTF8_BOM = "\uFEFF"
        private const val EXTM3U_PREFIX = "#EXTM3U"
        private const val EXTINF_PREFIX = "#EXTINF:"
        private const val EXTGRP_PREFIX = "#EXTGRP:"
    }
}

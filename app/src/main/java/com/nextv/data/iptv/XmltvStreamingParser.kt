package com.nextv.data.iptv

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

data class ParsedXmltvProgram(
    val channelId: String,
    val title: String,
    val description: String? = null,
    val category: String? = null,
    val iconUrl: String? = null,
    val startEpoch: Long,
    val endEpoch: Long,
)

data class XmltvChannelScanResult(
    val channels: List<XmltvChannelEntry>,
    val hasExplicitChannelTags: Boolean,
)

/**
 * Streams XMLTV feeds via [XmlPullParser] on [Dispatchers.IO] without building a DOM tree,
 * filtering out stale/far-future programs and emitting bounded batches via [onBatch].
 */
@Singleton
class XmltvStreamingParser internal constructor(
    private val pullParserFactory: () -> XmlPullParser,
) {
    @Inject
    constructor() : this({ Xml.newPullParser() })

    suspend fun parse(
        inputStream: InputStream,
        nowEpochMillis: Long = System.currentTimeMillis(),
        pastWindowMillis: Long = DEFAULT_PAST_WINDOW_MILLIS,
        futureWindowMillis: Long = DEFAULT_FUTURE_WINDOW_MILLIS,
        timeOffsetMillis: Long = 0L,
        batchSize: Int = DEFAULT_BATCH_SIZE,
        onBatch: suspend (List<ParsedXmltvProgram>) -> Unit,
    ): Int = withContext(Dispatchers.IO) {
        parseInternal(
            inputStream = inputStream,
            allowedChannelIds = null,
            nowEpochMillis = nowEpochMillis,
            pastWindowMillis = pastWindowMillis,
            futureWindowMillis = futureWindowMillis,
            timeOffsetMillis = timeOffsetMillis,
            batchSize = batchSize,
            onBatch = onBatch,
        )
    }

    /**
     * Streams a raw (plain XML or gzipped XML) input stream directly to a temp file in [cacheDir]
     * using bounded IO buffers so full XMLTV payloads never reside in RAM.
     */
    suspend fun streamToTempFile(
        inputStream: InputStream,
        cacheDir: File,
        prefix: String = "epg_feed_",
    ): File = withContext(Dispatchers.IO) {
        if (!cacheDir.exists()) {
            cacheDir.mkdirs()
        }
        val tempFile = File.createTempFile(prefix, ".tmp", cacheDir)
        try {
            val buffer = ByteArray(STREAM_COPY_BUFFER_BYTES)
            FileOutputStream(tempFile).use { out ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = inputStream.read(buffer)
                    if (read == -1) break
                    out.write(buffer, 0, read)
                }
                out.flush()
            }
            tempFile
        } catch (t: Throwable) {
            runCatching { tempFile.delete() }
            throw t
        }
    }

    /**
     * Pass 1 of two-pass XMLTV streaming: reads only `<channel id="..."><display-name>...</display-name></channel>`
     * elements from [file] without allocating `<programme>` objects.
     */
    suspend fun parseChannelsFromFile(file: File): XmltvChannelScanResult = withContext(Dispatchers.IO) {
        val channelsById = LinkedHashMap<String, MutableList<String>>()
        var hasExplicitChannelTags = false

        FileInputStream(file).use { rawStream ->
            val decompressed = GzipStreamDetector.wrapXmlStream(rawStream)
            decompressed.use { stream ->
                val parser = pullParserFactory().apply {
                    setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                    setInput(stream, null)
                }

                var inChannel = false
                var inDisplayName = false
                var currentId = ""
                val textBuffer = StringBuilder()

                var eventCounter = 0
                var eventType = parser.eventType
                while (eventType != XmlPullParser.END_DOCUMENT) {
                    if ((++eventCounter and 0xFF) == 0) {
                        currentCoroutineContext().ensureActive()
                    }
                    when (eventType) {
                        XmlPullParser.START_TAG -> {
                            val tag = parser.name
                            when {
                                !inChannel && tag == TAG_PROGRAMME && hasExplicitChannelTags -> {
                                    // XMLTV spec places <channel> declarations before <programme> entries.
                                    // Stop immediately so Pass 1 does not decompress tens of MB of programmes.
                                    break
                                }
                                !inChannel && tag == TAG_CHANNEL -> {
                                    hasExplicitChannelTags = true
                                    inChannel = true
                                    currentId = parser.getAttributeValue(null, ATTR_ID)?.trim().orEmpty()
                                    if (currentId.isNotEmpty()) {
                                        channelsById.getOrPut(currentId) { mutableListOf() }
                                    }
                                }
                                inChannel && tag == TAG_DISPLAY_NAME -> {
                                    inDisplayName = true
                                    textBuffer.setLength(0)
                                }
                            }
                        }

                        XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                            if (inChannel && inDisplayName) {
                                textBuffer.append(parser.text)
                            }
                        }

                        XmlPullParser.END_TAG -> {
                            val tag = parser.name
                            if (inChannel && inDisplayName && tag == TAG_DISPLAY_NAME) {
                                val displayName = textBuffer.toString().trim()
                                if (currentId.isNotEmpty() && displayName.isNotEmpty()) {
                                    val list = channelsById.getOrPut(currentId) { mutableListOf() }
                                    if (displayName !in list) {
                                        list.add(displayName)
                                    }
                                }
                                inDisplayName = false
                                textBuffer.setLength(0)
                            } else if (inChannel && tag == TAG_CHANNEL) {
                                inChannel = false
                                inDisplayName = false
                                currentId = ""
                            }
                        }
                    }
                    eventType = parser.next()
                }
            }
        }

        val entries = channelsById.entries.map { (id, names) ->
            XmltvChannelEntry(
                id = id,
                displayNames = names.ifEmpty { listOf(id) },
            )
        }
        XmltvChannelScanResult(
            channels = entries,
            hasExplicitChannelTags = hasExplicitChannelTags,
        )
    }

    /**
     * Pass 2 of two-pass XMLTV streaming: reads `<programme>` elements from [file], immediately
     * discarding any whose `channel` is not in [allowedChannelIds] (when non-null) or outside
     * `[nowEpochMillis - pastWindowMillis, nowEpochMillis + futureWindowMillis]`.
     */
    suspend fun parseProgrammesFromFile(
        file: File,
        allowedChannelIds: Set<String>?,
        nowEpochMillis: Long = System.currentTimeMillis(),
        pastWindowMillis: Long = TWO_PASS_PAST_WINDOW_MILLIS,
        futureWindowMillis: Long = TWO_PASS_FUTURE_WINDOW_MILLIS,
        timeOffsetMillis: Long = 0L,
        batchSize: Int = DEFAULT_BATCH_SIZE,
        onBatch: suspend (List<ParsedXmltvProgram>) -> Unit,
    ): Int = withContext(Dispatchers.IO) {
        parseProgrammesFromFileOnCurrentContext(
            file = file,
            allowedChannelIds = allowedChannelIds,
            nowEpochMillis = nowEpochMillis,
            pastWindowMillis = pastWindowMillis,
            futureWindowMillis = futureWindowMillis,
            timeOffsetMillis = timeOffsetMillis,
            batchSize = batchSize,
            onBatch = onBatch,
        )
    }

    /**
     * Parses XMLTV `<programme>` entries on the caller's coroutine dispatcher so callers running
     * inside Room's `database.withTransaction { ... }` never hop off the pinned transaction thread.
     */
    suspend fun parseProgrammesFromFileOnCurrentContext(
        file: File,
        allowedChannelIds: Set<String>?,
        nowEpochMillis: Long = System.currentTimeMillis(),
        pastWindowMillis: Long = TWO_PASS_PAST_WINDOW_MILLIS,
        futureWindowMillis: Long = TWO_PASS_FUTURE_WINDOW_MILLIS,
        timeOffsetMillis: Long = 0L,
        batchSize: Int = DEFAULT_BATCH_SIZE,
        onBatch: suspend (List<ParsedXmltvProgram>) -> Unit,
    ): Int {
        if (allowedChannelIds != null && allowedChannelIds.isEmpty()) {
            return 0
        }
        return FileInputStream(file).use { rawStream ->
            parseInternal(
                inputStream = rawStream,
                allowedChannelIds = allowedChannelIds,
                nowEpochMillis = nowEpochMillis,
                pastWindowMillis = pastWindowMillis,
                futureWindowMillis = futureWindowMillis,
                timeOffsetMillis = timeOffsetMillis,
                batchSize = batchSize,
                onBatch = onBatch,
            )
        }
    }

    /**
     * Temp-file-backed two-pass XMLTV streaming parser supporting both plain `.xml` and gzipped
     * `.xml.gz` feeds (detected by magic bytes). Guarantees temp file cleanup in `finally`.
     */
    suspend fun parseTwoPassFromStream(
        inputStream: InputStream,
        cacheDir: File,
        nowEpochMillis: Long = System.currentTimeMillis(),
        pastWindowMillis: Long = TWO_PASS_PAST_WINDOW_MILLIS,
        futureWindowMillis: Long = TWO_PASS_FUTURE_WINDOW_MILLIS,
        timeOffsetMillis: Long = 0L,
        batchSize: Int = DEFAULT_BATCH_SIZE,
        resolveAllowedChannelIds: suspend (XmltvChannelScanResult) -> Set<String>?,
        onBatch: suspend (List<ParsedXmltvProgram>) -> Unit,
    ): Int = withContext(Dispatchers.IO) {
        val tempFile = streamToTempFile(inputStream = inputStream, cacheDir = cacheDir)
        try {
            val scanResult = parseChannelsFromFile(tempFile)
            val allowedIds = resolveAllowedChannelIds(scanResult)
            if (allowedIds != null && allowedIds.isEmpty()) {
                0
            } else {
                parseProgrammesFromFile(
                    file = tempFile,
                    allowedChannelIds = allowedIds,
                    nowEpochMillis = nowEpochMillis,
                    pastWindowMillis = pastWindowMillis,
                    futureWindowMillis = futureWindowMillis,
                    timeOffsetMillis = timeOffsetMillis,
                    batchSize = batchSize,
                    onBatch = onBatch,
                )
            }
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private suspend fun parseInternal(
        inputStream: InputStream,
        allowedChannelIds: Set<String>?,
        nowEpochMillis: Long,
        pastWindowMillis: Long,
        futureWindowMillis: Long,
        timeOffsetMillis: Long,
        batchSize: Int,
        onBatch: suspend (List<ParsedXmltvProgram>) -> Unit,
    ): Int {
        require(batchSize > 0) { "batchSize must be > 0" }

        val allowedExact = allowedChannelIds?.mapTo(HashSet(allowedChannelIds.size)) { it.trim() }
        val allowedLower = allowedChannelIds?.mapTo(HashSet(allowedChannelIds.size)) { it.trim().lowercase() }
        val windowStart = nowEpochMillis - pastWindowMillis
        val windowEnd = nowEpochMillis + futureWindowMillis
        val decompressed = GzipStreamDetector.wrapXmlStream(inputStream)
        val parser = pullParserFactory().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(decompressed, null)
        }

        val batch = ArrayList<ParsedXmltvProgram>(batchSize)
        var totalCount = 0

        var inProgramme = false
        var acceptProgramme = false
        var currentChannelId = ""
        var currentStartEpoch = 0L
        var currentEndEpoch = 0L
        var currentTitle: String? = null
        var currentDesc: String? = null
        var currentCategory: String? = null
        var currentIconUrl: String? = null
        var activeChildTag: String? = null
        val textBuffer = StringBuilder()

        decompressed.use {
            var eventCounter = 0
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if ((++eventCounter and 0xFF) == 0) {
                    currentCoroutineContext().ensureActive()
                }
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val tagName = parser.name
                        if (!inProgramme) {
                            if (tagName == TAG_PROGRAMME) {
                                inProgramme = true
                                currentChannelId = parser.getAttributeValue(null, ATTR_CHANNEL)?.trim().orEmpty()
                                val channelAllowed = currentChannelId.isNotEmpty() &&
                                    (
                                        allowedExact == null ||
                                            currentChannelId in allowedExact ||
                                            currentChannelId.lowercase() in allowedLower!!
                                        )
                                if (channelAllowed) {
                                    val rawStart = parseXmltvTimestamp(parser.getAttributeValue(null, ATTR_START))
                                    val rawStop = parseXmltvTimestamp(parser.getAttributeValue(null, ATTR_STOP))
                                    val start = rawStart?.plus(timeOffsetMillis)
                                    val stop = rawStop?.plus(timeOffsetMillis)
                                    acceptProgramme = start != null &&
                                        stop != null &&
                                        stop > start &&
                                        stop > windowStart &&
                                        start < windowEnd
                                    if (acceptProgramme) {
                                        currentStartEpoch = start!!
                                        currentEndEpoch = stop!!
                                        currentTitle = null
                                        currentDesc = null
                                        currentCategory = null
                                        currentIconUrl = null
                                        activeChildTag = null
                                        textBuffer.setLength(0)
                                    }
                                } else {
                                    acceptProgramme = false
                                }
                                if (!acceptProgramme) {
                                    var depth = 1
                                    while (depth > 0) {
                                        if ((++eventCounter and 0xFF) == 0) {
                                            currentCoroutineContext().ensureActive()
                                        }
                                        when (parser.next()) {
                                            XmlPullParser.START_TAG -> depth++
                                            XmlPullParser.END_TAG -> depth--
                                            XmlPullParser.END_DOCUMENT -> {
                                                eventType = XmlPullParser.END_DOCUMENT
                                                break
                                            }
                                        }
                                    }
                                    inProgramme = false
                                    acceptProgramme = false
                                    activeChildTag = null
                                    if (eventType != XmlPullParser.END_DOCUMENT) {
                                        eventType = parser.next()
                                    }
                                    continue
                                }
                            }
                        } else if (acceptProgramme) {
                            when (tagName) {
                                TAG_ICON -> {
                                    if (currentIconUrl == null) {
                                        currentIconUrl = parser.getAttributeValue(null, ATTR_SRC)
                                            ?.trim()
                                            ?.takeIf { it.isNotEmpty() }
                                    }
                                }
                                TAG_TITLE, TAG_DESC, TAG_CATEGORY -> {
                                    activeChildTag = tagName
                                    textBuffer.setLength(0)
                                }
                            }
                        }
                    }

                    XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                        if (inProgramme && acceptProgramme && activeChildTag != null) {
                            textBuffer.append(parser.text)
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        val tagName = parser.name
                        if (inProgramme) {
                            if (acceptProgramme && tagName == activeChildTag) {
                                val value = textBuffer.toString().trim().takeIf { it.isNotEmpty() }
                                when (activeChildTag) {
                                    TAG_TITLE -> if (currentTitle == null) currentTitle = value
                                    TAG_DESC -> if (currentDesc == null) currentDesc = value
                                    TAG_CATEGORY -> if (currentCategory == null) currentCategory = value
                                }
                                activeChildTag = null
                                textBuffer.setLength(0)
                            }
                            if (tagName == TAG_PROGRAMME) {
                                val resolvedTitle = currentTitle?.takeIf { it.isNotBlank() }
                                if (acceptProgramme && resolvedTitle != null) {
                                    batch.add(
                                        ParsedXmltvProgram(
                                            channelId = currentChannelId,
                                            title = resolvedTitle,
                                            description = currentDesc,
                                            category = currentCategory,
                                            iconUrl = currentIconUrl,
                                            startEpoch = currentStartEpoch,
                                            endEpoch = currentEndEpoch,
                                        ),
                                    )
                                    totalCount++
                                    if (batch.size >= batchSize) {
                                        onBatch(batch.toList())
                                        batch.clear()
                                    }
                                }
                                inProgramme = false
                                acceptProgramme = false
                                activeChildTag = null
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
        }

        if (batch.isNotEmpty()) {
            onBatch(batch.toList())
            batch.clear()
        }

        return totalCount
    }

    companion object {
        const val DEFAULT_PAST_WINDOW_MILLIS = 2L * 60 * 60 * 1000L
        const val DEFAULT_FUTURE_WINDOW_MILLIS = 48L * 60 * 60 * 1000L
        const val TWO_PASS_PAST_WINDOW_MILLIS = 6L * 60 * 60 * 1000L
        const val TWO_PASS_FUTURE_WINDOW_MILLIS = 48L * 60 * 60 * 1000L
        const val DEFAULT_BATCH_SIZE = 1_000
        private const val STREAM_COPY_BUFFER_BYTES = 64 * 1024

        private const val TAG_CHANNEL = "channel"
        private const val TAG_DISPLAY_NAME = "display-name"
        private const val TAG_PROGRAMME = "programme"
        private const val TAG_TITLE = "title"
        private const val TAG_DESC = "desc"
        private const val TAG_CATEGORY = "category"
        private const val TAG_ICON = "icon"
        private const val ATTR_ID = "id"
        private const val ATTR_START = "start"
        private const val ATTR_STOP = "stop"
        private const val ATTR_CHANNEL = "channel"
        private const val ATTR_SRC = "src"

        fun parseXmltvTimestamp(raw: String?): Long? {
            if (raw == null) return null
            var startIdx = 0
            var endIdx = raw.length
            while (startIdx < endIdx && raw[startIdx] <= ' ') startIdx++
            while (endIdx > startIdx && raw[endIdx - 1] <= ' ') endIdx--
            if (endIdx - startIdx < 12) return null

            val year = parseAsciiDigits(raw, startIdx, 4)
            val month = parseAsciiDigits(raw, startIdx + 4, 2)
            val day = parseAsciiDigits(raw, startIdx + 6, 2)
            val hour = parseAsciiDigits(raw, startIdx + 8, 2)
            val minute = parseAsciiDigits(raw, startIdx + 10, 2)
            if (year < 0 || month !in 1..12 || hour !in 0..23 || minute !in 0..59) return null

            val maxDay = daysInMonth(year, month)
            if (day !in 1..maxDay) return null

            var pos = startIdx + 12
            val second = if (pos < endIdx && raw[pos] in '0'..'9') {
                if (pos + 2 > endIdx) return null
                val sec = parseAsciiDigits(raw, pos, 2)
                if (sec !in 0..59) return null
                pos += 2
                sec
            } else {
                0
            }

            while (pos < endIdx && raw[pos] <= ' ') pos++

            val rem = endIdx - pos
            val offsetSeconds = when {
                rem == 0 -> 0
                rem == 1 && (raw[pos] == 'Z' || raw[pos] == 'z') -> 0
                rem == 3 &&
                    raw[pos].equals('U', ignoreCase = true) &&
                    raw[pos + 1].equals('T', ignoreCase = true) &&
                    raw[pos + 2].equals('C', ignoreCase = true) -> 0
                else -> parseOffsetSeconds(raw, pos, rem) ?: return null
            }

            val y = if (month <= 2) year - 1 else year
            val era = if (y >= 0) y / 400 else (y - 399) / 400
            val yoe = y - era * 400
            val mp = month + if (month > 2) -3 else 9
            val doy = (153 * mp + 2) / 5 + day - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            val days = era.toLong() * 146_097L + doe.toLong() - 719_468L
            return (days * 86_400L + hour * 3_600L + minute * 60L + second - offsetSeconds) * 1_000L
        }

        private fun parseAsciiDigits(s: String, offset: Int, count: Int): Int {
            var value = 0
            for (i in 0 until count) {
                val digit = s[offset + i] - '0'
                if (digit !in 0..9) return -1
                value = value * 10 + digit
            }
            return value
        }

        private fun daysInMonth(year: Int, month: Int): Int = when (month) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
            else -> 0
        }

        private fun parseOffsetSeconds(s: String, pos: Int, rem: Int): Int? {
            val sign = when (s[pos]) {
                '+' -> 1
                '-' -> -1
                else -> return null
            }
            val hours: Int
            val minutes: Int
            if (rem == 5) {
                hours = parseAsciiDigits(s, pos + 1, 2)
                minutes = parseAsciiDigits(s, pos + 3, 2)
            } else if (rem == 6 && s[pos + 3] == ':') {
                hours = parseAsciiDigits(s, pos + 1, 2)
                minutes = parseAsciiDigits(s, pos + 4, 2)
            } else {
                return null
            }
            if (hours !in 0..18 || minutes !in 0..59 || (hours == 18 && minutes > 0)) return null
            return sign * (hours * 3_600 + minutes * 60)
        }
    }
}

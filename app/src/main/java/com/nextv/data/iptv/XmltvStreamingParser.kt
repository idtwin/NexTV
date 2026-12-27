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
import java.time.LocalDateTime
import java.time.ZoneOffset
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
        require(batchSize > 0) { "batchSize must be > 0" }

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
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                currentCoroutineContext().ensureActive()
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val tagName = parser.name
                        if (!inProgramme) {
                            if (tagName == TAG_PROGRAMME) {
                                inProgramme = true
                                currentChannelId = parser.getAttributeValue(null, ATTR_CHANNEL)?.trim().orEmpty()
                                val rawStart = parseXmltvTimestamp(parser.getAttributeValue(null, ATTR_START))
                                val rawStop = parseXmltvTimestamp(parser.getAttributeValue(null, ATTR_STOP))
                                val start = rawStart?.plus(timeOffsetMillis)
                                val stop = rawStop?.plus(timeOffsetMillis)
                                acceptProgramme = currentChannelId.isNotEmpty() &&
                                    start != null &&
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

        totalCount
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

                var eventType = parser.eventType
                while (eventType != XmlPullParser.END_DOCUMENT) {
                    currentCoroutineContext().ensureActive()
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
        if (allowedChannelIds != null && allowedChannelIds.isEmpty()) {
            return@withContext 0
        }
        FileInputStream(file).use { rawStream ->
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
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                currentCoroutineContext().ensureActive()
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val tagName = parser.name
                        if (!inProgramme) {
                            if (tagName == TAG_PROGRAMME) {
                                inProgramme = true
                                currentChannelId = parser.getAttributeValue(null, ATTR_CHANNEL)?.trim().orEmpty()
                                val channelAllowed = currentChannelId.isNotEmpty() &&
                                    (allowedLower == null || currentChannelId.lowercase() in allowedLower)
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
        private const val STREAM_COPY_BUFFER_BYTES = 16 * 1024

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

        private val TIMESTAMP_REGEX = Regex(
            "^(\\d{4})(\\d{2})(\\d{2})(\\d{2})(\\d{2})(\\d{2})?(?:\\s*(Z|UTC|[+-]\\d{2}:?\\d{2}))?$",
            RegexOption.IGNORE_CASE,
        )

        fun parseXmltvTimestamp(raw: String?): Long? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null

            val match = TIMESTAMP_REGEX.matchEntire(trimmed) ?: return null
            val year = match.groupValues[1].toIntOrNull() ?: return null
            val month = match.groupValues[2].toIntOrNull() ?: return null
            val day = match.groupValues[3].toIntOrNull() ?: return null
            val hour = match.groupValues[4].toIntOrNull() ?: return null
            val minute = match.groupValues[5].toIntOrNull() ?: return null
            val second = match.groupValues[6].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
            val offsetPart = match.groupValues[7].trim()

            return runCatching {
                val dateTime = LocalDateTime.of(year, month, day, hour, minute, second)
                val zoneOffset = parseZoneOffset(offsetPart) ?: return null
                dateTime.toInstant(zoneOffset).toEpochMilli()
            }.getOrNull()
        }

        private fun parseZoneOffset(rawOffset: String): ZoneOffset? {
            if (rawOffset.isEmpty() ||
                rawOffset.equals("Z", ignoreCase = true) ||
                rawOffset.equals("UTC", ignoreCase = true)
            ) {
                return ZoneOffset.UTC
            }
            val normalized = rawOffset.replace(":", "")
            if (normalized.length != 5) return null
            val sign = when (normalized[0]) {
                '+' -> 1
                '-' -> -1
                else -> return null
            }
            val hours = normalized.substring(1, 3).toIntOrNull() ?: return null
            val minutes = normalized.substring(3, 5).toIntOrNull() ?: return null
            if (hours > 18 || minutes > 59) return null
            return ZoneOffset.ofTotalSeconds(sign * (hours * 3600 + minutes * 60))
        }
    }
}

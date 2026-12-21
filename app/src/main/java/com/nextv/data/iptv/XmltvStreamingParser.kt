package com.nextv.data.iptv

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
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
        val decompressed = GzipStreamDetector.wrapIfGzipped(inputStream)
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

    companion object {
        const val DEFAULT_PAST_WINDOW_MILLIS = 2L * 60 * 60 * 1000L
        const val DEFAULT_FUTURE_WINDOW_MILLIS = 48L * 60 * 60 * 1000L
        const val DEFAULT_BATCH_SIZE = 1_000

        private const val TAG_PROGRAMME = "programme"
        private const val TAG_TITLE = "title"
        private const val TAG_DESC = "desc"
        private const val TAG_CATEGORY = "category"
        private const val TAG_ICON = "icon"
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

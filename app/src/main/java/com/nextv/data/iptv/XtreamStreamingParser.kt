package com.nextv.data.iptv

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.nio.charset.StandardCharsets

/**
 * Pure-Kotlin zero-dependency streaming JSON parser for Xtream Codes `get_live_streams`.
 *
 * Reads the response token-by-token from an [InputStream] with a bounded 64 KB buffer and emits
 * [XtreamLiveStream] objects in fixed-size batches so 10,000–50,000+ channel playlists never
 * materialize the full JSON string or DOM tree in memory.
 */
object XtreamStreamingParser {
    const val DEFAULT_BATCH_SIZE: Int = 500
    private const val BUFFER_SIZE_CHARS: Int = 64 * 1024
    private const val CANCEL_CHECK_INTERVAL: Int = 128

    suspend fun parseLiveStreamsBatched(
        inputStream: InputStream,
        batchSize: Int = DEFAULT_BATCH_SIZE,
        onBatch: suspend (List<XtreamLiveStream>) -> Unit,
    ): Int {
        val safeBatchSize = batchSize.coerceAtLeast(1)
        val decompressed = GzipStreamDetector.wrapIfGzipped(inputStream)
        val reader = JsonStreamReader(
            BufferedReader(InputStreamReader(decompressed, StandardCharsets.UTF_8), BUFFER_SIZE_CHARS),
        )
        reader.skipBomAndWhitespace()
        val firstToken = reader.peek()
        if (firstToken != '['.code && firstToken != '{'.code) {
            return 0
        }
        val isObjectMap = firstToken == '{'.code
        val endToken = if (isObjectMap) '}'.code else ']'.code
        reader.read() // consume '[' or '{'

        val batch = ArrayList<XtreamLiveStream>(safeBatchSize)
        val keyBuf = StringBuilder(32)
        var totalCount = 0
        var seenSinceCancelCheck = 0

        while (true) {
            reader.skipWhitespace()
            val ch = reader.peek()
            if (ch == -1 || ch == endToken) {
                break
            }
            if (ch == ','.code) {
                reader.read()
                continue
            }
            if (isObjectMap) {
                // PHP array_filter() Xtream panels often emit {"0": {...}, "2": {...}} instead of a JSON array.
                if (ch != '"'.code) {
                    reader.skipValue()
                    continue
                }
                reader.readStringInto(keyBuf)
                reader.skipWhitespace()
                if (reader.peek() == ':'.code) {
                    reader.read()
                }
                reader.skipWhitespace()
                if (reader.peek() == '{'.code) {
                    val stream = parseStreamObject(reader)
                    if (stream != null) {
                        batch.add(stream)
                        totalCount++
                        if (batch.size >= safeBatchSize) {
                            onBatch(batch.toList())
                            batch.clear()
                        }
                    }
                } else {
                    reader.skipValue()
                }
            } else {
                if (ch == '{'.code) {
                    val stream = parseStreamObject(reader)
                    if (stream != null) {
                        batch.add(stream)
                        totalCount++
                        if (batch.size >= safeBatchSize) {
                            onBatch(batch.toList())
                            batch.clear()
                        }
                    }
                } else {
                    reader.skipValue()
                }
            }

            seenSinceCancelCheck++
            if (seenSinceCancelCheck >= CANCEL_CHECK_INTERVAL) {
                currentCoroutineContext().ensureActive()
                seenSinceCancelCheck = 0
            }
        }

        if (batch.isNotEmpty()) {
            onBatch(batch.toList())
            batch.clear()
        }
        return totalCount
    }

    private fun parseStreamObject(reader: JsonStreamReader): XtreamLiveStream? {
        if (reader.read() != '{'.code) return null

        var streamId: String? = null
        var name: String? = null
        var num: Int? = null
        var streamIcon: String? = null
        var epgChannelId: String? = null
        var categoryId: String? = null
        var firstCategoryIdFromArray: String? = null
        var streamType: String? = null

        val keyBuf = StringBuilder(32)
        val valBuf = StringBuilder(128)

        while (true) {
            reader.skipWhitespace()
            val ch = reader.peek()
            if (ch == -1) break
            if (ch == '}'.code) {
                reader.read()
                break
            }
            if (ch == ','.code) {
                reader.read()
                continue
            }
            if (ch != '"'.code) {
                reader.skipValue()
                continue
            }

            reader.readStringInto(keyBuf)
            reader.skipWhitespace()
            if (reader.peek() == ':'.code) {
                reader.read()
            }
            reader.skipWhitespace()

            when (keyBuf.toString()) {
                "stream_id" -> streamId = reader.readScalarString(valBuf)
                "name" -> name = reader.readScalarString(valBuf)
                "num" -> num = reader.readFlexibleInt(valBuf)
                "stream_icon" -> streamIcon = reader.readScalarString(valBuf)
                "epg_channel_id" -> epgChannelId = reader.readScalarString(valBuf)
                "category_id" -> categoryId = reader.readScalarString(valBuf)
                "category_ids" -> {
                    val first = reader.readFirstArrayScalarString(valBuf)
                    if (firstCategoryIdFromArray == null && first != null) {
                        firstCategoryIdFromArray = first
                    }
                }
                "stream_type" -> streamType = reader.readScalarString(valBuf)
                else -> reader.skipValue()
            }
        }

        val cleanId = streamId ?: return null
        val cleanName = name ?: return null
        return XtreamLiveStream(
            streamId = cleanId,
            name = cleanName,
            num = num,
            streamIcon = streamIcon,
            epgChannelId = epgChannelId,
            categoryId = categoryId ?: firstCategoryIdFromArray,
            streamType = streamType,
        )
    }

    private class JsonStreamReader(
        private val reader: Reader,
    ) {
        private var pushedChar: Int = NO_CHAR

        fun peek(): Int {
            if (pushedChar == NO_CHAR) {
                pushedChar = reader.read()
            }
            return pushedChar
        }

        fun read(): Int {
            if (pushedChar != NO_CHAR) {
                val c = pushedChar
                pushedChar = NO_CHAR
                return c
            }
            return reader.read()
        }

        fun skipBomAndWhitespace() {
            if (peek() == 0xFEFF) {
                read()
            }
            skipWhitespace()
        }

        fun skipWhitespace() {
            while (true) {
                val c = peek()
                if (c == ' '.code || c == '\t'.code || c == '\n'.code || c == '\r'.code) {
                    read()
                } else {
                    break
                }
            }
        }

        fun readStringInto(out: StringBuilder) {
            out.setLength(0)
            if (read() != '"'.code) return
            while (true) {
                val c = read()
                if (c == -1 || c == '"'.code) break
                if (c == '\\'.code) {
                    val esc = read()
                    if (esc == -1) break
                    when (esc) {
                        '"'.code -> out.append('"')
                        '\\'.code -> out.append('\\')
                        '/'.code -> out.append('/')
                        'b'.code -> out.append('\b')
                        'f'.code -> out.append('\u000C')
                        'n'.code -> out.append('\n')
                        'r'.code -> out.append('\r')
                        't'.code -> out.append('\t')
                        'u'.code -> {
                            var code = 0
                            var valid = true
                            repeat(4) {
                                val h = read()
                                val d = hexValue(h)
                                if (d < 0) {
                                    valid = false
                                    return@repeat
                                }
                                code = (code shl 4) or d
                            }
                            if (valid) out.append(code.toChar())
                        }
                        else -> out.append(esc.toChar())
                    }
                } else {
                    out.append(c.toChar())
                }
            }
        }

        fun readScalarString(buf: StringBuilder): String? {
            skipWhitespace()
            val c = peek()
            if (c == -1) return null
            if (c == '"'.code) {
                readStringInto(buf)
                return cleanScalar(buf)
            }
            if (c == '{'.code || c == '['.code) {
                skipValue()
                return null
            }
            readBareTokenInto(buf)
            val raw = cleanScalar(buf) ?: return null
            return raw
        }

        fun readFlexibleInt(buf: StringBuilder): Int? {
            val raw = readScalarString(buf) ?: return null
            if (raw.equals("true", ignoreCase = true)) return 1
            if (raw.equals("false", ignoreCase = true)) return 0
            return raw.toIntOrNull() ?: raw.toDoubleOrNull()?.toInt()
        }

        fun readFirstArrayScalarString(buf: StringBuilder): String? {
            skipWhitespace()
            val c = peek()
            if (c != '['.code) {
                return readScalarString(buf)
            }
            read() // consume '['
            var first: String? = null
            while (true) {
                skipWhitespace()
                val next = peek()
                if (next == -1) break
                if (next == ']'.code) {
                    read()
                    break
                }
                if (next == ','.code) {
                    read()
                    continue
                }
                if (first == null) {
                    first = readScalarString(buf)
                } else {
                    skipValue()
                }
            }
            return first
        }

        private fun readBareTokenInto(out: StringBuilder) {
            out.setLength(0)
            while (true) {
                val c = peek()
                if (c == -1 || c == ','.code || c == '}'.code || c == ']'.code ||
                    c == ' '.code || c == '\t'.code || c == '\n'.code || c == '\r'.code
                ) {
                    break
                }
                out.append(read().toChar())
            }
        }

        fun skipValue() {
            skipWhitespace()
            when (val c = peek()) {
                -1 -> return
                '"'.code -> skipString()
                '{'.code -> skipComposite('{'.code, '}'.code)
                '['.code -> skipComposite('['.code, ']'.code)
                else -> {
                    while (true) {
                        val next = peek()
                        if (next == -1 || next == ','.code || next == '}'.code || next == ']'.code ||
                            next == ' '.code || next == '\t'.code || next == '\n'.code || next == '\r'.code
                        ) {
                            break
                        }
                        read()
                    }
                }
            }
        }

        private fun skipString() {
            if (read() != '"'.code) return
            while (true) {
                val c = read()
                if (c == -1 || c == '"'.code) break
                if (c == '\\'.code) {
                    if (read() == -1) break
                }
            }
        }

        private fun skipComposite(openChar: Int, closeChar: Int) {
            if (read() != openChar) return
            var depth = 1
            while (depth > 0) {
                val c = read()
                if (c == -1) break
                when (c) {
                    '"'.code -> {
                        // Already consumed opening quote; skip until unescaped closing quote
                        while (true) {
                            val sc = read()
                            if (sc == -1 || sc == '"'.code) break
                            if (sc == '\\'.code) {
                                if (read() == -1) break
                            }
                        }
                    }
                    openChar -> depth++
                    closeChar -> depth--
                }
            }
        }

        private fun cleanScalar(buf: StringBuilder): String? {
            var start = 0
            var end = buf.length
            while (start < end && buf[start].isWhitespace()) start++
            while (end > start && buf[end - 1].isWhitespace()) end--
            if (start >= end) return null
            val trimmed = buf.substring(start, end)
            return if (trimmed.equals("null", ignoreCase = true)) null else trimmed
        }

        private fun hexValue(c: Int): Int = when (c) {
            in '0'.code..'9'.code -> c - '0'.code
            in 'a'.code..'f'.code -> (c - 'a'.code) + 10
            in 'A'.code..'F'.code -> (c - 'A'.code) + 10
            else -> -1
        }

        companion object {
            private const val NO_CHAR = -2
        }
    }
}

package com.nextv.data.iptv

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets

class XtreamStreamingParserTest {

    @Test
    fun parsesEscapesFlexibleTypesNestedObjectsAndCategoryIdsFallback() = runBlocking {
        val json = """
            [
              {
                "num": "12",
                "name": "Sports \"HD\" \u2014 Live",
                "stream_type": "live",
                "stream_id": 1001,
                "stream_icon": "https://img.example.invalid\/sports.png",
                "epg_channel_id": "sports.hd",
                "category_id": null,
                "category_ids": [42, 99],
                "custom_meta": { "nested": [1, { "k": "v}ignored" }], "flag": true }
              },
              {
                "num": 15,
                "name": "News One",
                "stream_id": "2002",
                "stream_icon": "",
                "epg_channel_id": null,
                "category_id": "7"
              }
            ]
        """.trimIndent()

        val parsed = mutableListOf<XtreamLiveStream>()
        val count = XtreamStreamingParser.parseLiveStreamsBatched(
            inputStream = ByteArrayInputStream(json.toByteArray(StandardCharsets.UTF_8)),
            batchSize = 1,
        ) { batch ->
            assertEquals(1, batch.size)
            parsed.addAll(batch)
        }

        assertEquals(2, count)
        assertEquals(2, parsed.size)

        val first = parsed[0]
        assertEquals("1001", first.streamId)
        assertEquals("Sports \"HD\" \u2014 Live", first.name)
        assertEquals(12, first.num)
        assertEquals("https://img.example.invalid/sports.png", first.streamIcon)
        assertEquals("sports.hd", first.epgChannelId)
        assertEquals("42", first.categoryId)
        assertEquals("live", first.streamType)

        val second = parsed[1]
        assertEquals("2002", second.streamId)
        assertEquals("News One", second.name)
        assertEquals(15, second.num)
        assertNull(second.streamIcon)
        assertNull(second.epgChannelId)
        assertEquals("7", second.categoryId)
    }

    @Test
    fun parsesObjectKeyedPhpResponsesAndGzippedPayloads() = runBlocking {
        val objectJson = """
            {
              "0": {"num": 1, "name": "Alpha One", "stream_id": 101, "category_id": "10"},
              "5": {"num": 2, "name": "Beta Two", "stream_id": 202, "category_id": "20"},
              "meta": "ignored"
            }
        """.trimIndent()

        val objParsed = mutableListOf<XtreamLiveStream>()
        val objCount = XtreamStreamingParser.parseLiveStreamsBatched(
            inputStream = ByteArrayInputStream(objectJson.toByteArray(StandardCharsets.UTF_8)),
            batchSize = 10,
        ) { objParsed.addAll(it) }

        assertEquals(2, objCount)
        assertEquals(listOf("101", "202"), objParsed.map { it.streamId })
        assertEquals(listOf("Alpha One", "Beta Two"), objParsed.map { it.name })

        // Gzipped JSON array payload
        val arrayBytes = """[{"num":7,"name":"Gzipped Channel","stream_id":777,"category_id":"3"}]"""
            .toByteArray(StandardCharsets.UTF_8)
        val baos = java.io.ByteArrayOutputStream()
        java.util.zip.GZIPOutputStream(baos).use { it.write(arrayBytes) }
        val gzParsed = mutableListOf<XtreamLiveStream>()
        val gzCount = XtreamStreamingParser.parseLiveStreamsBatched(
            inputStream = ByteArrayInputStream(baos.toByteArray()),
            batchSize = 10,
        ) { gzParsed.addAll(it) }

        assertEquals(1, gzCount)
        assertEquals("777", gzParsed.single().streamId)
        assertEquals("Gzipped Channel", gzParsed.single().name)
    }

    @Test
    fun returnsZeroForErrorObjectOrEmptyPayload() = runBlocking {
        val errorJson = """{"user_info":{"auth":0}}"""
        val errCount = XtreamStreamingParser.parseLiveStreamsBatched(
            ByteArrayInputStream(errorJson.toByteArray(StandardCharsets.UTF_8)),
        ) { throw AssertionError("Should not emit batches for non-array JSON") }
        assertEquals(0, errCount)

        val emptyCount = XtreamStreamingParser.parseLiveStreamsBatched(
            ByteArrayInputStream(ByteArray(0)),
        ) { throw AssertionError("Should not emit batches for empty payload") }
        assertEquals(0, emptyCount)
    }

    @Test
    fun streamsTwelveThousandChannelsInBoundedBatchesWithoutFullStringAllocation() = runBlocking {
        val total = 12_000
        val stream = SyntheticXtreamArrayInputStream(total)
        val batchSizes = mutableListOf<Int>()
        var seen = 0

        val parsedCount = XtreamStreamingParser.parseLiveStreamsBatched(
            inputStream = stream,
            batchSize = 500,
        ) { batch ->
            batchSizes.add(batch.size)
            assertTrue("Batch exceeded limit: ${batch.size}", batch.size <= 500)
            seen += batch.size
        }

        assertEquals(total, parsedCount)
        assertEquals(total, seen)
        assertEquals(24, batchSizes.size)
        assertTrue(batchSizes.all { it == 500 })
    }

    private class SyntheticXtreamArrayInputStream(
        private val totalItems: Int,
    ) : InputStream() {
        private var index = 0
        private var buffer = ByteArray(0)
        private var pos = 0
        private var done = false

        init {
            buffer = "[".toByteArray(StandardCharsets.UTF_8)
        }

        override fun read(): Int {
            val single = ByteArray(1)
            val n = read(single, 0, 1)
            return if (n == -1) -1 else (single[0].toInt() and 0xFF)
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (pos >= buffer.size) {
                if (done) return -1
                buffer = nextChunk()
                pos = 0
            }
            val copy = minOf(len, buffer.size - pos)
            System.arraycopy(buffer, pos, b, off, copy)
            pos += copy
            return copy
        }

        private fun nextChunk(): ByteArray {
            if (index >= totalItems) {
                done = true
                return "]".toByteArray(StandardCharsets.UTF_8)
            }
            val i = index++
            val prefix = if (i == 0) "" else ","
            val obj = """$prefix{"num":${i + 1},"name":"Channel $i HD","stream_id":${10_000 + i},"category_id":"${i % 40}","epg_channel_id":"ch.$i"}"""
            return obj.toByteArray(StandardCharsets.UTF_8)
        }
    }
}

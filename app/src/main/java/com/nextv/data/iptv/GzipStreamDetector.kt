package com.nextv.data.iptv

import java.io.BufferedInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Inspects the first two bytes of a stream and wraps it in [GZIPInputStream]
 * when GZip magic bytes (`0x1F 0x8B`) are detected.
 */
object GzipStreamDetector {
    private const val GZIP_MAGIC_BYTE_0 = 0x1F
    private const val GZIP_MAGIC_BYTE_1 = 0x8B
    private const val BUFFER_BYTES = 64 * 1024

    fun wrapIfGzipped(inputStream: InputStream): InputStream {
        val buffered = if (inputStream is BufferedInputStream) {
            inputStream
        } else {
            BufferedInputStream(inputStream, BUFFER_BYTES)
        }
        buffered.mark(2)
        val first = buffered.read()
        val second = buffered.read()
        buffered.reset()
        return if (first == GZIP_MAGIC_BYTE_0 && second == GZIP_MAGIC_BYTE_1) {
            GZIPInputStream(buffered, BUFFER_BYTES)
        } else {
            buffered
        }
    }

    /**
     * Wraps an XML stream with gzip detection and strips an optional leading UTF-8 BOM
     * (`0xEF 0xBB 0xBF`) emitted by real-world feeds such as `epg_ripper_ID1.xml.gz`.
     */
    fun wrapXmlStream(inputStream: InputStream): InputStream {
        val decompressed = wrapIfGzipped(inputStream)
        val buffered = if (decompressed is BufferedInputStream) {
            decompressed
        } else {
            BufferedInputStream(decompressed, BUFFER_BYTES)
        }
        buffered.mark(3)
        val b0 = buffered.read()
        val b1 = buffered.read()
        val b2 = buffered.read()
        if (b0 != UTF8_BOM_0 || b1 != UTF8_BOM_1 || b2 != UTF8_BOM_2) {
            buffered.reset()
        }
        return buffered
    }
}

private const val UTF8_BOM_0 = 0xEF
private const val UTF8_BOM_1 = 0xBB
private const val UTF8_BOM_2 = 0xBF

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
    private const val BUFFER_BYTES = 16 * 1024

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
}

package com.nextv.player

import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import java.nio.ByteBuffer

/**
 * Public-API Media3 [BaseAudioProcessor] implementing a linear PCM circular ring-buffer delay
 * (`0ms` to `+500ms` in `50ms` steps). When set to `0ms`, [isActive] returns `false` so the
 * processor is completely bypassed with zero overhead and normal/bitstream playback is unaffected.
 */
@UnstableApi
class AudioDelayProcessor : BaseAudioProcessor() {

    @Volatile
    private var delayMs: Int = 0

    private var ringBuffer: ByteArray = ByteArray(0)
    private var readPos: Int = 0
    private var bufferedBytes: Int = 0
    private var configuredDelayBytes: Int = 0

    fun getDelayMs(): Int = delayMs

    fun setDelayMs(ms: Int) {
        delayMs = clampDelayMs(ms)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (!Util.isEncodingLinearPcm(inputAudioFormat.encoding) ||
            inputAudioFormat.sampleRate <= 0 ||
            inputAudioFormat.bytesPerFrame <= 0
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun isActive(): Boolean = super.isActive() && delayMs > 0

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        reinitializeBuffer(computeDelayBytes(inputAudioFormat, delayMs))
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val desiredDelayBytes = computeDelayBytes(inputAudioFormat, delayMs)
        if (desiredDelayBytes != configuredDelayBytes) {
            resizeBufferPreservingTail(desiredDelayBytes)
        }

        if (configuredDelayBytes == 0 || ringBuffer.isEmpty()) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val out = replaceOutputBuffer(remaining)
        val capacity = ringBuffer.size
        var bytesLeft = remaining
        while (bytesLeft > 0) {
            val chunk = minOf(bytesLeft, capacity - readPos)
            // Emit oldest delayed bytes first, then overwrite those slots with incoming PCM.
            out.put(ringBuffer, readPos, chunk)
            inputBuffer.get(ringBuffer, readPos, chunk)
            readPos += chunk
            if (readPos >= capacity) {
                readPos = 0
            }
            bytesLeft -= chunk
        }
        out.flip()
    }

    override fun onQueueEndOfStream() {
        if (bufferedBytes <= 0 || ringBuffer.isEmpty()) {
            bufferedBytes = 0
            return
        }
        val capacity = ringBuffer.size
        val toDrain = bufferedBytes.coerceAtMost(capacity)
        val out = replaceOutputBuffer(toDrain)
        val firstChunk = minOf(toDrain, capacity - readPos)
        out.put(ringBuffer, readPos, firstChunk)
        val secondChunk = toDrain - firstChunk
        if (secondChunk > 0) {
            out.put(ringBuffer, 0, secondChunk)
        }
        readPos = (readPos + toDrain) % capacity
        bufferedBytes = 0
        out.flip()
    }

    override fun onReset() {
        ringBuffer = ByteArray(0)
        readPos = 0
        bufferedBytes = 0
        configuredDelayBytes = 0
    }

    private fun reinitializeBuffer(delayBytes: Int) {
        configuredDelayBytes = delayBytes
        ringBuffer = if (delayBytes > 0) ByteArray(delayBytes) else ByteArray(0)
        readPos = 0
        bufferedBytes = delayBytes
    }

    private fun resizeBufferPreservingTail(desiredDelayBytes: Int) {
        if (desiredDelayBytes <= 0) {
            reinitializeBuffer(0)
            return
        }
        val oldBuffer = ringBuffer
        val oldCapacity = oldBuffer.size
        val oldRead = readPos
        val oldAvailable = bufferedBytes.coerceIn(0, oldCapacity)

        val nextBuffer = ByteArray(desiredDelayBytes)
        val copyCount = minOf(oldAvailable, desiredDelayBytes)
        if (copyCount > 0 && oldCapacity > 0) {
            // Preserve the most recent samples aligned to the tail of the new buffer.
            val oldStartOffset = oldAvailable - copyCount
            val startIdx = (oldRead + oldStartOffset) % oldCapacity
            val dstStart = desiredDelayBytes - copyCount
            val firstChunk = minOf(copyCount, oldCapacity - startIdx)
            System.arraycopy(oldBuffer, startIdx, nextBuffer, dstStart, firstChunk)
            val secondChunk = copyCount - firstChunk
            if (secondChunk > 0) {
                System.arraycopy(oldBuffer, 0, nextBuffer, dstStart + firstChunk, secondChunk)
            }
        }

        ringBuffer = nextBuffer
        readPos = 0
        configuredDelayBytes = desiredDelayBytes
        bufferedBytes = desiredDelayBytes
    }

    companion object {
        const val MIN_DELAY_MS = 0
        const val MAX_DELAY_MS = 500
        const val STEP_MS = 50

        fun clampDelayMs(rawMs: Int): Int = rawMs.coerceIn(MIN_DELAY_MS, MAX_DELAY_MS)

        internal fun computeDelayBytes(format: AudioProcessor.AudioFormat, ms: Int): Int {
            if (ms <= 0 || format.sampleRate <= 0 || format.bytesPerFrame <= 0) return 0
            val frames = ((format.sampleRate.toLong() * ms.toLong()) / 1_000L).toInt().coerceAtLeast(0)
            return frames * format.bytesPerFrame
        }
    }
}

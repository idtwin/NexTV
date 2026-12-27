package com.nextv.player

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.Renderer

/**
 * Public-API Media3 [Renderer] wrapper that shifts a text renderer's playback clock forward
 * by [leadUsProvider] microseconds so negative subtitle delay (showing subtitles earlier)
 * works seamlessly for both embedded and external tracks with zero reflection hacks.
 */
@UnstableApi
class OffsetTextRenderer(
    private val delegate: Renderer,
    private val leadUsProvider: () -> Long,
) : Renderer by delegate {

    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
        val leadUs = leadUsProvider().coerceAtLeast(0L)
        delegate.render(positionUs + leadUs, elapsedRealtimeUs)
    }
}

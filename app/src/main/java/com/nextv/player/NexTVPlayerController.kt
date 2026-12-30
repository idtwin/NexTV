package com.nextv.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Lightweight backend contract so [LivePiPController] can be unit tested on the JVM.
 */
interface LivePlayerBackend {
    fun hasActivePlayer(): Boolean
    fun isActivePlayerHealthyForReuse(): Boolean = hasActivePlayer()
    fun releasePlayer()
}

/**
 * Owns a single Media3 [ExoPlayer] instance configured with OkHttp streaming, extractors,
 * audio focus, and network wake lock, and releases hardware decoders cleanly when stopped or closed.
 */
@Singleton
@UnstableApi
class NexTVPlayerController @Inject constructor(
    @ApplicationContext private val context: Context,
    @Named("streamingOkHttp") private val streamingOkHttpClient: OkHttpClient,
) : LivePlayerBackend {
    private var activePlayer: ExoPlayer? = null
    private var activeListener: Player.Listener? = null
    val audioDelayProcessor: AudioDelayProcessor = AudioDelayProcessor()

    @Volatile
    private var subtitleLeadUs: Long = 0L

    fun setSubtitleLeadMs(leadMs: Long) {
        subtitleLeadUs = leadMs.coerceAtLeast(0L) * 1_000L
    }

    fun setAudioDelayMs(delayMs: Int) {
        audioDelayProcessor.setDelayMs(delayMs)
    }

    fun getAudioDelayMs(): Int = audioDelayProcessor.getDelayMs()

    fun getActivePlayer(): ExoPlayer? = activePlayer

    override fun hasActivePlayer(): Boolean = activePlayer != null

    override fun isActivePlayerHealthyForReuse(): Boolean {
        val exo = activePlayer ?: return false
        val state = exo.playbackState
        return exo.playerError == null &&
            (state == Player.STATE_READY || state == Player.STATE_BUFFERING)
    }

    override fun releasePlayer() = release()

    fun attachListener(listener: Player.Listener?) {
        val existing = activePlayer ?: run {
            activeListener = listener
            return
        }
        if (activeListener === listener) return
        activeListener?.let { prev ->
            runCatching { existing.removeListener(prev) }
        }
        activeListener = listener
        if (listener != null) {
            existing.addListener(listener)
        }
    }

    fun getOrCreatePlayer(listener: Player.Listener? = null): ExoPlayer {
        val existing = activePlayer
        if (existing != null) {
            if (listener != null && activeListener !== listener) {
                activeListener?.let(existing::removeListener)
                existing.addListener(listener)
                activeListener = listener
            }
            return existing
        }

        val dataSourceFactory = OkHttpDataSource.Factory(streamingOkHttpClient)
            .setUserAgent(USER_AGENT)
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
            .setLoadErrorHandlingPolicy(NexTVLoadErrorHandlingPolicy())

        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf(audioDelayProcessor))
                .build()

            override fun buildTextRenderers(
                context: Context,
                output: TextOutput,
                outputLooper: android.os.Looper,
                extensionRendererMode: Int,
                out: ArrayList<Renderer>,
            ) {
                val startIdx = out.size
                super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, out)
                for (i in startIdx until out.size) {
                    out[i] = OffsetTextRenderer(out[i]) { subtitleLeadUs }
                }
            }
        }

        val created = ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setHandleAudioBecomingNoisy(true)
            .build()

        if (listener != null) {
            created.addListener(listener)
            activeListener = listener
        }
        activePlayer = created
        return created
    }

    fun buildMediaItem(
        streamUrl: String,
        externalSubtitles: List<SubtitleTrackOption> = emptyList(),
    ): MediaItem {
        val subtitleConfigs = externalSubtitles.mapIndexedNotNull { idx, sub ->
            val cleanUrl = sub.url.trim()
            if (cleanUrl.isEmpty()) return@mapIndexedNotNull null
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(cleanUrl))
                .setId("ext_sub_$idx")
                .setMimeType(sub.mimeType ?: inferSubtitleMimeType(cleanUrl))
                .setLanguage(sub.language.takeIf { it.isNotBlank() } ?: "und")
                .setLabel(sub.label.ifBlank { "External Subtitle #${idx + 1}" })
                .build()
        }

        return MediaItem.Builder()
            .setUri(Uri.parse(streamUrl.trim()))
            .apply {
                if (subtitleConfigs.isNotEmpty()) {
                    setSubtitleConfigurations(subtitleConfigs)
                }
            }
            .build()
    }

    fun prepare(
        mediaItem: MediaItem,
        startPositionMs: Long = 0L,
        playWhenReady: Boolean = true,
        listener: Player.Listener? = null,
    ): ExoPlayer {
        val exoPlayer = getOrCreatePlayer(listener)
        exoPlayer.stop()
        if (startPositionMs > 0L) {
            exoPlayer.setMediaItem(mediaItem, startPositionMs)
        } else {
            exoPlayer.setMediaItem(mediaItem)
        }
        exoPlayer.playWhenReady = playWhenReady
        exoPlayer.prepare()
        return exoPlayer
    }

    fun release() {
        val current = activePlayer ?: return
        activeListener?.let { listener ->
            runCatching { current.removeListener(listener) }
        }
        activeListener = null
        activePlayer = null
        runCatching { current.stop() }
        runCatching { current.release() }
    }

    private fun inferSubtitleMimeType(url: String): String {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            path.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            path.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
            path.endsWith(".ass") || path.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            path.endsWith(".ttml") || path.endsWith(".dfxp") || path.endsWith(".xml") -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }

    companion object {
        private const val USER_AGENT = "NexTV/1.0 (AndroidTV; Media3)"
    }
}

@UnstableApi
internal class NexTVLoadErrorHandlingPolicy(
    minimumLoadableRetryCount: Int = DEFAULT_MIN_RETRY_COUNT,
) : DefaultLoadErrorHandlingPolicy(minimumLoadableRetryCount) {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val responseCode = LiveReconnectPolicy.extractHttpResponseCode(loadErrorInfo.exception)
        if (LiveReconnectPolicy.isPermanentHttpError(responseCode)) {
            return C.TIME_UNSET
        }
        return super.getRetryDelayMsFor(loadErrorInfo)
    }

    companion object {
        const val DEFAULT_MIN_RETRY_COUNT = 1
    }
}

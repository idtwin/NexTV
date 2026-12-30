package com.nextv.player

import com.nextv.data.db.entity.ChannelEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pure coroutine-based debouncer for zero-wait Live TV channel surfing.
 *
 * Pressing `Up`/`Down` immediately advances the pending target and resets the [debounceMs] timer
 * so rapid multi-tap surfing skips intermediate ExoPlayer `prepare()` calls and tunes only once
 * the user settles (or immediately when [commitNow] is invoked via `OK`).
 */
class LiveSurfDebounceController(
    private val scope: CoroutineScope,
    private val debounceMs: Long = DEFAULT_SURF_DEBOUNCE_MS,
    private val onCommit: (ChannelEntity, Int) -> Unit,
) {
    var pendingChannel: ChannelEntity? = null
        private set

    var pendingIndex: Int? = null
        private set

    private var debounceJob: Job? = null

    fun step(
        channels: List<ChannelEntity>,
        activeChannelId: Long?,
        activeIndex: Int,
        delta: Int,
    ): Pair<ChannelEntity, Int>? {
        if (channels.isEmpty()) return null
        val size = channels.size
        val baseIndex = pendingIndex ?: activeIndex
        val nextIndex = ((baseIndex + delta) % size + size) % size
        val targetChannel = channels[nextIndex]

        if (targetChannel.id == activeChannelId) {
            cancel()
            return null
        }

        debounceJob?.cancel()
        pendingChannel = targetChannel
        pendingIndex = nextIndex
        debounceJob = scope.launch {
            delay(debounceMs)
            commitNow()
        }
        return targetChannel to nextIndex
    }

    fun commitNow(): Boolean {
        val target = pendingChannel ?: return false
        val index = pendingIndex ?: return false
        debounceJob?.cancel()
        debounceJob = null
        pendingChannel = null
        pendingIndex = null
        onCommit(target, index)
        return true
    }

    fun cancel() {
        debounceJob?.cancel()
        debounceJob = null
        pendingChannel = null
        pendingIndex = null
    }

    companion object {
        const val DEFAULT_SURF_DEBOUNCE_MS: Long = 450L
    }
}

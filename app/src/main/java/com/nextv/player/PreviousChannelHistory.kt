package com.nextv.player

import com.nextv.data.db.entity.ChannelEntity

/**
 * Tracks the active and immediately preceding Live TV channel for instant A <-> B quick-flipping.
 * Guarantees [previousChannel] never self-references [currentChannel].
 */
class PreviousChannelHistory {
    var currentChannel: ChannelEntity? = null
        private set
    var previousChannel: ChannelEntity? = null
        private set

    fun onChannelStarted(channel: ChannelEntity) {
        val current = currentChannel
        if (current != null && current.id != channel.id) {
            previousChannel = current
        }
        currentChannel = channel
        if (previousChannel?.id == currentChannel?.id) {
            previousChannel = null
        }
    }

    fun flipTarget(): ChannelEntity? {
        val prev = previousChannel ?: return null
        return prev.takeIf { it.id != currentChannel?.id }
    }

    fun reset() {
        currentChannel = null
        previousChannel = null
    }
}

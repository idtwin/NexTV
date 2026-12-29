package com.nextv.player

import com.nextv.data.db.entity.ChannelEntity
import com.nextv.data.db.entity.EpgProgramEntity
import com.nextv.data.iptv.EpgQueryHelper

data class FastGuideNowPlaying(
    val programTitle: String,
    val timeRange: String?,
    val progressFraction: Float,
)

/**
 * Pure resolver mapping live channels to their currently airing EPG program summary
 * for the in-player left-D-pad fast guide overlay. Channels without an active match
 * are omitted so rows remain clean and scannable without placeholder noise.
 */
object FastGuideNowPlayingResolver {
    fun resolve(
        channels: List<ChannelEntity>,
        programsByEpgId: Map<String, List<EpgProgramEntity>>,
        nowMs: Long,
    ): Map<Long, FastGuideNowPlaying> {
        if (channels.isEmpty() || programsByEpgId.isEmpty()) return emptyMap()
        val result = HashMap<Long, FastGuideNowPlaying>()
        for (channel in channels) {
            val epgId = channel.effectiveEpgChannelId ?: continue
            val programs = programsByEpgId[epgId] ?: continue
            val active = programs.firstOrNull { prog ->
                nowMs in prog.startEpoch until prog.endEpoch && prog.title.trim().isNotEmpty()
            } ?: continue
            result[channel.id] = FastGuideNowPlaying(
                programTitle = active.title.trim(),
                timeRange = EpgQueryHelper.formatClockRange(active.startEpoch, active.endEpoch),
                progressFraction = EpgQueryHelper.computeElapsedProgress(
                    active.startEpoch,
                    active.endEpoch,
                    nowMs,
                ),
            )
        }
        return result
    }
}

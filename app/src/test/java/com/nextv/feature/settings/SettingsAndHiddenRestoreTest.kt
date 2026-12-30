package com.nextv.feature.settings

import com.nextv.core.crypto.LiveGuideLayout
import com.nextv.core.crypto.PlaybackPrefs
import com.nextv.core.crypto.PlaybackPrefsSerializer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class SettingsAndHiddenRestoreTest {

    @Test
    fun resolveHiddenRestoreFocusTarget_middleRow_picksNextSurvivingRow() {
        val target = resolveHiddenRestoreFocusTarget(
            channelIdsBeforeRestore = listOf(10L, 20L, 30L),
            restoredChannelId = 20L,
        )
        assertEquals(HiddenRestoreFocusTarget.ChannelRow(30L), target)
    }

    @Test
    fun resolveHiddenRestoreFocusTarget_firstRow_picksNewFirstRow() {
        val target = resolveHiddenRestoreFocusTarget(
            channelIdsBeforeRestore = listOf(10L, 20L, 30L),
            restoredChannelId = 10L,
        )
        assertEquals(HiddenRestoreFocusTarget.ChannelRow(20L), target)
    }

    @Test
    fun resolveHiddenRestoreFocusTarget_lastRowOfMultiple_picksPreviousRow() {
        val target = resolveHiddenRestoreFocusTarget(
            channelIdsBeforeRestore = listOf(10L, 20L, 30L),
            restoredChannelId = 30L,
        )
        assertEquals(HiddenRestoreFocusTarget.ChannelRow(20L), target)
    }

    @Test
    fun resolveHiddenRestoreFocusTarget_onlyRow_picksDoneButton() {
        val target = resolveHiddenRestoreFocusTarget(
            channelIdsBeforeRestore = listOf(42L),
            restoredChannelId = 42L,
        )
        assertEquals(HiddenRestoreFocusTarget.DoneButton, target)
    }

    @Test
    fun resolveHiddenRestoreFocusTarget_emptyList_picksDoneButton() {
        val target = resolveHiddenRestoreFocusTarget(
            channelIdsBeforeRestore = emptyList(),
            restoredChannelId = 99L,
        )
        assertEquals(HiddenRestoreFocusTarget.DoneButton, target)
    }

    @Test
    fun resolveHiddenRestoreFocusTarget_unknownId_picksFirstSurviving() {
        val target = resolveHiddenRestoreFocusTarget(
            channelIdsBeforeRestore = listOf(10L, 20L),
            restoredChannelId = 99L,
        )
        assertEquals(HiddenRestoreFocusTarget.ChannelRow(10L), target)
    }

    @Test
    fun settingsCategories_matchSimplifiedTwoLevelOrderAndLabels() {
        assertEquals(
            listOf(
                "Setup & Accounts",
                "Live TV & Guide",
                "Playback",
                "Appearance",
                "Backup & Updates",
            ),
            SettingsCategory.entries.map { it.label },
        )
    }

    @Test
    fun liveGuideLayout_defaultsToTimeline_andRoundTripsViaPlaybackPrefsSerializer() = runTest {
        assertEquals(LiveGuideLayout.TIMELINE, PlaybackPrefs().liveGuideLayout)

        // Legacy payload without liveGuideLayout field defaults safely to TIMELINE
        val legacyJson = """{"liveStreamFormat":"TS","autoReconnectLive":true}"""
        val decodedLegacy = PlaybackPrefsSerializer.readFrom(ByteArrayInputStream(legacyJson.toByteArray()))
        assertEquals(LiveGuideLayout.TIMELINE, decodedLegacy.liveGuideLayout)

        // TIMELINE -> COMPACT -> TIMELINE round-trip
        val compactOut = ByteArrayOutputStream()
        PlaybackPrefsSerializer.writeTo(PlaybackPrefs(liveGuideLayout = LiveGuideLayout.COMPACT), compactOut)
        val decodedCompact = PlaybackPrefsSerializer.readFrom(ByteArrayInputStream(compactOut.toByteArray()))
        assertEquals(LiveGuideLayout.COMPACT, decodedCompact.liveGuideLayout)

        val timelineOut = ByteArrayOutputStream()
        PlaybackPrefsSerializer.writeTo(decodedCompact.copy(liveGuideLayout = LiveGuideLayout.TIMELINE), timelineOut)
        val decodedTimeline = PlaybackPrefsSerializer.readFrom(ByteArrayInputStream(timelineOut.toByteArray()))
        assertEquals(LiveGuideLayout.TIMELINE, decodedTimeline.liveGuideLayout)
    }
}

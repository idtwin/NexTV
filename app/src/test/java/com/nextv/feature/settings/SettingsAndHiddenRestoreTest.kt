package com.nextv.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Test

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
}

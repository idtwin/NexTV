package com.nextv.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class DoubleBackExitPolicyTest {

    @Test
    fun firstBack_showsExitPrompt() {
        assertEquals(
            BackExitDecision.SHOW_PROMPT,
            DoubleBackExitPolicy.evaluate(lastBackAtMs = null, nowMs = 1_000L),
        )
    }

    @Test
    fun secondBackWithinWindow_exitsApp() {
        assertEquals(
            BackExitDecision.EXIT_APP,
            DoubleBackExitPolicy.evaluate(lastBackAtMs = 1_000L, nowMs = 2_500L),
        )
        assertEquals(
            BackExitDecision.EXIT_APP,
            DoubleBackExitPolicy.evaluate(lastBackAtMs = 1_000L, nowMs = 3_000L),
        )
    }

    @Test
    fun secondBackAfterWindow_showsPromptAgain() {
        assertEquals(
            BackExitDecision.SHOW_PROMPT,
            DoubleBackExitPolicy.evaluate(lastBackAtMs = 1_000L, nowMs = 3_001L),
        )
    }

    @Test
    fun resetAfterNavigation_showsPromptOnNextBack() {
        val afterReset: Long? = null
        assertEquals(
            BackExitDecision.SHOW_PROMPT,
            DoubleBackExitPolicy.evaluate(lastBackAtMs = afterReset, nowMs = 1_500L),
        )
    }
}

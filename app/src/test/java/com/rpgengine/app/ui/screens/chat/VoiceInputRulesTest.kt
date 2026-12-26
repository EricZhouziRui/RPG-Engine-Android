package com.rpgengine.app.ui.screens.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceInputRulesTest {
    @Test
    fun shortPressIsRejected() {
        assertTrue(VoiceInputRules.isShortPress(0))
        assertTrue(VoiceInputRules.isShortPress(299))
        assertFalse(VoiceInputRules.isShortPress(300))
        assertFalse(VoiceInputRules.isShortPress(-1))
    }

    @Test
    fun dragUpOrFarOutsideArmsCancel() {
        assertFalse(VoiceInputRules.shouldArmCancel(24f, 24f, 24f, 24f, 48f, 48f))
        assertTrue(VoiceInputRules.shouldArmCancel(24f, 48f, 24f, 0f, 48f, 48f))
        assertTrue(VoiceInputRules.shouldArmCancel(24f, 24f, -25f, 24f, 48f, 48f))
        assertTrue(VoiceInputRules.shouldArmCancel(24f, 24f, 73f, 24f, 48f, 48f))
        assertFalse(VoiceInputRules.shouldArmCancel(24f, 24f, 24f, 60f, 48f, 48f))
    }

    @Test
    fun transcriptsAreAppendedWithoutLosingExistingInput() {
        assertEquals("继续", VoiceInputRules.combineTranscript("", " 继续 "))
        assertEquals("走到门口 继续", VoiceInputRules.combineTranscript(" 走到门口 ", "继续"))
        assertEquals("", VoiceInputRules.combineTranscript("   ", "  "))
    }

    @Test
    fun staleSessionTokensAreIgnored() {
        val tokens = VoiceSessionTokens()
        val first = tokens.begin()
        assertTrue(tokens.isCurrent(first))
        tokens.invalidate()
        assertFalse(tokens.isCurrent(first))
        val second = tokens.begin()
        assertTrue(tokens.isCurrent(second))
        assertFalse(tokens.isCurrent(first))
    }
}

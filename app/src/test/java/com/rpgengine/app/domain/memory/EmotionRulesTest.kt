package com.rpgengine.app.domain.memory

import com.rpgengine.app.domain.prompt.PromptTemplates
import org.junit.Assert.*
import org.junit.Test

class EmotionRulesTest {
    @Test fun relationshipMustNotChangeJustBecauseMoodChanged() {
        val rules = PromptTemplates.renderSystemPrompt("", "")
        assertTrue("Separate mood from lasting commitments", "短时情绪" in rules && "长期关系" in rules)
        assertTrue("Respect varied voices", "直率" in rules && "潜台词" in rules)
    }

    @Test fun childhoodAndTodayAreDistinctEvenWhenTheyShareCues() {
        val past = StoredMemorySnapshot("1", "event", "幼年停电时无人来接", listOf("停电","接人","等待"),1)
        val now = MemoryCandidate("event","今天停电她如约赶到",listOf("停电","接人","如约"),4)
        assertTrue(MemoryConsolidator.plan(listOf(past),now) is MemoryConsolidation.Insert)
    }

}

package com.rpgengine.app.domain.context

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ContextBudgetTest {
    @Test
    fun defaultWeightsTotalOneHundredPercent() {
        val budget = ContextBudget(maxTokens = 10_000)

        assertEquals(1_000, budget.tokenLimit(budget.systemWeight))
        assertEquals(1_500, budget.tokenLimit(budget.stateWeight))
        assertEquals(2_000, budget.tokenLimit(budget.memoryWeight))
    }

    @Test
    fun invalidWeightsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ContextBudget(maxTokens = 1_000, systemWeight = 20)
        }
    }

    @Test
    fun assemblerRecordsBlocksAndCapsEstimate() {
        val assembler = DefaultContextAssembler()
        val snapshot = assembler.assemble(
            sessionId = "session-1",
            systemRules = "rules",
            rpgPreset = "preset",
            boundaries = "boundaries",
            pinnedMemory = "memory",
            summary = "summary",
            sceneState = "scene",
            characterState = "character",
            plotThreads = "plot",
            retrievedMemory = "retrieved",
            recentEvents = "events",
            recentMessages = "recent",
            currentInput = "input",
            budget = ContextBudget(maxTokens = 4)
        )

        assertEquals("session-1", snapshot.sessionId)
        assertEquals(12, snapshot.blocks.size)
        assertEquals(4, snapshot.estimatedTokens)
    }
}

package com.rpgengine.app.domain.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryConsolidatorTest {
    @Test
    fun similarMemoryUpdatesExistingNodeInsteadOfAppending() {
        val existing = listOf(
            StoredMemorySnapshot(
                id = "m1",
                type = "event",
                content = "The bell rings for chosen visitors",
                keywords = listOf("bell", "visitors"),
                revision = 2
            )
        )
        val candidate = MemoryCandidate(
            type = "event",
            content = "The bell only rings for invited guests",
            keywords = listOf("bell", "visitors"),
            importance = 4
        )

        val plan = MemoryConsolidator.plan(existing, candidate)

        assertTrue(plan is MemoryConsolidation.Update)
        plan as MemoryConsolidation.Update
        assertEquals("m1", plan.existingId)
        assertEquals(3, plan.nextRevision)
        assertEquals(candidate.content, plan.content)
    }

    @Test
    fun unrelatedMemoryCreatesNewNode() {
        val plan = MemoryConsolidator.plan(
            existing = emptyList(),
            candidate = MemoryCandidate("location", "Lower ring", listOf("ring"), 3)
        )
        assertTrue(plan is MemoryConsolidation.Insert)
    }
}

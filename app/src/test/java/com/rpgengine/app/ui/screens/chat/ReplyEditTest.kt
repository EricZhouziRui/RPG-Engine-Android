package com.rpgengine.app.ui.screens.chat

import com.rpgengine.app.data.local.entity.MessageEntity
import org.junit.Assert.*
import org.junit.Test

class ReplyEditTest {
    private val original = MessageEntity("r", "s", "assistant", "原文", createdAt = 1, turnId = "t")
    private val later = original.copy(id = "next", turnId = "later", content = "下一轮")
    private val draft = original.copy(id = "d", regenerateGroupId = "r", regeneratedFromMessageId = "r",
        revision = 2, generationStatus = "streaming", content = "新的")
    private val editing = ReplyEdit("r", "d")

    @Test fun editsInPlaceIncludingPreparationAndCommit() {
        val pending = listOf(original, later).forDisplay(ReplyEdit("r"))
        assertEquals("", pending.first().content)
        assertEquals("streaming", pending.first().generationStatus)
        val progress = listOf(original, draft, later).forDisplay(editing)
        assertEquals(listOf(draft, later), progress)
        val accepted = listOf(draft.copy(generationStatus = "complete"), later)
        assertEquals(accepted, accepted.forDisplay(editing))
        assertEquals(accepted, accepted.forDisplay(null))
        listOf(pending, progress, accepted).forEach { rows ->
            assertEquals(listOf("r", "next"), rows.map { it.regenerateGroupId ?: it.id })
        }
    }

    @Test fun cancelledFailedAndInterruptedRevisionsNeverLeakThrough() {
        for (status in listOf("streaming", "stopped", "failed")) {
            val abandoned = draft.copy(generationStatus = status)
            val history = listOf(original, abandoned, later)
            assertEquals(listOf(original, later), history.forDisplay(null))
            assertEquals("", history.forDisplay(ReplyEdit("r", "newId")).first().content)
        }
    }

    @Test fun retryOfAcceptedRevisionKeepsTheSameSlot() {
        val prior = draft.copy(generationStatus = "complete")
        val current = draft.copy(id = "d2", regeneratedFromMessageId = "d", revision = 3)
        assertEquals(listOf(current, later), listOf(prior, current, later).forDisplay(ReplyEdit("d", "d2")))
        assertEquals(listOf(prior, later), listOf(prior, current, later).forDisplay(null))
    }
}

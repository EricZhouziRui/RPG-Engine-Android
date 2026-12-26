package com.rpgengine.app.domain.chat

import com.rpgengine.app.data.local.entity.MessageEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class RegenerationPlannerTest {
    @Test
    fun keepsOpeningAfterHundredsOfMessagesWithoutRevivingDiscardedVersions() {
        val history = (1..300).flatMap { index ->
            listOf(message("u$index","user","开场$index",index * 2L),
                message("a$index","assistant","回复$index",index * 2L + 1))
        }
        val result = (history + history.last().copy(content="弃用", isSuperseded = true)
            + history.last().copy(content="中断", generationStatus = "stopped")).chatWindow()
        assertEquals("开场1", result.first().content)
        assertEquals("回复300", result.last().content)
        assertEquals(31, result.size)
    }

    @Test
    fun oldReplyAndLaterTurnsDoNotLeakIntoRegeneration() {
        val plan = RegenerationPlanner.plan(listOf(
            message("u1","user","开场",1),
            message("a1","assistant","旧版本",2).copy(isSuperseded = true),
            message("u2","user","后来",3),
            message("a1-new","assistant","新版",4).copy(turnId="turn-u1", revision=2)
        ), "a1-new")
        assertEquals(listOf("u1"), plan.contextMessages.map { it.id })
        assertEquals(3, plan.nextRevision)
    }
    @Test
    fun planUsesOnlyMessagesBeforeTargetAiReply() {
        val messages = listOf(
            message("u1", "user", "第一轮用户输入", createdAt = 1),
            message("a1", "assistant", "第一轮回复", createdAt = 2),
            message("u2", "user", "第二轮用户输入", createdAt = 3),
            message("a2", "assistant", "第二轮回复", createdAt = 4),
            message("u3", "user", "后续输入", createdAt = 5)
        )

        val plan = RegenerationPlanner.plan(messages, "a2")

        assertEquals("u1", plan.contextMessages[0].id)
        assertEquals("u2", plan.contextMessages.last().id)
        assertEquals(3, plan.contextMessages.size)
        assertEquals("u2", plan.sourceUserMessage?.id)
        assertEquals(2, plan.nextRevision)
    }

    @Test(expected = IllegalArgumentException::class)
    fun planRejectsNonAssistantTarget() {
        RegenerationPlanner.plan(
            listOf(message("u1", "user", "用户消息", createdAt = 1)),
            "u1"
        )
    }

    private fun message(
        id: String,
        role: String,
        content: String,
        createdAt: Long
    ) = MessageEntity(
        id = id,
        sessionId = "s1",
        role = role,
        content = content,
        createdAt = createdAt,
        turnId = if (id.startsWith("u")) "turn-$id" else "turn-u${id.drop(1)}"
    )
}

package com.rpgengine.app.domain.memory

import com.rpgengine.app.data.local.entity.MessageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryStateFallbackTest {
    @Test
    fun neverInventsAHostilePersonalityOrDropsTheLatestEvent() {
        val result = MemoryStateFallback.enrich(MemoryExtraction(), PersonaSnapshot("小鱼", "公园"),
            listOf(message("user", "一起赏花"), message("assistant", "我们出发吧")), "旧".repeat(610))
        assertEquals("", result.character?.goals)
        assertEquals("", result.character?.taboos)
        assertTrue(result.summary.orEmpty().contains("我们出发吧"))
    }
    @Test
    fun fillsMissingStateWhenModelJsonIsUnavailable() {
        val messages = listOf(
            message("user", "我小声说今晚能不能别赶我走。"),
            message("assistant", "周岚沉默了一下，声音低下来，把门又拉开些。进来吧。")
        )
        val result = MemoryStateFallback.enrich(
            extraction = MemoryExtraction(),
            persona = PersonaSnapshot("周岚", "夜里，林溪从医院复查回来后到阁楼找周岚。"),
            recentMessages = messages,
            previousSummary = "林溪来到阁楼。"
        )

        assertEquals("周岚", result.character?.characterName)
        assertEquals("", result.character?.emotion)
        assertEquals("", result.character?.relationshipTension)
        assertEquals("夜晚", result.scene?.time)
        assertTrue(result.summary.orEmpty().contains("林溪来到阁楼"))
        assertEquals(1, result.memories.size)
    }

    @Test
    fun keepsValidModelFieldsAndOnlyFillsBlanks() {
        val extraction = MemoryExtraction(
            summary = "模型摘要",
            character = CharacterExtraction(characterName = "哥哥", emotion = "愤怒")
        )
        val result = MemoryStateFallback.enrich(
            extraction = extraction,
            persona = PersonaSnapshot("周岚", "阁楼"),
            recentMessages = listOf(message("assistant", "周岚冷着脸。")),
            previousSummary = "旧摘要"
        )

        assertEquals("模型摘要", result.summary)
        assertEquals("周岚", result.character?.characterName)
        assertEquals("愤怒", result.character?.emotion)
        assertEquals("", result.character?.relationshipTension)
    }

    private fun message(role: String, content: String) = MessageEntity(
        id = role + content.hashCode(),
        sessionId = "session",
        role = role,
        content = content,
        createdAt = System.currentTimeMillis(),
        turnId = "turn"
    )
}

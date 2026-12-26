package com.rpgengine.app.domain.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonaStateExtractorTest {
    @Test
    fun separatesPlayerFromAssistantEvenWhenPlayerIsFirst() {
        val text = "【我的人设】姓名：小柯\n【你的人设】姓名：蓝星，性格开朗\n【当前场景】书店"
        assertEquals("蓝星", PersonaStateExtractor.extract(text).characterName)
        assertEquals("小柯", PersonaStateExtractor.extract(text).playerName)
        assertEquals("蓝星 · 小柯", PersonaStateExtractor.title(text))
        assertEquals("今天的雨", PersonaStateExtractor.title("今天的雨\n有点大"))
        assertEquals("", PersonaStateExtractor.extract("【我的人设】姓名：小柯").characterName)
    }
    @Test
    fun extractsCharacterNameAndCurrentSceneFromStructuredPreset() {
        val preset = """
            【你的人设】
            姓名：阿岚
            年龄：24
            【当前场景】
            雨夜的阁楼，门外传来脚步声。
        """.trimIndent()

        val extracted = PersonaStateExtractor.extract(preset)

        assertEquals("阿岚", extracted.characterName)
        assertTrue(extracted.currentScene.contains("雨夜"))
    }

    @Test
    fun fallsBackGracefullyWhenFieldsAreMissing() {
        val extracted = PersonaStateExtractor.extract("普通角色设定")
        assertEquals("", extracted.characterName)
        assertEquals("", extracted.currentScene)
    }
}

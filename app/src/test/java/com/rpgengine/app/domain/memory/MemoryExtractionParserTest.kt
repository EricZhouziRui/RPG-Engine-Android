package com.rpgengine.app.domain.memory

import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryExtractionParserTest {
    @Test
    fun parsesJsonWrappedInMarkdownFence() {
        val raw = """
            ```json
            {"memories":[{"type":"event","content":"角色在车站发现了旧车票","keywords":["车站","车票"],"importance":4}],"summary":"主角发现一张旧车票"}
            ```
        """.trimIndent()

        val result = MemoryExtractionParser.parse(raw)

        assertEquals(1, result.memories.size)
        assertEquals("event", result.memories.first().type)
        assertEquals("角色在车站发现了旧车票", result.memories.first().content)
        assertEquals("主角发现一张旧车票", result.summary)
    }

    @Test
    fun invalidJsonReturnsEmptyExtraction() {
        val result = MemoryExtractionParser.parse("not json")
        assertEquals(0, result.memories.size)
        assertEquals(null, result.summary)
    }

    @Test
    fun acceptsArraysAndObjectsWhereStringsWereExpected() {
        val raw = """
            {
              "memories": [],
              "summary": ["角色允许玩家进门", "关系出现松动"],
              "scene": {
                "location": "阁楼",
                "time": "夜晚",
                "atmosphere": "紧张",
                "presentCharacters": "周岚"
              },
              "character": {
                "characterName": "周岚",
                "goals": ["维持距离", "确认用户安全"],
                "emotion": {"表面": "冷淡", "真实": "动摇"},
                "relationshipTension": "嘴硬但松动",
                "addressTerms": "那谁",
                "taboos": []
              },
              "plotThreads": []
            }
        """.trimIndent()

        val result = MemoryExtractionParser.parse(raw)

        assertEquals("角色允许玩家进门；关系出现松动", result.summary)
        assertEquals(listOf("周岚"), result.scene?.presentCharacters)
        assertEquals("维持距离；确认用户安全", result.character?.goals)
        assertEquals("表面：冷淡；真实：动摇", result.character?.emotion)
    }
}

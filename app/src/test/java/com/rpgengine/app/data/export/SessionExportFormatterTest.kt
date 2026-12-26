package com.rpgengine.app.data.export

import com.rpgengine.app.data.local.entity.MessageEntity
import com.rpgengine.app.data.local.entity.SessionEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionExportFormatterTest {
    @Test
    fun exportContainsMessagesAndNeverContainsSecrets() {
        val session = SessionEntity(
            id = "s1",
            title = "测试会话",
            systemPrompt = "system",
            providerId = "deepseek",
            model = "deepseek-flash",
            temperature = 0.8,
            maxTokens = 1000,
            contentRating = "NORMAL",
            createdAt = 1,
            updatedAt = 2
        )
        val messages = listOf(
            MessageEntity(
                id = "m1",
                sessionId = "s1",
                role = "user",
                content = "hello",
                createdAt = 3,
                turnId = "t1"
            )
        )

        val json = SessionExportFormatter.format(session, messages, apiKey = "FAKE_TEST_CREDENTIAL")

        assertTrue(json.contains("测试会话"))
        assertTrue(json.contains("hello"))
        assertFalse(json.contains("FAKE_TEST_CREDENTIAL"))
    }
}


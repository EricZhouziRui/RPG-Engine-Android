package com.rpgengine.app.data.remote.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiStreamParserTest {
    @Test
    fun parsesContentDelta() {
        val line = """data: {"choices":[{"delta":{"content":"hello"}}]}"""

        assertEquals(StreamChunk.Delta("hello"), OpenAiStreamParser.parseSseLine(line))
    }

    @Test
    fun parsesReasoningDelta() {
        val line = """data: {"choices":[{"delta":{"reasoning_content":"thinking"}}]}"""

        assertEquals(StreamChunk.ReasoningDelta("thinking"), OpenAiStreamParser.parseSseLine(line))
    }

    @Test
    fun parsesUsage() {
        val line = """data: {"usage":{"prompt_tokens":12,"completion_tokens":4}}"""

        assertEquals(StreamChunk.Usage(12, 4), OpenAiStreamParser.parseSseLine(line))
    }

    @Test
    fun recognizesDoneMarker() {
        assertTrue(OpenAiStreamParser.isDone("data: [DONE]"))
    }
}

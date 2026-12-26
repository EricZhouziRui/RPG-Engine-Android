package com.rpgengine.app.data.remote.provider

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MimoAsrProtocolTest {
    @Test
    fun buildsOpenAiCompatibleAudioRequest() {
        val request = Json.parseToJsonElement(MimoAsrProtocol.requestJson(byteArrayOf(1, 2, 3))).jsonObject
        assertEquals("mimo-v2.5-asr", request["model"]?.jsonPrimitive?.content)
        assertEquals("zh", request["asr_options"]?.jsonObject?.get("language")?.jsonPrimitive?.content)
        val content = request["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray[0].jsonObject
        assertEquals("input_audio", content["type"]?.jsonPrimitive?.content)
        assertEquals("data:audio/wav;base64,AQID", content["input_audio"]?.jsonObject?.get("data")?.jsonPrimitive?.content)
    }

    @Test
    fun extractsTranscriptAndProviderError() {
        val body = """{"choices":[{"message":{"role":"assistant","content":"  继续往前走。  "}}]}"""
        assertEquals("继续往前走。", MimoAsrProtocol.parseTranscript(body))
        assertNull(MimoAsrProtocol.parseTranscript("""{"choices":[]}"""))
        assertEquals("Invalid API Key", MimoAsrProtocol.errorMessage("""{"error":{"message":"Invalid API Key"}}""", 401))
    }
}

package com.rpgengine.app.data.remote.provider

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelListParserTest {
    @Test
    fun audioOnlyModelsAreNotChatChoices() {
        val raw = """{"data":[{"id":"mimo-v2.5-asr"},{"id":"mimo-v2.5-tts-voiceclone"},{"id":"mimo-v2.6-flash"}]}"""
        assertEquals(listOf("mimo-v2.6-flash"), ModelListParser.parseIdsOrFallback(raw, ProviderPresets.mimo))
    }
    @Test
    fun parsesOpenAiCompatibleModelIdsAndFiltersBlankEntries() {
        val json = """
            {"object":"list","data":[
              {"id":"deepseek-chat"},
              {"id":" deepseek-reasoner "},
              {"id":""}
            ]}
        """.trimIndent()

        assertEquals(
            listOf("deepseek-chat", "deepseek-reasoner"),
            ModelListParser.parseIds(json)
        )
    }

    @Test
    fun fallsBackToPresetModelsWhenListIsEmpty() {
        assertEquals(
            ProviderPresets.deepSeek.fallbackModels,
            ModelListParser.parseIdsOrFallback("{\"data\":[]}", ProviderPresets.deepSeek)
        )
    }
}

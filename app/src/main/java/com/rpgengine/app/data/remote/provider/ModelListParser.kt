package com.rpgengine.app.data.remote.provider

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object ModelListParser {
    private val audioOnly = Regex("(^|[-_.])(asr|tts)([-_.]|$)", RegexOption.IGNORE_CASE)
    fun isChatModel(id: String): Boolean = !audioOnly.containsMatchIn(id)

    fun parseIds(json: String): List<String> {
        val root = runCatching { Json.parseToJsonElement(json).jsonObject }.getOrNull() ?: return emptyList()
        val data = root["data"] ?: root["models"] ?: return emptyList()
        return data.jsonArray.mapNotNull { item ->
            val obj = item.jsonObject
            (obj["id"] ?: obj["name"])?.jsonPrimitive?.contentOrNull
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        }.distinct()
    }

    fun parseIdsOrFallback(json: String, preset: ProviderPreset): List<String> {
        val ids = parseIds(json).filter(::isChatModel)
        return if (ids.isEmpty()) preset.fallbackModels else ids
    }
}

package com.rpgengine.app.data.remote.provider

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object OpenAiStreamParser {
    fun isDone(line: String): Boolean = line.trim() == "data: [DONE]"

    fun parseSseLine(line: String): StreamChunk? {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || isDone(trimmed) || !trimmed.startsWith("data:")) return null
        val payload = trimmed.removePrefix("data:").trim()
        val root = runCatching { Json.parseToJsonElement(payload).jsonObject }.getOrNull()
            ?: return null

        (root["error"] as? JsonObject)?.let { error ->
            val message = error["message"]?.jsonPrimitive?.contentOrNull ?: "Provider request failed"
            return StreamChunk.Failed(message, retryable = false)
        }

        val choice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
        val delta = choice?.get("delta") as? JsonObject
        delta?.get("reasoning_content")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let {
            return StreamChunk.ReasoningDelta(it)
        }
        delta?.get("content")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let {
            return StreamChunk.Delta(it)
        }

        val usage = root["usage"] as? JsonObject
        if (usage != null) {
            return StreamChunk.Usage(
                promptTokens = usage["prompt_tokens"]?.jsonPrimitive?.intOrNull ?: 0,
                completionTokens = usage["completion_tokens"]?.jsonPrimitive?.intOrNull ?: 0
            )
        }

        return null
    }
}

package com.rpgengine.app.data.remote.provider

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.Base64

object MimoAsrProtocol {
    const val MODEL = "mimo-v2.5-asr"

    fun requestJson(wavBytes: ByteArray, language: String = "zh"): String {
        val audio = Base64.getEncoder().encodeToString(wavBytes)
        return buildJsonObject {
            put("model", MODEL)
            putJsonArray("messages") {
                add(buildJsonObject {
                    put("role", "user")
                    putJsonArray("content") {
                        add(buildJsonObject {
                            put("type", "input_audio")
                            putJsonObject("input_audio") {
                                put("data", "data:audio/wav;base64,$audio")
                            }
                        })
                    }
                })
            }
            putJsonObject("asr_options") {
                put("language", language)
            }
            put("stream", false)
        }.toString()
    }

    fun parseTranscript(body: String): String? = runCatching {
        Json.parseToJsonElement(body).jsonObject["choices"]
            ?.jsonArray
            ?.firstOrNull()
            ?.jsonObject
            ?.get("message")
            ?.jsonObject
            ?.get("content")
            ?.jsonPrimitive
            ?.contentOrNull
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    fun errorMessage(body: String, httpCode: Int): String {
        val providerMessage = runCatching {
            Json.parseToJsonElement(body).jsonObject["error"]
                ?.jsonObject
                ?.get("message")
                ?.jsonPrimitive
                ?.contentOrNull
        }.getOrNull()
        return providerMessage ?: "语音识别请求失败（HTTP $httpCode）"
    }
}

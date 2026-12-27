package com.rpgengine.app.data.remote.provider

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume

class OpenAiCompatibleClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    suspend fun fetchModels(preset: ProviderPreset, apiKey: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(preset.modelsUrl)
                    .header("Authorization", "Bearer $apiKey")
                    .header("Accept", "application/json")
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) throw IllegalStateException("模型列表请求失败: HTTP ${response.code}")
                    ModelListParser.parseIdsOrFallback(body, preset)
                }
            }
        }

    suspend fun transcribeMimoAudio(apiKey: String, wavBytes: ByteArray): Result<String> =
        suspendCancellableCoroutine { continuation ->
            val request = Request.Builder()
                .url(ProviderPresets.mimo.chatUrl)
                .header("Authorization", "Bearer $apiKey")
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .post(MimoAsrProtocol.requestJson(wavBytes).toRequestBody("application/json".toMediaType()))
                .build()
            val call = client.newCall(request)
            call.timeout().timeout(30, TimeUnit.SECONDS)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, error: IOException) {
                    if (continuation.isActive) {
                        continuation.resume(Result.failure(IllegalStateException(error.message ?: "语音识别网络请求失败")))
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = response.use {
                        val body = it.body?.string().orEmpty()
                        if (!it.isSuccessful) {
                            Result.failure(IllegalStateException(MimoAsrProtocol.errorMessage(body, it.code)))
                        } else {
                            val transcript = MimoAsrProtocol.parseTranscript(body)
                            if (transcript.isNullOrBlank()) {
                                Result.failure(IllegalStateException("没有听清，请再试一次"))
                            } else {
                                Result.success(transcript)
                            }
                        }
                    }
                    if (continuation.isActive) continuation.resume(result)
                }
            })
        }

    fun stream(
        preset: ProviderPreset,
        apiKey: String,
        request: ChatRequest
    ): Flow<StreamChunk> = flow {
        val body = requestJson(request)
        val httpRequest = Request.Builder()
            .url(preset.chatUrl)
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "text/event-stream")
            .header("Content-Type", "application/json")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()

        val call = client.newCall(httpRequest)
        request.timeoutMillis?.let { call.timeout().timeout(it, TimeUnit.MILLISECONDS) }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val errorBody = response.body?.string().orEmpty()
                    emit(StreamChunk.Failed(parseErrorMessage(errorBody, response.code), retryable = response.code >= 500))
                    return@use
                }
                val source = response.body?.source() ?: run {
                    emit(StreamChunk.Failed("Provider returned an empty response", retryable = true))
                    return@use
                }
                while (!source.exhausted()) {
                    coroutineContext.ensureActive()
                    val line = source.readUtf8Line() ?: break
                    if (OpenAiStreamParser.isDone(line)) break
                    OpenAiStreamParser.parseSseLine(line)?.let { emit(it) }
                }
            }
        } catch (cancelled: Exception) {
            coroutineContext.ensureActive()
            emit(StreamChunk.Failed(cancelled.message ?: "Network request failed", retryable = true))
        } finally {
            call.cancel()
        }
    }.flowOn(Dispatchers.IO)

    private fun requestJson(request: ChatRequest): String {
        val payload = buildJsonObject {
            put("model", request.model)
            put("stream", request.stream)
            if (request.stream && request.model.startsWith("deepseek")) putJsonObject("stream_options") { put("include_usage",true) }
            if (request.model.startsWith("deepseek") && (request.jsonResponse || request.timeoutMillis != null)) {
                putJsonObject("thinking") { put("type", "disabled") }
            }
            put("temperature", request.temperature)
            put("max_tokens", request.maxTokens)
            if (request.jsonResponse) {
                putJsonObject("response_format") {
                    put("type", "json_object")
                }
            }
            putJsonArray("messages") {
                request.messages.forEach { turn ->
                    addJsonObject {
                        put("role", turn.role)
                        if (turn.images.isEmpty()) {
                            put("content", turn.content)
                        } else {
                            putJsonArray("content") {
                                addJsonObject {
                                    put("type", "text")
                                    put("text", turn.content)
                                }
                                turn.images.forEach { image ->
                                    addJsonObject {
                                        put("type", "image_url")
                                        putJsonObject("image_url") { put("url", image) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return payload.toString()
    }

    private fun parseErrorMessage(body: String, code: Int): String {
        val message = runCatching {
            Json.parseToJsonElement(body).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        return message ?: "Provider request failed: HTTP $code"
    }
}

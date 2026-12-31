package com.rpgengine.app.data.remote.provider

import kotlinx.coroutines.flow.Flow

data class ChatTurn(
    val role: String,
    val content: String,
    val images: List<String> = emptyList()
)

data class ChatRequest(
    val model: String,
    val messages: List<ChatTurn>,
    val temperature: Double,
    val maxTokens: Int,
    val stream: Boolean = true,
    val jsonResponse: Boolean = false,
    val timeoutMillis: Long? = null,
    val continuity: com.rpgengine.app.domain.memory.Continuity.Frame? = null,
    val recalledPeople: List<String> = emptyList(),
    val guard: com.rpgengine.app.domain.memory.StoryLedger.Guard? = null,
    val trace: String = "",
    val directorRules: List<com.rpgengine.app.domain.director.Rule> = emptyList(),
    val actor: String = "",
    val persona: String = "",
    val activeBeat: String = ""
)

sealed interface StreamChunk {
    data class Delta(val text: String) : StreamChunk
    data class ReasoningDelta(val text: String) : StreamChunk
    data class Usage(val promptTokens: Int, val completionTokens: Int) : StreamChunk
    data class Failed(val message: String, val retryable: Boolean) : StreamChunk
}

interface ProviderAdapter {
    val id: String
    val supportsVision: Boolean
    val supportsReasoning: Boolean

    fun stream(request: ChatRequest): Flow<StreamChunk>
    fun estimateTokens(text: String): Int
}

package com.rpgengine.app.data.remote.provider

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

class DeepSeekProviderAdapter : ProviderAdapter {
    override val id: String = "deepseek"
    override val supportsVision: Boolean = false
    override val supportsReasoning: Boolean = true

    override fun stream(request: ChatRequest): Flow<StreamChunk> = flow {
        emit(StreamChunk.Failed("DeepSeek SSE client is not initialized yet.", retryable = true))
    }

    override fun estimateTokens(text: String): Int {
        if (text.isBlank()) return 0
        return maxOf(1, text.length / 4)
    }
}

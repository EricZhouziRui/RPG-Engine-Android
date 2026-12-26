package com.rpgengine.app.domain.memory

data class MemoryQuery(
    val sessionId: String,
    val input: String,
    val maxNodes: Int = 12
)

data class RetrievedMemory(
    val nodeId: String,
    val content: String,
    val relation: String?,
    val score: Double
)

interface MemoryRetriever {
    suspend fun retrieve(query: MemoryQuery): List<RetrievedMemory>
}

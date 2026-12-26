package com.rpgengine.app.domain.context

data class ContextBudget(
    val maxTokens: Int,
    val systemWeight: Int = 10,
    val stateWeight: Int = 15,
    val memoryWeight: Int = 20,
    val summaryWeight: Int = 15,
    val recentWeight: Int = 35,
    val inputWeight: Int = 5
) {
    init {
        require(maxTokens > 0)
        val total = systemWeight + stateWeight + memoryWeight + summaryWeight + recentWeight + inputWeight
        require(total == 100) { "Context weights must total 100" }
    }

    fun tokenLimit(weight: Int): Int = maxTokens * weight / 100
}

data class ContextSnapshot(
    val sessionId: String,
    val blocks: Map<String, String>,
    val estimatedTokens: Int
)

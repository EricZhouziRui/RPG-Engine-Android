package com.rpgengine.app.domain.context

interface ContextAssembler {
    fun assemble(
        sessionId: String,
        systemRules: String,
        rpgPreset: String,
        boundaries: String,
        pinnedMemory: String,
        summary: String,
        sceneState: String,
        characterState: String,
        plotThreads: String,
        retrievedMemory: String,
        recentEvents: String,
        recentMessages: String,
        currentInput: String,
        budget: ContextBudget
    ): ContextSnapshot
}

class DefaultContextAssembler : ContextAssembler {
    override fun assemble(
        sessionId: String,
        systemRules: String,
        rpgPreset: String,
        boundaries: String,
        pinnedMemory: String,
        summary: String,
        sceneState: String,
        characterState: String,
        plotThreads: String,
        retrievedMemory: String,
        recentEvents: String,
        recentMessages: String,
        currentInput: String,
        budget: ContextBudget
    ): ContextSnapshot {
        val blocks = linkedMapOf(
            "system" to systemRules,
            "rpgPreset" to rpgPreset,
            "boundaries" to boundaries,
            "pinnedMemory" to pinnedMemory,
            "summary" to summary,
            "sceneState" to sceneState,
            "characterState" to characterState,
            "plotThreads" to plotThreads,
            "retrievedMemory" to retrievedMemory,
            "recentEvents" to recentEvents,
            "recentMessages" to recentMessages,
            "currentInput" to currentInput
        )
        val estimatedTokens = blocks.values.sumOf { maxOf(1, it.length / 4) }
        return ContextSnapshot(
            sessionId = sessionId,
            blocks = blocks,
            estimatedTokens = estimatedTokens.coerceAtMost(budget.maxTokens)
        )
    }
}

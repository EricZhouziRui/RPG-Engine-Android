package com.rpgengine.app.domain.rpg

data class RpgStateUpdate(
    val sessionId: String,
    val sourceMessageId: String,
    val sceneRevision: Int,
    val characterRevision: Int,
    val plotRevision: Int
)

interface RpgStateUpdater {
    suspend fun updateFromAcceptedMessage(update: RpgStateUpdate)
}

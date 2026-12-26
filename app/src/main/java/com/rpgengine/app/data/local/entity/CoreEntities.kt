package com.rpgengine.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val sessionType: String = "ROLEPLAY",
    val presetId: String? = null,
    val systemPrompt: String,
    val providerId: String,
    val model: String,
    val temperature: Double,
    val maxTokens: Int,
    val contentRating: String,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val role: String,
    val content: String,
    val attachmentsJson: String = "[]",
    val createdAt: Long,
    val tokenEstimate: Int = 0,
    val parentMessageId: String? = null,
    val isDeleted: Boolean = false,
    val metaJson: String = "{}",
    val turnId: String,
    val regenerateGroupId: String? = null,
    val regeneratedFromMessageId: String? = null,
    val revision: Int = 1,
    val isSuperseded: Boolean = false,
    val contextSnapshotId: String? = null,
    val generationStatus: String = "complete"
)

@Entity(tableName = "summaries")
data class SummaryEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val content: String,
    val coveredStartMessageId: String,
    val coveredEndMessageId: String,
    val version: Int,
    val createdAt: Long
)

@Entity(tableName = "memory_nodes")
data class MemoryNodeEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val type: String,
    val content: String,
    val keywords: String,
    val importance: Int,
    val pinned: Boolean = false,
    val createdAt: Long,
    val lastRecalledAt: Long? = null,
    val sourceMessageId: String? = null,
    val sourceTurn: String? = null,
    val revision: Int = 1,
    val status: String = "active",
    val confidence: Double = 1.0,
    val supersededBy: String? = null
)

@Entity(tableName = "memory_links")
data class MemoryLinkEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val fromNodeId: String,
    val toNodeId: String,
    val relation: String,
    val weight: Double
)

@Entity(tableName = "event_chain")
data class EventChainEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val sequence: Int,
    val summary: String,
    val nodeId: String? = null,
    val turnRangeStart: String,
    val turnRangeEnd: String
)

@Entity(tableName = "scene_state")
data class SceneStateEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val location: String,
    val time: String,
    val atmosphere: String,
    val presentCharactersJson: String = "[]",
    val unresolvedConflictsJson: String = "[]",
    val version: Int = 1,
    val sourceMessageId: String? = null,
    val updatedAt: Long
)

@Entity(tableName = "character_state")
data class CharacterStateEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val characterName: String,
    val goals: String,
    val emotion: String,
    val relationshipTension: String,
    val addressTerms: String,
    val taboos: String,
    val version: Int = 1,
    val sourceMessageId: String? = null,
    val updatedAt: Long
)

@Entity(tableName = "plot_threads")
data class PlotThreadEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val title: String,
    val description: String,
    val status: String = "open",
    val relatedNodeIdsJson: String = "[]",
    val version: Int = 1,
    val sourceMessageId: String? = null,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "boundaries")
data class BoundaryEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val contentRating: String,
    val allowedTagsJson: String = "[]",
    val disallowedTagsJson: String = "[]",
    val adultConfirmed: Boolean = false,
    val updatedAt: Long
)

@Entity(tableName = "providers")
data class ProviderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val baseUrl: String,
    val chatPath: String,
    val apiKeyEncrypted: String? = null,
    val authType: String = "bearer",
    val modelsJson: String = "[]",
    val extraHeadersJson: String = "{}",
    val supportsVision: Boolean = false,
    val isPreset: Boolean = false
)

@Entity(tableName = "presets")
data class PresetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val systemPrompt: String,
    val styleRules: String,
    val memoryRules: String,
    val exampleDialog: String,
    val defaultTemperature: Double,
    val defaultMaxTokens: Int,
    val defaultContentRating: String
)

@Entity(tableName = "context_snapshots")
data class ContextSnapshotEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val messageId: String,
    val blocksJson: String,
    val estimatedTokens: Int,
    val budgetJson: String,
    val createdAt: Long
)

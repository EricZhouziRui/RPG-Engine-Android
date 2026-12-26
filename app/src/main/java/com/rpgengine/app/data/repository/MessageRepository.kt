package com.rpgengine.app.data.repository

import com.rpgengine.app.data.local.dao.MessageDao
import com.rpgengine.app.data.local.entity.MessageEntity
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class MessageRepository(private val dao: MessageDao) {
    fun observeMessages(sessionId: String): Flow<List<MessageEntity>> =
        dao.observeMessages(sessionId)

    suspend fun allMessages(sessionId: String): List<MessageEntity> = dao.getMessages(sessionId)

    suspend fun get(messageId: String): MessageEntity? = dao.getMessage(messageId)

    suspend fun insert(
        sessionId: String,
        role: String,
        content: String,
        turnId: String,
        groupId: String? = null,
        regeneratedFrom: String? = null,
        revision: Int = 1,
        status: String = "complete",
        attachmentsJson: String = "[]",
        createdAt: Long = System.currentTimeMillis()
    ): MessageEntity {
        val message = MessageEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = role,
            content = content,
            attachmentsJson = attachmentsJson,
            createdAt = createdAt,
            turnId = turnId,
            regenerateGroupId = groupId,
            regeneratedFromMessageId = regeneratedFrom,
            revision = revision,
            generationStatus = status
        )
        dao.upsert(message)
        return message
    }

    suspend fun update(messageId: String, content: String, status: String, tokens: Int) =
        dao.updateMessage(messageId, content, status, tokens)

    suspend fun softDelete(messageId: String) = dao.softDelete(messageId)

    suspend fun markSuperseded(messageId: String) = dao.markSuperseded(messageId)

    suspend fun revisions(groupId: String): List<MessageEntity> = dao.revisions(groupId)
}

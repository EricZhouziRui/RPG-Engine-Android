package com.rpgengine.app.data.repository

import androidx.room.withTransaction
import com.rpgengine.app.data.local.AppDatabase
import com.rpgengine.app.data.local.dao.SessionDao
import com.rpgengine.app.data.local.entity.SessionEntity
import com.rpgengine.app.data.local.entity.MessageEntity
import com.rpgengine.app.domain.chat.RegenerationPlan
import com.rpgengine.app.domain.prompt.CreatorIntro
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class SessionRepository(
    private val dao: SessionDao,
    private val database: AppDatabase,
    private val attachments: com.rpgengine.app.data.attachment.AttachmentStore? = null
) {
    fun searchMessages(term: String) = database.messageDao().searchMessages(term)

    fun observeDrive(id:String) = database.rpgStateDao().observeDrive(id)
    suspend fun setDrive(id:String, drive:com.rpgengine.app.domain.director.Drive) = database.withTransaction {
        if(dao.getSession(id)!=null) database.rpgStateDao().saveEmotion(
            com.rpgengine.app.data.local.entity.EventChainEntity("drive:$id",id,0,drive.name,turnRangeStart="",turnRangeEnd="")
        )
    }

    fun observeSession(id: String) = dao.observeSession(id)

    fun observeSessions(): Flow<List<SessionEntity>> = dao.observeSessions()

    suspend fun get(sessionId: String): SessionEntity? = dao.getSession(sessionId)

    suspend fun create(providerId: String, model: String, title: String = "新会话", systemPrompt: String = "", id: String = UUID.randomUUID().toString()): SessionEntity {
        val now = System.currentTimeMillis()
        val session = SessionEntity(
            id = id,
            title = title,
            presetId = null,
            systemPrompt = systemPrompt,
            providerId = providerId,
            model = model,
            temperature = 0.9,
            maxTokens = 4096,
            contentRating = "NORMAL",
            createdAt = now,
            updatedAt = now
        )
        dao.upsert(session)
        return session
    }

    suspend fun update(session: SessionEntity) = dao.upsert(session)

    // Save both sides atomically. A product question never invalidates later story memories.
    suspend fun answerCreator(id: String, question: String, retry: RegenerationPlan? = null): String =
        database.withTransaction {
            val session = requireNotNull(dao.getSession(id))
            val now = System.currentTimeMillis()
            val messages = database.messageDao()
            val source = retry?.sourceUserMessage ?: MessageEntity(
                UUID.randomUUID().toString(), id, "user", question, createdAt = now,
                turnId = UUID.randomUUID().toString()
            )
            messages.upsert(source.copy(metaJson = CreatorIntro.META))
            val reply = MessageEntity(
                UUID.randomUUID().toString(), id, "assistant", CreatorIntro.ANSWER,
                createdAt = retry?.target?.createdAt ?: now, turnId = source.turnId,
                regenerateGroupId = retry?.regenerateGroupId, regeneratedFromMessageId = retry?.target?.id,
                revision = retry?.nextRevision ?: 1, metaJson = CreatorIntro.META
            )
            if (retry != null) messages.markSuperseded(retry.target.id)
            messages.upsert(reply)
            if (retry == null) dao.upsert(session.copy(
                title = if (session.title == "新会话") question.take(24) else session.title, updatedAt = now
            ))
            reply.id
        }

    suspend fun rename(session: SessionEntity, title: String) {
        dao.upsert(session.copy(title = title.trim().take(80), updatedAt = System.currentTimeMillis()))
    }

    suspend fun setPinned(session: SessionEntity, pinned: Boolean) {
        dao.upsert(session.copy(pinned = pinned, updatedAt = System.currentTimeMillis()))
    }

    suspend fun delete(sessionId: String) {
        database.withTransaction {
            database.messageDao().deleteBySession(sessionId)
            database.memoryDao().deleteNodesBySession(sessionId)
            database.memoryDao().deleteLinksBySession(sessionId)
            database.memoryDao().deleteSummariesBySession(sessionId)
            database.rpgStateDao().deleteSceneBySession(sessionId)
            database.rpgStateDao().deleteCharacterBySession(sessionId)
            database.rpgStateDao().deletePlotsBySession(sessionId)
            database.rpgStateDao().deleteBoundaryBySession(sessionId)
            database.rpgStateDao().deleteEventsBySession(sessionId)
            database.contextSnapshotDao().deleteBySession(sessionId)
            dao.delete(sessionId)
        }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
            attachments?.deleteSession(sessionId)
        }
    }
}

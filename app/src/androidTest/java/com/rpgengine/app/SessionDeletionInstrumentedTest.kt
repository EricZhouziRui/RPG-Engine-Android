package com.rpgengine.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.sqlite.db.SupportSQLiteDatabase
import com.rpgengine.app.data.local.entity.BoundaryEntity
import com.rpgengine.app.data.local.entity.CharacterStateEntity
import com.rpgengine.app.data.local.entity.ContextSnapshotEntity
import com.rpgengine.app.data.local.entity.MemoryLinkEntity
import com.rpgengine.app.data.local.entity.MemoryNodeEntity
import com.rpgengine.app.data.local.entity.PlotThreadEntity
import com.rpgengine.app.data.local.entity.SceneStateEntity
import com.rpgengine.app.data.local.entity.SummaryEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SessionDeletionInstrumentedTest {
    @Test
    fun deletingSessionRemovesAllOwnedData() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as RpgEngineApplication
        val container = app.appContainer
        val session = container.sessionRepository.create(
            providerId = "deepseek",
            model = "deepseek-chat",
            title = "删除级联测试",
            systemPrompt = "姓名：测试角色\n【当前场景】\n测试场景"
        )
        val now = System.currentTimeMillis()
        val message = container.messageRepository.insert(
            sessionId = session.id,
            role = "user",
            content = "用于验证级联删除",
            turnId = UUID.randomUUID().toString()
        )
        val nodeId = UUID.randomUUID().toString()

        container.database.memoryDao().upsert(
            MemoryNodeEntity(
                id = nodeId,
                sessionId = session.id,
                type = "event",
                content = "测试记忆",
                keywords = "[]",
                importance = 3,
                createdAt = now
            )
        )
        container.database.memoryDao().upsertLinks(
            listOf(
                MemoryLinkEntity(
                    id = UUID.randomUUID().toString(),
                    sessionId = session.id,
                    fromNodeId = nodeId,
                    toNodeId = message.id,
                    relation = "test",
                    weight = 1.0
                )
            )
        )
        container.database.memoryDao().upsertSummary(
            SummaryEntity(
                id = UUID.randomUUID().toString(),
                sessionId = session.id,
                content = "测试摘要",
                coveredStartMessageId = message.id,
                coveredEndMessageId = message.id,
                version = 1,
                createdAt = now
            )
        )
        container.database.rpgStateDao().upsertScene(
            SceneStateEntity(
                id = UUID.randomUUID().toString(),
                sessionId = session.id,
                location = "测试地点",
                time = "夜晚",
                atmosphere = "平静",
                updatedAt = now
            )
        )
        container.database.rpgStateDao().upsertCharacter(
            CharacterStateEntity(
                id = UUID.randomUUID().toString(),
                sessionId = session.id,
                characterName = "测试角色",
                goals = "",
                emotion = "",
                relationshipTension = "",
                addressTerms = "",
                taboos = "",
                updatedAt = now
            )
        )
        container.database.rpgStateDao().upsertPlotThread(
            PlotThreadEntity(
                id = UUID.randomUUID().toString(),
                sessionId = session.id,
                title = "测试线索",
                description = "测试",
                createdAt = now,
                updatedAt = now
            )
        )
        container.database.rpgStateDao().upsertBoundary(
            BoundaryEntity(
                id = UUID.randomUUID().toString(),
                sessionId = session.id,
                contentRating = "NORMAL",
                updatedAt = now
            )
        )
        container.database.contextSnapshotDao().insert(
            ContextSnapshotEntity(
                id = UUID.randomUUID().toString(),
                sessionId = session.id,
                messageId = message.id,
                blocksJson = "[]",
                estimatedTokens = 1,
                budgetJson = "{}",
                createdAt = now
            )
        )
        val db = container.database.openHelper.writableDatabase
        db.execSQL(
            """
            INSERT INTO event_chain
                (id, sessionId, sequence, summary, nodeId, turnRangeStart, turnRangeEnd)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf(UUID.randomUUID().toString(), session.id, 1, "测试事件", nodeId, message.turnId, message.turnId)
        )

        container.sessionRepository.delete(session.id)

        listOf(
            "sessions",
            "messages",
            "summaries",
            "memory_nodes",
            "memory_links",
            "event_chain",
            "scene_state",
            "character_state",
            "plot_threads",
            "boundaries",
            "context_snapshots"
        ).forEach { table ->
            assertEquals("$table should be empty for deleted session", 0, countForSession(db, table, session.id))
        }
    }

    private fun countForSession(db: SupportSQLiteDatabase, table: String, sessionId: String): Int {
        val keyColumn = if (table == "sessions") "id" else "sessionId"
        db.query("SELECT COUNT(*) FROM $table WHERE $keyColumn = ?", arrayOf<Any?>(sessionId)).use { cursor ->
            cursor.moveToFirst()
            return cursor.getInt(0)
        }
    }
}

package com.rpgengine.app.ui.screens.chat

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.rpgengine.app.data.local.AppDatabase
import com.rpgengine.app.data.local.entity.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.produceIn
import org.junit.Assert.*
import org.junit.Test

class InspectorLiveTest {
    @Test fun followsCommitsWithoutMixingSessions() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val updates = db.inspectSession("a").produceIn(this)
        try {
            withTimeout(6000) {
                assertEquals(InspectorState(), updates.receive())
                db.withTransaction {
                    for (id in listOf("a", "b")) {
                        db.memoryDao().upsert(MemoryNodeEntity(id, id, "anchor", id, "[]", 4, createdAt = 0))
                        db.memoryDao().upsertSummary(SummaryEntity(id, id, id, id, id, 1, 0))
                        db.rpgStateDao().saveEmotion(EventChainEntity("emotion:$id", id, 1,
                            """{"actor":"$id","partner":"玩家","axes":[]}""", turnRangeStart=id, turnRangeEnd=id))
                        db.contextSnapshotDao().insert(ContextSnapshotEntity(id,id,id,"",32,"{}",0))
                    }
                }
                val next = updates.receive()
                assertEquals("a", next.feelings.single().state.actor)
                assertEquals("a", next.memories.single().content)
                assertEquals("a", next.summaries.single().content)
                assertEquals(setOf("a"), next.requests.keys)
                db.memoryDao().deleteNodesBySession("a")
                assertTrue(updates.receive().memories.isEmpty())
                assertEquals("b", db.inspectSession("b").first().memories.single().content)
            }
        } finally {
            updates.cancel()
            db.close()
        }
    }
}

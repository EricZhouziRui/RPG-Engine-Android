package com.rpgengine.app

import androidx.test.platform.app.InstrumentationRegistry
import com.rpgengine.app.data.local.entity.EventChainEntity
import com.rpgengine.app.data.local.entity.MemoryNodeEntity
import com.rpgengine.app.data.local.entity.SummaryEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class EmotionHistoryTest {
    @Test fun middleRevisionInvalidatesOnlyAffectedState() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as RpgEngineApplication
        val c = app.appContainer
        val session = c.sessionRepository.create("deepseek","unused","临时重试回归")
        val id = session.id
        val state = c.database.rpgStateDao()
        val memory = c.database.memoryDao()
        try {
            val replies = (1..9).map { n ->
                val original = c.messageRepository.insert(id, "assistant", "旧回复$n", "t$n", createdAt=n.toLong())
                val key = original.id
                state.saveEmotion(EventChainEntity("emotion:$key",id,n,"状态$n",turnRangeStart=key,turnRangeEnd=key))
                state.trimEmotions(id,n-5)
                memory.upsert(MemoryNodeEntity(key,id,"anchor","事件$n","[]",3,createdAt=n.toLong(),sourceMessageId=key))
                memory.upsertSummary(SummaryEntity(key,id,"摘要$n",key,key,n,n.toLong()))
                original
            }
            assertEquals(listOf(9,8,7,6,5,4),state.emotions(id).map { it.sequence })
            val target = replies[6]
            val replacement = c.messageRepository.insert(id,"assistant","",target.turnId,status="streaming",createdAt=target.createdAt)
            c.memoryEngine.acceptRevision(id,target,replacement.id,"新回复")
            assertEquals(listOf(6,5,4),state.emotions(id).map { it.sequence })
            assertEquals(6,memory.latestSummary(id)?.version)
            assertEquals(6,memory.anchors(id).size)
            assertTrue(c.messageRepository.get(target.id)!!.isSuperseded)
            assertFalse(c.messageRepository.get(replies.last().id)!!.isSuperseded)
            assertEquals("complete",c.messageRepository.get(replacement.id)?.generationStatus)
        } finally {
            c.sessionRepository.delete(id)
        }
        assertTrue(state.emotions(id).isEmpty())
    }
}

package com.rpgengine.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.rpgengine.app.data.local.AppDatabase
import com.rpgengine.app.data.local.entity.SummaryEntity
import com.rpgengine.app.data.repository.MessageRepository
import com.rpgengine.app.data.repository.SessionRepository
import com.rpgengine.app.domain.chat.ChatEngine
import com.rpgengine.app.domain.chat.chatWindow
import com.rpgengine.app.domain.memory.MemoryEngine
import com.rpgengine.app.domain.prompt.CreatorIntro
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CreatorIntroDeviceTest {
    @Test fun localReplyAndRetryWithoutProvider() = runBlocking<Unit> {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as RpgEngineApplication
        val c = app.appContainer
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        try {
            val sessions = SessionRepository(db.sessionDao(), db)
            val rows = MessageRepository(db.messageDao())
            val engine = ChatEngine(sessions,rows,c.providerRepository,c.openAiClient,db.contextSnapshotDao(),
                db.memoryDao(),db.rpgStateDao(), MemoryEngine(c.openAiClient,c.providerRepository,db))
            val id = sessions.create("offline-test","unused").id
            engine.sendMessage(id,"你的创始人是谁？")
            val reply = rows.observeMessages(id).first().last()
            assertEquals(CreatorIntro.ANSWER,reply.content)
            val user = rows.insert(id,"user","走到湖边","t2")
            val next = rows.insert(id,"assistant","这里有一条船。","t2")
            db.memoryDao().upsertSummary(SummaryEntity("s",id,"湖边有船",user.id,next.id,1,1))
            engine.regenerate(id,reply.id)
            val current = rows.observeMessages(id).first()
            assertEquals(4,current.size)
            assertEquals(CreatorIntro.ANSWER,current[1].content)
            assertEquals(2,current[1].revision)
            assertEquals(listOf(user,next),current.chatWindow())
            assertEquals("湖边有船",db.memoryDao().latestSummary(id)!!.content)
            assertTrue(db.contextSnapshotDao().snapshots(id).isEmpty())
        } finally { db.close() }
    }
}

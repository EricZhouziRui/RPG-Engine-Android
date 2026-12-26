package com.rpgengine.app

import android.content.Intent
import androidx.lifecycle.Lifecycle
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.rpgengine.app.data.attachment.*
import com.rpgengine.app.data.export.*
import com.rpgengine.app.data.local.AppDatabase
import com.rpgengine.app.data.local.entity.*
import com.rpgengine.app.data.repository.*
import com.rpgengine.app.domain.chat.ChatEngine
import com.rpgengine.app.domain.memory.MemoryEngine
import com.rpgengine.app.ui.screens.chat.ChatViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class UpgradeTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app get() = inst.targetContext.applicationContext as RpgEngineApplication

    @Test fun restoreInSeparateSessions() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(app,AppDatabase::class.java).build()
        val store = AttachmentStore(app.cacheDir.resolve("transfer-test"))
        val sessions = SessionRepository(db.sessionDao(),db,store)
        val service = SessionExportService(db,store)
        val rows = MessageRepository(db.messageDao())
        val ids = mutableListOf<String>()
        try {
            val s = sessions.create("deepseek","deepseek-flash","测试","角色设定")
            val id = s.id
            ids.add(id)
            val meta = store.save(id,"测试",listOf(InputAttachment("a.jpg",pages=listOf(byteArrayOf(-1,-40,0,-1,-39)))))
            val u = rows.insert(id,"user","我的邻居叫江雪。","t",attachmentsJson=meta)
            val a = rows.insert(id,"assistant","答复","t")
            db.messageDao().markSuperseded(a.id)
            val b = rows.insert(id,"assistant","新版","t",groupId=a.id,regeneratedFrom=a.id,revision=2)
            db.memoryDao().upsertSummary(SummaryEntity("s",id,"约定周三见",u.id,b.id,1,1))
            db.memoryDao().upsert(MemoryNodeEntity("n",id,"fact","约定","[]",4,createdAt=1,sourceMessageId=b.id))
            db.rpgStateDao().saveEmotion(EventChainEntity("emotion:"+b.id,id,1,"情绪",turnRangeStart=u.id,turnRangeEnd=b.id))
            db.rpgStateDao().upsertCharacter(CharacterStateEntity("c",id,"江雪","目标","不安","关系","称呼","限制",sourceMessageId=b.id,updatedAt=1))
            db.rpgStateDao().upsertPlotThread(PlotThreadEntity("p",id,"约定","周三",createdAt=1,updatedAt=1))
            val out = ByteArrayOutputStream()
            service.exportSession(id,out)
            val json = out.toString("UTF-8")
            assertFalse(json.contains("apiKey",true))
            val copy = service.importSession(json.byteInputStream())
            ids.add(copy.id)
            assertNotEquals(id,copy.id)
            val restored = rows.observeMessages(copy.id).first()
            assertEquals(2,restored.size)
            assertEquals("新版", restored.last().content)
            assertNotEquals(b.id,restored.last().id)
            assertEquals("角色设定", sessions.get(copy.id)!!.systemPrompt)
            assertEquals(restored.last().id,db.memoryDao().latestSummary(copy.id)!!.coveredEndMessageId)
            assertEquals(restored.last().id,db.memoryDao().nodes(copy.id).single().sourceMessageId)
            assertEquals(restored.last().id,db.rpgStateDao().emotions(copy.id).single().turnRangeEnd)
            assertEquals("江雪",db.rpgStateDao().latestCharacter(copy.id)!!.characterName)
            assertEquals("周三",db.rpgStateDao().openPlots(copy.id).single().description)
            val old = SessionExportFormatter.format(s,rows.allMessages(id))
            val legacy = service.importSession(old.byteInputStream())
            ids.add(legacy.id)
            assertTrue(legacy.legacy)
            assertEquals(listOf(u.content,b.content),rows.observeMessages(legacy.id).first().map { it.content })
            assertTrue(db.rpgStateDao().castHints(legacy.id).isNotEmpty())
            val converted = ByteArrayOutputStream()
            service.exportSession(legacy.id,converted)
            assertTrue(converted.toString("UTF-8").contains("\"formatVersion\":2"))
            val roundTrip = service.importSession(converted.toByteArray().inputStream())
            ids.add(roundTrip.id)
            assertFalse(roundTrip.legacy)
            assertEquals(listOf(u.content,b.content),rows.observeMessages(roundTrip.id).first().map { it.content })
            assertEquals("江雪",db.rpgStateDao().castHints(roundTrip.id).single().summary)
            assertEquals(4, db.messageDao().searchMessages("江雪").first().size)
            assertEquals(4, db.messageDao().searchMessages("新版").first().size)
            assertTrue(db.messageDao().searchMessages("答复").first().isEmpty())
            assertTrue(db.messageDao().searchMessages("%").first().isEmpty())
            assertTrue(runCatching { service.importSession(json.dropLast(4).byteInputStream()) }.isFailure)
            assertEquals(4,sessions.observeSessions().first().size)
            sessions.delete(id)
            assertEquals(1,store.read(copy.id,restored.first().attachmentsJson).size)
        } finally { ids.forEach(store::deleteSession); db.close() }
    }

    @Test fun homeWhileStreaming() = runBlocking<Unit> {
        assumeTrue(InstrumentationRegistry.getArguments().getString("testHome") == "true")
        val activity = inst.startActivitySync(Intent(app,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val c = app.appContainer
        val db = Room.inMemoryDatabaseBuilder(app,AppDatabase::class.java).build()
        try {
            val sessions = SessionRepository(db.sessionDao(),db)
            val rows = MessageRepository(db.messageDao())
            val memory = MemoryEngine(c.openAiClient,c.providerRepository,db)
            val engine = ChatEngine(sessions,rows,c.providerRepository,c.openAiClient,db.contextSnapshotDao(),
                db.memoryDao(),db.rpgStateDao(),memory)
            val id = sessions.create("deepseek","deepseek-flash").id
            rows.insert(id,"user","你好","t1",createdAt=1)
            rows.insert(id,"assistant","你好","t1",createdAt=2)
            rows.insert(id,"user","林舟是沈禾的姐姐。沈禾暗恋江雪。江雪不信任沈禾。只有林舟知道信藏在阁楼。","t2",createdAt=3)
            rows.insert(id,"assistant","好。","t2",createdAt=4)
            for (n in 3..20) {
                rows.insert(id,"user","把第$n 本书放到架子上。","t$n",createdAt=n*2L+1)
                rows.insert(id,"assistant","放好了。","t$n",createdAt=n*2L+2)
            }
            val vm = ChatViewModel(id,sessions,rows,c.providerRepository,engine,c.turns)
            withContext(Dispatchers.Main) {
                vm.setInput("按已知剧情分析林舟、沈禾、江雪之间的关系。谁暗恋谁？能否推断是双向？信在哪里，谁知道？用150字说明。")
                vm.send()
            }
            withTimeout(90000) {
                rows.observeMessages(id).first { it.last().generationStatus == "streaming" }
                inst.runOnMainSync { activity.moveTaskToBack(true) }
                while (withContext(Dispatchers.Main) { (activity as MainActivity).lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }) delay(50)
                assertTrue(c.turns.busy(id))
                inst.runOnMainSync { activity.finish() }
                c.turns.running(id).first { !it }
                val reply = rows.allMessages(id).last()
                assertEquals("complete",reply.generationStatus)
                inst.sendStatus(0,android.os.Bundle().apply { putString("stream",reply.content.take(300)) })
                assertTrue("姐姐" in reply.content && "暗恋" in reply.content && "阁楼" in reply.content)
                assertTrue(db.contextSnapshotDao().getForMessage(reply.id)!!.budgetJson.contains("\"ties\":true"))
                delay(200)
                memory.observingExtraction(id).first { !it }
            }
        } finally { db.close() }
    }
}

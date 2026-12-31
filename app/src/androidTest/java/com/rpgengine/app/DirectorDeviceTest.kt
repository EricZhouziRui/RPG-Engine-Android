package com.rpgengine.app

import android.os.Bundle
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.rpgengine.app.data.attachment.AttachmentStore
import com.rpgengine.app.data.export.SessionExportService
import com.rpgengine.app.data.local.AppDatabase
import com.rpgengine.app.data.repository.*
import com.rpgengine.app.domain.chat.ChatEngine
import com.rpgengine.app.domain.director.*
import com.rpgengine.app.domain.memory.MemoryEngine
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class DirectorDeviceTest {
    private val inst=InstrumentationRegistry.getInstrumentation()
    private val app get()=inst.targetContext.applicationContext as RpgEngineApplication
    @Test fun revisionsAndForks()=runBlocking<Unit> {
        val db=Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        val c=app.appContainer
        try {
            val director=DirectorService(db,c.providerRepository,c.openAiClient)
            val sessions=SessionRepository(db.sessionDao(),db)
            val messages=MessageRepository(db.messageDao())
            val transfer=SessionExportService(db,AttachmentStore(app.cacheDir.resolve("director-test")))
            val id=sessions.create("deepseek","deepseek-flash").id
            val other=sessions.create("deepseek","deepseek-flash").id
            for(mode in Drive.entries) {
                sessions.setDrive(id,mode)
                assertEquals(mode,Drive.of(db.rpgStateDao().drive(id)))
                assertEquals(Drive.BALANCED,Drive.of(db.rpgStateDao().drive(other)))
            }
            messages.insert(id,"user","开始","one",createdAt=1)
            val a=messages.insert(id,"assistant","信来了。","one",createdAt=2)
            val lock=Rule("岑舟","人格","谨慎",strict=true)
            val first=director.commit(id,0,a.id,"锁定",listOf(lock))
            messages.insert(id,"user","继续","two",createdAt=3)
            val b=messages.insert(id,"assistant","他撕开信。","two",createdAt=4)
            val next=director.commit(id,1,b.id,"语气",first.rules+Rule("岑舟","语言","轻声",start=2))
            assertTrue(runCatching { director.commit(id,1,b.id,"过期",emptyList()) }.isFailure)
            val branch=transfer.fork(id,a.id,"过去",app.cacheDir)
            assertEquals(first,director.observe(branch).first().first())
            assertEquals(Drive.ACTIVE,Drive.of(db.rpgStateDao().drive(branch)))
            director.commit(branch,1,db.messageDao().getMessages(branch).last().id,"撤销",emptyList())
            assertEquals(next,director.observe(id).first().first())
            val stream=ByteArrayOutputStream()
            transfer.exportAll(stream)
            assertEquals(3,transfer.restoreAll(stream.toByteArray().inputStream(),app.cacheDir))
            val clones=sessions.observeSessions().first().filter { it.id !in setOf(id,branch,other) }
            assertTrue(clones.any { director.observe(it.id).first().firstOrNull()==next })
            sessions.delete(branch)
            assertTrue(db.rpgStateDao().events(branch).isEmpty())
        } finally {db.close()}
    }
    @Test fun flashPreview()=runBlocking<Unit> {
        assumeTrue(InstrumentationRegistry.getArguments().getString("directorLive")=="yes")
        val db=Room.inMemoryDatabaseBuilder(app,AppDatabase::class.java).build()
        val c=app.appContainer
        fun report(value:String) = inst.sendStatus(0,Bundle().apply{putString("stream",value+"\n")})
        try {
            val director=DirectorService(db,c.providerRepository,c.openAiClient)
            val sessions=SessionRepository(db.sessionDao(),db)
            val rows=MessageRepository(db.messageDao())
            val memory=MemoryEngine(c.openAiClient,c.providerRepository,db)
            val engine=ChatEngine(sessions,rows,c.providerRepository,c.openAiClient,db.contextSnapshotDao(),
                db.memoryDao(),db.rpgStateDao(),memory)
            val setup="我们玩角色扮演。你扮演岑舟，性格谨慎，话少，从不直说关心。我的角色是夏青，岑舟的同事。夜里，桌上有封被雨淋湿的信。"
            val id=sessions.create("deepseek","deepseek-flash").id
            rows.insert(id,"user",setup,"first",createdAt=1)
            rows.insert(id,"assistant","亲爱的，我永远关心你，我为你付出一切。","first",createdAt=2)
            val diagnosis=director.suggest(id,"看看岑舟有没有偏离人设",true,Revision.initial)
            report("诊断 "+diagnosis.report.take(220))
            assertTrue(diagnosis.report.isNotEmpty())
            val preview=director.suggest(id,"以后岑舟绝对不能喊夏青‘亲爱的’。只加这一条长期的严格称呼限制。",false,Revision.initial)
            report("预览 "+preview.changes.map { it.line() })
            assertTrue(preview.changes.isNotEmpty())
            assertTrue(db.rpgStateDao().controls(id).isEmpty())
            val last=rows.allMessages(id).last()
            director.commit(id,0,last.id,"确认",Personality.merge(emptyList(),preview.changes,1))
            engine.regenerate(id,last.id)
            val revised=rows.observeMessages(id).first().last()
            assertEquals(2,revised.revision)
            assertFalse("亲爱的" in revised.content)
            assertEquals(2,rows.observeMessages(id).first().size)
            report("重写 "+revised.content.take(85))
            for (mode in Drive.entries) {
                val sid=sessions.create("deepseek","deepseek-flash").id
                sessions.setDrive(sid,mode)
                rows.insert(sid,"user",setup,"t1",createdAt=1)
                rows.insert(sid,"assistant","岑舟搁下那封信，望了望窗外。","t1",createdAt=2)
                engine.sendMessage(sid,"我没说话，只是看着他。")
                val answer=rows.allMessages(sid).last()
                assertEquals("complete",answer.generationStatus)
                val trace=db.contextSnapshotDao().getForMessage(answer.id)!!.budgetJson
                assertTrue(trace.contains("剧情主动性·"+mode.label))
                report(mode.label+" "+answer.content.take(120)+" … "+answer.content.takeLast(90)+" plan="+trace.contains("本轮演绎参考"))
            }
            withTimeout(90000){ memory.observingExtraction(id).first { !it } }
        } finally {db.close()}
    }
}

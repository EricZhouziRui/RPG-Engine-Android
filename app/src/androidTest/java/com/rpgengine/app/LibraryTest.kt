package com.rpgengine.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.rpgengine.app.data.attachment.AttachmentStore
import com.rpgengine.app.data.export.SessionExportService
import com.rpgengine.app.data.local.AppDatabase
import com.rpgengine.app.data.local.entity.*
import com.rpgengine.app.data.repository.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class LibraryTest {
    @Test fun branchingAndBulkTransfer() = runBlocking<Unit> {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val db=Room.inMemoryDatabaseBuilder(ctx,AppDatabase::class.java).build()
        val store=AttachmentStore(ctx.cacheDir.resolve("test-library"))
        try {
            val transfer=SessionExportService(db,store)
            val sessions=SessionRepository(db.sessionDao(),db,store)
            val rows=MessageRepository(db.messageDao())
            val id=sessions.create("deepseek","deepseek-flash","起点").id
            rows.insert(id,"user","我来了","a",createdAt=1)
            val original=rows.insert(id,"assistant","版本一","a",createdAt=2)
            db.messageDao().markSuperseded(original.id)
            val updated=rows.insert(id,"assistant","版本二","a",createdAt=2,revision=2,
                groupId=original.id,regeneratedFrom=original.id)
            val u=rows.insert(id,"user","后来","b",createdAt=3)
            val future=rows.insert(id,"assistant","未来","b",createdAt=4)
            db.rpgStateDao().saveEmotion(EventChainEntity("star:"+updated.id,id,0,"收藏",turnRangeStart=updated.id,turnRangeEnd=updated.id))
            db.memoryDao().upsert(MemoryNodeEntity("key",id,"event","未来的事","[]",3,createdAt=5,sourceMessageId=future.id))
            db.memoryDao().correct(id,"key","修正后的事",6)
            val old=transfer.fork(id,original.id,"旧版",ctx.cacheDir)
            assertEquals("版本一",rows.observeMessages(old).first().last().content)
            assertTrue(db.memoryDao().nodes(old).isEmpty())
            assertTrue(db.rpgStateDao().stars(old).first().isEmpty())
            val edited=transfer.fork(id,u.id,"改写",ctx.cacheDir,true)
            assertEquals("版本二",rows.observeMessages(edited).first().last().content)
            assertEquals(1,db.rpgStateDao().stars(edited).first().size)
            assertEquals("未来",rows.observeMessages(id).first().last().content)
            val out=ByteArrayOutputStream()
            transfer.exportAll(out)
            val bytes=out.toByteArray()
            assertEquals(3,withTimeout(12000){ transfer.restoreAll(bytes.inputStream(),ctx.cacheDir) })
            val all=sessions.observeSessions().first()
            assertEquals(6,all.size)
            val clone=all.single { it.title=="起点" && it.id!=id }
            val node=db.memoryDao().nodes(clone.id).single()
            assertTrue(node.pinned && node.content=="修正后的事")
            assertTrue(runCatching { transfer.restoreAll(bytes.copyOf(bytes.size/2).inputStream(),ctx.cacheDir) }.isFailure)
            assertEquals(6,sessions.observeSessions().first().size)
        } finally { db.close() }
    }
}

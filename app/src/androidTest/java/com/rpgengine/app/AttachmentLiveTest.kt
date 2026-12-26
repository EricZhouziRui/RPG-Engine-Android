package com.rpgengine.app

import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.rpgengine.app.data.attachment.*
import com.rpgengine.app.data.local.AppDatabase
import com.rpgengine.app.data.repository.MessageRepository
import com.rpgengine.app.data.repository.SessionRepository
import com.rpgengine.app.domain.chat.ChatEngine
import com.rpgengine.app.domain.memory.MemoryEngine
import com.rpgengine.app.ui.screens.chat.inspectSession
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.*

class AttachmentLiveTest {
    @Test fun wordDocument() {
        val buffer = ByteArrayOutputStream()
        ZipOutputStream(buffer).use {
            it.putNextEntry(ZipEntry("word/document.xml"))
            it.write("""<w:document xmlns:w="urn:word"><w:p><w:r><w:t>红色</w:t></w:r></w:p><w:p><w:r><w:t>蓝色</w:t></w:r></w:p></w:document>""".toByteArray())
        }
        assertEquals("红色\n蓝色", AttachmentReader.docx(buffer.toByteArray().inputStream()))
    }

    @Test fun photoAndPdf() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("testAttachments") == "true")
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext.applicationContext as RpgEngineApplication
        val c = app.appContainer
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        val store = AttachmentStore(app.cacheDir.resolve("media-instrumentation"))
        val sessions = SessionRepository(db.sessionDao(),db,store)
        val rows = MessageRepository(db.messageDao())
        val memory = MemoryEngine(c.openAiClient,c.providerRepository,db)
        val engine = ChatEngine(sessions,rows,c.providerRepository,c.openAiClient,db.contextSnapshotDao(),
            db.memoryDao(),db.rpgStateDao(),memory,store)
        val id = sessions.create("deepseek","deepseek-flash").id
        try {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 88f }
            val pdfBytes = ByteArrayOutputStream()
            val document = PdfDocument()
            try {
                val page = document.startPage(PdfDocument.PageInfo.Builder(600,300,1).create())
                page.canvas.drawText("B359", 110f, 170f, paint)
                document.finishPage(page)
                document.writeTo(pdfBytes)
            } finally { document.close() }
            val pdf = AttachmentReader.pdf(app,pdfBytes.toByteArray().inputStream(), 6)
            val image = Bitmap.createBitmap(600,300,Bitmap.Config.ARGB_8888)
            Canvas(image).apply { drawColor(Color.WHITE); drawText("K742", 110f,170f,paint) }
            val jpeg = ByteArrayOutputStream()
            image.compress(Bitmap.CompressFormat.JPEG,92,jpeg)
            image.recycle()
            val items = listOf(InputAttachment("a.jpg",pages=listOf(jpeg.toByteArray())),
                InputAttachment("b.pdf",pages=pdf),InputAttachment("c.txt","C681"))
            rows.insert(id,"user","你好","t1", createdAt = 1)
            rows.insert(id,"assistant","你好","t1",createdAt = 2)
            engine.sendAttachments(id,"只输出两张图片和文本附件里的三个编号，不要解释。",items)
            val reply = rows.allMessages(id).last()
            fun verify(text: String) {
                inst.sendStatus(0, Bundle().apply { putString("stream","Flash " + text.take(100) + "\n") })
                assertTrue(listOf("K742","B359","C681").all { it in text })
            }
            verify(reply.content)
            val json = rows.allMessages(id).first { it.attachmentsJson != "[]" }.attachmentsJson
            assertEquals(2,Attachments.keys(Attachments.meta(json)).size)
            assertFalse("base64" in json)
            engine.regenerate(id,reply.id)
            verify(rows.allMessages(id).last().content)
            withTimeout(65000) { db.inspectSession(id).first { it.summaries.isNotEmpty() } }
            sessions.delete(id)
            assertFalse(app.cacheDir.resolve("media-instrumentation").resolve(id).exists())
        } finally { store.deleteSession(id); db.close() }
    }
}

package com.rpgengine.app.ui.screens.chat

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.rpgengine.app.data.attachment.*
import com.rpgengine.app.data.remote.provider.ProviderPresets
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID
import kotlin.io.path.createTempDirectory

class AttachmentTest {
    @Test fun pastePreservesCursorAndReplacesSelection() {
        val value = TextFieldValue("先后", TextRange(1)).insertClipboard("中\n文")
        assertEquals("先中\n文后", value.text)
        assertEquals(4, value.selection.start)
        assertEquals("先🌙后", value.copy(selection=TextRange(4,1)).insertClipboard("🌙").text)
    }

    @Test fun textEncodingsAndLimits() {
        for (charset in listOf(Charsets.UTF_8,Charsets.UTF_16,charset("GB18030"))) {
            assertEquals("小雨", AttachmentReader.plain("小雨".toByteArray(charset)))
        }
        assertThrows(IllegalArgumentException::class.java) { AttachmentReader.plain(byteArrayOf(0,1,0)) }
        assertThrows(IllegalArgumentException::class.java) { AttachmentReader.plain("a".repeat(32001).toByteArray()) }
        assertThrows(IllegalArgumentException::class.java) { AttachmentReader.bounded(ByteArray(33).inputStream(), 32) }
    }

    @Test fun attachmentOnlyAndCombinedLimits() {
        val data = InputAttachment("角色.md", "角色叫作林安")
        assertTrue("角色叫作林安" in Attachments.compose("",listOf(data)))
        assertThrows(IllegalArgumentException::class.java) { Attachments.validate(List(7) { data }) }
        assertThrows(IllegalArgumentException::class.java) {
            Attachments.validate(List(2) { InputAttachment("a",pages=List(4){byteArrayOf()}) })
        }
        assertThrows(IllegalArgumentException::class.java) {
            Attachments.validate(List(2) { InputAttachment("b",text="a".repeat(16001)) })
        }
    }

    @Test fun modelGate() {
        assertTrue(ProviderPresets.deepSeek.canReadImages("deepseek-flash"))
        assertFalse(ProviderPresets.deepSeek.canReadImages("deepseek-v4-pro"))
    }

    @Test fun storedMediaIsSessionScoped() {
        val root = createTempDirectory().toFile()
        val store = AttachmentStore(root)
        val session = UUID.randomUUID().toString()
        val second = UUID.randomUUID().toString()
        val photo = InputAttachment("photo.jpg",pages=listOf(byteArrayOf(1,2,3)))
        try {
            val meta = store.save(session,"text",listOf(photo))
            val key = Attachments.keys(Attachments.meta(meta)).single()
            assertTrue(store.image(session,key).exists())
            assertFalse(store.image(second,key).exists())
            assertThrows(IllegalArgumentException::class.java) { store.image(session,"../test") }
            store.deleteSession(session)
            assertFalse(store.image(session,key).exists())
        } finally { store.deleteSession(session); root.delete() }
    }
}

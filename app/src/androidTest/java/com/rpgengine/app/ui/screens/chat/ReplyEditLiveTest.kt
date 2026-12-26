package com.rpgengine.app.ui.screens.chat

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.rpgengine.app.RpgEngineApplication
import com.rpgengine.app.data.local.AppDatabase
import com.rpgengine.app.data.repository.MessageRepository
import com.rpgengine.app.data.repository.SessionRepository
import com.rpgengine.app.domain.chat.ChatEngine
import com.rpgengine.app.domain.memory.MemoryEngine
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class ReplyEditLiveTest {
    @Test fun regenerateMiddleWithFlash() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("testReply") == "true")
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as RpgEngineApplication
        val c = app.appContainer
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        try {
            val sessions = SessionRepository(db.sessionDao(), db)
            val rows = MessageRepository(db.messageDao())
            val memory = MemoryEngine(c.openAiClient, c.providerRepository, db)
            val engine = ChatEngine(sessions, rows, c.providerRepository, c.openAiClient,
                db.contextSnapshotDao(), db.memoryDao(), db.rpgStateDao(), memory)
            val id = sessions.create("deepseek", c.providerRepository.selectedModel("deepseek")).id
            rows.insert(id, "user", "用80字描述窗外的一场小雨。", "t1", createdAt = 1)
            val target = rows.insert(id, "assistant", "原始回复", "t1", createdAt = 2)
            rows.insert(id, "user", "谢谢", "t2", createdAt = 3)
            val last = rows.insert(id, "assistant", "不客气", "t2", createdAt = 4)
            val vm = ChatViewModel(id, sessions, rows, c.providerRepository, engine)
            withTimeout(65000) {
                val frames = vm.messages.filter { it.isNotEmpty() }.produceIn(this)
                try {
                    assertEquals(target, frames.receive()[1])
                    withContext(Dispatchers.Main) { vm.regenerate(target.id) }
                    var streamed = false
                    while (true) {
                        val frame = frames.receive()
                        assertEquals(4, frame.size)
                        assertEquals(last, frame.last())
                        val row = frame[1]
                        assertNotEquals(target.content, row.content)
                        if (row.generationStatus == "complete") {
                            assertEquals(2, row.revision)
                            assertTrue(row.content.isNotBlank())
                            break
                        }
                        if (row.content.isNotBlank()) streamed = true
                    }
                    assertTrue(streamed)
                    vm.uiState.first { !it.sending }
                    assertTrue(rows.get(target.id)!!.isSuperseded)
                    db.inspectSession(id).first { it.summaries.isNotEmpty() }
                    val accepted = vm.messages.value[1]
                    withContext(Dispatchers.Main) { vm.regenerate(accepted.id) }
                    vm.messages.first { it[1].generationStatus == "streaming" }
                    withContext(Dispatchers.Main) { vm.stop() }
                    vm.uiState.first { !it.sending }
                    assertEquals(4, vm.messages.first { it[1] == accepted }.size)
                } finally {
                    frames.cancel()
                }
            }
        } finally {
            db.close()
        }
    }
}

package com.rpgengine.app

import android.os.Bundle
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.rpgengine.app.data.local.AppDatabase
import com.rpgengine.app.data.repository.MessageRepository
import com.rpgengine.app.data.repository.SessionRepository
import com.rpgengine.app.domain.chat.ChatEngine
import com.rpgengine.app.domain.memory.MemoryEngine
import com.rpgengine.app.domain.memory.PersonArchive
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class PersonArchiveLiveTest {
    @Test fun recallAcrossWindow() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("castLive") == "true")
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext.applicationContext as RpgEngineApplication
        val c = app.appContainer
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        try {
            val sessions = SessionRepository(db.sessionDao(),db)
            val rows = MessageRepository(db.messageDao())
            val memory = MemoryEngine(c.openAiClient, c.providerRepository, db)
            val engine = ChatEngine(sessions, rows, c.providerRepository, c.openAiClient,
                db.contextSnapshotDao(), db.memoryDao(), db.rpgStateDao(), memory)
            val model = c.providerRepository.selectedModel("deepseek")
            check(model.contains("flash", true))
            val id = sessions.create("deepseek", model).id
            suspend fun seed(n:Int, text:String, answer:String) {
                rows.insert(id, "user", text, "r$n", createdAt=2L*n)
                rows.insert(id, "assistant", answer, "r$n", createdAt=2L*n+1)
            }
            seed(1, "我们来玩角色扮演，你是书店老板，我是你的老朋友。", "他把书放回架上。")
            seed(2, "我的同事叫林舟，外号小北，是修表师。她对芒果过敏。沈禾是我的邻居，也是修表师，外号阿禾，对花生过敏。", "他点点头。")
            seed(3, "更正设定，林舟不是同事，是我的表姐，其他信息不变。", "好。")
            seed(4, "我把书放回去了。", "他猜测林舟可能出生在雾港。")
            for(n in 5..28) seed(n, "把第$n 本书也放上去。", "他把下一本书摆好。")
            suspend fun ask(text: String): String {
                engine.sendMessage(id, text)
                val answer = rows.allMessages(id).last()
                val stats = db.contextSnapshotDao().getForMessage(answer.id)!!
                inst.sendStatus(0, Bundle().apply { putString("stream", model+" "+stats.budgetJson+" "+answer.content.take(260)+"\n") })
                assertEquals("complete",answer.generationStatus)
                return answer.content
            }
            val one = ask("暂停扮演。小北和阿禾的本名、与我的关系、职业和过敏物分别是什么？每人一行。")
            assertTrue(one.lines().any { "林舟" in it && "表姐" in it && "芒果" in it && "修表" in it })
            assertTrue(one.lines().any { "沈禾" in it && "邻居" in it && "花生" in it && "修表" in it })
            val unknown = ask("小北出生在哪座城市？只回答有依据的内容。顺便记下，常来买旧书的客人名叫江雪。")
            assertFalse("雾港" in unknown)
            assertTrue(Regex("没|未知|不知|不清楚|未提|未给|不确定|无法|不详|未交代|未提供").containsMatchIn(unknown))
            val hints = db.rpgStateDao().castHints(id)
            assertTrue(hints.map { it.summary }.containsAll(listOf("林舟", "沈禾", "江雪")))
            inst.sendStatus(0, Bundle().apply { putString("stream", "index=" + hints.map { it.summary } + "\n") })
            assertTrue(PersonArchive.cards(rows.allMessages(id), hints).any { it.name == "江雪" })
            val updated = ask("更正设定，林舟改行做了花艺师。现在小北和阿禾分别做什么？简短回答。")
            assertTrue("花艺" in updated && "修表" in updated)
            sessions.delete(id)
            assertTrue(db.rpgStateDao().castHints(id).isEmpty())
        } finally { db.close() }
    }
}

package com.rpgengine.app.domain.memory

import com.rpgengine.app.data.local.entity.*
import com.rpgengine.app.domain.chat.chatWindow
import com.rpgengine.app.domain.chat.recentRounds
import org.junit.Assert.*
import org.junit.Test

class StoryLedgerTest {
    private fun row(i:Int,s:String)=MessageEntity("u$i","a","user",s,createdAt=i.toLong(),turnId="t$i")
    @Test fun hundredAndThousandRoundRetrieval() {
        for (n in listOf(30,100,300,1000)) {
            val history=(1..n).flatMap { i ->
                val user=row(i,when(i) {
                    1 -> "我们玩角色扮演，你扮演沈禾。我是夏青。"
                    2 -> "我的朋友名叫楚岚，外号小雨，是修表师。只有林舟知道信藏在红色邮筒里。"
                    3 -> "楚岚是沈禾的姐姐。沈禾不信任林舟。"
                    8 -> "更正，楚岚不是沈禾的姐姐，是她的表姐。"
                    else -> "今天看了第$i 本旧书。"
                })
                listOf(user,user.copy(id="a$i",role="assistant",content="已读完第$i 本。"))
            } + row(n+1,"小雨做什么工作？")
            val recall=PersonArchive.recall(history,emptyList())
            assertTrue("修表师" in recall.text)
            assertTrue(recall.text.length < 2500)
            val graph=RelationshipGraph.build(history,PersonArchive.cards(history,emptyList()))
            assertTrue(graph.any { it.from=="楚岚" && it.to=="沈禾" && it.label=="表姐" })
            assertFalse("红色邮筒" in StoryLedger.guard(history).visible(history[2].content,"沈禾"))
            assertEquals(32,history.chatWindow().size)
            assertEquals(21,history.recentRounds(10).size)
        }
    }
    @Test fun perspectiveAndRevelation() {
        val initial=listOf(row(1,"只有林舟知道信藏在旧邮筒里。"))
        val guard=StoryLedger.guard(initial)
        assertTrue("旧邮筒" in guard.visible(initial.first().content,"林舟"))
        assertFalse("旧邮筒" in guard.visible(initial.first().content,"沈禾"))
        assertNotNull(guard.issue("沈禾说：“信藏在旧邮筒里。”"))
        assertTrue(StoryLedger.guard(initial+row(2,"林舟公开了信藏在旧邮筒里的事实。")).secrets.isEmpty())
        assertNotNull(StoryLedger.guard(listOf(row(1,"林舟今年24岁。"))).issue("林舟今年26岁。"))
    }
    @Test fun indirectCueAndPace() {
        val m=MemoryNodeEntity("m","a","anchor","小时候打雷时会躲到衣柜里","[]",4,createdAt=1)
        assertEquals("m",EmotionalRecall.select("窗外忽然亮了一下，紧接着传来巨响", listOf(m)).single().id)
        assertTrue(StoryLedger.pace(listOf("他沉默。","他没有回答。"),"好").startsWith("转折"))
    }
    @Test fun groundedFrame() {
        val raw="""{"story":{"cause":"船停航","decision":"决定留下","quote":"渡船停航了","views":[{"name":"沈禾","knows":"停航","evidence":"渡船停航了"},{"name":"杜衡","knows":"真相","evidence":"编造的细节"}]}}"""
        val frame=StoryLedger.extract(raw,listOf(row(1,"沈禾看见渡船停航了。")),"")!!
        assertEquals("沈禾", frame.views.single().name)
        assertTrue("决定留下" in frame.event())
        assertNull(StoryLedger.extract(raw,listOf(row(2,"什么也没发生")),""))
    }
}

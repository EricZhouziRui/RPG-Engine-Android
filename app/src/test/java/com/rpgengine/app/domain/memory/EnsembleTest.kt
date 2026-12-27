package com.rpgengine.app.domain.memory

import com.rpgengine.app.data.local.entity.MessageEntity
import org.junit.Assert.*
import org.junit.Test

class EnsembleTest {
    private val history=listOf("""姓名：顾言，代号「K-7」，外号「小满」，职业是修表师。
姓名：顾岩，代号「K-17」，外号「小满」，职业是摄影师。
姓名：林澈，网名「凌晨三点的猫」，呼号「A_09」，职业是调度员。
姓名：苏棠，绰号「404号糖罐」，职业是医生。
姓名：陈野，别名「白鲸」，职业是船长。
姓名：江淮，外号「蓝胡子」，笔名「月亮欠我5块」，职业是记者。
姓名：叶青，昵称「🍋茶」，职业是律师。
姓名：沈禾，代号「R.2」，职业是档案员。""","顾言是顾岩的姐姐。林澈和顾言是同事。K-17暗恋404号糖罐。苏棠信任白鲸。白鲸不信任苏棠。江淮是叶青的哥哥。R.2是凌晨三点的猫的徒弟。只有沈禾知道航海日志藏在黑色琴盒里。","更正设定，江淮不是叶青的哥哥，是她的表哥。K-7和白鲸是搭档。蓝胡子怀疑R.2。").mapIndexed { i,s ->
        MessageEntity("u$i","s","user",s,createdAt=i.toLong(),turnId="t$i")
    }
    @Test fun aliasCollisionAndDirection() {
        val roster=PersonArchive.cards(history,emptyList())
        assertEquals(roster.map{it.name to it.aliases}.toString(),8,roster.size)
        assertEquals(2,roster.count { "小满" in it.aliases })
        assertTrue(roster.single { it.name=="叶青" }.aliases.contains("🍋茶"))
        assertTrue(roster.single { it.name=="江淮" }.aliases.contains("月亮欠我5块"))
        val graph=RelationshipGraph.build(history,roster)
        for ((from,role,to) in listOf(Triple("顾岩","暗恋","苏棠"),Triple("苏棠","信任","陈野"),
            Triple("陈野","不信任","苏棠"),Triple("沈禾","徒弟","林澈"),Triple("江淮","表哥","叶青"),
            Triple("顾言","搭档","陈野"),Triple("江淮","怀疑","沈禾"))) {
            assertTrue("$from$role$to: $graph",graph.any{it.from==from && it.to==to && it.label==role})
        }
        val recall=PersonArchive.recall(history+history[0].copy(id="q",content="小满是谁？"),emptyList())
        assertTrue(recall.text, "歧义" in recall.text && "顾岩" in recall.names && "顾言" in recall.names)
    }
    @Test fun attributeItemToTheCorrectOwner() {
        val statements=listOf("我的朋友叫林舟，外号小北，是修表师。她不能吃芒果。上周她把蓝色怀表留在三号抽屉。我的同事叫许言，外号阿言，是装帧师，对花生过敏。","哪位留下了蓝色怀表？")
        val rows=statements.mapIndexed { i,s -> history[i].copy(content=s) }
        val recall=PersonArchive.recall(rows,emptyList())
        assertTrue(recall.text, "承接林舟，原文代词优先指林舟「上周她把蓝色怀表" in recall.text)
        assertFalse("承接许言，原文代词优先指许言「上周她把蓝色怀表" in recall.text)
        assertTrue("她不能吃芒果" in recall.text)
    }
}

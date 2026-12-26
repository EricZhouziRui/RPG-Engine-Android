package com.rpgengine.app

import com.rpgengine.app.domain.memory.*
import com.rpgengine.app.data.local.entity.MessageEntity
import org.junit.Assert.*
import org.junit.Test

class RelationshipGraphTest {
    private fun build(vararg text: String): List<Tie> {
        val rows = text.mapIndexed { i,t -> MessageEntity("u$i","s","user",t,createdAt=i.toLong(),turnId="t$i") }
        return RelationshipGraph.build(rows,PersonArchive.cards(rows, emptyList()))
    }

    @Test fun separateDirectionalAndSymmetricRelations() {
        val ties = build("林舟是沈禾的姐姐。林舟和江雪是同事。沈禾暗恋江雪。江雪不信任沈禾。")
        assertEquals(4,ties.size)
        assertTrue(ties.any { it.from == "沈禾" && it.to == "江雪" && it.label == "暗恋" })
        assertFalse(ties.any { it.from == "江雪" && it.label == "暗恋" })
        assertTrue(ties.any { it.from == "江雪" && it.to == "沈禾" && it.label == "不信任" })
    }
    @Test fun correctionAndKnowingAreScoped() {
        val ties = build("林舟是沈禾的姐姐。林舟是江雪的姐姐。", "更正，林舟不是沈禾的姐姐，而是她的表姐。","只有林舟知道钥匙在哪。","林舟是沈禾的同事吗？")
        assertFalse(ties.any { it.to == "沈禾" && it.label in listOf("姐姐","同事") })
        assertTrue(ties.any { it.to == "沈禾" && it.label == "表姐" })
        assertTrue(ties.any { it.to == "江雪" && it.label == "姐姐" })
        assertTrue(ties.any { it.kind == "知情" })
    }
    @Test fun changesOnlyOneDirection() {
        val ties = build("秦川信任白露。白露信任秦川。","秦川不再信任白露。")
        assertEquals(2,ties.size)
        assertTrue(ties.any { it.from == "白露" && it.label=="信任" })
    }
}

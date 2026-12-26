package com.rpgengine.app.ui.screens.chat

import com.rpgengine.app.data.local.dao.RequestStats
import com.rpgengine.app.data.local.entity.MessageEntity
import com.rpgengine.app.domain.memory.EmotionState
import com.rpgengine.app.domain.memory.RelationshipAxis
import org.junit.Assert.*
import org.junit.Test

class InspectorStateTest {
    @Test fun onlyThreeQuickTapsOpenOnce() {
        val gate = TripleTap()
        assertEquals(listOf(false, false, false, false, true, false),
            listOf(0L, 300L, 1500L, 1700L, 1950L, 2000L).map(gate::tap))
    }

    @Test fun compareOnlyTheSameRelationshipAndAxis() {
        val state = EmotionState("秦", "林", "", "", "", "", listOf(RelationshipAxis("信任", 3, "借给他钥匙")))
        val old = Feeling("a", state)
        val current = Feeling("b", state.copy(axes = emptyList()))
        assertEquals(3, current.previousLevel(old, "信任"))
        assertNull(current.previousLevel(old, "亲密"))
        assertNull(current.previousLevel(old.copy(state = state.copy(partner = "韩")), "信任"))
    }

    @Test fun regeneratedReplyKeepsItsOriginalRound() {
        fun line(id: String, turn: String, role: String) =
            MessageEntity(id, "s", role, id, createdAt = 0, turnId = turn)
        val retry = line("retry","1","assistant")
        val index = TurnIndex(listOf(line("q","1","user"), retry, line("p","2","user")))
        assertEquals(2, index.count)
        assertEquals(1, index.number("retry"))
        assertEquals("q", index.prompt(retry))
        assertNull(index.number("removed"))
    }

    @Test fun olderSnapshotsDoNotInventFlags() {
        val old = RequestStats("m", 56, "{")
        assertEquals("输入约 56 tokens", old.describe())
        val flags = old.copy(budgetJson = """{"max":400,"anchor":true,"beat":false}""")
        assertTrue("相关往事" in flags.describe())
        assertFalse("演绎参考" in flags.describe())
        assertEquals("", "bad".inspectorList())
    }
}

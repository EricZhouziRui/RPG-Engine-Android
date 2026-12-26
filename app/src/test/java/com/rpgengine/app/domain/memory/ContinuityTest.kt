package com.rpgengine.app.domain.memory

import org.junit.Test
import com.rpgengine.app.data.remote.provider.ChatTurn
import com.rpgengine.app.data.local.entity.MessageEntity
import org.junit.Assert.*
import com.rpgengine.app.domain.prompt.PromptTemplates

class ContinuityTest {
    @Test fun distinguishPlayerSecretsAndActorKnowledge() {
        val rules = PromptTemplates.renderSystemPrompt("","")
        assertTrue("Separate a character's mistaken belief from truth", "误信" in rules && "知情" in rules)
    }
    @Test fun distinguishTemporaryDetailFromBackstory() {
        val raw = """{"memories":[{"type":"backstory","content":"他曾欠债","evidence":"童年在山中"}]}"""
        val memories = MemoryExtractionParser.parse(raw).memories.mapNotNull { it.groundedIn(listOf("童年在山中")) }
        assertTrue(memories.none { it.content.contains("欠债") })
    }
    @Test fun updateAnObjectsStateEvenIfTheVerbsAreDifferent() {
        val past = StoredMemorySnapshot("1","object","茶盏在桌上",listOf("茶盏","桌子","摆放"),1)
        val next = MemoryCandidate("object","茶盏已摔碎",listOf("茶盏","碎片","摔碎"),4)
        assertTrue(MemoryConsolidator.plan(listOf(past),next) is MemoryConsolidation.Update)
    }
    @Test fun discardAndRecoveryAreOrdered() {
        val turn=ChatTurn("assistant","他把那根草根吐到一旁。")
        val frame=Continuity.derive(listOf(turn))
        assertTrue("草根" in frame.unavailable)
        assertNotNull(Continuity.issue(frame,"他嘴里的草根已经嚼得没味了。"))
        assertNull(Continuity.issue(frame,"他捡起草根，又将草根握着。"))
        assertNull(Continuity.issue(frame,"地上的草根沾满了泥。"))
        assertTrue(Continuity.derive(listOf(turn,ChatTurn("user","他捡回草根。"))).unavailable.isEmpty())
        assertTrue(Continuity.derive(listOf(ChatTurn("user","如果把信扔掉呢？"))).unavailable.isEmpty())
    }
    @Test fun contextRemainsBoundedAndSecretsStayDistinct() {
        val text=Continuity.derive(listOf(ChatTurn("user","真实身份是岛主，只有船长知情。"))+
            (1..300).map { ChatTurn("assistant","船长把货单放下，打开门，在甲板边坐下。") }).text
        assertTrue("岛主" in text && "坐下" in text && text.length <= 1100)
        assertNull(MemoryCandidate("secret","不是原句",listOf("甲/职业"),5,"不存在的证据").verified(listOf("秘密"),emptyList()))
    }
    @Test fun oneRerollCannotTrainTheStory() {
        val examples=(1..3).flatMap { i ->
            val old=MessageEntity("a$i","s","assistant","旧".repeat(40),createdAt=i.toLong(),turnId="t$i",isSuperseded=true)
            listOf(old,old.copy(isSuperseded=false,id="r$i",content="长".repeat(180),revision=2))
        }
        val next=MessageEntity("u","s","user","继续",createdAt=9,turnId="z")
        assertEquals("",Continuity.preference(examples.take(2)+next))
        assertTrue("展开" in Continuity.preference(examples+next))
        assertFalse("旧" in Continuity.preference(examples+next))
    }
    @Test fun noUseAfterHandOffUntilReturned() {
        val frame=Continuity.derive(listOf(ChatTurn("assistant","林把钥匙交给陈。")))
        assertNull(Continuity.issue(frame,"陈手里握着钥匙。"))
    }
}

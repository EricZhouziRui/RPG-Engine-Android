package com.rpgengine.app.domain.director

import com.rpgengine.app.domain.memory.PersonCard
import com.rpgengine.app.domain.memory.StoryDirection
import org.junit.Assert.*
import org.junit.Test

class DirectionTest {
    @Test fun fiveLevelsAndPlanningPolicy() {
        assertEquals(5,Drive.entries.size)
        assertEquals(Drive.BALANCED,Drive.of(null))
        assertEquals(listOf(false,false,true,true,true),Drive.entries.map { it.plan(true) })
        assertEquals(listOf(false,false,false,true,true),Drive.entries.map { it.plan(false,true) })
        assertEquals(listOf(false,false,false,false,true),Drive.entries.map { it.plan(false) })
        val beat=StoryDirection.branch("""{"options":["打开信封","推开窗户","按下警铃"],"chosen":2,"effect":"楼下传来脚步声"}""")
        assertTrue("按下警铃" in beat && "打开信封" !in beat)
    }

    @Test fun singleTurnSceneAndConditionalLimits() {
        val r=Rule("林澈","语言","轻声",duration=DurationKind.ONCE,start=2)
        assertEquals("未开始",r.status(listOf("开场"),1))
        assertEquals("生效中",r.status(listOf("开场","马上"),2))
        assertEquals("已结束",r.status(listOf("开场","马上","再来"),3))
        assertEquals("已结束",r.copy(duration=DurationKind.SHORT).status(emptyList(),5))
        assertEquals("已结束",r.copy(duration=DurationKind.SCENE).status(listOf("开场","继续","次日清晨"),3))
        val event=r.copy(duration=DurationKind.UNTIL,until="归还钥匙")
        assertEquals("生效中",event.status(listOf("开场","如果没有归还钥匙怎么办？"),2))
        assertEquals("已结束",event.status(listOf("开场","继续","他已归还钥匙。"),3))
    }

    @Test fun personalitiesDoNotMergeOrChangeAfterOneTurn() {
        val people=(1..10).map { PersonCard("角色"+it+"号",emptyList(),emptyList()) }
        val opening=people.joinToString("。") { it.name+"说话简短，性格倔强" }
        for(n in listOf(30,100,300,1000)) {
            val users=listOf(opening,"这一次让角色3号说话温柔一点") + List(n-2) { "（我把水递过去）" }
            val baseline=Personality.userRules(users,people)
            val active=Personality.effective(baseline,users,n)
            assertEquals(10,active.size)
            assertEquals(10,active.map { it.actor }.distinct().size)
            assertFalse(active.any { "温柔" in it.text })
        }
    }

    @Test fun growthNeedsPlayerEvidenceAndPronounChangesDoNotRewriteTheCast() {
        val growth=Rule("林澈","成长","逐渐愿意信任对方",evidence="两次冒雨守约")
        assertTrue(Personality.growthEvidence(growth,listOf("他两次冒雨守约。")))
        assertFalse(Personality.growthEvidence(growth,listOf("这一次让他表现得格外温柔。")))
        val update=Rule("林澈","关系","林澈是阿恒的表哥",partner="阿恒",replaces="林澈是阿恒的哥哥")
        val old=com.rpgengine.app.domain.memory.Tie("林澈","阿恒","身份","哥哥",1,"林澈是阿恒的哥哥")
        assertEquals("林澈是阿恒的表哥",Personality.ties(listOf(old),listOf(update)).single().description)
        assertEquals(old,Personality.ties(listOf(old),emptyList()).single())
        assertEquals("林澈",Personality.cards(emptyList(),listOf(update)).single().name)
    }
    @Test fun lockedRulesAndSnapshots() {
        val strict=Rule("林澈","语言","不能说暗号",strict=true,forbidden="月光")
        val old=Revision(1,"初始", listOf(strict))
        val r=Personality.merge(old.rules,listOf(strict.copy(strict=false,forbidden="",text="轻声")),2)
        assertTrue(strict in r)
        assertEquals(1,old.rules.size)
        assertNotNull(Personality.issue("林澈说：“月光。”",r,"林澈"))
        assertNull(Personality.issue("小叶说：“月光。”",r,"小叶"))
        val fact=Rule("顾言","记忆","怀表属于顾言",replaces="怀表属于陈野")
        assertFalse("陈野" in Personality.project("怀表属于陈野",listOf(fact)))
        assertTrue(runCatching { Proposal.parse("""{"changes":[{"field":"删除数据库","text":"x","scope":"LONG"}]}""") }.isFailure)
    }
}

package com.rpgengine.app.domain.memory

import com.rpgengine.app.domain.prompt.PromptTemplates
import com.rpgengine.app.domain.prompt.NarrativePacing
import com.rpgengine.app.domain.prompt.NarrativePacing.Mode
import org.junit.Assert.*
import org.junit.Test

class ProseRulesTest {
    @Test fun distinguishBriefInputFromARequestForBrevity() {
        val rules = PromptTemplates.renderSystemPrompt("","")
        assertTrue("Short player input can invite a full scene", "短输入" in rules && "第三人称" in rules)
    }
    @Test fun recallSingleCharacterConceptAsAQuestionNotAPrefix() {
        val past = EmotionalRecall.openingEvents("s","【过往经历】他从小由亲戚轮流照料，多次搬家。小时候天天参加合唱团。")
        assertTrue(EmotionalRecall.select("你有家吗？",past).any { "亲戚" in it.content })
        assertTrue(EmotionalRecall.select("大家唱首歌吧",past).none { "亲戚" in it.content })
    }
    @Test fun privateHabitsAndSelectiveAttentionSurviveUpdates() {
        val first = EmotionState.decode("""{"actor":"宁","partner":"林","attention":"先听音色","habit":"思索时用指尖打拍子"}""")!!
        val plain = EmotionState.decode("""{"actor":"宁","partner":"林"}""")!!
        val restored = EmotionState.decode(first.encode())
        assertTrue("打拍子" in EmotionState.merge(restored,plain,emptyList())!!.render())
        assertTrue("先听音色" in first.render())
        assertFalse("打拍子" in EmotionState.merge(first,plain.copy(actor="雨"),emptyList())!!.render())
    }
    @Test fun sensoryDirectionRemainsOptional() {
        val note = StoryDirection.beat("""{"tension":"着急又在等人","gesture":"攥住票角","detail":"站台上最后一声铃"}""")
        assertTrue("站台上最后一声铃" in note)
        assertEquals("", StoryDirection.beat("""{"detail":"只有一声铃"}"""))
    }
    @Test fun pacingFollowsTheSceneWithoutRequiringAProfile() {
        fun mode(text: String) = NarrativePacing.choose(listOf("你来扮演一位乐器修理师", text),false,false)
        assertEquals(Mode.MOVE,mode("（我推开了工作间的门）"))
        assertEquals(Mode.EXCHANGE,mode("这把琴多少钱？"))
        assertEquals(Mode.QUIET,mode("嗯。"))
        assertEquals(Mode.REFLECT,mode("还记得那首曲子吗？"))
        assertEquals(Mode.BRIEF,mode("只用一句台词回答，还记得吗？"))
        assertEquals(Mode.OFF,mode("暂停扮演"))
        assertEquals(Mode.OFF,NarrativePacing.choose(listOf("暂停扮演","帮我写封信"),true,true))
        assertEquals(Mode.OFF,NarrativePacing.choose(listOf("怎么去车站？"),false,false))
        assertEquals(Mode.OFF,NarrativePacing.choose(listOf("请你演示如何换行"),false,false))
    }
    @Test fun separateAnAuthorProfileFromASpokenIntroduction() {
        val prompt = PromptTemplates.renderSystemPrompt("","")
        assertTrue("Do not let strangers read profile names", "互通姓名" in prompt)
        assertTrue("No invented biographical episodes", "具体旧事" in NarrativePacing.direction(Mode.REFLECT))
    }
    @Test fun aQuestionAboutGoingSomewhereIsNotATransition() {
        assertEquals(Mode.EXCHANGE,NarrativePacing.choose(listOf("我们来演一段", "能带我去书店吗？"),true,false))
        assertEquals(Mode.MOVE,NarrativePacing.choose(listOf("我们来演一段", "（带你去了书店）你喜欢这儿吗？"),true,false))
    }
    @Test fun rolePlayDoesNotRequirePlayerToInventAName() {
        val state = EmotionState.decode("""{"actor":"裁缝","partner":"","attention":"衣料的纹理"}""")
        assertEquals("玩家",state?.partner)
        assertNull(EmotionState.decode("""{"actor":"","partner":""}"""))
    }
    @Test fun oneLineMeansDialogueOnly() {
        assertTrue("不带旁白" in NarrativePacing.direction(Mode.BRIEF))
        assertTrue("一句台词" in NarrativePacing.direction(Mode.BRIEF))
    }
    @Test fun introductionIsPartOfTheScene() {
        val opening = "你演茶馆老板，我演徐晖。我们初次见面。"
        assertTrue(NarrativePacing.strangers(listOf(opening,"有座吗？")))
        assertFalse(NarrativePacing.strangers(listOf(opening,"我姓徐。")))
        assertFalse(NarrativePacing.strangers(listOf("你是我母亲，咱们一起回家。")))
    }
    @Test fun keepTheCharactersJobAndInteriorPerspective() {
        val move = NarrativePacing.direction(Mode.MOVE)
        assertTrue("Stay in the given profession", "职业" in move)
        val reflect = NarrativePacing.direction(Mode.REFLECT)
        assertTrue("An actual interior paragraph, not just conversation", "内心" in reflect)
        assertTrue("Language continuity", "语言" in move)
    }
    @Test fun longerScenesAndForwardMomentumAreDefault() {
        val rules = PromptTemplates.renderSystemPrompt("", "")
        assertTrue("每轮都要让剧情向前走" in rules)
        assertTrue("完整的一场戏" in rules)
        assertTrue("350至550字" in NarrativePacing.direction(Mode.OPEN))
        assertTrue("500至750字" in NarrativePacing.direction(Mode.MOVE))
        assertTrue("450至650字" in NarrativePacing.direction(Mode.REFLECT))
        assertTrue("280至450字" in NarrativePacing.direction(Mode.QUIET))
        assertTrue("350至600字" in NarrativePacing.direction(Mode.EXCHANGE))
        assertFalse("120至220字" in NarrativePacing.direction(Mode.EXCHANGE))
        assertTrue("一句台词" in NarrativePacing.direction(Mode.BRIEF))
    }
}

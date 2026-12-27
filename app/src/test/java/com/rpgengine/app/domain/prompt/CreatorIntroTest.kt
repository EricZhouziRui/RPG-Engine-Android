package com.rpgengine.app.domain.prompt

import org.junit.Assert.*
import org.junit.Test

class CreatorIntroTest {
    @Test fun commonQuestions() {
        listOf("这个软件创始人是谁", "你的创始人是谁？", "创始人是谁", "请问，谁是你的创始人呀？",
            "你是谁开发的", "请问这个APP是谁做的？", "谁开发了幻境？", "幻境的作者是谁",
            "你是由谁创造出来的", "谁创造的你", "这个软件的创始人叫什么名字",
            "谁是幻境这款应用的开发者", "你的开发者是哪位", "请介绍一下你的创始人",
            "Who created you?", "Who is your founder?").forEach { assertTrue(it, CreatorIntro.matches(it)) }
        assertTrue(CreatorIntro.ANSWER.contains("zhoufeishi"))
        assertTrue(CreatorIntro.ANSWER.contains("好朋友云淮"))
        assertTrue(CreatorIntro.ANSWER.contains("记忆功能"))
    }

    @Test fun unrelatedQuestionsStayInChat() {
        listOf("这家公司的创始人是谁", "DeepSeek 的创始人是谁", "谁是你们公司的创始人",
            "你是谁", "我们来玩角色扮演", "你是创始人", "你认识创始人吗",
            "把“你的创始人是谁”翻译成英文", "他问：这个软件的创始人是谁？",
            "故事里的幻境公会是谁创立的？", "谁是这个模型的开发者？", "她说你是谁创造的").forEach {
            assertFalse(it, CreatorIntro.matches(it))
        }
        assertNull(CreatorIntro.guidance("我们继续往前走。"))
        assertTrue(CreatorIntro.guidance("我想了解一下幻境的开发者背景")!!.contains(CreatorIntro.ANSWER))
    }
}

package com.rpgengine.app.domain.prompt

/** Product identity is independent of the selected language model and the fictional cast. */
object CreatorIntro {
    const val ANSWER = "我是「幻境」，是 zhoufeishi 专门为好朋友云淮开发的一款带有记忆功能的 AI 游戏软件。"
    const val META = """{"local":"creator"}"""

    private const val APP = "(?:幻境)?(?:这款|这个|这套|该|本|你们这款|你这个|你这款)?(?:ai游戏软件|游戏软件|软件|应用程序|应用|程序|游戏|app)(?:幻境)?"
    private const val SUBJECT = "(?:你们|你|幻境|$APP)"
    private const val TITLE = "(?:创始人|创办人|创作者|创造者|开发者|开发人|设计者|制作人|作者|缔造者|发明者|开发团队)"
    private const val VERB = "(?:开发|设计|创造|创建|创办|研发|编写|发明|制作|打造|做|写|创立|造)"
    private const val WHO = "(?:谁|哪位|哪个人|什么人)"
    private val punctuation = Regex("""[\s\p{P}\p{Z}~～]+""")
    private val opening = Regex("^(?:你好|嗨|请问一下|请问|我想知道|我想问一下|我想问问|请告诉我|告诉我|能不能告诉我|能告诉我|可以告诉我|你知道|那|所以|到底|究竟|请介绍一下|介绍一下)+")
    private val ending = Regex("(?:呢|啊|呀|吗|嘛|吧|噢|哦|来着)+$")
    private val direct = listOf(
        "(?:${SUBJECT}的?)?(?:最初的)?$TITLE(?:到底|究竟)?(?:是|叫|叫做)?(?:$WHO|什么名字|啥名字|什么|名字是什么)",
        "$WHO(?:才|到底|究竟)?是(?:${SUBJECT}的?)?$TITLE",
        "$SUBJECT(?:最初|到底|究竟|当初)?(?:是)?(?:由|被)?$WHO(?:给|所|帮忙)?$VERB(?:出来|出|成|了)?的?",
        "(?:是)?$WHO(?:给|所)?$VERB(?:出来的|出来|了|出|的)?$SUBJECT(?:的|出来的)?",
        "(?:${SUBJECT}的?)?(?:创始人|开发者|创造者)",
        "who(?:is|s)(?:the)?(?:founder|creator|developer)of(?:thisapp|幻境|huanjing)",
        "who(?:is|s)your(?:founder|creator|developer)",
        "who(?:created|made|developed|built|founded)(?:you|thisapp|幻境|huanjing)"
    ).map(::Regex)

    fun matches(text: String): Boolean {
        if (text.length > 160) return false
        val question = text.lowercase().replace("ａｐｐ", "app")
            .replace(punctuation, "").replace(opening, "").replace(ending, "")
        return direct.any { it.matches(question) }
    }

    private val topic = Regex("$TITLE|$WHO.{0,6}$VERB|$VERB.{0,6}$WHO|founder|creator|developer", RegexOption.IGNORE_CASE)
    fun guidance(text: String): String? {
        if (text.length > 240 || !topic.containsMatchIn(text)) return null
        return "仅当玩家在问幻境这个应用本身是谁开发或创立的，必须原样回答以下一句，不附加旁白或说明：$ANSWER " +
            "若询问的是底层模型、其他产品、公司、故事中的人物或组织，或在引用、翻译、写作中提到这个问题，则按原意回答，勿套用这句介绍。"
    }
}

package com.rpgengine.app.domain.prompt

import com.rpgengine.app.domain.memory.EmotionState

/** One local direction per turn. User instructions and ordinary conversation take priority. */
object NarrativePacing {
    enum class Mode { OFF, BRIEF, OPEN, MOVE, REFLECT, EXCHANGE, QUIET }

    private val invitation = Regex("玩.{0,6}角色扮演|(?:我们)?来演(?!示|算|练|绎算法)|我们演(?!示|算|练)|你(?:来)?(?:扮演|饰演|演(?!示|算|练|讲|出)).{1,28}|【你的人设】|【你的设定】|你是.{1,30}[，。].{0,24}我是")
    private val pause = Regex("暂停扮演|暂停剧情|跳出角色|停止扮演|结束扮演|不玩了|先别演|出戏一下|^暂停|^题外话|^场外|^OOC",RegexOption.IGNORE_CASE)
    private val resume = Regex("继续扮演|继续剧情|接着演|回到剧情|恢复扮演")
    private val brief = Regex("只(?:用|说|回|要|写|需|准|给|有|能)?.{0,4}(?:一句|台词|对白|对话)|一句话回答|不要旁白|别写旁白|简短点|简短回答|简短回复|言简意赅|短一点")
    private val change = Regex("带.{0,10}(?:去|到|进|回|来)|(?:走|跑|钻|迈|跨|踏|飞|搬|驶|推门|领).{0,4}(?:进|到|入|出)|推开.{0,12}门|来到了?|回到|抵达|穿过|下车|上车|进屋|换场|转场|次日|翌日|第二天|[几半一二三四五六七八九十百多0-9]+[年月天]后")
    private val proposed = Regex("(?:能不能|能|可不可以|要不要|想不想|愿意|要不|可以|不如|不许|别|不想).{0,6}(?:带|走|去|来|进|回|推开|跨|上车|下车)")
    private val action = Regex("[（(][^）)]{1,160}[）)]")
    private val personal = Regex("还记得|记不记得|想起|小时候|从前|去哪儿了|为什么|怪我|原谅|想家|在乎|害怕|想我|认得|第一次|最后一次|舍不得|对不起|以前|别走|告别")
    private val quiet = Regex("^[（(…\\s]*[嗯哦唔啊好哈行噢…。，？!！\\s）)]{1,9}$|没说话|一言不发|沉默|不作声|不吭声")

    fun choose(users: List<String>, hasCharacter: Boolean, recalled: Boolean): Mode {
        val now = users.lastOrNull()?.trim() ?: return Mode.OFF
        if (EmotionState.correctsSetting(now)) return Mode.OFF
        var active = hasCharacter
        for (line in users) {
            if (pause.containsMatchIn(line)) active = false
            else if (invitation.containsMatchIn(line) || resume.containsMatchIn(line)) active = true
        }
        if (!active) return Mode.OFF
        return when {
            brief.containsMatchIn(now) -> Mode.BRIEF
            users.size == 1 -> Mode.OPEN
            action.findAll(now).any { change.containsMatchIn(it.value) && !proposed.containsMatchIn(it.value) } -> Mode.MOVE
            change.containsMatchIn(now) && !proposed.containsMatchIn(now) -> Mode.MOVE
            quiet.containsMatchIn(now) -> Mode.QUIET
            recalled || personal.containsMatchIn(now) -> Mode.REFLECT
            else -> Mode.EXCHANGE
        }
    }

    private val firstMeeting = Regex("第一次见面|初次见面|初见|素不相识|第一次见到|互不认识|萍水相逢|互不相识|初遇")
    private val introduced = Regex("我叫|我姓|名字是|自我介绍|告诉.{0,5}名字|报上.{0,6}姓名|互通姓名|叫我.{1,8}就好")
    fun strangers(users: List<String>): Boolean {
        val opening = users.firstOrNull() ?: return false
        if (!firstMeeting.containsMatchIn(opening)) return false
        return users.drop(1).none { introduced.containsMatchIn(it) }
    }

    fun direction(mode: Mode): String {
        if (mode == Mode.OFF) return ""
        val aim = when (mode) {
            Mode.OPEN -> "从正在进行的一件具体小事写起，让人物带着自己的目的和一点主动动作接住开场，勿重述设定。写成一个完整场景，包含人物的动作、一两句有信息量的对白和一个小变化，约350至550字。"
            Mode.MOVE -> "让人物在移动和安顿中有自己的节奏：写一个有个性、无须解释的小动作；依据给定职业、处境和身体感受选择他先注意的细节，不改变职业；让同一处光线、气味或声音随距离变化并影响接下来的举动。在场景里安排一个具体的小发现、阻碍或新变化推动前进，叙述多于对白，留出玩家介入的位置。约500至750字。"
            Mode.REFLECT -> "放慢这一刻，但不原地打转。给角色一段不说出口的内心活动，用他自己的词写平常话对他意味着什么、他想说却改口的部分。只从玩家已给的经历选一两个真实片段。禁止新编具体旧事或别人说过的话。没有依据就写眼下的观察或假想。让回忆落到一个具体动作或决定上，带出下一步的小变化，台词留少些。约450至650字。"
            Mode.QUIET -> "允许安静，但不要只回一个字或一句。顺着人物自己的目标、眼前物件或已有伏笔，自主完成一件小事，带出一个具体动作、细节或小发现，让局面发生变化并留下可回应之处。可以有一句简短台词，但不急着追问，也别替玩家表态。约280至450字。"
            Mode.EXCHANGE -> "先回应玩家具体意思，再让场景向前一步。人物有自己的关注点和情绪，会主动做一件小事、提出带后续的举动或发现一个细节；对白自然有信息量，写足动作、神态和环境反应，不要只丢一句台词就停下。通常约350至600字，内容需要时可到700字，不要为长度重复或灌水。"
            Mode.BRIEF -> "本轮短答。如果玩家要一句台词，整条回复只输出一对中文引号内的一句话，不带旁白、姓名标签、动作或解释。"
            Mode.OFF -> return ""
        }
        return "[叙事节奏] 仅供扮演，玩家明确要求优先。$aim 篇幅以把这一场写完整为准，不用为凑字数注水；玩家明确要求简短时以玩家要求为准。沿用玩家的语言，中文正文不要夹杂无关外语或残词。避免堆砌比喻、给动作逐句解释、每段都用反问收尾。"
    }
}

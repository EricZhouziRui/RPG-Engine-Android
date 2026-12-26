package com.rpgengine.app.domain.memory

import com.rpgengine.app.data.local.entity.MessageEntity
import com.rpgengine.app.data.remote.provider.ChatTurn
import com.rpgengine.app.domain.chat.accepted

/** This pass runs before every role-play turn, including while background extraction is pending. */
object Continuity {
    private val actions = Regex("丢掉|放下|递给|交给|扔掉|扔进|吐到|吐掉|耗尽|吃完|喝完|捡起|拾起|拿回|取回|拿起|打开|推开|关上|锁上|熄灭|点亮|穿上|脱下|坐下|站起|摔碎|撕碎|烧毁|起身|躺下")
    private val hypothetical = Regex("如果|要是|还没|没有|并未|打算|想要|准备|不要|似乎|能否|没能|别把|没把")
    private val lost = Regex("""(?:把|将)(?:手里的|嘴里的|那根|那张|那只|那枚|这枚|那半截|那件|那块|那支|这张|这只)*([\p{IsHan}]{1,7}?)(?:给|也|已经|一口|随手|直接|轻轻|彻底|用力|都|全)*(吐到|吐掉|吐在|吐出|丢掉|扔掉|扔进|摔碎|烧毁|撕碎|交给|喝完|吃完)""")
    private val recovery = Regex("捡起|捡回|拾起|拿回|归还|还给|重新拿|新买|另[一外]|换了|又拿|新的一|重新取")
    private val reuse = Regex("嚼|咀嚼|叼|握着|攥着|捏着|手里|指间|嘴里|咬着|含着|拿着|把玩|戴着|穿着|喝着|吃着")
    private val secret = Regex("秘密|没人知道|无人知|不知道我|瞒着|隐姓埋名|真实身份|假装是|不知情|误以为|并不知")
    private val reveal = Regex("坦白|告诉.{0,8}真相|揭[露开]|说出.{0,6}身份|得知|知道了|公开身份|承认自己")
    private val split = Regex("""[，。！？；\n]""")
    private val quote = Regex("""“[^”]*”|「[^」]*」""")
    private val glitch = Regex("""[\p{IsHan}]\s+[a-z]{3,}\s+[\p{IsHan}]""")

    data class Frame(val text: String, val unavailable: Set<String>)

    fun derive(history: List<ChatTurn>): Frame {
        val off = linkedSetOf<String>()
        val recent = ArrayDeque<String>()
        val secrets = ArrayDeque<String>()
        for (turn in history) {
            val source = if (turn.role=="user") "玩家" else "角色"
            if (turn.role=="user") {
                for (line in turn.content.split('。','\n','；')) {
                    if (secret.containsMatchIn(line) || reveal.containsMatchIn(line) || EmotionState.correctsSetting(line))
                        secrets.addLast(line.take(130))
                }
            }
            val text = quote.replace(turn.content.takeLast(1900),"")
            for (sentence in text.split(Regex("[。！？；\n]"))) {
                if (sentence.isBlank() || hypothetical.containsMatchIn(sentence)) continue
                if (recovery.containsMatchIn(sentence)) off.removeAll { it in sentence }
                // Hand-offs remain visible in the timeline. They do not make an object unavailable to the recipient.
                lost.findAll(sentence).forEach {
                    if (it.groupValues[2] == "交给") off.remove(it.groupValues[1])
                    else off.add(it.groupValues[1])
                }
                if (actions.containsMatchIn(sentence)) recent.addLast("$source " + sentence.takeLast(90))
            }
        }
        val block=buildString {
            if(secrets.isNotEmpty())appendLine("作者信息及揭晓顺序（按各人所知）：" + secrets.takeLast(4).joinToString(" → "))
            if(recent.isNotEmpty())appendLine("近期动作，后者优先：" + recent.takeLast(5).joinToString(" → "))
            if(off.isNotEmpty())appendLine("已离手或用尽，没有取回或更换前不可继续使用：" + off.takeLastItems().joinToString("、"))
        }
        return Frame(block.take(1100),off.takeLastItems().toSet())
    }
    private fun Set<String>.takeLastItems() = toList().takeLast(8)

    fun issue(frame:Frame, draft:String):String? {
        val narration=quote.replace(draft,"")
        for(item in frame.unavailable) {
            for(section in split.split(narration)) {
                if(item !in section) continue
                if(recovery.containsMatchIn(section))break
                if(reuse.containsMatchIn(section) && !hypothetical.containsMatchIn(section) &&
                    !Regex("不再|没再|先前|刚才|原本|已经没有|之前|早已|空空|仿佛|曾经").containsMatchIn(section))
                    return "物件「$item」此前已离手或耗尽。删去继续使用它的动作，不编造取回过程。"
            }
        }
        if(glitch.containsMatchIn(draft))return "检查夹在中文之间的外语残词，只修复明显误插，保留专名。"
        if(draft.lineSequence().any { it.startsWith("[关系推测") || it.startsWith("[叙事节奏]") })return "删去后台说明，仅保留角色正文。"
        return null
    }

    // Only compare lengths of versions the player kept and followed up on. No discarded text is injected.
    fun preference(messages:List<MessageEntity>):String {
        val groups=messages.filter { !it.isDeleted && it.role=="assistant" && it.generationStatus=="complete" }.groupBy { it.turnId }
        val lastUser=messages.lastOrNull { it.accepted() && it.role=="user" }?.createdAt ?: return ""
        val votes=groups.values.mapNotNull { versions ->
            val selected=versions.lastOrNull { it.accepted() && it.revision>1 && it.createdAt<lastUser } ?: return@mapNotNull null
            val prior=versions.lastOrNull { it.isSuperseded && it.revision<selected.revision } ?: return@mapNotNull null
            when {
                selected.content.length > prior.content.length*1.45 -> 1
                selected.content.length*1.45 < prior.content.length -> -1
                else -> null
            }
        }.takeLast(6).sum()
        return when {
            votes>=3 -> "本会话多次选择了较展开的版本，可略多写细节。"
            votes<=-3 -> "本会话多次选择了较短版本，可适量精简。"
            else -> ""
        }
    }
}

package com.rpgengine.app.domain.memory

import com.rpgengine.app.data.local.entity.*
import com.rpgengine.app.domain.chat.accepted
import kotlinx.serialization.json.*

data class Perspective(val name:String, val trait:String, val goal:String, val intention:String,
    val knows:String, val mistaken:String, val unknown:String, val evidence:String)
data class StoryFrame(val cause:String, val decision:String, val result:String, val quote:String,
    val views:List<Perspective>,val later:String) {
    fun encode() = buildJsonObject {
        put("cause",cause); put("decision",decision); put("result",result); put("quote",quote); put("later",later)
        putJsonArray("views") { views.forEach { v ->
            addJsonObject {
                put("name",v.name); put("trait",v.trait); put("goal",v.goal); put("intention",v.intention)
                put("knows",v.knows); put("mistaken",v.mistaken); put("unknown",v.unknown); put("evidence",v.evidence)
            }
        } }
    }.toString()

    fun event() = listOf(cause,decision,result).filter(String::isNotBlank).joinToString(" → ")
}

object StoryLedger {
    const val instruction = """另输出 story 对象。只追踪新增的、有后果的决定与人物认知变化，不把旧事件重复写入。没有证据则空字符串。quote 和 evidence 必须是最近对话逐字连续原句（4至48字），优先用户原文。每个字段限30字。views 最多4人，各自独立，必须使用原文存在的姓名。trait 为用户明示的稳定人格，goal 长期目标，intention 当下打算，knows 已知信息，mistaken 误信，unknown 明确不知；已获知时在 knows 写明事实，mistaken/unknown 用“已澄清”撤销旧记录。later 只写仍需处理的伏笔，不编造将来。普通问答返回 null。
"story":{"cause":"","decision":"","result":"","quote":"","later":"","views":[{"name":"","trait":"","goal":"","intention":"","knows":"","mistaken":"","unknown":"","evidence":""}]}"""
    fun extract(raw:String, recent:List<MessageEntity>, opening:String):StoryFrame? = runCatching {
        val obj = Json.parseToJsonElement(raw.substring(raw.indexOf('{'),raw.lastIndexOf('}')+1)).jsonObject["story"] as? JsonObject
            ?: return null
        val lines = recent.filter { it.accepted() }.map { it.content }
        val player = recent.filter { it.role == "user" }.map { it.content } + opening
        val frame = parse(obj)
        val views = frame.views.filter { v -> v.evidence.length >= 4 && lines.any { v.evidence in it } &&
            (lines + opening).any { v.name in it } }.map { v ->
            v.copy(trait = v.trait.takeIf { t -> player.any { t in it } }.orEmpty())
        }
        val valid = frame.quote.length >= 4 && lines.any { frame.quote in it }
        val next = if (valid) frame.copy(views=views) else StoryFrame("","","","",views,"")
        next.takeIf { it.views.isNotEmpty() || it.event().isNotBlank() }
    }.getOrNull()

    private fun parse(o: JsonObject) = StoryFrame(o.short("cause"),o.short("decision"),o.short("result"),
        o.short("quote",48),(o["views"] as? JsonArray).orEmpty().mapNotNull {
            val v = it as? JsonObject ?: return@mapNotNull null
            val name = v.short("name",24)
            if (name.isBlank()) null else Perspective(name,v.short("trait"),v.short("goal"),v.short("intention"),
                v.short("knows"),v.short("mistaken"),v.short("unknown"),v.short("evidence",48))
        }.distinctBy { it.name }.take(4),o.short("later"))
    fun decode(row:EventChainEntity) = runCatching { parse(Json.parseToJsonElement(row.summary).jsonObject) }.getOrNull()

    // Frames are newest first. Do not transfer another character's beliefs during a scene change.
    fun perspectives(frames:List<StoryFrame>):List<Perspective> =
        frames.flatMap { it.views }.groupBy { it.name }.values.map { history ->
            fun latest(read:(Perspective)->String) = history.firstNotNullOfOrNull { read(it).takeIf(String::isNotBlank) }
                ?.takeUnless { it == "已澄清" }.orEmpty()
            history.first().copy(trait=latest { it.trait },goal=latest { it.goal },intention=latest { it.intention },
                knows=latest { it.knows },mistaken=latest { it.mistaken },unknown=latest { it.unknown })
        }

    fun render(frames:List<StoryFrame>,input:String,focus:List<String>):String = buildString {
        val minds = perspectives(frames).sortedByDescending { it.name in input || it.name in focus }.take(5)
        if (minds.isNotEmpty()) appendLine("[分人物视角，推断可被原文修正；缺项不推断知情，不互通记忆]")
        for (v in minds) {
            appendLine(v.name+"："+listOf("稳定人格" to v.trait,"长远目标" to v.goal,"打算" to v.intention,
                "已知" to v.knows,"误信" to v.mistaken,"不知" to v.unknown).filter { it.second.isNotBlank() }
                .joinToString("；") { it.first + " " + it.second }.take(230))
        }
        val fragments = input.take(200).windowed(3).take(80)
        val events = frames.map { it.event() }.filter { it.isNotEmpty() }.distinct()
        val salient = events.filter { e -> focus.any { it in e } || fragments.any { it in e } }
        (events.take(2) + salient.take(3)).distinct().sortedByDescending { events.indexOf(it) }
            .forEach { appendLine("过往因果 $it") }
        frames.firstOrNull()?.later?.takeIf { it.isNotBlank() }?.let { appendLine("可能的后续线索，先核实是否已解决：$it") }
    }.take(1600)

    fun pace(replies:List<String>, input:String):String {
        val conflict = Regex("争吵|吼|摔门|质问|愤怒|怒道|厉声|发火|打断")
        val hesitation = Regex("沉默|欲言又止|没说话|没有回答|移开视线|张了张嘴|没有动")
        val last = replies.takeLast(3)
        return when {
            last.count { conflict.containsMatchIn(it) } >= 2 -> "余波：保留冲突后果，以距离或具体行动回应，不继续机械升级、突然和好。"
            last.count { hesitation.containsMatchIn(it) } >= 2 -> "转折：此前已反复犹豫，角色按自己的目标作出一个具体决定，给玩家新的回应空间。"
            Regex("翌日|次日|第二天|天后|年后|回来时|回到").containsMatchIn(input) ->
                "时间推进：考虑离场人物在这段时间能独立完成的一件小事，给出可见结果，不让其获知场外秘密。"
            input.length < 9 -> "主动：接住短回应，由角色推进手边的目标，优先兑现已有铺垫，不强迫玩家决定。"
            else -> "延续：从人物动机和未了后果选一条推进，不堆叠意外。"
        }
    }

    private val age = Regex("""([\p{IsHan}]{2,4})(?:今年|年龄为|年龄|才|刚满|已经|是)?[：:]?(\d{1,3})岁""")
    private val restricted = Regex("""只有([\p{IsHan}]{2,4})知道([^。！？；\n]{4,60})""")
    private val reveal = Regex("告诉了|公开|知道了|得知|揭开|揭露|告知|说出了|坦白|改设|更正")
    data class Guard(val ages:Map<String,Int>,val secrets:List<Pair<String,String>>) {
        // Keep unrevealed phrases out of the acting model's material, including old dialogue.
        fun visible(text:String,actor:String):String {
            var safe=text
            for ((owner,fact) in secrets) {
                if (actor==owner || (actor.isNotBlank() && owner.endsWith(actor)) || fact.length<4) continue
                safe=safe.replace(fact,"〔未向本角色公开的内容〕")
                val place=fact.substringAfter("藏在","").trim()
                if(place.length>=4) safe=safe.replace(place,"〔尚未获知的地点〕")
            }
            return safe
        }
        fun issue(reply:String):String? {
            for ((name,years) in ages) {
                val found = Regex(Regex.escape(name)+"""(?:今年|才|已经|刚满|是)?(\d{1,3})岁""").find(reply)
                if (found != null && found.groupValues[1].toInt() != years)
                    return "年龄冲突：$name 的年龄为 $years 岁，切勿擅改。"
            }
            for ((owner,fact) in secrets) {
                val speaker = Regex("""([\p{IsHan}]{2,4})(?:说道|说|回答|道)[：:]?[「“"]([^”」"]{1,200})""")
                if (speaker.findAll(reply).any { !it.groupValues[1].endsWith(owner) && fact in it.groupValues[2] })
                    return "秘密泄露：只有 $owner 知道「$fact」，其他人不能直接说出此事。"
            }
            return null
        }
    }

    private val actorPattern=Regex("""(?:你扮演|你饰演|你来演|换成你演)(?:[^，。；：\n]{0,16})([\p{IsHan}]{2,3})(?=[，。；：\n]|$)""")
    fun fallback(recent:List<MessageEntity>,character:CharacterExtraction?):StoryFrame? {
        val line=recent.asReversed().asSequence().filter { it.role=="user" && it.accepted() }
            .flatMap { it.content.split('。','；','\n').asSequence() }.map { it.trim() }.firstOrNull {
                it.length in 4..130 && !it.contains('？') && !it.contains('?') &&
                    (Milestones.matters(it) || "告诉" in it || "误以为" in it)
            } ?: return null
        val name=character?.characterName.orEmpty()
        val views=if(name.isBlank() || name !in line) emptyList() else listOf(
            Perspective(name,"",character?.goals.orEmpty(),"",if ("告诉$name" in line) line else "",
                if ("${name}误以为" in line) line else "","",line)
        )
        return StoryFrame("",line,"",line,views,"")
    }

    fun actor(lines:List<String>):String {
        for(line in lines.asReversed()) {
            val structured=PersonaStateExtractor.extract(line).characterName
            if(structured.isNotBlank())return structured
            val match=actorPattern.find(line)?.groupValues?.get(1)
            if(match!=null)return match
        }
        return ""
    }

    fun guard(messages:List<MessageEntity>):Guard {
        val ages = linkedMapOf<String,Int>()
        val facts = linkedMapOf<String,String>()
        for (m in messages) {
            if (!m.accepted() || m.role != "user") continue
            for (s in m.content.split('。','；','\n')) {
                if (Regex("年后|多年过去|岁生日|长大后").containsMatchIn(s)) ages.clear()
                if ('？' in s || '?' in s || "如果" in s) continue
                for (match in age.findAll(s)) {
                    val name = match.groupValues[1].removeSuffix("今年").removeSuffix("已经").removeSuffix("刚满")
                    if (name.length >= 2 && name !in setOf("年龄","今年","当年","那年","现在"))
                        ages[name] = match.groupValues[2].toInt()
                }
                if (reveal.containsMatchIn(s)) facts.entries.removeAll { e ->
                    e.value.windowed(2).any { it in s } || "公开所有" in s
                }
                for (match in restricted.findAll(s)) facts[match.groupValues[2].substringBefore('，')] = match.groupValues[1]
            }
        }
        return Guard(ages.entries.takeLastEntries(), facts.entries.toList().takeLast(10).map { it.value to it.key })
    }

    private fun Set<Map.Entry<String,Int>>.takeLastEntries() = toList().takeLast(16).associate { it.key to it.value }
}

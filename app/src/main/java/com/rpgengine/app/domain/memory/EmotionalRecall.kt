package com.rpgengine.app.domain.memory

import com.rpgengine.app.data.local.entity.MemoryNodeEntity
import kotlinx.serialization.json.*

object EmotionalRecall {
    // Short, local associations complement model-provided keywords, including in legacy chats.
    private val related = listOf(
        "有家|没家|家吗|回家|家人|住哪|住在|住处|住所|栖身|落脚|寄宿|寄人篱下|收养|孤儿院|搬家|无家可归",
        "工作|谋生|干什么的|做什么的|生计|职业|上班|打工|打零工",
        "故乡|家乡|老家|哪里人|哪儿人|生长|长大|故土", "童年|小时候|儿时|从小|年幼|年少时",

        "吃饭|晚饭|留饭|送饭|饿了|挨饿|饭盒|午饭|早餐|便当|晚餐|没吃|餐盒",
        "下雨|暴雨|大雨|雨伞|打伞|淋湿|雨衣|雨天", "打雷|雷鸣|雷声|雷雨|闪电|霹雳|电光|亮.{0,10}巨响|白光.{0,10}轰",
        "下雪|大雪|雪花|落雪|飘雪|积雪|雪天", "车站|站台|月台|末班车|候车",
        "失约|爽约|没来|放鸽子|如约|赴约", "遗忘|忘记|没人记得|被忽略|不记得",
        "过生日|生日|庆生|吹蜡烛", "告别|离别|送别|道别|永别",
        "看病|住院|医院|复诊|复查|急诊|救护车", "停电|断电|熄灯|没电",
        "来信|寄信|写信|信封|信纸|回信|邮戳|邮票|投递|寄件", "告别|离去|远行|分别|送行|离开|再见","信任|信赖|托付|放心|相信","约会|相约|约好|约定|赴约|等你|老地方","内疚|愧疚|自责|对不起|亏欠|道歉","生病|发烧|发热|高烧|滚烫|体温|退烧","恐惧|不安|恐慌|害怕|发抖|畏惧","失踪|失联|下落不明|不见了|没回来","饥饿|肚子叫|没吃饭|饿肚子|没吃东西","秘密|保密|隐瞒|瞒着|别说|别告诉", "承诺|约定|说好了|答应过|拉钩"
    ).map(::Regex)
    private val background = Regex("""[【\[]?(?:背景故事|故事背景|共同经历|过往经历|前情提要|人物背景|背景|往事)(?:[】\]]|[：:])\s*([^【\[]+)""")
    private val past = Regex("曾经|当年|长大|后来|从小|小时候|那一年|年前|上一次|童年|从前|那天|那年|那时候")
    fun openingEvents(session: String, opening: String): List<MemoryNodeEntity> {
        val source = opening.take(6000)
        val section = background.find(source)?.groupValues?.get(1)
        return (section ?: source).split(Regex("""[。！？\n；]|(?<=\p{L})\s{1,3}(?=\p{L})"""))
            .map { it.trim().trim('\\') }
            .filter { it.length >= 6 && (section != null || past.containsMatchIn(it)) }
            .take(40).mapIndexed { index, sentence ->
                MemoryNodeEntity("opening:$index", session, "anchor", "开场原文（用户视角）「" + sentence.take(150) + "」", "[]", 3, createdAt = 0)
            }
    }

    private fun terms(text: String): Set<String> = text.lowercase().split(Regex("""[^\p{L}\p{N}]+"""))
        .flatMap { it.windowed(2) }.toSet()

    fun grade(node: MemoryNodeEntity) = when {
        node.pinned || node.type in setOf("correction","fact","secret") -> "S"
        node.type in setOf("anchor","backstory") || node.importance == 5 -> "A"
        node.importance >= 3 -> "B"
        node.type == "detail" -> "D"
        else -> "C"
    }

    fun select(input: String, candidates: List<MemoryNodeEntity>): List<MemoryNodeEntity> {
        val text = input.takeLast(480).lowercase()
        val tokens = terms(text)
        val groups = related.filter { it.containsMatchIn(text) }
        return candidates.mapNotNull { item ->
            val cues = runCatching {
                Json.parseToJsonElement(item.keywords).jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull }
            }.getOrDefault(emptyList()).take(8).map { it.lowercase() }.filter { it.length >= 2 }
            val matches = cues.count { it in text } + groups.count { it.containsMatchIn(item.content) }
            val vector = terms(item.content.take(320) + " " + cues.joinToString(" "))
            val overlap = vector.count { it in tokens }
            val similarity = overlap / kotlin.math.sqrt((tokens.size * vector.size).coerceAtLeast(1).toDouble())
            if (grade(item) == "D" && matches == 0 && similarity < .18) return@mapNotNull null
            if (item.type == "anchor" && matches == 0 && overlap < 2 && !item.pinned) return@mapNotNull null
            val score = similarity * 12 + (if (grade(item) == "S") 3 else 0) + item.importance + 7 * matches.coerceAtMost(3) + 2 * overlap.coerceAtMost(5) +
                (if (item.pinned) 30 else 0)
            item to score
        }.sortedByDescending { it.second }.map { it.first }.distinctBy { it.content }.take(8)
    }
}

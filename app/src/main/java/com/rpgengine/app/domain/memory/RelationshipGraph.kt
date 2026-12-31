package com.rpgengine.app.domain.memory

import com.rpgengine.app.data.local.entity.MessageEntity
import com.rpgengine.app.domain.chat.accepted

data class Tie(val from: String, val to: String, val kind: String, val label: String,
               val round: Int, val source: String) {
    val description get() = when (kind) {
        "身份" -> "$from 是 $to 的$label"
        "共同关系" -> "$from 与 $to 是$label"
        "知情","导演修订" -> source
        "排除" -> "$from 不是 $to 的" + label.removePrefix("不是对方的")
        else -> "$from $label $to"
    }
}

// Derived only from accepted player lines. Replaying a prefix also rewinds corrections and secrets.
object RelationshipGraph {
    private const val N = """(?:[\p{IsHan}]{2,4}?|[A-Za-z]{2,22}|我|你)"""
    private const val R = "亲哥哥|亲姐姐|亲妹妹|亲弟弟|亲生父亲|亲生母亲|父亲|母亲|爸爸|妈妈|儿子|女儿|哥哥|姐姐|弟弟|妹妹|表姐|表妹|表哥|表弟|堂哥|堂姐|堂妹|堂弟|叔叔|姑姑|舅舅|师父|师傅|老师|学生|徒弟|师兄|师弟|师姐|师妹|上司|下属|同学|同事|邻居|室友|朋友|好友|闺蜜|搭档|发小|助手|助理|恩人|仇人|对手|前男友|前女友|男朋友|女朋友|丈夫|妻子|恋人|未婚妻|未婚夫|监护人|养父|养母|兄弟|姐妹|兄妹|姐弟|夫妻|情侣|青梅竹马|死对头|合伙人|陌生人"
    private val identity = Regex("""^($N)(?:其实|原来|现在|一直)?是($N)的($R)""")
    private val reverse = Regex("""^($N)的($R)(?:名叫|叫|是)($N)(?:$|[，,\s（(])""")
    private val shared = Regex("""^($N)(?:与|和|跟)($N)(?:现在|曾经|原来)?(?:是|成为了?)($R)""")
    private val feeling = Regex("""^($N)(?:一直|已经|其实|很|仍然|现在)?(不再信任|不信任|信任|不再喜欢|不喜欢|喜欢|暗恋|爱慕|讨厌|憎恨|恨|害怕|依赖|保护|怀疑|提防|防备|欺骗|原谅|救过|误会|仰慕|尊敬|爱着)($N)(?:$|[，,\s（(])""")
    private val replacement = Regex("""^($N)(?:并)?不是($N)的($R)[，,]?(?:而是|是)(?:($N|他|她)的)?($R)""")
    private val negative = Regex("""^($N)(?:不再是|不是)($N)的($R)""")
    private val unknown = Regex("不知道|不知情|只有.+知道|瞒着|未告诉|隐瞒|误以为|得知|告诉了|知晓|还不知|知道了|秘密|并不知|已经知道")
    private val ignore = Regex("[?？]|是不是|假如|如果|听说|可能|好像|或许|似乎|难道|猜测|以为.+是|曾经是|据说|传闻|假装")
    private val sentences = Regex("""[。；;！!\n\\]+|(?<=[?？])""")
    private val prefix = Regex("""^(?:[（(【\s]*(?:更正设定|更正|设定修正|关系设定|人物关系|修改设定|补充设定|设定|关系|改设|其实)[：:，,】\s]*)+""")
    private val invalid = Regex("""[的了着吗呢说问]|^(?:这个|那个|我们|他们|她们|你们|这人|对方|不是|只是|就是|可是|如果|还有|因为|自己|他|她|其实|现在|之前|从前|曾经|原来|已经)$""")
    private fun category(role: String) = when (role) {
        "同学","同事","好友","朋友","闺蜜","搭档","邻居","室友","发小","助理","助手","上司","下属","合伙人","老师","学生","师傅","师父","徒弟","仇人","对手","恩人","陌生人" -> role
        "丈夫","妻子","情侣","夫妻","恋人","男朋友","女朋友","前女友","前男友","未婚妻","未婚夫" -> "伴侣"
        else -> "亲属"
    }
    fun build(history: List<MessageEntity>, cards: List<PersonCard>): List<Tie> {
        val titles = cards.flatMap { card -> (card.aliases + card.name).map { it to card.name } }
            .groupBy({ it.first },{ it.second })
        val aliases = titles.entries.filter { (alias,owners) ->
            owners.distinct().size==1 && alias!=owners.first() && alias.length>=2
        }.associate { it.key.lowercase() to it.value.first() }
        val aliasRegex = if (aliases.isEmpty()) null else Regex(aliases.keys.sortedByDescending { it.length }
            .joinToString("|") { Regex.escape(it) },RegexOption.IGNORE_CASE)
        val current = linkedMapOf<Triple<String,String,String>,Tie>()
        var player = "玩家"
        var actor = "所演角色"
        fun resolve(raw: String) = when(raw) {
            "我" -> player
            "你" -> actor
            in titles -> titles[raw]?.distinct()?.singleOrNull()
            else -> raw.takeUnless { invalid.containsMatchIn(it) || it.endsWith("不") }
        }
        history.filter { it.role == "user" && it.accepted() }.forEachIndexed { index, message ->
            val persona = PersonaStateExtractor.extract(message.content)
            if (persona.playerName.isNotBlank()) player = persona.playerName
            if (persona.characterName.isNotBlank()) actor = persona.characterName
            for (sentence in message.content.split(sentences)) {
                val original = sentence.trim().replaceFirst(prefix,"").trim('（','）','(',')')
                val text = aliasRegex?.replace(original) { aliases[it.value.lowercase()] ?: it.value }
                    ?.replace(Regex("[“”「」『』]"),"") ?: original
                if (text.isBlank() || ignore.containsMatchIn(text)) continue
                fun put(a: String,b: String,kind: String,label: String,remove: String? = null) {
                    val from = resolve(a) ?: return
                    val to = resolve(b) ?: return
                    if (from == to) return
                    val undirected = kind == "共同关系" || kind == "身份"
                    val pair = if (undirected) listOf(from,to).sorted() else listOf(from,to)
                    if (kind == "身份") current.entries.removeAll { (_,t) -> t.from == from && t.to == to && t.label == "不是对方的$label" }
                    if (remove != null) current.entries.removeAll { (_,t) ->
                        setOf(t.from,t.to) == setOf(from,to) && t.label == remove
                    }
                    val slot = when(kind) {
                        "身份","共同关系" -> category(label)
                        "态度" -> when (label) {
                            "不再信任","不信任","信任" -> "信任"
                            "不再喜欢","不喜欢","喜欢","暗恋","爱慕","爱着" -> "喜欢"
                            else -> label
                        }
                        else -> label
                    }
                    val key = Triple(pair[0],pair[1],slot)
                    current[key] = Tie(from,to,kind,label,index+1,original.take(160))
                }
                if (unknown.containsMatchIn(text) && !text.contains("不要说出") && !text.startsWith("请") && !text.contains("严禁")) {
                    val who = titles.keys.filter { it in text }.sortedBy { text.indexOf(it) }
                    put(who.firstOrNull() ?: "相关人物",who.getOrNull(1) ?: "知情范围","知情",text.take(80))
                    continue
                }
                val fix = replacement.find(text)?.groupValues
                if (fix != null) {
                    val other = fix[4].takeUnless { it in listOf("他","她","") } ?: fix[2]
                    put(fix[1],fix[2],"排除","不是对方的"+fix[3],fix[3])
                    put(fix[1],other,"身份",fix[5])
                    continue
                }
                for (part in text.split('，',',')) {
                    val line = part.trim()
                    val a = identity.find(line)?.groupValues
                    val b = reverse.find(line)?.groupValues
                    val c = shared.find(line)?.groupValues
                    val d = feeling.find(line)?.groupValues
                    val e = negative.find(line)?.groupValues
                    when {
                        e != null -> put(e[1],e[2],"排除","不是对方的"+e[3],e[3])
                        a != null -> put(a[1],a[2],"身份",a[3])
                        b != null -> put(b[3],b[1],"身份",b[2])
                        c != null -> put(c[1],c[2],"共同关系",c[3])
                        d != null -> put(d[1],d[3],"态度",d[2])
                    }
                }
            }
        }
        return current.values.sortedByDescending { it.round }
    }

    fun relevant(ties: List<Tie>, input: String, focus: List<String>): List<Tie> {
        val direct = ties.filter { it.from in input || it.to in input || it.from in focus || it.to in focus }
        val neighbors = direct.flatMap { listOf(it.from,it.to) }.toSet()
        return (direct + ties.filter { it.kind == "知情" || it.from in neighbors || it.to in neighbors } + ties)
            .distinct().take(12).sortedBy { it.round }
    }

    fun render(ties: List<Tie>): String {
        if (ties.isEmpty()) return ""
        return "[人物关系·玩家明示，按先后排列，后来的修正优先]\n" +
            "分清每对人物及方向，单向感情不推断为双向，亲属称谓不倒置。甲是乙的姐姐只说明甲年长且为女性，不代表乙一定是弟弟。未明示性别时用名字。不要从职业、姓名或感情方向推断性别。同事、亲属和态度可以并存。关系不传递，不能据此推断彼此认识、在场或知情。若写明只有某人知道，其他人当时均不知情，后续明确获知或公开才改变。作者秘密只影响已知情者的行为。旧摘要、即兴内容和心理推测不能推翻明确关系。只作背景，不复述清单。\n" +
            ties.joinToString("\n") { "· " + it.description }.take(1200)
    }
}

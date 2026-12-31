package com.rpgengine.app.domain.director

import com.rpgengine.app.data.local.entity.*
import com.rpgengine.app.domain.chat.accepted
import com.rpgengine.app.domain.memory.PersonCard
import com.rpgengine.app.domain.memory.PersonNote
import com.rpgengine.app.domain.memory.Tie
import com.rpgengine.app.domain.memory.PersonaStateExtractor
import com.rpgengine.app.domain.memory.short
import kotlinx.serialization.json.*

enum class Drive(val label:String,val description:String,val instruction:String) {
    FOLLOW("跟随","专注眼前互动，转场和大事由你决定。","细写此刻的反应、潜台词与动作。停在玩家给出的时空内，别主动制造新事件、冲突、转场、新人物或强行追问。"),
    GENTLE("轻推","偶尔多一个动作或一句试探，顺着你的选择。","以回应为主，只让人物顺手做一个小动作或试探。允许停顿，不引入新矛盾、人物或转场。"),
    BALANCED("均衡","角色主动走一小步，给你留出选择。","顺着目标或已有伏笔推进一个小变化，不强推关系和结局。"),
    LEAD("引领","人物主动追求目标，带出线索或小阻碍。","角色主动采取一个有后果的行动，让现有伏笔进展、出现轻微阻力或选择；留出玩家干预空间。"),
    ACTIVE("主动","角色主动行动，发展伏笔，适时引入冲突。","先考虑三种不同后果，挑选一条最符合动机的路线。让人物作出实质行动，制造可回应的阻碍、利益冲突或意外发现。冲突须有因果，高潮后留余波，不要每轮加码。");

    fun plan(normal:Boolean,quiet:Boolean=false) = this==ACTIVE || this==LEAD && (normal || quiet) || this==BALANCED && normal
    fun direction() = "剧情主动性·$label。$instruction 不替玩家决定，不改变核心人格，不越过知情和行为限制。"
    companion object { fun of(raw:String?) = entries.firstOrNull { it.name==raw } ?: BALANCED }
}

enum class DurationKind(val label:String) {
    ONCE("单轮"), SCENE("本场景"), SHORT("三轮"), LONG("长期"), UNTIL("直到条件达成")
}

data class Rule(
    val actor:String, val field:String, val text:String, val partner:String="",
    val duration:DurationKind=DurationKind.LONG, val strict:Boolean=false,
    val until:String="", val forbidden:String="", val start:Int=1, val enabled:Boolean=true,
    val evidence:String="",val replaces:String=""
) {
    val subject get()=actor + if(partner.isBlank()) "" else " → $partner"
    val slot get()=listOf(actor,partner,field)
    fun line()="[$subject · $field · "+(if(strict)"严格" else "倾向")+" · ${duration.label}] $text"+
        (if(until.isNotBlank()) "；仅当「$until」已明确发生才解除" else "")+
        (if(forbidden.isNotBlank()) "；不可说出「$forbidden」" else "")

    fun status(users:List<String>, round:Int):String {
        if(!enabled)return "暂停"
        if(round<start)return "未开始"
        val elapsed=round-start
        val subsequent=users.drop(start-1).take(elapsed+1)
        val expired=when(duration){
            DurationKind.ONCE -> elapsed>0
            DurationKind.SHORT -> elapsed>=3
            DurationKind.SCENE -> subsequent.any { sceneChange.containsMatchIn(it) && !hypothesis.containsMatchIn(it) }
            DurationKind.LONG -> false
            DurationKind.UNTIL -> until.isNotBlank() && subsequent.any { msg ->
                msg.split('。','！','\n','；').any { clause -> until in clause && !hypothesis.containsMatchIn(clause) }
            }
        }
        return if(expired)"已结束" else "生效中"
    }

    fun encode()=buildJsonObject {
        put("actor",actor);put("field",field);put("text",text);put("partner",partner)
        put("scope",duration.name);put("strict",strict);put("until",until);put("forbidden",forbidden)
        put("start",start);put("enabled",enabled);put("evidence",evidence);put("replaces",replaces)
    }
    companion object {
        val fields=setOf("身份","人格","语言","行为","关系","情感","认知","记忆","限制","剧情","文风","成长")
        private val sceneChange=Regex("切换场景|换场|转场|换个场景|离开了?|翌日|第二天|次日|次日上午|来到|抵达|到了另一|回到|数日后|几天后")
        private val hypothesis=Regex("如果|假如|要是|还没|没有|尚未|并未|不曾|取消|别让|不会|打算|想要|要不要|可能|能否|准备|[?？]")
        fun parse(obj:JsonObject,stored:Boolean=false):Rule {
            val actor=obj.short("actor",40).ifBlank{"全局"}
            val field=obj.short("field")
            val text=obj.short("text",400)
            require(field in fields && text.isNotBlank()) { "调整项缺少内容或类型，请换种方式描述。" }
            val kind=DurationKind.entries.firstOrNull { it.name==obj.short("scope") || it.label==obj.short("scope") }
                ?: error("没有识别出期限，请写明单轮、本场景或长期。")
            val until=obj.short("until",80)
            require(kind!=DurationKind.UNTIL || until.length>=2) { "请写明解除限制的事件。" }
            val literal=obj.short("forbidden",32)
            return Rule(actor,field,text,obj.short("partner",40),kind,
                (obj["strict"] as? JsonPrimitive)?.booleanOrNull==true || literal.isNotBlank(),
                until,literal,if(stored) ((obj["start"] as? JsonPrimitive)?.intOrNull ?: 1).coerceAtLeast(1) else 1,
                !stored || (obj["enabled"] as? JsonPrimitive)?.booleanOrNull!=false,obj.short("evidence",140),obj.short("replaces",140))
        }
    }
}

data class Revision(val version:Int,val title:String,val rules:List<Rule>) {
    fun encode()=buildJsonObject {
        put("title",title.take(100));putJsonArray("rules"){rules.forEach { add(it.encode()) }}
    }.toString()
    companion object {
        fun read(row:EventChainEntity):Revision {
            val obj=Json.parseToJsonElement(row.summary).jsonObject
            return Revision(row.sequence,obj.short("title",100),obj.getValue("rules").jsonArray.map{ Rule.parse(it.jsonObject,true) })
        }
        val initial=Revision(0,"原始设定",emptyList())
    }
}

data class Proposal(val report:String,val changes:List<Rule>,val question:String="") {
    companion object {
        fun parse(raw:String):Proposal {
            val o=Json.parseToJsonElement(raw.substring(raw.indexOf('{'),raw.lastIndexOf('}')+1)).jsonObject
            val question=o.short("question",250)
            val edits=(o["changes"] as? JsonArray).orEmpty()
            require(edits.size<=24){"调整过多，请分次提交。"}
            val changes=if(question.isNotBlank()) emptyList() else edits.map { Rule.parse(it.jsonObject) }.distinct()
            val report=o.short("report",1000)
            require(report.isNotEmpty() || question.isNotEmpty() || changes.isNotEmpty())
            return Proposal(report,changes,question)
        }
    }
}

object Personality {
    private val temporary=Regex("这一轮|这一次|本轮|这次先|暂时|仅本次|就这次|今天先|这段里|这场戏|这一幕|接下来.{0,2}轮|今晚先")
    private val lasting=Regex("从现在开始|从此|今后|以后都|永久|更正设定|修改设定|重新设定|修改人设|更改人设|改设定")
    private val voice=Regex("语气|说话|口头禅|嗓音|措辞|称呼|台词|口吻|表达习惯|冷嘲|惜字|从不叫")
    private val trait=Regex("性格|脾气|核心人格|人设|骨子里|为人|生性|内向|外向|冷漠|沉默寡言|自尊|要强|开朗|敏感|毒舌|温吞|易怒")
    private val habit=Regex("行为|习惯|总是|从不|绝不|每当|怕|讨厌|原则|底线|不会主动")
    private val identity=Regex("身份|年龄|性别|职业|岁|身高|姓名|外貌")
    private val question=Regex("[?？]|如果|假如|是不是|要不要")
    fun userRules(users:List<String>,cards:List<PersonCard>):List<Rule> {
        val out=mutableListOf<Rule>()
        var main="所演角色"
        users.forEachIndexed { i,msg ->
            val p=PersonaStateExtractor.extract(msg)
            if(p.characterName.isNotBlank())main=p.characterName
            var owner=main
            val opening=i==0 || p.characterName.isNotBlank() || p.playerName.isNotBlank()
            for (part in msg.take(13000).split(Regex("""[。；\n\\]+|(?=【)"""))) {
                val line=part.trim()
                if(line.isBlank() || question.containsMatchIn(line))continue
                when {
                    line.startsWith("【我的") -> owner=p.playerName.ifBlank { "玩家" }
                    line.startsWith("【你的") -> owner=main
                    line.startsWith("【背景") || line.startsWith("【当前") -> owner=""
                }
                val explicit=lasting.containsMatchIn(line)
                val temp=temporary.containsMatchIn(line)
                val field=when {
                    voice.containsMatchIn(line)->"语言"
                    trait.containsMatchIn(line)->"人格"
                    habit.containsMatchIn(line)->"行为"
                    identity.containsMatchIn(line)->"身份"
                    explicit || temp -> "限制"
                    else -> continue
                }
                val direct=cards.filter { c -> c.name in line || c.aliases.any { it in line } }
                val name=direct.singleOrNull()?.name ?: if(direct.size>1)"相关人物" else owner
                if(name.isBlank() && !temp && !explicit)continue
                if(!opening && !explicit && !temp && !(direct.isNotEmpty() && (field=="人格" || field=="语言"))) continue
                val scope=when {
                    !temp -> DurationKind.LONG
                    Regex("今晚|这场戏|这一幕|这段里").containsMatchIn(line) -> DurationKind.SCENE
                    Regex("暂时|三轮|3轮").containsMatchIn(line) -> DurationKind.SHORT
                    else -> DurationKind.ONCE
                }
                val entry=Rule(name.ifBlank{"全局"},field,line.take(330),duration=scope,start=i+1,evidence="玩家第${i+1}轮")
                if(explicit && !temp)out.removeAll { it.slot==entry.slot }
                out.add(entry)
            }
        }
        return out.distinctBy { listOf(it.actor,it.text,it.start) }
    }

    fun effective(rules:List<Rule>,users:List<String>,round:Int):List<Rule> =
        rules.filter { it.status(users,round)=="生效中" }.asReversed()
            .distinctBy { listOf(it.slot,it.text) }.sortedByDescending { it.strict }

    fun merge(prior:List<Rule>,edits:List<Rule>,start:Int):List<Rule> {
        val rules=prior.toMutableList()
        for (edit in edits) {
            if(edit.duration==DurationKind.LONG && edit.field in setOf("人格","语言","身份","关系","认知","情感","文风","剧情","行为")) {
                rules.removeAll { it in prior && it.slot==edit.slot && it.duration==DurationKind.LONG && (!it.strict || edit.strict) }
            }
            rules.add(edit.copy(start=start,enabled=true))
        }
        return rules.distinct().also { require(it.size<=80 && it.sumOf { r -> r.line().length } <= 8000) { "规则过多，请删除已失效的规则。" } }
    }
    // Non-destructive projections provide the same effective facts to chat and inspection.
    fun cards(source:List<PersonCard>,rules:List<Rule>):List<PersonCard> {
        val changes=rules.filter { it.actor !in listOf("全局","所演角色","相关人物") }.groupBy { it.actor }
        val existing=source.associateBy { it.name }
        return (changes.keys+existing.keys).map { name ->
            val draft=changes[name].orEmpty().map { PersonNote(it.start,it.text,"导演修订") }
            val old=existing[name]
            PersonCard(name,old?.aliases.orEmpty(),draft + old?.notes.orEmpty().filterNot { project(it.text,rules)!=it.text })
        }
    }

    fun ties(source:List<Tie>,rules:List<Rule>):List<Tie> {
        val changes=rules.filter { it.field in setOf("关系","认知","情感") && it.actor!="全局" }
        return changes.map {
            Tie(it.actor,it.partner.ifBlank { "知情范围" },if(it.partner.isBlank())"知情" else "导演修订",
                it.text,it.start,it.text)
        } + source.filterNot { old ->
            project(old.source,rules)!=old.source || changes.any { change ->
                change.field=="关系" && old.kind=="身份" && old.from==change.actor && old.to==change.partner &&
                    change.replaces.isNotBlank() && old.label in change.replaces
            }
        }
    }

    fun project(raw:String, active:List<Rule>):String {
        var text=raw
        for (edit in active) {
            if(edit.replaces.length>=4 && edit.replaces!=edit.text &&
                edit.field in setOf("身份","关系","认知","记忆","人格","语言","行为")) {
                text=text.replace(edit.replaces,"〔此处已被导演更正，以最新明确设定为准〕")
            }
        }
        return text
    }

    fun growthEvidence(r:Rule,users:List<String>):Boolean {
        if (r.field!="成长") return true
        val evidence=r.evidence.trim('「','」','“','”',' ')
        return evidence.length>=4 && users.any { evidence in it && !temporary.containsMatchIn(it) }
    }

    fun render(base:List<Rule>,active:List<Rule>,input:String):String = buildString {
        appendLine("[人格基线与导演约束，仅用于执行，禁止直接复述]")
        appendLine("较早的临时要求只能在当时生效，不沿用已经结束的语气要求、剧情特例或一次称呼。若本轮未要求重复，恢复基线。")
        appendLine("逐个角色决定：稳定动机→此时感受→此人愿意表现的动作与台词。按对象切换态度，保留个人句式和称呼。一次示好、一次失言、短期情绪或你自己写的台词都不能永久改写人格。重大事件只产生有因果的动摇，永久成长须玩家明确改设或导演确认。临时要求到期后恢复。")
        val overridden=active.filter { it.duration==DurationKind.LONG && it.field in setOf("人格","身份","语言","行为") }.map { it.slot }
        base.filterNot { it.slot in overridden && it.duration==DurationKind.LONG }
            .sortedByDescending { it.actor in input }.take(24).forEach { appendLine("原始依据 "+it.line().take(240)) }
        if(active.isNotEmpty()) {
            appendLine("以下为当前有效的后台修订，直接覆盖冲突旧资料，绝不是剧情事件。严格限制优先，其次玩家当前明确改设、已确认修订、原始人格、关系状态、旧摘要与猜测。同级新修订在前。关系和感情变化不改变基本人格。")
            active.forEach { appendLine(it.line()) }
        }
    }

    fun issue(draft:String,rules:List<Rule>,actor:String):String? {
        for(r in rules.filter { it.strict && it.forbidden.isNotBlank() }) {
            if(r.actor!="全局" && r.actor!="所演角色" && actor.isNotEmpty() && r.actor!=actor &&
                !draft.contains(r.actor))continue
            if(r.forbidden in draft && (r.partner.isBlank() || r.partner in draft || r.actor==actor || actor.isBlank()))return "违反称呼或用词限制：${r.line()}。只修正对应角色的表达。"
        }
        if(draft.contains("[人格基线") || draft.contains("后台修订：")) return "删除后台说明，保留剧情。"
        return null
    }
}

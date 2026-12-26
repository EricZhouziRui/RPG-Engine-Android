package com.rpgengine.app.domain.memory

import kotlinx.serialization.json.*

data class RelationshipAxis(val name: String, val level: Int, val evidence: String)

data class EmotionState(
    val actor: String, val partner: String,
    val need: String, val fear: String, val conflict: String, val voice: String,
    val axes: List<RelationshipAxis>,
    val attention: String = "",
    val habit: String = ""
) {
    fun pairKey(session: String) = "bond:$session:" + actor.length + ":" + actor + partner

    fun encode(): String = buildJsonObject {
        put("actor", actor)
        put("partner", partner)
        put("need", need)
        put("fear", fear)
        put("conflict", conflict)
        put("voice", voice)
        put("attention", attention)
        put("habit", habit)
        putJsonArray("axes") {
            axes.forEach {
                addJsonObject {
                    put("name", it.name)
                    put("level", it.level)
                    put("evidence", it.evidence)
                }
            }
        }
    }.toString()

    fun render(): String = buildString {
        appendLine("[关系推测，随新事实修正，禁止照抄] $actor 对 $partner")
        if (need.isNotBlank()) appendLine("期待 $need")
        if (fear.isNotBlank()) appendLine("顾虑 $fear")
        if (conflict.isNotBlank()) appendLine("内在矛盾 $conflict")
        if (voice.isNotBlank()) appendLine("表达习惯 $voice")
        if (attention.isNotBlank()) appendLine("可能先留意 $attention")
        if (habit.isNotBlank()) appendLine("行为倾向（可省略，避免反复） $habit")
        val labels = listOf("极低","低","偏低","中等","偏高","高")
        axes.forEach { appendLine(it.name + " " + labels[it.level] + "，相关片段「" + it.evidence + "」") }
    }.trim()

    companion object {
        fun decode(raw: String): EmotionState? = runCatching {
            parse(Json.parseToJsonElement(raw) as? JsonObject)
        }.getOrNull()

        fun parse(obj: JsonObject?): EmotionState? {
            obj ?: return null
            val actor = obj.short("actor",32)
            val partner = obj.short("partner",32).ifBlank { "玩家" }
            if (actor.isBlank() || actor == partner) return null
            val axes = (obj["axes"] as? JsonArray).orEmpty().mapNotNull { item ->
                val a = item as? JsonObject ?: return@mapNotNull null
                val name = a.short("name",10)
                val level = (a["level"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
                val quote = a.short("evidence",48)
                if (level !in 0..5 || name.isBlank() || quote.length < 3) null
                else RelationshipAxis(name,level,quote)
            }.distinctBy { it.name }.take(5)
            return EmotionState(actor,partner,obj.short("need"),obj.short("fear"),
                obj.short("conflict"),obj.short("voice"),axes,
                obj.short("attention",42),obj.short("habit",42))
        }

        // Treat an estimate as a proposal. Reprocessing the same passage must not move a relationship twice.
        private val correction = Regex("""^\s*[(（【\[]?(?:更正设定|修改设定|变更设定|更新设定|改设定|设定修正|重新设定|更改设定|换角色)""")
        fun correctsSetting(input: String) = correction.containsMatchIn(input)

        fun merge(old: EmotionState?, proposal: EmotionState?, fresh: List<String>,
                  userLines: List<String> = fresh): EmotionState? {
            proposal ?: return old
            val prior = old?.takeIf { it.actor == proposal.actor && it.partner == proposal.partner }
            val axes = prior?.axes.orEmpty().associateBy { it.name }.toMutableMap()
            for (next in proposal.axes) {
                val last = axes[next.name]
                val explicit = userLines.any { correctsSetting(it) && next.evidence in it }
                if (!explicit && (last?.evidence == next.evidence || fresh.none { next.evidence in it })) continue
                if (last == null && axes.size >= 5) continue
                axes[next.name] = if (last == null || explicit) next else next.copy(
                    level = next.level.coerceIn(last.level - 1, last.level + 1)
                )
            }
            return proposal.copy(
                need = proposal.need.ifBlank { prior?.need.orEmpty() },
                fear = proposal.fear.ifBlank { prior?.fear.orEmpty() },
                conflict = proposal.conflict.ifBlank { prior?.conflict.orEmpty() },
                voice = proposal.voice.ifBlank { prior?.voice.orEmpty() },
                attention = proposal.attention.ifBlank { prior?.attention.orEmpty() },
                habit = proposal.habit.ifBlank { prior?.habit.orEmpty() },
                axes = axes.values.toList()
            )
        }
    }
}

internal fun JsonObject.short(field: String, limit: Int = 72): String =
    (this[field] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
        ?.replace(Regex("""[\r\n\t\[\]{}]""")," ")?.take(limit)
        ?.takeUnless { it in listOf("...","…","null","未知") }.orEmpty()

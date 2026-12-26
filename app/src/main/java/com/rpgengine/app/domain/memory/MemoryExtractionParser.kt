package com.rpgengine.app.domain.memory

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

data class MemoryCandidate(
    val type: String,
    val content: String,
    val keywords: List<String>,
    val importance: Int,
    val evidence: String = ""
) {
    // Persist the player's source passage verbatim rather than the model's reconstruction.
    fun groundedIn(playerText: List<String>): MemoryCandidate? {
        if (type !in setOf("anchor","backstory","fact","correction","secret")) return this
        if (evidence.length < 5 || playerText.none { evidence in it }) return null
        return copy(content = "用户原文「$evidence」")
    }

    fun verified(player: List<String>, scene: List<String>): MemoryCandidate? {
        val result = groundedIn(player) ?: return null
        if (type in setOf("object","belief","secret")) {
            if (keywords.firstOrNull().isNullOrBlank() || evidence.length < 3 || scene.none { evidence in it }) return null
        }
        return result
    }
}

data class SceneExtraction(
    val location: String = "",
    val time: String = "",
    val atmosphere: String = "",
    val presentCharacters: List<String> = emptyList(),
    val unresolvedConflicts: List<String> = emptyList()
)

data class CharacterExtraction(
    val characterName: String = "",
    val goals: String = "",
    val emotion: String = "",
    val relationshipTension: String = "",
    val addressTerms: String = "",
    val taboos: String = ""
)

data class PlotThreadExtraction(
    val title: String,
    val description: String,
    val status: String = "open"
)

data class PersonHint(val name: String, val evidence: String)

data class MemoryExtraction(
    val people: List<PersonHint> = emptyList(),
    val memories: List<MemoryCandidate> = emptyList(),
    val summary: String? = null,
    val scene: SceneExtraction? = null,
    val character: CharacterExtraction? = null,
    val plotThreads: List<PlotThreadExtraction> = emptyList(),
    val emotionState: EmotionState? = null
)

object MemoryExtractionParser {
    fun parse(raw: String): MemoryExtraction = runCatching {
        parseInternal(raw)
    }.getOrDefault(MemoryExtraction())

    private fun parseInternal(raw: String): MemoryExtraction {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return MemoryExtraction()
        val json = raw.substring(start, end + 1)
        val root = runCatching { Json.parseToJsonElement(json) as? JsonObject }.getOrNull()
            ?: return MemoryExtraction()

        val memories = (root["memories"] as? JsonArray)?.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val content = obj.text("content")
            if (content.isEmpty()) return@mapNotNull null
            val type = obj.text("type").lowercase().ifEmpty { "event" }
            val evidence = obj.text("evidence").take(120)
            if (type == "anchor" && evidence.length < 5) return@mapNotNull null
            MemoryCandidate(
                type = type,
                evidence = evidence,
                content = content.take(350),
                keywords = parseStringList(obj["keywords"]).take(8).map { it.take(32) },
                importance = ((obj["importance"] as? JsonPrimitive)?.intOrNull ?: 3).coerceIn(1, 5)
            )
        } ?: emptyList()

        val scene = (root["scene"] as? JsonObject)?.let { obj ->
            SceneExtraction(
                location = obj.string("location"),
                time = obj.string("time"),
                atmosphere = obj.string("atmosphere"),
                presentCharacters = parseStringList(obj["presentCharacters"]),
                unresolvedConflicts = parseStringList(obj["unresolvedConflicts"])
            )
        }
        val character = (root["character"] as? JsonObject)?.let { obj ->
            CharacterExtraction(
                characterName = obj.string("characterName"),
                goals = obj.string("goals"),
                emotion = obj.string("emotion"),
                relationshipTension = obj.string("relationshipTension"),
                addressTerms = obj.string("addressTerms"),
                taboos = obj.string("taboos")
            )
        }
        val plotThreads = (root["plotThreads"] as? JsonArray)?.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val title = obj.string("title")
            if (title.isBlank()) null else PlotThreadExtraction(
                title = title,
                description = obj.string("description"),
                status = obj.string("status").ifBlank { "open" }
            )
        } ?: emptyList()

        return MemoryExtraction(
            people = (root["people"] as? JsonArray).orEmpty().mapNotNull {
                val item = it as? JsonObject ?: return@mapNotNull null
                PersonHint(item.text("name"), item.text("evidence"))
            }.take(12),
            memories = memories.take(9),
            summary = root.text("summary").takeIf { it.isNotEmpty() },
            scene = scene,
            character = character,
            plotThreads = plotThreads.take(3),
            emotionState = EmotionState.parse(root["emotionState"] as? JsonObject)
        )
    }

    private fun JsonObject.string(key: String): String = text(key)

    private fun JsonObject.text(key: String): String = this[key]?.asText().orEmpty()

    private fun JsonElement.asText(): String = when (this) {
        is JsonPrimitive -> contentOrNull.orEmpty()
        is JsonArray -> mapNotNull { it.asText().takeIf(String::isNotBlank) }.joinToString("；")
        is JsonObject -> entries.mapNotNull { (key, value) ->
            value.asText().takeIf(String::isNotBlank)?.let { "$key：$it" }
        }.joinToString("；")
    }.trim()

    private fun parseStringList(element: JsonElement?): List<String> = when (element) {
        is JsonArray -> element.mapNotNull { it.asText().takeIf(String::isNotBlank) }
        null -> emptyList()
        else -> listOfNotNull(element.asText().takeIf(String::isNotBlank))
    }
}

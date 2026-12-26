package com.rpgengine.app.domain.memory

import com.rpgengine.app.data.local.entity.MessageEntity

object MemoryStateFallback {
    fun enrich(
        extraction: MemoryExtraction,
        persona: PersonaSnapshot,
        recentMessages: List<MessageEntity>,
        previousSummary: String?,
        priorCharacter: CharacterExtraction? = null,
        priorScene: SceneExtraction? = null
    ): MemoryExtraction {
        val recent = recentMessages
            .filter { it.content.isNotBlank() }
            .takeLast(6)
        val userText = recent.lastOrNull { it.role == "user" }?.content.orEmpty().compact(220)
        val assistantText = recent.lastOrNull { it.role == "assistant" }?.content.orEmpty().compact(320)
        val fallbackTail = if (Milestones.matters(userText) || Milestones.matters(assistantText)) buildString {
            if (userText.isNotBlank()) append("用户：").append(userText)
            if (assistantText.isNotBlank()) {
                if (isNotEmpty()) append("；")
                append("角色：").append(assistantText)
            }
        }.compact(520) else ""
        val fallbackSummary = listOfNotNull(
            previousSummary?.trim()?.takeIf { it.isNotEmpty() },
            fallbackTail.takeIf { it.isNotEmpty() }
        ).joinToString(" → ").takeLast(600)
        val fallbackCharacter = (priorCharacter ?: CharacterExtraction()).let {
            it.copy(characterName = persona.characterName.ifBlank { it.characterName })
        }
        val fallbackScene = priorScene ?: SceneExtraction(
            location = persona.currentScene.compact(240),
            time = inferTime(persona.currentScene),
            presentCharacters = listOf(persona.characterName, persona.playerName).filter(String::isNotBlank)
        )

        return MemoryExtraction(
            people = extraction.people,
            memories = extraction.memories.filterNot {
                it.type == "event" && (Milestones.trivial(it.content) || it.importance < 3 && !Milestones.matters(it.content))
            }.ifEmpty {
                if (fallbackTail.isBlank() || extraction.summary != null) emptyList() else
                listOf(
                    MemoryCandidate(
                        type = "event",
                        content = fallbackTail.compact(320),
                        keywords = listOf("rolling_event", "recent_dialogue"),
                        importance = 3
                    )
                )
            },
            summary = extraction.summary?.let(Milestones::clean)?.takeIf { it.isNotBlank() }
                ?: if (fallbackTail.isEmpty()) previousSummary else fallbackSummary,
            scene = mergeScene(extraction.scene, fallbackScene).takeUnless { it == SceneExtraction() },
            character = mergeCharacter(extraction.character, fallbackCharacter).takeUnless { it == CharacterExtraction() },
            plotThreads = extraction.plotThreads,
            emotionState = extraction.emotionState
        )
    }

    private fun mergeScene(current: SceneExtraction?, fallback: SceneExtraction): SceneExtraction =
        SceneExtraction(
            location = current?.location?.takeIf { it.isNotBlank() } ?: fallback.location,
            time = current?.time?.takeIf { it.isNotBlank() } ?: fallback.time,
            atmosphere = current?.atmosphere?.takeIf { it.isNotBlank() } ?: fallback.atmosphere,
            presentCharacters = current?.presentCharacters?.takeIf { it.isNotEmpty() } ?: fallback.presentCharacters,
            unresolvedConflicts = current?.unresolvedConflicts ?: fallback.unresolvedConflicts
        )

    private fun mergeCharacter(current: CharacterExtraction?, fallback: CharacterExtraction): CharacterExtraction =
        CharacterExtraction(
            characterName = fallback.characterName.takeIf { it.isNotBlank() }
                ?: current?.characterName?.takeIf { it.isNotBlank() }.orEmpty(),
            goals = current?.goals?.takeIf { it.isNotBlank() } ?: fallback.goals,
            emotion = current?.emotion?.takeIf { it.isNotBlank() } ?: fallback.emotion,
            relationshipTension = current?.relationshipTension?.takeIf { it.isNotBlank() } ?: fallback.relationshipTension,
            addressTerms = current?.addressTerms?.takeIf { it.isNotBlank() } ?: fallback.addressTerms,
            taboos = current?.taboos?.takeIf { it.isNotBlank() } ?: fallback.taboos
        )

    private fun inferTime(text: String): String = when {
        listOf("深夜", "夜里", "天黑", "今晚").any(text::contains) -> "夜晚"
        else -> ""
    }

    private fun String.compact(limit: Int): String {
        val normalized = replace(Regex("\\s+"), " ").trim()
        return if (normalized.length <= limit) normalized else normalized.take(limit - 1) + "…"
    }
}

package com.rpgengine.app.domain.memory

data class StoredMemorySnapshot(
    val id: String,
    val type: String,
    val content: String,
    val keywords: List<String>,
    val revision: Int
)

sealed interface MemoryConsolidation {
    data class Insert(val candidate: MemoryCandidate) : MemoryConsolidation
    data class Update(
        val existingId: String,
        val content: String,
        val keywords: List<String>,
        val importance: Int,
        val nextRevision: Int
    ) : MemoryConsolidation
}

object MemoryConsolidator {
    fun plan(existing: List<StoredMemorySnapshot>, candidate: MemoryCandidate): MemoryConsolidation {
        val candidateKeywords = candidate.keywords.map { it.lowercase() }.toSet()
        val match = existing.firstOrNull { stored ->
            stored.type == candidate.type && when {
                candidate.type in setOf("object","belief","secret") ->
                    !candidate.keywords.firstOrNull().isNullOrBlank() && stored.keywords.firstOrNull() == candidate.keywords.first()
                stored.content == candidate.content -> true
                candidate.type in setOf("anchor", "fact", "backstory", "correction") -> false
                candidate.type == "event" -> keywordSimilarity(stored.keywords, candidateKeywords) == 1.0
                else -> keywordSimilarity(stored.keywords, candidateKeywords) >= 0.5
            }
        }
        return if (match == null) {
            MemoryConsolidation.Insert(candidate)
        } else {
            MemoryConsolidation.Update(
                existingId = match.id,
                content = candidate.content,
                keywords = candidate.keywords,
                importance = maxOf(candidate.importance, 3),
                nextRevision = match.revision + 1
            )
        }
    }

    private fun keywordSimilarity(existing: List<String>, candidate: Set<String>): Double {
        if (candidate.isEmpty()) return 0.0
        val existingSet = existing.map { it.lowercase() }.toSet()
        val overlap = existingSet.intersect(candidate).size
        return overlap.toDouble() / maxOf(existingSet.size, candidate.size)
    }
}

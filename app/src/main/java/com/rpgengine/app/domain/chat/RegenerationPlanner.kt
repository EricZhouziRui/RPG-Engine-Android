package com.rpgengine.app.domain.chat

import com.rpgengine.app.data.local.entity.MessageEntity
import com.rpgengine.app.domain.prompt.CreatorIntro

data class RegenerationPlan(
    val target: MessageEntity,
    val sourceUserMessage: MessageEntity?,
    val contextMessages: List<MessageEntity>,
    val regenerateGroupId: String,
    val nextRevision: Int
)

object RegenerationPlanner {
    fun plan(messages: List<MessageEntity>, targetMessageId: String): RegenerationPlan {
        val ordered = messages.filterNot { it.isDeleted }.sortedBy { it.createdAt }
        val targetIndex = ordered.indexOfFirst { it.id == targetMessageId }
        require(targetIndex >= 0) { "Target message not found" }
        val target = ordered[targetIndex]
        require(target.role == "assistant") { "Only assistant messages can be regenerated" }

        val sourceUser = ordered.firstOrNull { it.role == "user" && it.turnId == target.turnId }
        val preceding = ordered.takeWhile { it.id != sourceUser?.id }.filter { it.accepted() }
        return RegenerationPlan(
            target = target,
            sourceUserMessage = sourceUser,
            contextMessages = preceding + listOfNotNull(sourceUser),
            regenerateGroupId = target.regenerateGroupId ?: target.id,
            nextRevision = ordered.count {
                it.turnId == target.turnId && it.role == "assistant"
            } + 1
        )
    }
}

internal fun MessageEntity.accepted() = !isDeleted && !isSuperseded && metaJson != CreatorIntro.META &&
    generationStatus == "complete" && content.isNotBlank()

// Pair by turn, ignoring failed and replaced attempts. The pending question is extra.
internal fun List<MessageEntity>.recentRounds(limit: Int): List<MessageEntity> {
    val valid = filter { it.accepted() }
    val users = valid.filter { it.role == "user" }.associateBy { it.turnId }
    val replies = valid.filter { it.role == "assistant" }.associateBy { it.turnId }
    val pairs = users.values.filter { it.turnId in replies }.takeLast(limit)
        .flatMap { listOf(it, replies.getValue(it.turnId)) }
    return pairs + listOfNotNull(valid.lastOrNull()?.takeIf { it.role == "user" && it.turnId !in replies })
}
internal fun List<MessageEntity>.chatWindow(): List<MessageEntity> {
    val valid = filter { it.accepted() }
    val recent = valid.recentRounds(15)
    val first = valid.firstOrNull { it.role == "user" } ?: return recent
    if (recent.firstOrNull()?.id == first.id) return recent
    val intro = if (first.content.length > 6000)
        first.content.take(4600) + "\n…\n" + first.content.takeLast(1400) else first.content
    return listOf(first.copy(content = intro)) + recent
}

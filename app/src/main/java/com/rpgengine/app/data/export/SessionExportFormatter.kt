package com.rpgengine.app.data.export

import com.rpgengine.app.data.local.entity.MessageEntity
import com.rpgengine.app.data.local.entity.SessionEntity
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object SessionExportFormatter {
    fun format(
        session: SessionEntity,
        messages: List<MessageEntity>,
        @Suppress("UNUSED_PARAMETER") apiKey: String? = null
    ): String = buildJsonObject {
        put("formatVersion", 1)
        put("session", buildJsonObject {
            put("id", session.id)
            put("title", session.title)
            put("providerId", session.providerId)
            put("model", session.model)
            put("contentRating", session.contentRating)
            put("createdAt", session.createdAt)
            put("updatedAt", session.updatedAt)
        })
        put("messages", buildJsonArray {
            messages.filterNot { it.isDeleted }.forEach { message ->
                add(buildJsonObject {
                    put("id", message.id)
                    put("role", message.role)
                    put("content", message.content)
                    put("createdAt", message.createdAt)
                    put("turnId", message.turnId)
                    put("revision", message.revision)
                    put("generationStatus", message.generationStatus)
                })
            }
        })
    }.toString()
}

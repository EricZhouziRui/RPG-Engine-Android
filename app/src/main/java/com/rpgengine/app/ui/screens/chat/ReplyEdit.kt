package com.rpgengine.app.ui.screens.chat

import com.rpgengine.app.data.local.entity.MessageEntity

internal data class ReplyEdit(val targetId: String, val draftId: String? = null)

// Room retains the accepted version until the replacement commits. Never show an abandoned draft.
internal fun List<MessageEntity>.forDisplay(edit: ReplyEdit?): List<MessageEntity> {
    val draft = edit?.draftId?.let { id ->
        firstOrNull { it.id == id && it.regeneratedFromMessageId == edit.targetId && it.generationStatus == "streaming" }
    }
    return mapNotNull { row ->
        when {
            row.regeneratedFromMessageId != null && row.generationStatus != "complete" -> null
            row.id == edit?.targetId -> draft ?: row.copy(content = "", generationStatus = "streaming", tokenEstimate = 0)
            else -> row
        }
    }
}

package com.rpgengine.app.ui.screens.chat

import androidx.room.invalidationTrackerFlow
import androidx.room.withTransaction
import com.rpgengine.app.data.local.AppDatabase
import com.rpgengine.app.data.local.dao.RequestStats
import com.rpgengine.app.data.local.entity.*
import com.rpgengine.app.domain.memory.EmotionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*

internal class TripleTap {
    private var count = 0
    private var first = 0L

    fun tap(now: Long): Boolean {
        if (count == 0 || now - first !in 0L..900L) {
            count = 0
            first = now
        }
        if (++count < 3) return false
        count = 0
        return true
    }
}

internal data class Feeling(val source: String, val state: EmotionState) {
    fun previousLevel(previous: Feeling?, name: String): Int? {
        val before = previous?.state ?: return null
        if (before.actor != state.actor || before.partner != state.partner) return null
        return before.axes.firstOrNull { it.name == name }?.level
    }
}

internal data class InspectorState(
    val character: CharacterStateEntity? = null,
    val scene: SceneStateEntity? = null,
    val feelings: List<Feeling> = emptyList(),
    val castHints: List<EventChainEntity> = emptyList(),
    val summaries: List<SummaryEntity> = emptyList(),
    val plots: List<PlotThreadEntity> = emptyList(),
    val memories: List<MemoryNodeEntity> = emptyList(),
    val requests: Map<String, RequestStats> = emptyMap(),
    val events: List<EventChainEntity> = emptyList(),
    val failed: Boolean = false
)

// Observe commits only while the sheet is open. Streaming text comes from the existing chat flow.
internal fun AppDatabase.inspectSession(id: String): Flow<InspectorState> =
    invalidationTrackerFlow("character_state", "scene_state", "plot_threads", "event_chain",
        "summaries", "memory_nodes", "context_snapshots")
        .conflate()
        .map {
            withTransaction {
                val rpg = rpgStateDao()
                InspectorState(
                    character = rpg.latestCharacter(id),
                    castHints = rpg.castHints(id),
                    events = rpg.timeline(id),
                    scene = rpg.latestScene(id),
                    feelings = rpg.emotions(id).mapNotNull { frame ->
                        EmotionState.decode(frame.summary)?.let { Feeling(frame.turnRangeEnd, it) }
                    },
                    summaries = memoryDao().recentSummaries(id),
                    plots = rpg.allPlots(id),
                    memories = memoryDao().activeMemories(id),
                    requests = contextSnapshotDao().requestStats(id).associateBy { it.messageId }
                )
            }
        }.flowOn(Dispatchers.IO)
        .catch { emit(InspectorState(failed = true)) }

internal class TurnIndex(messages: List<MessageEntity>) {
    private val users = messages.filter { it.role == "user" }
    private val numbers = users.mapIndexed { i, m -> m.turnId to i + 1 }.toMap()
    private val sources = messages.associate { it.id to numbers[it.turnId] }
    val count = users.size
    fun number(id: String?) = sources[id]
    fun label(id: String?) = number(id)?.let { "第 ${it} 轮" } ?: "轮次未知"
    fun prompt(message: MessageEntity) = numbers[message.turnId]?.let { users[it - 1].content }.orEmpty()
}

internal fun String.inspectorList() = runCatching {
    Json.parseToJsonElement(this).jsonArray.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        .filter(String::isNotBlank).joinToString(" · ")
}.getOrDefault("")

internal fun RequestStats.describe(): String {
    val values = runCatching { Json.parseToJsonElement(budgetJson).jsonObject }.getOrNull()
    val labels = mapOf("ties" to "人物关系", "relationship" to "关系推测", "anchor" to "相关往事",
        "prose" to "叙事节奏", "beat" to "演绎参考")
    val enabled = labels.filterKeys { (values?.get(it) as? JsonPrimitive)?.booleanOrNull == true }
    val max = (values?.get("max") as? JsonPrimitive)?.intOrNull
    val people = values?.get("people")?.toString()?.inspectorList().orEmpty()
    return buildString {
        append("输入约 $estimatedTokens tokens")
        if (max != null) append(" · 输出上限 $max")
        if (people.isNotBlank()) append("\n人物档案  $people")
        if (enabled.isNotEmpty()) append("\n已带入  " + enabled.values.joinToString(" · "))
        else if (labels.keys.all { (values?.get(it) as? JsonPrimitive)?.booleanOrNull == false })
            append("\n未带入关系、往事、节奏或演绎参考")
    }
}

package com.rpgengine.app.data.export

import android.util.Base64
import androidx.room.withTransaction
import com.google.gson.Gson
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import com.rpgengine.app.data.attachment.AttachmentStore
import com.rpgengine.app.data.attachment.Attachments
import com.rpgengine.app.data.local.AppDatabase
import com.rpgengine.app.data.local.entity.*
import com.rpgengine.app.data.remote.provider.ProviderPresets
import com.rpgengine.app.domain.memory.PersonArchive
import com.rpgengine.app.domain.memory.EmotionState
import com.rpgengine.app.domain.memory.Milestones
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.*
import java.util.UUID
import java.util.zip.*
import kotlinx.coroutines.flow.first

data class RestoredSession(val id: String, val legacy: Boolean)

private data class StateBackup(
    val summaries: List<SummaryEntity>,
    val nodes: List<MemoryNodeEntity>,
    val links: List<MemoryLinkEntity>,
    val events: List<EventChainEntity>,
    val scene: SceneStateEntity?,
    val character: CharacterStateEntity?,
    val plots: List<PlotThreadEntity>,
    val boundaries: List<BoundaryEntity>,
    val snapshots: List<ContextSnapshotEntity>
)

// This service has no access to provider credentials or application preferences.
class SessionExportService(private val db: AppDatabase, private val media: AttachmentStore) {
    private val gson = Gson()
    private val memory = db.memoryDao()
    private val rpg = db.rpgStateDao()

    suspend fun exportSession(id: String, stream: OutputStream, point: String? = null,
                              title: String? = null, before: Boolean = false) = withContext(Dispatchers.IO) {
        val (session, messages, state) = db.withTransaction {
            val origin = requireNotNull(db.sessionDao().getSession(id))
            val all = db.messageDao().getMessages(id)
            val target = point?.let { key -> all.first { it.id == key } }
            val keep = if (target == null) all else {
                val prefix = all.takeWhile { it.turnId != target.turnId }
                if (before) prefix else prefix + all.filter { it.turnId == target.turnId &&
                    (it.role == "user" || it.revision <= target.revision) }
                    .map { if (it.role == "assistant") it.copy(isSuperseded = it.id != target.id) else it }
            }
            val valid = keep.filterNot { it.isSuperseded }.mapTo(hashSetOf()) { it.id }
            fun include(source:String?) = point == null || source in valid
            val nodes = memory.nodes(id).filter { include(it.sourceMessageId) }
            val keys = nodes.mapTo(hashSetOf()) { it.id }
            val events = rpg.events(id).filter { it.id.startsWith("drive:") || it.turnRangeEnd.isBlank() || include(it.turnRangeEnd) }
            val session = if (point == null) origin else origin.copy(title=requireNotNull(title), pinned=false, archived=false)
            Triple(session,keep,StateBackup(
                memory.recentSummaries(id).filter { include(it.coveredEndMessageId) }, nodes,
                memory.links(id).filter { it.fromNodeId in keys && it.toNodeId in keys },
                events, rpg.latestScene(id)?.takeIf { include(it.sourceMessageId) },
                rpg.latestCharacter(id)?.takeIf { include(it.sourceMessageId) },
                rpg.allPlots(id).filter { include(it.sourceMessageId) },
                rpg.boundaries(id), db.contextSnapshotDao().snapshots(id).filter { include(it.messageId) }))
        }
        check(messages.none { it.generationStatus == "streaming" }) { "请等待当前回复完成再导出" }
        JsonWriter(stream.bufferedWriter()).use { out ->
            out.beginObject().name("formatVersion").value(2)
            gson.toJson(session, SessionEntity::class.java, out.name("session"))
            out.name("messages").beginArray()
            messages.forEach { gson.toJson(it, MessageEntity::class.java, out) }
            out.endArray()
            gson.toJson(state, StateBackup::class.java, out.name("state"))
            out.name("media").beginObject()
            messages.flatMap { Attachments.keys(Attachments.meta(it.attachmentsJson)) }.distinct().forEach { key ->
                out.name(key).value(Base64.encodeToString(media.image(id,key).readBytes(),Base64.NO_WRAP))
            }
            out.endObject().endObject()
        }
    }

    suspend fun fork(id: String, point: String, name: String, cache: File, before: Boolean = false) = withContext(Dispatchers.IO) {
        val file = File.createTempFile("branch", ".json", cache)
        try {
            file.outputStream().use { exportSession(id, it, point, name.take(80), before) }
            file.inputStream().use { importSession(it) }.id
        } finally { file.delete() }
    }

    suspend fun exportAll(output: OutputStream) = withContext(Dispatchers.IO) {
        val sessions = db.sessionDao().observeSessions().first()
        require(sessions.isNotEmpty()) { "暂无可备份的会话" }
        ZipOutputStream(output.buffered()).use { zip ->
            sessions.forEachIndexed { i, session ->
                zip.putNextEntry(ZipEntry("session-$i.json"))
                exportSession(session.id, object : FilterOutputStream(zip) {
                    override fun write(bytes: ByteArray, off:Int,len:Int) = out.write(bytes,off,len)
                    override fun close() = flush()
                })
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("complete-${sessions.size}"))
            zip.closeEntry()
        }
    }

    suspend fun restoreAll(input: InputStream, cache: File): Int = withContext(Dispatchers.IO) {
        val file = File.createTempFile("library", ".zip", cache)
        val created = mutableListOf<String>()
        try {
            file.outputStream().use { input.copyTo(it) }
            ZipFile(file).use { zip ->
                val count = zip.size() - 1
                require(count in 1..10000 && zip.getEntry("complete-$count") != null)
                db.withTransaction {
                    repeat(count) { index ->
                        val entry = requireNotNull(zip.getEntry("session-$index.json"))
                        require(entry.size in 1..400000000)
                        val restored = zip.getInputStream(entry).use { importSession(it) }
                        created.add(restored.id)
                    }
                }
            }
            created.size
        } catch (e: Exception) {
            created.forEach { media.deleteSession(it) }
            throw e
        } finally { file.delete() }
    }

    suspend fun importSession(input: InputStream): RestoredSession = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        var committed = false
        try {
            var version = 0
            var session: SessionEntity? = null
            val rows = mutableListOf<MessageEntity>()
            var state: StateBackup? = null
            val files = hashSetOf<String>()
            var textSize = 0L
            var mediaSize = 0L
            JsonReader(input.bufferedReader()).use { src ->
                val fields = hashSetOf<String>()
                src.beginObject()
                while (src.hasNext()) {
                    val name = src.nextName()
                    require(fields.add(name))
                    when (name) {
                        "formatVersion" -> version = src.nextInt()
                        "session" -> session = gson.fromJson(src, SessionEntity::class.java)
                        "messages" -> {
                            src.beginArray()
                            while (src.hasNext()) {
                                val row: MessageEntity = gson.fromJson(src, MessageEntity::class.java)
                                textSize += row.content.length
                                require(rows.size < 50000 && row.content.length <= 300000 && textSize <= 16000000)
                                require(row.role in listOf("user","assistant") && row.turnId.isNotBlank() && row.revision > 0)
                                rows.add(row)
                            }
                            src.endArray()
                        }
                        "state" -> state = gson.fromJson(src, StateBackup::class.java)
                        "media" -> {
                            src.beginObject()
                            while (src.hasNext()) {
                                val key = src.nextName()
                                require(UUID.fromString(key).toString() == key && files.add(key))
                                val encoded = src.nextString()
                                require(encoded.length <= 5500000)
                                val bytes = Base64.decode(encoded, Base64.DEFAULT)
                                mediaSize += bytes.size
                                require(mediaSize <= 256000000 && bytes.size >= 3 && bytes[0].toInt() == -1 && bytes[1].toInt() == -40)
                                val file = media.image(id,key)
                                file.parentFile!!.mkdirs()
                                file.writeBytes(bytes)
                            }
                            src.endObject()
                        }
                        else -> src.skipValue()
                    }
                }
                src.endObject()
                require(src.peek() == JsonToken.END_DOCUMENT)
            }
            require(version == 1 || version == 2 && state != null) { "不支持此备份版本" }
            val source = requireNotNull(session)
            require(ProviderPresets.byId(source.providerId) != null && source.model.isNotBlank())
            require(rows.map { it.id }.distinct().size == rows.size && rows.all { it.id.isNotBlank() })
            val legacy = version == 1
            val referenced = if (legacy) emptySet() else rows.flatMap {
                val meta = Attachments.meta(it.attachmentsJson)
                require(it.attachmentsJson == "[]" || meta != null)
                Attachments.keys(meta).also { keys -> require(keys.size <= 6) }
            }.toSet()
            require(referenced == files) { "附件与会话不匹配" }
            val now = System.currentTimeMillis()
            val target = if (legacy) SessionEntity(id, source.title, systemPrompt = "", providerId = source.providerId,
                model = source.model, temperature = 0.9, maxTokens = 4096, contentRating = "NORMAL",
                createdAt = source.createdAt, updatedAt = now)
            else source.copy(id = id, pinned = false, updatedAt = now, maxTokens = source.maxTokens.coerceIn(1,16384))
            val ids = mutableMapOf<String,String>()
            fun key(value: String) = ids.getOrPut(value) { UUID.randomUUID().toString() }
            fun ref(value: String?) = value?.let { key(it) }
            val answers = rows.filter { it.role == "assistant" }.groupBy { it.turnId }
            val winners = answers.mapValues { (_, choices) ->
                choices.filter { it.generationStatus == "complete" && it.content.isNotBlank() }.maxByOrNull { it.revision } ?: choices.first()
            }
            val messages = rows.map { row ->
                val status = if (row.generationStatus == "streaming") "stopped" else row.generationStatus
                if (legacy) MessageEntity(key(row.id), id, row.role, row.content, createdAt = row.createdAt,
                    turnId = key(row.turnId), revision = row.revision, generationStatus = status,
                    isSuperseded = row.role == "assistant" && winners[row.turnId]?.id != row.id)
                else row.copy(id = key(row.id), sessionId = id, turnId = key(row.turnId), generationStatus = status,
                    parentMessageId = ref(row.parentMessageId), regenerateGroupId = ref(row.regenerateGroupId),
                    regeneratedFromMessageId = ref(row.regeneratedFromMessageId), contextSnapshotId = ref(row.contextSnapshotId))
            }
            require(messages.filter { it.role == "assistant" && !it.isSuperseded &&
                (it.regeneratedFromMessageId == null || it.generationStatus == "complete") }
                .groupBy { it.turnId }.values.all { it.size == 1 })
            db.withTransaction {
                db.sessionDao().upsert(target)
                messages.forEach { db.messageDao().upsert(it) }
                if (legacy) {
                    if (messages.isNotEmpty()) PersonArchive.indexEntries(messages,emptyList()).forEach { rpg.indexPerson(it) }
                    val milestones = messages.filter { it.role == "user" && it.generationStatus == "complete" }
                        .flatMap { m -> m.content.split('。','；','\n').map(String::trim) }
                        .filter { it.length in 4..160 && !it.contains('？') && !it.contains('?') && Milestones.matters(it) }
                        .distinct().takeLast(8)
                    if (milestones.isNotEmpty()) memory.upsertSummary(SummaryEntity(
                        UUID.randomUUID().toString(), id, "旧版记录中的玩家原话，待核实：" + milestones.joinToString("。").takeLast(700),
                        messages.first().id,messages.last().id,1,now))
                } else with(requireNotNull(state)) {
                    summaries.forEach { memory.upsertSummary(it.copy(id=key(it.id),sessionId=id,
                        coveredStartMessageId=key(it.coveredStartMessageId),coveredEndMessageId=key(it.coveredEndMessageId))) }
                    nodes.forEach { memory.upsert(it.copy(id=key(it.id),sessionId=id,sourceMessageId=ref(it.sourceMessageId),
                        sourceTurn=ref(it.sourceTurn),supersededBy=ref(it.supersededBy))) }
                    memory.upsertLinks(links.map { it.copy(id=key(it.id),sessionId=id,fromNodeId=key(it.fromNodeId),toNodeId=key(it.toNodeId)) })
                    events.forEach {
                        val eventId = when {
                            it.id.startsWith("drive:") -> "drive:$id"
                            it.id.startsWith("control:") -> {
                                val revision=com.rpgengine.app.domain.director.Revision.read(it)
                                require(revision.rules.size<=80 && revision.rules.sumOf { r -> r.line().length }<=8000)
                                "control:$id:" + it.sequence
                            }
                            it.id.startsWith("emotion:") -> "emotion:" + key(it.turnRangeEnd)
                            it.id.startsWith("bond:") -> requireNotNull(EmotionState.decode(it.summary)).pairKey(id)
                            it.id.startsWith("cast:") -> "cast:$id:" + it.summary
                            it.id.startsWith("star:") -> "star:" + key(it.turnRangeEnd)
                            it.id.startsWith("story:") -> "story:" + key(it.turnRangeEnd)
                            else -> key(it.id)
                        }
                        rpg.saveEmotion(it.copy(id=eventId,sessionId=id,nodeId=ref(it.nodeId),
                            turnRangeStart=it.turnRangeStart.takeIf(String::isNotBlank)?.let(::key).orEmpty(),turnRangeEnd=it.turnRangeEnd.takeIf(String::isNotBlank)?.let(::key).orEmpty()))
                    }
                    character?.let { rpg.upsertCharacter(it.copy(id=key(it.id),sessionId=id,sourceMessageId=ref(it.sourceMessageId))) }
                    scene?.let { rpg.upsertScene(it.copy(id=key(it.id),sessionId=id,sourceMessageId=ref(it.sourceMessageId))) }
                    plots.forEach {
                        val related = gson.fromJson(it.relatedNodeIdsJson, Array<String>::class.java).map(::key)
                        rpg.upsertPlotThread(it.copy(id=key(it.id),sessionId=id,sourceMessageId=ref(it.sourceMessageId),
                            relatedNodeIdsJson=gson.toJson(related)))
                    }
                    boundaries.forEach { rpg.upsertBoundary(it.copy(id=key(it.id),sessionId=id)) }
                    snapshots.forEach { db.contextSnapshotDao().insert(it.copy(id=key(it.id),sessionId=id,messageId=key(it.messageId))) }
                }
            }
            committed = true
            RestoredSession(id, legacy)
        } finally {
            if (!committed) media.deleteSession(id)
        }
    }
}

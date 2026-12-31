package com.rpgengine.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.rpgengine.app.data.local.entity.*
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions WHERE id = :id LIMIT 1")
    fun observeSession(id: String): Flow<SessionEntity?>
    @Query("SELECT * FROM sessions ORDER BY pinned DESC, updatedAt DESC")
    fun observeSessions(): Flow<List<SessionEntity>>
    @Query("SELECT * FROM sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSession(sessionId: String): SessionEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: SessionEntity)
    @Query("DELETE FROM sessions WHERE id = :sessionId")
    suspend fun delete(sessionId: String)
}

data class MessageMatch(val sessionId: String, val id: String, val role: String, val snippet: String)

@Dao
interface MessageDao {
    // Literal matching keeps %, _ and quotes searchable. Only return a bounded preview.
    @Query("""
        SELECT sessionId, id, role,
            substr(content, max(1, instr(lower(content), lower(:term)) - 12), length(:term) + 50) AS snippet
        FROM messages
        WHERE isDeleted = 0 AND isSuperseded = 0 AND role IN ('user', 'assistant')
          AND (regeneratedFromMessageId IS NULL OR generationStatus = 'complete')
          AND instr(lower(content), lower(:term)) > 0
        ORDER BY createdAt DESC, revision DESC
    """)
    fun searchMessages(term: String): Flow<List<MessageMatch>>

    @Query("UPDATE messages SET generationStatus = 'stopped', content = CASE WHEN content = '' THEN '上次生成中断，可重新生成。' ELSE content END WHERE generationStatus = 'streaming' AND createdAt < :before")
    suspend fun recoverInterrupted(before: Long)
    @Query("SELECT * FROM messages WHERE sessionId = :sessionId AND isDeleted = 0 AND isSuperseded = 0 ORDER BY createdAt ASC, CASE WHEN role = 'user' THEN 0 ELSE 1 END, revision ASC")
    fun observeMessages(sessionId: String): Flow<List<MessageEntity>>
    @Query("SELECT * FROM messages WHERE sessionId = :sessionId AND isDeleted = 0 ORDER BY createdAt ASC, CASE WHEN role = 'user' THEN 0 ELSE 1 END, revision ASC")
    suspend fun getMessages(sessionId: String): List<MessageEntity>
    @Query("SELECT * FROM messages WHERE id = :messageId LIMIT 1")
    suspend fun getMessage(messageId: String): MessageEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: MessageEntity)
    @Query("UPDATE messages SET isDeleted = 1 WHERE id = :messageId")
    suspend fun softDelete(messageId: String)
    @Query("UPDATE messages SET isSuperseded = 1 WHERE id = :messageId")
    suspend fun markSuperseded(messageId: String)
    @Query("UPDATE messages SET content = :content, generationStatus = :status, tokenEstimate = :tokenEstimate WHERE id = :messageId")
    suspend fun updateMessage(messageId: String, content: String, status: String, tokenEstimate: Int)
    @Query("SELECT * FROM messages WHERE regenerateGroupId = :groupId ORDER BY revision ASC")
    suspend fun revisions(groupId: String): List<MessageEntity>
    @Query("DELETE FROM messages WHERE sessionId = :sessionId")
    suspend fun deleteBySession(sessionId: String)
}

@Dao
interface MemoryDao {
    @Query("UPDATE memory_nodes SET content=:text, revision=revision+1, pinned=1, importance=5, confidence=1, lastRecalledAt=:time WHERE sessionId=:id AND id=:key AND status='active'")
    suspend fun correct(id:String,key:String,text:String,time:Long): Int
    @Query("UPDATE memory_nodes SET pinned=:pin WHERE sessionId=:id AND id=:key")
    suspend fun pin(id:String,key:String,pin:Boolean)
    @Query("SELECT * FROM memory_nodes WHERE sessionId = :id")
    suspend fun nodes(id: String): List<MemoryNodeEntity>
    @Query("SELECT * FROM memory_links WHERE sessionId = :id")
    suspend fun links(id: String): List<MemoryLinkEntity>
    @Query("SELECT * FROM memory_nodes WHERE sessionId = :sessionId AND status = 'active' ORDER BY COALESCE(lastRecalledAt, createdAt) DESC, importance DESC")
    suspend fun activeMemories(sessionId: String): List<MemoryNodeEntity>

    @Query("SELECT * FROM memory_nodes WHERE sessionId = :sessionId AND status = 'active' AND type IN ('object','belief','secret','correction') ORDER BY COALESCE(lastRecalledAt,createdAt) DESC LIMIT 24")
    suspend fun world(sessionId: String): List<MemoryNodeEntity>

    @Query("SELECT * FROM summaries WHERE sessionId = :sessionId ORDER BY version DESC LIMIT 3")
    suspend fun recentSummaries(sessionId: String): List<SummaryEntity>

    @Query("SELECT * FROM memory_nodes WHERE sessionId = :sessionId AND status = 'active' ORDER BY importance DESC, createdAt DESC")
    fun observeMemories(sessionId: String): Flow<List<MemoryNodeEntity>>
    @Query("SELECT * FROM memory_nodes WHERE sessionId = :sessionId AND status = 'active' ORDER BY importance DESC, lastRecalledAt DESC, createdAt DESC LIMIT :limit")
    suspend fun recall(sessionId: String, limit: Int): List<MemoryNodeEntity>
    @Query("SELECT * FROM memory_nodes WHERE sessionId = :sessionId AND status = 'active' AND type = 'anchor' ORDER BY createdAt DESC LIMIT 96")
    suspend fun anchors(sessionId: String): List<MemoryNodeEntity>
    @Query("SELECT * FROM memory_nodes WHERE sessionId = :sessionId AND type = :type AND status = 'active' ORDER BY importance DESC")
    suspend fun activeByType(sessionId: String, type: String): List<MemoryNodeEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(node: MemoryNodeEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSummary(summary: SummaryEntity)
    @Query("SELECT * FROM summaries WHERE sessionId = :sessionId ORDER BY version DESC LIMIT 1")
    suspend fun latestSummary(sessionId: String): SummaryEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLinks(links: List<MemoryLinkEntity>)
    @Query("DELETE FROM summaries WHERE sessionId = :sessionId AND version < :minVersion")
    suspend fun deleteSummariesBefore(sessionId: String, minVersion: Int)
    @Query("DELETE FROM memory_nodes WHERE sessionId = :sessionId")
    suspend fun deleteNodesBySession(sessionId: String)
    @Query("DELETE FROM memory_links WHERE sessionId = :sessionId")
    suspend fun deleteLinksBySession(sessionId: String)
    @Query("DELETE FROM summaries WHERE sessionId = :sessionId")
    suspend fun deleteSummariesBySession(sessionId: String)
}

@Dao
interface RpgStateDao {
    @Query("SELECT * FROM event_chain WHERE sessionId=:id AND id LIKE 'control:%' ORDER BY sequence DESC")
    suspend fun controls(id:String): List<EventChainEntity>
    @Query("SELECT * FROM event_chain WHERE sessionId=:id AND id LIKE 'control:%' ORDER BY sequence DESC")
    fun observeControls(id:String): Flow<List<EventChainEntity>>
    @Query("SELECT summary FROM event_chain WHERE sessionId=:id AND id LIKE 'drive:%' LIMIT 1")
    suspend fun drive(id:String):String?
    @Query("SELECT summary FROM event_chain WHERE sessionId=:id AND id LIKE 'drive:%' LIMIT 1")
    fun observeDrive(id:String): Flow<String?>
    @Query("DELETE FROM event_chain WHERE sessionId=:id AND id=:key")
    suspend fun removeEvent(id: String,key: String)
    @Query("SELECT * FROM event_chain WHERE sessionId=:id AND id LIKE 'star:%'")
    fun stars(id: String): Flow<List<EventChainEntity>>
    @Query("SELECT * FROM event_chain WHERE sessionId=:id AND id LIKE 'story:%' ORDER BY sequence DESC")
    suspend fun timeline(id: String): List<EventChainEntity>
    @Query("SELECT * FROM event_chain WHERE sessionId = :id")
    suspend fun events(id: String): List<EventChainEntity>
    @Query("SELECT * FROM boundaries WHERE sessionId = :id")
    suspend fun boundaries(id: String): List<BoundaryEntity>
    @Query("SELECT * FROM event_chain WHERE sessionId = :sessionId AND id LIKE 'cast:%'")
    suspend fun castHints(sessionId: String): List<EventChainEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun indexPerson(hint: EventChainEntity)

    @Query("SELECT * FROM plot_threads WHERE sessionId = :sessionId ORDER BY status = 'open' DESC, updatedAt DESC")
    suspend fun allPlots(sessionId: String): List<PlotThreadEntity>

    @Query("DELETE FROM memory_nodes WHERE sessionId = :sessionId AND sourceMessageId IN (SELECT id FROM messages WHERE sessionId = :sessionId AND createdAt >= :cutoff)")
    suspend fun invalidateMemories(sessionId: String, cutoff: Long)

    @Query("DELETE FROM summaries WHERE sessionId = :sessionId AND coveredEndMessageId IN (SELECT id FROM messages WHERE sessionId = :sessionId AND createdAt >= :cutoff)")
    suspend fun invalidateSummaries(sessionId: String, cutoff: Long)

    @Query("DELETE FROM plot_threads WHERE sessionId = :sessionId AND sourceMessageId IN (SELECT id FROM messages WHERE sessionId = :sessionId AND createdAt >= :cutoff)")
    suspend fun invalidatePlots(sessionId: String, cutoff: Long)

    @Query("DELETE FROM character_state WHERE sessionId = :sessionId AND sourceMessageId IN (SELECT id FROM messages WHERE sessionId = :sessionId AND createdAt >= :cutoff)")
    suspend fun invalidateCharacters(sessionId: String, cutoff: Long)

    @Query("DELETE FROM scene_state WHERE sessionId = :sessionId AND sourceMessageId IN (SELECT id FROM messages WHERE sessionId = :sessionId AND createdAt >= :cutoff)")
    suspend fun invalidateScenes(sessionId: String, cutoff: Long)

    @Query("DELETE FROM event_chain WHERE sessionId = :sessionId AND (id LIKE 'emotion:%' OR id LIKE 'cast:%' OR id LIKE 'bond:%' OR id LIKE 'story:%') AND turnRangeEnd IN (SELECT id FROM messages WHERE sessionId = :sessionId AND createdAt >= :cutoff)")
    suspend fun invalidateDerivedEvents(sessionId: String, cutoff: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveEmotion(frame: EventChainEntity)
    @Query("SELECT * FROM event_chain WHERE sessionId = :sessionId AND id LIKE 'emotion:%' ORDER BY sequence DESC LIMIT 6")
    suspend fun emotions(sessionId: String): List<EventChainEntity>
    @Query("SELECT * FROM event_chain WHERE sessionId = :id AND id LIKE 'bond:%' ORDER BY sequence DESC")
    suspend fun bonds(id: String): List<EventChainEntity>
    @Query("DELETE FROM event_chain WHERE sessionId = :sessionId AND id LIKE 'emotion:%' AND sequence < :minimum")
    suspend fun trimEmotions(sessionId: String, minimum: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertScene(state: SceneStateEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCharacter(state: CharacterStateEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlotThread(state: PlotThreadEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBoundary(state: BoundaryEntity)
    @Query("SELECT * FROM scene_state WHERE sessionId = :sessionId ORDER BY version DESC LIMIT 1")
    suspend fun latestScene(sessionId: String): SceneStateEntity?
    @Query("SELECT * FROM character_state WHERE sessionId = :sessionId ORDER BY version DESC LIMIT 1")
    suspend fun latestCharacter(sessionId: String): CharacterStateEntity?
    @Query("SELECT * FROM plot_threads WHERE sessionId = :sessionId AND status = 'open' ORDER BY updatedAt DESC LIMIT 8")
    suspend fun openPlots(sessionId: String): List<PlotThreadEntity>
    @Query("SELECT * FROM plot_threads WHERE sessionId = :sessionId AND title = :title LIMIT 1")
    suspend fun plotByTitle(sessionId: String, title: String): PlotThreadEntity?
    @Query("DELETE FROM scene_state WHERE sessionId = :sessionId")
    suspend fun deleteSceneBySession(sessionId: String)
    @Query("DELETE FROM character_state WHERE sessionId = :sessionId")
    suspend fun deleteCharacterBySession(sessionId: String)
    @Query("DELETE FROM plot_threads WHERE sessionId = :sessionId")
    suspend fun deletePlotsBySession(sessionId: String)
    @Query("DELETE FROM boundaries WHERE sessionId = :sessionId")
    suspend fun deleteBoundaryBySession(sessionId: String)
    @Query("DELETE FROM event_chain WHERE sessionId = :sessionId")
    suspend fun deleteEventsBySession(sessionId: String)
}

@Dao
interface ProviderDao {
    @Query("SELECT * FROM providers ORDER BY isPreset DESC, name ASC")
    fun observeProviders(): Flow<List<ProviderEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(provider: ProviderEntity)
}

@Dao
interface ContextSnapshotDao {
    @Query("SELECT * FROM context_snapshots WHERE sessionId = :id")
    suspend fun snapshots(id: String): List<ContextSnapshotEntity>
    @Query("SELECT messageId, estimatedTokens, budgetJson FROM context_snapshots WHERE sessionId = :sessionId")
    suspend fun requestStats(sessionId: String): List<RequestStats>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(snapshot: ContextSnapshotEntity)
    @Query("SELECT * FROM context_snapshots WHERE messageId = :messageId LIMIT 1")
    suspend fun getForMessage(messageId: String): ContextSnapshotEntity?
    @Query("DELETE FROM context_snapshots WHERE sessionId = :sessionId")
    suspend fun deleteBySession(sessionId: String)
}

data class RequestStats(val messageId: String, val estimatedTokens: Int, val budgetJson: String)

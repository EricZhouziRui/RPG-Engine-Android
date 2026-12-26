package com.rpgengine.app.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rpgengine.app.data.local.entity.SessionEntity
import com.rpgengine.app.data.repository.SessionRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import com.rpgengine.app.data.local.dao.MessageMatch

data class SessionListUiState(
    val sessions: List<SessionEntity> = emptyList(),
    val query: String = "",
    val hits: Map<String, List<MessageMatch>> = emptyMap(),
    val searching: Boolean = false,
)

class SessionListViewModel(
    private val sessionRepository: SessionRepository,
) : ViewModel() {
    private val query = MutableStateFlow("")

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val results = query.map { it.trim() }.flatMapLatest { term ->
        if (term.isEmpty()) flowOf(term to emptyMap<String,List<MessageMatch>>())
        else {
            delay(170)
            sessionRepository.searchMessages(term).map { matches -> term to matches.groupBy { it.sessionId } }
        }
    }.flowOn(Dispatchers.Default)

    val state: StateFlow<SessionListUiState> = combine(
        sessionRepository.observeSessions(), query, results,
    ) { sessions, queryText, result ->
        val term = queryText.trim()
        val hits = if (term == result.first) result.second else emptyMap()
        SessionListUiState(
            sessions = sessions.filter { term.isEmpty() || it.title.contains(term,true) || it.id in hits },
            query = queryText, hits = hits, searching = term.isNotEmpty() && term != result.first
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SessionListUiState())

    fun setQuery(value: String) { query.value = value.take(100) }

    fun rename(session: SessionEntity, title: String) = viewModelScope.launch {
        sessionRepository.rename(session, title)
    }

    fun togglePinned(session: SessionEntity) = viewModelScope.launch {
        sessionRepository.setPinned(session, !session.pinned)
    }

    fun delete(session: SessionEntity) = viewModelScope.launch {
        sessionRepository.delete(session.id)
    }
}

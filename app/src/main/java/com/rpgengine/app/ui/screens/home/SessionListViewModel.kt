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

data class SessionListUiState(
    val sessions: List<SessionEntity> = emptyList(),
    val query: String = "",
)

class SessionListViewModel(
    private val sessionRepository: SessionRepository,
) : ViewModel() {
    private val query = MutableStateFlow("")

    val state: StateFlow<SessionListUiState> = combine(
        sessionRepository.observeSessions(),
        query,
    ) { sessions, queryText ->
        SessionListUiState(
            sessions = sessions.filter {
                queryText.isBlank() || it.title.contains(queryText, ignoreCase = true)
            },
            query = queryText,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SessionListUiState())

    fun setQuery(value: String) { query.value = value }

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

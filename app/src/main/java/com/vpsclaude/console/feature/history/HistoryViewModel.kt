package com.vpsclaude.console.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vpsclaude.console.R
import com.vpsclaude.console.core.common.UiMessage
import com.vpsclaude.console.domain.model.ConversationSummary
import com.vpsclaude.console.domain.repository.ConversationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface HistoryUiState {
    data object Loading : HistoryUiState
    data class Empty(val searching: Boolean) : HistoryUiState
    data class Success(val items: List<ConversationSummary>) : HistoryUiState
    data class Error(val message: UiMessage) : HistoryUiState
}

@OptIn(FlowPreview::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val conversations: ConversationRepository,
) : ViewModel() {
    val query = MutableStateFlow("")

    val state: StateFlow<HistoryUiState> = query.debounce(200).flatMapLatest { q ->
        conversations.observeConversations(q.trim()).map<List<ConversationSummary>, HistoryUiState> { list ->
            if (list.isEmpty()) HistoryUiState.Empty(q.isNotBlank()) else HistoryUiState.Success(list)
        }
    }.catch { emit(HistoryUiState.Error(UiMessage(R.string.error_load_history))) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState.Loading)

    fun setQuery(q: String) { query.value = q }
    fun rename(id: String, title: String) = viewModelScope.launch { if (title.isNotBlank()) conversations.rename(id, title.trim().take(120)) }

    /** Deletes the local history only; the tmux session on the server is left alone. */
    fun delete(id: String) = viewModelScope.launch { conversations.delete(id) }
}

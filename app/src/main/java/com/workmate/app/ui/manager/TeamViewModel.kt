package com.workmate.app.ui.manager

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workmate.app.core.model.LeaveRequest
import com.workmate.app.core.model.TeamMemberToday
import com.workmate.app.core.network.AppError
import com.workmate.app.data.TeamRepository
import com.workmate.app.ui.components.MessageQueue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Screen data that comes straight from the server: loading, loaded, or an error with retry. */
sealed interface Remote<out T> {
    data object Loading : Remote<Nothing>
    data class Ready<T>(val value: T) : Remote<T>
    data class Error(val message: String, val offline: Boolean) : Remote<Nothing>
}

data class TeamUiState(
    val tab: Int = 0,
    val showHistory: Boolean = false,
    val requests: Remote<List<LeaveRequest>> = Remote.Loading,
    val today: Remote<List<TeamMemberToday>> = Remote.Loading,
    val deciding: Set<String> = emptySet()
)

@HiltViewModel
class TeamViewModel @Inject constructor(private val team: TeamRepository) : ViewModel() {
    val messages = MessageQueue()
    private val _state = MutableStateFlow(TeamUiState())
    val state: StateFlow<TeamUiState> = _state.asStateFlow()

    init { refresh() }

    fun selectTab(i: Int) { _state.update { it.copy(tab = i) } }
    fun toggleHistory() { _state.update { it.copy(showHistory = !it.showHistory) }; loadRequests() }

    fun refresh() { loadRequests(); loadToday() }

    private fun <T> Result<T>.toRemote(): Remote<T> = fold(
        { Remote.Ready(it) },
        { Remote.Error(it.message ?: "Failed to load", it is AppError.Offline) }
    )

    private fun loadRequests() = viewModelScope.launch {
        _state.update { it.copy(requests = Remote.Loading) }
        val r = team.requests(pendingOnly = !_state.value.showHistory)
        _state.update { it.copy(requests = r.toRemote()) }
    }

    private fun loadToday() = viewModelScope.launch {
        _state.update { it.copy(today = Remote.Loading) }
        val r = team.today()
        _state.update { it.copy(today = r.toRemote()) }
    }

    fun decide(request: LeaveRequest, approve: Boolean, comment: String) {
        if (request.id in _state.value.deciding) return
        _state.update { it.copy(deciding = it.deciding + request.id) }
        viewModelScope.launch {
            team.decide(request.id, approve, comment)
                .onSuccess { updated ->
                    messages.send("${if (approve) "Approved" else "Rejected"} ${request.employeeName.substringBefore(' ')}'s leave")
                    _state.update { s ->
                        val list = (s.requests as? Remote.Ready)?.value.orEmpty()
                        val newList = if (s.showHistory) list.map { if (it.id == updated.id) updated else it } else list.filterNot { it.id == updated.id }
                        s.copy(requests = Remote.Ready(newList), deciding = s.deciding - request.id)
                    }
                }
                .onFailure { e ->
                    messages.send(if (e is AppError.Offline) "You're offline. Approvals need a connection." else e.message ?: "Failed")
                    _state.update { it.copy(deciding = it.deciding - request.id) }
                    if (e is AppError.Conflict) loadRequests()        // someone else acted first: show the real state
                }
        }
    }
}

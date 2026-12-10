package com.workmate.app.ui.manager

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workmate.app.R
import com.workmate.app.core.model.ExpenseClaim
import com.workmate.app.core.model.LeaveRequest
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.RegularizationRequest
import com.workmate.app.core.model.TeamMemberToday
import com.workmate.app.core.network.AppError
import com.workmate.app.data.TeamRepository
import com.workmate.app.ui.components.MessageQueue
import com.workmate.app.ui.components.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

/** Screen data that comes straight from the server: loading, loaded, or an error with retry. */
sealed interface Remote<out T> {
    data object Loading : Remote<Nothing>
    data class Ready<T>(val value: T) : Remote<T>
    data class Error(val message: String, val offline: Boolean) : Remote<Nothing>
}

/** One row of the manager's inbox, whatever kind of request it is. */
sealed interface ApprovalItem {
    val id: String
    val employeeName: String
    val status: LeaveStatus
    val appliedAt: Instant
    val managerComment: String?

    data class Leave(val r: LeaveRequest) : ApprovalItem {
        override val id = r.id; override val employeeName = r.employeeName; override val status = r.status
        override val appliedAt: Instant = r.appliedAt; override val managerComment = r.managerComment
    }
    data class Correction(val r: RegularizationRequest) : ApprovalItem {
        override val id = r.id; override val employeeName = r.employeeName; override val status = r.status
        override val appliedAt: Instant = r.appliedAt; override val managerComment = r.managerComment
    }
    data class Expense(val r: ExpenseClaim) : ApprovalItem {
        override val id = r.id; override val employeeName = r.employeeName; override val status = r.status
        override val appliedAt: Instant = r.appliedAt; override val managerComment = r.managerComment
    }
}

data class TeamUiState(
    val tab: Int = 0,
    val showHistory: Boolean = false,
    val items: Remote<List<ApprovalItem>> = Remote.Loading,
    val today: Remote<List<TeamMemberToday>> = Remote.Loading,
    val deciding: Set<String> = emptySet(),
    val receipt: Remote<ByteArray>? = null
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

    private fun Throwable.toRemote() = Remote.Error(message ?: "Failed to load", this is AppError.Offline)

    private fun loadRequests() = viewModelScope.launch {
        _state.update { it.copy(items = Remote.Loading) }
        val r = team.approvals(pendingOnly = !_state.value.showHistory)
        _state.update { s ->
            s.copy(items = r.fold({ a ->
                val all = a.leaves.map { ApprovalItem.Leave(it) } + a.regularizations.map { ApprovalItem.Correction(it) } + a.expenses.map { ApprovalItem.Expense(it) }
                Remote.Ready(all.sortedWith(compareBy<ApprovalItem> { it.status != LeaveStatus.PENDING }.thenBy { it.appliedAt }))
            }, { it.toRemote() }))
        }
    }

    private fun loadToday() = viewModelScope.launch {
        _state.update { it.copy(today = Remote.Loading) }
        val r = team.today()
        _state.update { it.copy(today = r.fold({ v -> Remote.Ready(v) }, { e -> e.toRemote() })) }
    }

    fun decide(item: ApprovalItem, approve: Boolean, comment: String) {
        if (item.id in _state.value.deciding) return
        _state.update { it.copy(deciding = it.deciding + item.id) }
        viewModelScope.launch {
            val result: Result<ApprovalItem> = when (item) {
                is ApprovalItem.Leave -> team.decide(item.id, approve, comment).map { ApprovalItem.Leave(it) }
                is ApprovalItem.Correction -> team.decideRegularization(item.id, approve, comment).map { ApprovalItem.Correction(it) }
                is ApprovalItem.Expense -> team.decideExpense(item.id, approve, comment).map { ApprovalItem.Expense(it) }
            }
            val first = item.employeeName.substringBefore(' ')
            result.onSuccess { updated ->
                messages.send(if (approve) R.string.msg_approved else R.string.msg_rejected, first)
                _state.update { s ->
                    val list = (s.items as? Remote.Ready)?.value.orEmpty()
                    val newList = if (s.showHistory) list.map { if (it.id == updated.id) updated else it } else list.filterNot { it.id == updated.id }
                    s.copy(items = Remote.Ready(newList), deciding = s.deciding - item.id)
                }
            }.onFailure { e ->
                if (e is AppError.Offline) messages.send(R.string.msg_approvals_offline) else messages.send(e.uiText())
                _state.update { it.copy(deciding = it.deciding - item.id) }
                if (e is AppError.Conflict) loadRequests()        // someone else acted first: show the real state
            }
        }
    }

    fun showReceipt(item: ApprovalItem.Expense) {
        _state.update { it.copy(receipt = Remote.Loading) }
        viewModelScope.launch {
            val r = team.receipt(item.id)
            _state.update { it.copy(receipt = r.fold({ b -> Remote.Ready(b) }, { e -> e.toRemote() })) }
        }
    }

    fun closeReceipt() { _state.update { it.copy(receipt = null) } }
}

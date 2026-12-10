package com.workmate.app.ui.leave

import com.workmate.app.ui.components.uiText
import com.workmate.app.R
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workmate.app.core.model.LeaveBalance
import com.workmate.app.core.model.LeaveRequest
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.util.TimeProvider
import com.workmate.app.data.LeaveRepository
import com.workmate.app.data.SyncCoordinator
import com.workmate.app.ui.components.MessageQueue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LeaveUiState(
    val balances: List<LeaveBalance> = emptyList(),
    val upcoming: List<LeaveRequest> = emptyList(),
    val past: List<LeaveRequest> = emptyList(),
    val loaded: Boolean = false
)

@HiltViewModel
class LeaveViewModel @Inject constructor(
    private val leave: LeaveRepository,
    private val sync: SyncCoordinator,
    private val time: TimeProvider
) : ViewModel() {
    val messages = MessageQueue()

    val state: StateFlow<LeaveUiState> = combine(leave.observeBalances(), leave.observeMine()) { balances, mine ->
        val today = time.today()
        val (upcoming, past) = mine.partition { !it.to.isBefore(today) && it.status != LeaveStatus.CANCELLED && it.status != LeaveStatus.REJECTED }
        LeaveUiState(balances, upcoming.sortedBy { it.from }, past.sortedByDescending { it.from }, loaded = true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LeaveUiState())

    fun canCancel(r: LeaveRequest) = !r.cancelRequested &&
        (r.status == LeaveStatus.PENDING || (r.status == LeaveStatus.APPROVED && r.from.isAfter(time.today())))

    fun cancel(r: LeaveRequest) = viewModelScope.launch {
        leave.cancel(r.id)
            .onSuccess {
                messages.send(if (r.syncState == com.workmate.app.core.model.SyncState.PENDING && !r.cancelRequested) R.string.msg_withdrawn else R.string.msg_cancellation_sent)
                sync.requestSync()
            }
            .onFailure { messages.send(it.uiText()) }
    }

    fun retry(r: LeaveRequest) = viewModelScope.launch { leave.retry(r.id); sync.requestSync() }
    fun discard(r: LeaveRequest) = viewModelScope.launch { leave.discard(r.id); messages.send(R.string.msg_removed) }
}

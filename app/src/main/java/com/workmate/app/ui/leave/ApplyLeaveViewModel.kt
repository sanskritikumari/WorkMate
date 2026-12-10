package com.workmate.app.ui.leave

import com.workmate.app.ui.components.uiText
import com.workmate.app.R
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workmate.app.core.model.LeaveBalance
import com.workmate.app.core.model.LeaveType
import com.workmate.app.core.rules.LeaveError
import com.workmate.app.core.rules.LeaveInput
import com.workmate.app.core.rules.LeaveRules
import com.workmate.app.core.security.SessionStore
import com.workmate.app.core.util.TimeProvider
import com.workmate.app.data.LeaveRepository
import com.workmate.app.data.SyncCoordinator
import com.workmate.app.ui.components.MessageQueue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class ApplyLeaveUiState(
    val type: LeaveType = LeaveType.CASUAL,
    val from: LocalDate,
    val to: LocalDate,
    val halfDay: Boolean = false,
    val reason: String = "",
    val days: Double = 0.0,
    val balance: LeaveBalance? = null,
    val errors: List<LeaveError> = emptyList(),
    val showAllErrors: Boolean = false,
    val submitting: Boolean = false,
    val submitted: Boolean = false
) {
    /** The reason error is only shown once the user has typed something or tried to submit. */
    val visibleErrors get() = errors.filter { showAllErrors || it != LeaveError.ReasonTooShort || reason.isNotEmpty() }
    val canSubmit get() = errors.isEmpty() && !submitting
}

@HiltViewModel
class ApplyLeaveViewModel @Inject constructor(
    private val leave: LeaveRepository,
    private val sync: SyncCoordinator,
    private val session: SessionStore,
    private val time: TimeProvider
) : ViewModel() {
    val messages = MessageQueue()
    private val _state = MutableStateFlow(ApplyLeaveUiState(from = time.today().plusDays(1), to = time.today().plusDays(1)))
    val state: StateFlow<ApplyLeaveUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            // Default to the next working day
            val holidays = session.officeConfig.first()?.holidays.orEmpty()
            var d = time.today().plusDays(1)
            while (!LeaveRules.isWorkingDay(d, holidays)) d = d.plusDays(1)
            _state.update { it.copy(from = d, to = d) }
            revalidate()
        }
    }

    fun setType(t: LeaveType) { _state.update { it.copy(type = t) }; revalidate() }
    fun setFrom(d: LocalDate) { _state.update { it.copy(from = d, to = if (it.to.isBefore(d) || it.halfDay) d else it.to) }; revalidate() }
    fun setTo(d: LocalDate) { _state.update { it.copy(to = d) }; revalidate() }
    fun setHalfDay(h: Boolean) { _state.update { it.copy(halfDay = h, to = if (h) it.from else it.to) }; revalidate() }
    fun setReason(r: String) { _state.update { it.copy(reason = r.take(300)) }; revalidate() }

    private fun input(s: ApplyLeaveUiState) = LeaveInput(s.type, s.from, s.to, s.halfDay, s.reason)

    private fun revalidate() {
        viewModelScope.launch {
            val s = _state.value
            val holidays = session.officeConfig.first()?.holidays.orEmpty()
            val errors = runCatching { leave.validate(input(s)) }.getOrDefault(emptyList())
            val balance = leave.observeBalances().first().firstOrNull { it.type == s.type }
            _state.update {
                if (it.type != s.type || it.from != s.from || it.to != s.to || it.halfDay != s.halfDay || it.reason != s.reason) it   // a newer edit will revalidate
                else it.copy(errors = errors, balance = balance, days = LeaveRules.workingDays(s.from, s.to, s.halfDay, holidays))
            }
        }
    }

    fun submit() {
        val s = _state.value
        _state.update { it.copy(showAllErrors = true) }
        if (s.submitting || s.errors.isNotEmpty()) return
        _state.update { it.copy(submitting = true) }
        viewModelScope.launch {
            leave.apply(input(s))
                .onSuccess {
                    sync.requestSync()
                    messages.send(R.string.msg_leave_sent)
                    _state.update { it.copy(submitting = false, submitted = true) }
                }
                .onFailure { e ->
                    messages.send(e.uiText())
                    _state.update { it.copy(submitting = false) }
                    revalidate()
                }
        }
    }
}

package com.workmate.app.ui.attendance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workmate.app.core.model.AttendanceRecord
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.rules.AttendanceRules
import com.workmate.app.core.rules.LeaveRules
import com.workmate.app.core.rules.MonthSummary
import com.workmate.app.core.security.SessionStore
import com.workmate.app.core.util.TimeProvider
import com.workmate.app.data.AttendanceRepository
import com.workmate.app.data.LeaveRepository
import com.workmate.app.ui.components.MessageQueue
import com.workmate.app.ui.components.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

sealed interface DayRow {
    val date: LocalDate
    data class Worked(override val date: LocalDate, val record: AttendanceRecord, val late: Boolean, val hours: Double) : DayRow
    data class OnLeave(override val date: LocalDate, val type: com.workmate.app.core.model.LeaveType, val halfDay: Boolean) : DayRow
    data class Holiday(override val date: LocalDate, val name: String) : DayRow
    data class Absent(override val date: LocalDate) : DayRow
}

data class AttendanceUiState(
    val month: YearMonth,
    val canGoNext: Boolean = false,
    val summary: MonthSummary? = null,
    val days: List<DayRow> = emptyList(),
    val corrections: List<com.workmate.app.core.model.RegularizationRequest> = emptyList(),
    val loading: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AttendanceViewModel @Inject constructor(
    private val attendance: AttendanceRepository,
    leave: LeaveRepository,
    regularizations: com.workmate.app.data.RegularizationRepository,
    session: SessionStore,
    private val time: TimeProvider
) : ViewModel() {
    val messages = MessageQueue()
    private val month = MutableStateFlow(YearMonth.from(time.today()))
    private val loading = MutableStateFlow(false)

    val state: StateFlow<AttendanceUiState> = combine(
        combine(month, month.flatMapLatest { attendance.observeMonth(it) }, leave.observeMine(), session.officeConfig, loading) { m, r, l, o, ld -> Inputs(m, r, l, o, ld) },
        regularizations.observeMine()
    ) { (m, records, leaves, office, isLoading), corrections ->
        val today = time.today()
        val days = mutableListOf<DayRow>()
        if (office != null) {
            var d = minOf(m.atEndOfMonth(), today)
            while (!d.isBefore(m.atDay(1))) {
                val r = records.firstOrNull { it.date == d }
                val l = leaves.firstOrNull { it.status == LeaveStatus.APPROVED && !d.isBefore(it.from) && !d.isAfter(it.to) }
                val h = office.holidays.firstOrNull { it.date == d }
                when {
                    r != null -> days += DayRow.Worked(d, r, AttendanceRules.isLate(r.checkIn, office, time.zone()), AttendanceRules.hoursWorked(r, time.now()))
                    h != null -> days += DayRow.Holiday(d, h.name)
                    !LeaveRules.isWorkingDay(d, office.holidays) -> Unit          // weekends are left out
                    l != null -> days += DayRow.OnLeave(d, l.type, l.halfDay)
                    d != today -> days += DayRow.Absent(d)
                }
                d = d.minusDays(1)
            }
        }
        AttendanceUiState(
            month = m,
            canGoNext = m < YearMonth.from(today),
            summary = office?.let { AttendanceRules.monthSummary(m, records, leaves, it, today, time.zone(), time.now()) },
            days = days,
            corrections = corrections.filter { YearMonth.from(it.date) == m },
            loading = isLoading
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AttendanceUiState(YearMonth.from(time.today())))

    private data class Inputs(
        val m: YearMonth, val records: List<AttendanceRecord>, val leaves: List<com.workmate.app.core.model.LeaveRequest>,
        val office: com.workmate.app.core.model.OfficeConfig?, val loading: Boolean
    )

    init { load() }

    fun previous() { month.value = month.value.minusMonths(1); load() }
    fun next() { if (month.value < YearMonth.from(time.today())) { month.value = month.value.plusMonths(1); load() } }

    private fun load() {
        val m = month.value
        viewModelScope.launch {
            loading.value = true
            attendance.pull(m).onFailure { if (m != YearMonth.from(time.today())) messages.send(it.uiText()) }
            loading.value = false
        }
    }
}

package com.workmate.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workmate.app.core.model.Announcement
import com.workmate.app.core.model.AttendanceRecord
import com.workmate.app.core.model.LeaveBalance
import com.workmate.app.core.model.LeaveRequest
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.User
import com.workmate.app.core.model.WorkMode
import com.workmate.app.core.rules.GeofenceResult
import com.workmate.app.core.rules.LeaveRules
import com.workmate.app.core.security.SessionStore
import com.workmate.app.core.util.TimeProvider
import com.workmate.app.data.AnnouncementRepository
import com.workmate.app.data.AttendanceRepository
import com.workmate.app.data.LeaveRepository
import com.workmate.app.data.SyncCoordinator
import com.workmate.app.data.SyncOutcome
import com.workmate.app.data.TeamRepository
import com.workmate.app.ui.components.Format
import com.workmate.app.ui.components.MessageQueue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

sealed interface CheckInStep {
    data object Idle : CheckInStep
    data object Locating : CheckInStep
    data class NeedsNote(val geo: GeofenceResult) : CheckInStep
    data object Saving : CheckInStep
}

data class HomeUiState(
    val user: User? = null,
    val today: AttendanceRecord? = null,
    val now: Instant = Instant.now(),
    val balances: List<LeaveBalance> = emptyList(),
    val pendingChanges: Int = 0,
    val announcements: List<Pair<Announcement, Boolean>> = emptyList(),
    val approvals: Int = 0,
    val upcomingLeave: LeaveRequest? = null,
    val syncing: Boolean = false,
    val dayNote: String? = null,          // "Holiday: Christmas" or "Weekend"
    val officeName: String? = null
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val attendance: AttendanceRepository,
    leave: LeaveRepository,
    announcements: AnnouncementRepository,
    team: TeamRepository,
    private val sync: SyncCoordinator,
    session: SessionStore,
    private val time: TimeProvider
) : ViewModel() {

    val messages = MessageQueue()

    private val _step = MutableStateFlow<CheckInStep>(CheckInStep.Idle)
    val step: StateFlow<CheckInStep> = _step.asStateFlow()

    private val ticker: Flow<Instant> = flow { while (true) { emit(time.now()); delay(30_000) } }

    private data class Part1(val user: User?, val today: AttendanceRecord?, val now: Instant, val balances: List<LeaveBalance>, val pending: Int)
    private data class Part2(val news: List<Pair<Announcement, Boolean>>, val approvals: Int, val mine: List<LeaveRequest>, val syncing: Boolean, val office: com.workmate.app.core.model.OfficeConfig?)

    val state: StateFlow<HomeUiState> = combine(
        combine(session.session, attendance.observeToday(), ticker, leave.observeBalances(), sync.pendingChanges) { s, t, n, b, p -> Part1(s?.user, t, n, b, p) },
        combine(announcements.observeAll(), team.pendingCount, leave.observeMine(), sync.running, session.officeConfig) { a, c, m, r, o -> Part2(a, c, m, r, o) }
    ) { p1, p2 ->
        val today = time.today()
        HomeUiState(
            user = p1.user, today = p1.today, now = p1.now, balances = p1.balances, pendingChanges = p1.pending,
            announcements = p2.news.take(3), approvals = p2.approvals, syncing = p2.syncing,
            upcomingLeave = p2.mine.filter { (it.status == LeaveStatus.APPROVED || it.status == LeaveStatus.PENDING) && !it.to.isBefore(today) }
                .minByOrNull { it.from },
            dayNote = p2.office?.let { o ->
                o.holidays.firstOrNull { it.date == today }?.let { "Holiday: ${it.name}" }
                    ?: if (!LeaveRules.isWorkingDay(today, o.holidays)) "It's the weekend" else null
            },
            officeName = p2.office?.officeName
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun hasLocationPermission() = attendance.hasLocationPermission()

    /** Step 1: find out where we are. In the office → check in at once; elsewhere → ask for a note. */
    fun startCheckIn() {
        if (_step.value != CheckInStep.Idle) return
        _step.value = CheckInStep.Locating
        viewModelScope.launch {
            runCatching { attendance.locate() }
                .onSuccess { geo -> if (geo.mode == WorkMode.OFFICE) save(geo, "") else _step.value = CheckInStep.NeedsNote(geo) }
                .onFailure { e -> _step.value = CheckInStep.Idle; messages.send(e.message ?: "Could not get your location") }
        }
    }

    fun confirmRemote(note: String) {
        val s = _step.value as? CheckInStep.NeedsNote ?: return
        viewModelScope.launch { save(s.geo, note) }
    }

    fun cancelCheckIn() { _step.value = CheckInStep.Idle }

    private suspend fun save(geo: GeofenceResult, note: String) {
        _step.value = CheckInStep.Saving
        attendance.checkIn(geo, note)
            .onSuccess { r ->
                messages.send("Checked in at ${Format.time(r.checkIn, time.zone())} · ${r.mode.label}")
                sync.requestSync()
                _step.value = CheckInStep.Idle
            }
            .onFailure { e ->
                messages.send(e.message ?: "Check-in failed")
                _step.value = if (geo.mode == WorkMode.REMOTE && note.isBlank()) CheckInStep.NeedsNote(geo) else CheckInStep.Idle
            }
    }

    fun checkOut() {
        viewModelScope.launch {
            attendance.checkOut()
                .onSuccess { r ->
                    messages.send("Checked out at ${Format.time(r.checkOut!!, time.zone())}. Have a good evening!")
                    sync.requestSync()
                }
                .onFailure { messages.send(it.message ?: "Check-out failed") }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            when (val r = sync.syncAll()) {
                SyncOutcome.Offline -> messages.send("You're offline. Showing data saved on this phone.")
                is SyncOutcome.Failed -> messages.send(r.message)
                else -> Unit
            }
        }
    }
}

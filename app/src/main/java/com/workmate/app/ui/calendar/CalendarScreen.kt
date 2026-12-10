package com.workmate.app.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.workmate.app.R
import com.workmate.app.core.model.AttendanceRecord
import com.workmate.app.core.model.Holiday
import com.workmate.app.core.model.LeaveRequest
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.TeamLeave
import com.workmate.app.core.rules.CalendarRules
import com.workmate.app.core.security.SessionStore
import com.workmate.app.core.util.TimeProvider
import com.workmate.app.data.AttendanceRepository
import com.workmate.app.data.CalendarRepository
import com.workmate.app.data.LeaveRepository
import com.workmate.app.ui.components.Format
import com.workmate.app.ui.components.label
import com.workmate.app.ui.theme.LocalStatusColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

data class CalendarUiState(
    val month: YearMonth,
    val selected: LocalDate,
    val today: LocalDate,
    val cells: List<LocalDate?> = emptyList(),
    val holidays: List<Holiday> = emptyList(),
    val myLeaves: List<LeaveRequest> = emptyList(),
    val attended: List<AttendanceRecord> = emptyList(),
    val team: List<TeamLeave> = emptyList(),
    val teamUnavailable: Boolean = false
) {
    fun holiday(d: LocalDate) = holidays.firstOrNull { it.date == d }
    fun myLeave(d: LocalDate) = myLeaves.firstOrNull { (it.status == LeaveStatus.APPROVED || it.status == LeaveStatus.PENDING) && !d.isBefore(it.from) && !d.isAfter(it.to) }
    fun attendance(d: LocalDate) = attended.firstOrNull { it.date == d }
    fun teamOn(d: LocalDate) = team.filter { it.covers(d) }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CalendarViewModel @Inject constructor(
    private val calendar: CalendarRepository,
    attendance: AttendanceRepository,
    leave: LeaveRepository,
    session: SessionStore,
    private val time: TimeProvider
) : ViewModel() {
    private val month = MutableStateFlow(YearMonth.from(time.today()))
    private val selected = MutableStateFlow(time.today())
    private val team = MutableStateFlow<Pair<YearMonth, List<TeamLeave>?>>(month.value to null)

    val state: StateFlow<CalendarUiState> = combine(
        combine(month, selected, session.officeConfig, leave.observeMine()) { m, s, o, l -> Quad(m, s, o?.holidays.orEmpty(), l) },
        month.flatMapLatest { attendance.observeMonth(it) },
        team
    ) { (m, s, holidays, leaves), att, (teamMonth, teamLeaves) ->
        CalendarUiState(
            month = m, selected = s, today = time.today(), cells = CalendarRules.monthGrid(m),
            holidays = holidays, myLeaves = leaves, attended = att,
            team = if (teamMonth == m) teamLeaves.orEmpty() else emptyList(),
            teamUnavailable = teamMonth == m && teamLeaves == null
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarUiState(month.value, selected.value, time.today()))

    private data class Quad(val m: YearMonth, val s: LocalDate, val h: List<Holiday>, val l: List<LeaveRequest>)

    init { loadTeam() }

    fun select(d: LocalDate) { selected.value = d }
    fun previous() { month.value = month.value.minusMonths(1); selected.value = month.value.atDay(1); loadTeam() }
    fun next() { month.value = month.value.plusMonths(1); selected.value = month.value.atDay(1); loadTeam() }

    private fun loadTeam() {
        val m = month.value
        team.value = m to calendar.cached(m)
        viewModelScope.launch { team.value = m to calendar.teamLeaves(m).getOrNull() }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CalendarScreen(onBack: () -> Unit, vm: CalendarViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val status = LocalStatusColors.current
    val holidayColor = MaterialTheme.colorScheme.secondary
    val leaveColor = MaterialTheme.colorScheme.primary
    val teamColor = MaterialTheme.colorScheme.tertiary
    val attendedColor = status.onSuccess

    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(stringResource(R.string.calendar_title)) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).testTag("calendar")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = vm::previous, modifier = Modifier.testTag("cal_prev")) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.month_previous)) }
                Text(Format.month(state.month), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.weight(1f).testTag("cal_title"))
                IconButton(onClick = vm::next, modifier = Modifier.testTag("cal_next")) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.month_next)) }
            }
            Row(Modifier.fillMaxWidth()) {
                DayOfWeek.entries.forEach { d ->
                    Text(d.getDisplayName(TextStyle.NARROW, Locale.getDefault()), Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            state.cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { d ->
                        Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp)) {
                            if (d != null) DayCell(d, state, holidayColor, leaveColor, teamColor, attendedColor, onClick = { vm.select(d) })
                        }
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                Legend(holidayColor, stringResource(R.string.legend_holiday)); Legend(leaveColor, stringResource(R.string.legend_my_leave))
                Legend(teamColor, stringResource(R.string.legend_team_leave)); Legend(attendedColor, stringResource(R.string.legend_attended))
            }
            if (state.teamUnavailable) Text(stringResource(R.string.calendar_team_offline), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            DayDetails(state)
            Spacer(Modifier.size(24.dp))
        }
    }
}

@Composable
private fun DayCell(d: LocalDate, s: CalendarUiState, holiday: Color, leave: Color, team: Color, attended: Color, onClick: () -> Unit) {
    val isSelected = d == s.selected
    val weekend = d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY
    val markers = buildList {
        if (s.holiday(d) != null) add(holiday)
        if (s.myLeave(d) != null) add(leave)
        if (s.teamOn(d).isNotEmpty()) add(team)
        if (s.attendance(d) != null) add(attended)
    }
    Column(
        Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .then(if (d == s.today) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp)) else Modifier)
            .clickable(onClick = onClick)
            .semantics { contentDescription = Format.day(d) }
            .testTag("cal_$d"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(d.dayOfMonth.toString(), style = MaterialTheme.typography.bodyMedium,
            color = if (weekend || s.holiday(d) != null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { markers.forEach { Box(Modifier.size(5.dp).clip(CircleShape).background(it)) } }
    }
}

@Composable
private fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color)); Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun DayDetails(s: CalendarUiState) {
    val d = s.selected
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).testTag("cal_details"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(Format.day(d), style = MaterialTheme.typography.titleMedium)
        var any = false
        s.holiday(d)?.let { any = true; Text(stringResource(R.string.holiday_note, it.name), color = MaterialTheme.colorScheme.secondary) }
        s.myLeave(d)?.let { any = true; Text(stringResource(R.string.you_on_leave, label(it.type), label(it.status))) }
        s.attendance(d)?.let { r ->
            any = true
            val times = r.checkOut?.let { stringResource(R.string.time_range, Format.time(r.checkIn), Format.time(it)) } ?: stringResource(R.string.in_at, Format.time(r.checkIn))
            Text(stringResource(R.string.you_attended, times))
        }
        s.teamOn(d).forEach { t ->
            any = true
            Text(stringResource(R.string.teammate_leave, t.employeeName, label(t.status)) + if (t.halfDay) stringResource(R.string.half_day_suffix) else "",
                modifier = Modifier.testTag("team_leave_${t.employeeId}"))
        }
        if (!any) Text(stringResource(R.string.no_events), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

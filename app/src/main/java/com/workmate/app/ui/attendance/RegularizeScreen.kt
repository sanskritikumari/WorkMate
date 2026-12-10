package com.workmate.app.ui.attendance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.workmate.app.R
import com.workmate.app.core.rules.LeaveRules
import com.workmate.app.core.rules.RegularizationError
import com.workmate.app.core.rules.RegularizationInput
import com.workmate.app.core.security.SessionStore
import com.workmate.app.core.util.TimeProvider
import com.workmate.app.data.AttendanceRepository
import com.workmate.app.data.RegularizationRepository
import com.workmate.app.data.SyncCoordinator
import com.workmate.app.ui.components.Format
import com.workmate.app.ui.components.LoadingButton
import com.workmate.app.ui.components.MessageQueue
import com.workmate.app.ui.components.SectionCard
import com.workmate.app.ui.components.ShowMessages
import com.workmate.app.ui.components.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import javax.inject.Inject

data class RegularizeUiState(
    val date: LocalDate,
    val checkIn: LocalTime = LocalTime.of(9, 30),
    val checkOut: LocalTime = LocalTime.of(18, 0),
    val reason: String = "",
    val recorded: String? = null,                 // what is on record for that day, if anything
    val errors: List<RegularizationError> = emptyList(),
    val showAllErrors: Boolean = false,
    val submitting: Boolean = false,
    val submitted: Boolean = false
) {
    val visibleErrors get() = errors.filter { showAllErrors || it != RegularizationError.ReasonTooShort || reason.isNotEmpty() }
}

@HiltViewModel
class RegularizeViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: RegularizationRepository,
    private val attendance: AttendanceRepository,
    private val sync: SyncCoordinator,
    private val session: SessionStore,
    private val time: TimeProvider
) : ViewModel() {
    val messages = MessageQueue()
    private val _state = MutableStateFlow(RegularizeUiState(date = time.today().minusDays(1)))
    val state: StateFlow<RegularizeUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val requested = savedState.get<String>("date")?.takeIf { it.isNotBlank() }?.let(LocalDate::parse)
            val start = requested ?: run {
                // Default to the most recent working day
                val holidays = session.officeConfig.first()?.holidays.orEmpty()
                var d = time.today().minusDays(1)
                while (!LeaveRules.isWorkingDay(d, holidays)) d = d.minusDays(1)
                d
            }
            setDate(start)
        }
    }

    fun setDate(d: LocalDate) {
        _state.update { it.copy(date = d) }
        viewModelScope.launch {
            val month = attendance.observeMonth(java.time.YearMonth.from(d)).first()
            val r = month.firstOrNull { it.date == d }
            _state.update { s ->
                if (s.date != d) s else s.copy(
                    recorded = r?.let { rec -> rec.checkOut?.let { "${Format.time(rec.checkIn)} – ${Format.time(it)}" } ?: Format.time(rec.checkIn) },
                    checkIn = r?.checkIn?.atZone(time.zone())?.toLocalTime()?.withSecond(0)?.withNano(0) ?: s.checkIn,
                    checkOut = r?.checkOut?.atZone(time.zone())?.toLocalTime()?.withSecond(0)?.withNano(0) ?: s.checkOut
                )
            }
            revalidate()
        }
    }

    fun setCheckIn(t: LocalTime) { _state.update { it.copy(checkIn = t) }; revalidate() }
    fun setCheckOut(t: LocalTime) { _state.update { it.copy(checkOut = t) }; revalidate() }
    fun setReason(r: String) { _state.update { it.copy(reason = r.take(300)) }; revalidate() }

    private fun input(s: RegularizeUiState) = RegularizationInput(s.date, s.checkIn, s.checkOut, s.reason)

    private fun revalidate() {
        viewModelScope.launch {
            val s = _state.value
            val errors = runCatching { repo.validate(input(s)) }.getOrDefault(emptyList())
            _state.update { if (input(it) != input(s)) it else it.copy(errors = errors) }
        }
    }

    fun submit() {
        val s = _state.value
        _state.update { it.copy(showAllErrors = true) }
        if (s.submitting || s.errors.isNotEmpty()) return
        _state.update { it.copy(submitting = true) }
        viewModelScope.launch {
            repo.apply(input(s))
                .onSuccess {
                    sync.requestSync()
                    messages.send(R.string.msg_correction_sent)
                    _state.update { it.copy(submitting = false, submitted = true) }
                }
                .onFailure { e -> messages.send(e.uiText()); _state.update { it.copy(submitting = false) }; revalidate() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegularizeScreen(onDone: () -> Unit, vm: RegularizeViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf<String?>(null) }    // "date" | "in" | "out"
    ShowMessages(vm.messages.flow)
    LaunchedEffect(state.submitted) { if (state.submitted) onDone() }
    val context = LocalContext.current

    Column(Modifier.fillMaxSize().imePadding()) {
        TopAppBar(
            title = { Text(stringResource(R.string.regularize_title)) },
            navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } }
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("regularize_form"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.regularize_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SectionCard(stringResource(R.string.date)) {
                OutlinedButton(onClick = { picking = "date" }, modifier = Modifier.fillMaxWidth().testTag("reg_date")) {
                    Icon(Icons.Outlined.CalendarMonth, null); Text("  " + Format.day(state.date))
                }
                Text(state.recorded?.let { stringResource(R.string.currently_recorded, it) } ?: stringResource(R.string.nothing_recorded_day),
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("reg_recorded"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeButton(stringResource(R.string.check_in_time), state.checkIn, Modifier.weight(1f).testTag("reg_in")) { picking = "in" }
                    TimeButton(stringResource(R.string.check_out_time), state.checkOut, Modifier.weight(1f).testTag("reg_out")) { picking = "out" }
                }
            }
            OutlinedTextField(
                value = state.reason, onValueChange = vm::setReason, label = { Text(stringResource(R.string.reason)) }, minLines = 3,
                modifier = Modifier.fillMaxWidth().testTag("reg_reason")
            )
            if (state.visibleErrors.isNotEmpty()) {
                Column(Modifier.testTag("reg_errors").semantics { liveRegion = LiveRegionMode.Polite }) {
                    state.visibleErrors.forEach { Text("• " + it.uiText().resolve(context), color = MaterialTheme.colorScheme.error) }
                }
            }
            LoadingButton(stringResource(R.string.send_request), state.submitting, onClick = vm::submit, modifier = Modifier.fillMaxWidth().testTag("reg_submit"))
        }
    }

    when (picking) {
        "date" -> {
            val ps = rememberDatePickerState(initialSelectedDateMillis = state.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            DatePickerDialog(
                onDismissRequest = { picking = null },
                confirmButton = {
                    TextButton(onClick = {
                        ps.selectedDateMillis?.let { vm.setDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                        picking = null
                    }) { Text(stringResource(R.string.ok)) }
                },
                dismissButton = { TextButton(onClick = { picking = null }) { Text(stringResource(R.string.cancel)) } }
            ) { DatePicker(state = ps) }
        }
        "in", "out" -> {
            val initial = if (picking == "in") state.checkIn else state.checkOut
            val ts = rememberTimePickerState(initial.hour, initial.minute, is24Hour = false)
            AlertDialog(
                onDismissRequest = { picking = null },
                confirmButton = {
                    TextButton(onClick = {
                        val t = LocalTime.of(ts.hour, ts.minute)
                        if (picking == "in") vm.setCheckIn(t) else vm.setCheckOut(t)
                        picking = null
                    }) { Text(stringResource(R.string.ok)) }
                },
                dismissButton = { TextButton(onClick = { picking = null }) { Text(stringResource(R.string.cancel)) } },
                text = { TimePicker(state = ts) }
            )
        }
    }
}

@Composable
private fun TimeButton(label: String, time: LocalTime, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier) {
        Icon(Icons.Outlined.Schedule, null)
        Column(Modifier.padding(start = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(time.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a")), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

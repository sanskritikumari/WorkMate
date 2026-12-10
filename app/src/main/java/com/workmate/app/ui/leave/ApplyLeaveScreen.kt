package com.workmate.app.ui.leave

import com.workmate.app.ui.components.uiText
import com.workmate.app.ui.components.daysText
import com.workmate.app.ui.components.label
import androidx.compose.ui.res.stringResource
import com.workmate.app.R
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
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workmate.app.core.model.LeaveType
import com.workmate.app.ui.components.Format
import com.workmate.app.ui.components.LoadingButton
import com.workmate.app.ui.components.SectionCard
import com.workmate.app.ui.components.ShowMessages
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApplyLeaveScreen(onDone: () -> Unit, vm: ApplyLeaveViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf<String?>(null) }   // "from" | "to"
    ShowMessages(vm.messages.flow)
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(state.submitted) { if (state.submitted) onDone() }

    Column(Modifier.fillMaxSize().imePadding()) {
        TopAppBar(
            title = { Text(stringResource(R.string.apply_leave_title)) },
            navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } }
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("apply_form"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionCard(stringResource(R.string.type)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LeaveType.entries.forEach { t ->
                        FilterChip(selected = state.type == t, onClick = { vm.setType(t) }, label = { Text(label(t)) },
                            modifier = Modifier.testTag("type_${t.name}"))
                    }
                }
                Text(
                    when (state.type) {
                        LeaveType.CASUAL -> stringResource(R.string.rule_casual)
                        LeaveType.SICK -> stringResource(R.string.rule_sick)
                        LeaveType.EARNED -> stringResource(R.string.rule_earned)
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                state.balance?.let { Text(stringResource(R.string.available, daysText(it.available)), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("apply_available")) }
            }
            SectionCard(stringResource(R.string.dates)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DateButton(stringResource(R.string.from), state.from, Modifier.weight(1f).testTag("from_date")) { picking = "from" }
                    DateButton(stringResource(R.string.to), state.to, Modifier.weight(1f).testTag("to_date"), enabled = !state.halfDay) { picking = "to" }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().toggleable(state.halfDay, role = Role.Switch, onValueChange = vm::setHalfDay).testTag("half_day")
                ) {
                    Text(stringResource(R.string.half_day), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(checked = state.halfDay, onCheckedChange = null)
                }
                Text(stringResource(R.string.working_days, Format.number(state.days)), style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("days_count"))
            }
            OutlinedTextField(
                value = state.reason, onValueChange = vm::setReason, label = { Text(stringResource(R.string.reason)) }, minLines = 3,
                supportingText = { Text("${state.reason.length}/300") },
                modifier = Modifier.fillMaxWidth().testTag("reason_field")
            )
            if (state.visibleErrors.isNotEmpty()) {
                Column(Modifier.testTag("form_errors").semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    state.visibleErrors.forEach { Text("• " + it.uiText().resolve(context), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                }
            }
            LoadingButton(stringResource(R.string.submit_request), state.submitting, onClick = vm::submit, modifier = Modifier.fillMaxWidth().testTag("submit_leave"))
            Text(stringResource(R.string.offline_submit_hint),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    picking?.let { which ->
        val initial = if (which == "from") state.from else state.to
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { picking = null },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { ms ->
                        val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        if (which == "from") vm.setFrom(d) else vm.setTo(d)
                    }
                    picking = null
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { picking = null }) { Text(stringResource(R.string.cancel)) } }
        ) { DatePicker(state = pickerState) }
    }
}

@Composable
private fun DateButton(label: String, date: LocalDate, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier) {
        Icon(Icons.Outlined.CalendarMonth, null)
        Column(Modifier.padding(start = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(Format.day(date), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

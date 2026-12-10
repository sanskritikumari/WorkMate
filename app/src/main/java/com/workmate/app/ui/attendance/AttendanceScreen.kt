package com.workmate.app.ui.attendance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workmate.app.R
import com.workmate.app.core.model.RegularizationRequest
import com.workmate.app.core.model.WorkMode
import com.workmate.app.core.rules.MonthSummary
import com.workmate.app.ui.components.Format
import com.workmate.app.ui.components.LeaveStatusPill
import com.workmate.app.ui.components.Pill
import com.workmate.app.ui.components.SectionCard
import com.workmate.app.ui.components.ShowMessages
import com.workmate.app.ui.components.SyncPill
import com.workmate.app.ui.components.label
import com.workmate.app.ui.theme.LocalStatusColors
import java.time.LocalDate

@Composable
fun AttendanceScreen(onFix: (LocalDate) -> Unit, vm: AttendanceViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    ShowMessages(vm.messages.flow)

    LazyColumn(Modifier.fillMaxSize().testTag("attendance_list"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = vm::previous, modifier = Modifier.testTag("month_prev")) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.month_previous))
                }
                Text(Format.month(state.month), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).semantics { heading() }.testTag("month_title"))
                IconButton(onClick = vm::next, enabled = state.canGoNext, modifier = Modifier.testTag("month_next")) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.month_next))
                }
            }
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        state.summary?.let { s -> item { SummaryCard(s) } }
        if (state.corrections.isNotEmpty()) item { CorrectionsCard(state.corrections) }
        if (state.days.isEmpty()) item {
            Text(stringResource(R.string.nothing_recorded), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
        }
        items(state.days, key = { it.date.toString() }) { row ->
            val pending = state.corrections.any { it.date == row.date && it.status == com.workmate.app.core.model.LeaveStatus.PENDING }
            DayItem(row, canFix = !pending && (row is DayRow.Absent || row is DayRow.Worked), onFix = { onFix(row.date) })
        }
    }
}

@Composable
private fun CorrectionsCard(items: List<RegularizationRequest>) {
    SectionCard(stringResource(R.string.corrections), modifier = Modifier.testTag("corrections")) {
        items.forEach { r ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("correction_${r.id}")) {
                Column(Modifier.weight(1f)) {
                    Text("${Format.day(r.date)} · ${"%02d:%02d".format(r.checkIn.hour, r.checkIn.minute)}–${"%02d:%02d".format(r.checkOut.hour, r.checkOut.minute)}",
                        style = MaterialTheme.typography.bodyLarge)
                    Text(r.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    r.managerComment?.let { Text(stringResource(R.string.manager_said, it), style = MaterialTheme.typography.bodySmall) }
                }
                Column(horizontalAlignment = Alignment.End) {
                    LeaveStatusPill(r.status)
                    SyncPill(r.syncState)
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(s: MonthSummary) {
    SectionCard(stringResource(R.string.summary), modifier = Modifier.testTag("month_summary")) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat(stringResource(R.string.stat_present), "${s.present}/${s.workingDays}", Modifier.weight(1f), "stat_present")
            Stat(stringResource(R.string.stat_office), "${s.office}", Modifier.weight(1f), "stat_office")
            Stat(stringResource(R.string.stat_remote), "${s.remote}", Modifier.weight(1f), "stat_remote")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat(stringResource(R.string.stat_late), "${s.late}", Modifier.weight(1f), "stat_late")
            Stat(stringResource(R.string.stat_on_leave), Format.number(s.leaveDays), Modifier.weight(1f), "stat_leave")
            Stat(stringResource(R.string.stat_avg_day), if (s.averageHours > 0) Format.hours(s.averageHours) else "–", Modifier.weight(1f), "stat_hours")
        }
        if (s.absent > 0) Text(stringResource(R.string.absent_days, s.absent), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("stat_absent"))
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier, tag: String) {
    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp), modifier = modifier.testTag(tag)) {
        Column(Modifier.padding(10.dp).semantics(mergeDescendants = true) {}) {
            Text(value, style = MaterialTheme.typography.titleLarge)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DayItem(row: DayRow, canFix: Boolean, onFix: () -> Unit) {
    val status = LocalStatusColors.current
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().testTag("day_${row.date}")) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(56.dp)) {
                    Text(row.date.dayOfMonth.toString(), style = MaterialTheme.typography.titleLarge)
                    Text(row.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()), style = MaterialTheme.typography.bodySmall)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    when (row) {
                        is DayRow.Worked -> {
                            val r = row.record
                            val out = r.checkOut
                            Text(if (out != null) stringResource(R.string.time_range, Format.time(r.checkIn), Format.time(out))
                                else stringResource(R.string.in_at, Format.time(r.checkIn)), style = MaterialTheme.typography.bodyLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (r.mode == WorkMode.OFFICE) Pill(label(r.mode), status.success, status.onSuccess)
                                else Pill(label(r.mode), MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                                if (r.note.startsWith("Regularized")) Pill(stringResource(R.string.regularized), status.neutral, status.onNeutral)
                                else if (row.late) Pill(stringResource(R.string.late), status.warning, status.onWarning)
                                SyncPill(r.syncState)
                            }
                        }
                        is DayRow.OnLeave -> Pill(
                            stringResource(R.string.leave_kind, label(row.type)) + if (row.halfDay) stringResource(R.string.half_day_suffix) else "",
                            MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        is DayRow.Holiday -> Text(stringResource(R.string.holiday_row, row.name), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.secondary)
                        is DayRow.Absent -> Text(stringResource(R.string.no_attendance), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                    }
                }
                if (row is DayRow.Worked) { Spacer(Modifier.width(8.dp)); Text(Format.hours(row.hours), style = MaterialTheme.typography.titleMedium) }
            }
            if (canFix && row is DayRow.Absent) TextButton(onClick = onFix, modifier = Modifier.testTag("fix_${row.date}")) { Text(stringResource(R.string.fix)) }
        }
    }
}

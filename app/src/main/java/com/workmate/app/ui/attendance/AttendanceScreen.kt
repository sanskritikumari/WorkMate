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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workmate.app.core.model.WorkMode
import com.workmate.app.core.rules.MonthSummary
import com.workmate.app.ui.components.Format
import com.workmate.app.ui.components.Pill
import com.workmate.app.ui.components.SectionCard
import com.workmate.app.ui.components.ShowMessages
import com.workmate.app.ui.components.SyncPill
import com.workmate.app.ui.theme.LocalStatusColors

@Composable
fun AttendanceScreen(vm: AttendanceViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    ShowMessages(vm.messages.flow)

    LazyColumn(Modifier.fillMaxSize().testTag("attendance_list"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = vm::previous, modifier = Modifier.testTag("month_prev")) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Previous month") }
                Text(Format.month(state.month), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).semantics { heading() }.testTag("month_title"))
                IconButton(onClick = vm::next, enabled = state.canGoNext, modifier = Modifier.testTag("month_next")) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Next month")
                }
            }
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        state.summary?.let { s -> item { SummaryCard(s) } }
        if (state.days.isEmpty()) item {
            Text("Nothing recorded for this month yet.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
        }
        items(state.days, key = { it.date.toString() }) { DayItem(it) }
    }
}

@Composable
private fun SummaryCard(s: MonthSummary) {
    SectionCard("Summary", modifier = Modifier.testTag("month_summary")) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("Present", "${s.present}/${s.workingDays}", Modifier.weight(1f), "stat_present")
            Stat("Office", "${s.office}", Modifier.weight(1f), "stat_office")
            Stat("Remote", "${s.remote}", Modifier.weight(1f), "stat_remote")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("Late", "${s.late}", Modifier.weight(1f), "stat_late")
            Stat("On leave", Format.number(s.leaveDays), Modifier.weight(1f), "stat_leave")
            Stat("Avg. day", if (s.averageHours > 0) Format.hours(s.averageHours) else "–", Modifier.weight(1f), "stat_hours")
        }
        if (s.absent > 0) Text("${s.absent} working day(s) without attendance or leave", style = MaterialTheme.typography.bodySmall,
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
private fun DayItem(row: DayRow) {
    val status = LocalStatusColors.current
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().testTag("day_${row.date}")) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(56.dp)) {
                Text(row.date.dayOfMonth.toString(), style = MaterialTheme.typography.titleLarge)
                Text(row.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()), style = MaterialTheme.typography.bodySmall)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                when (row) {
                    is DayRow.Worked -> {
                        val r = row.record
                        Text(if (r.checkOut != null) "${Format.time(r.checkIn)} – ${Format.time(r.checkOut)}" else "In at ${Format.time(r.checkIn)}",
                            style = MaterialTheme.typography.bodyLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (r.mode == WorkMode.OFFICE) Pill("Office", status.success, status.onSuccess)
                            else Pill("Remote", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                            if (row.late) Pill("Late", status.warning, status.onWarning)
                            SyncPill(r.syncState)
                        }
                    }
                    is DayRow.OnLeave -> Pill(row.label, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                    is DayRow.Holiday -> Text("Holiday · ${row.name}", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.secondary)
                    is DayRow.Absent -> Text("No attendance recorded", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                }
            }
            if (row is DayRow.Worked) { Spacer(Modifier.width(8.dp)); Text(Format.hours(row.hours), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

package com.workmate.app.ui.home

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.HowToReg
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workmate.app.core.model.AttendanceRecord
import com.workmate.app.core.model.LeaveBalance
import com.workmate.app.core.model.WorkMode
import com.workmate.app.core.rules.AttendanceRules
import com.workmate.app.ui.components.Format
import com.workmate.app.ui.components.LeaveStatusPill
import com.workmate.app.ui.components.OfflineBanner
import com.workmate.app.ui.components.SectionCard
import com.workmate.app.ui.components.ShowMessages
import com.workmate.app.ui.components.SyncPill
import com.workmate.app.ui.theme.NumberStyle
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun HomeScreen(
    onOpenLeave: () -> Unit,
    onApplyLeave: () -> Unit,
    onOpenTeam: () -> Unit,
    onOpenNews: (String?) -> Unit,
    vm: HomeViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val step by vm.step.collectAsStateWithLifecycle()
    ShowMessages(vm.messages.flow)

    // Location is asked for only when the user taps "Check in". Denied → they can still check in as remote.
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.startCheckIn() }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var askedNotifications by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !askedNotifications) {
            askedNotifications = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val user = state.user ?: return
    LazyColumn(
        Modifier.fillMaxSize().testTag("home_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${Format.greeting(LocalTime.now().hour)}, ${user.firstName}", style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.semantics { heading() }.testTag("greeting"))
                    Text("${Format.day(LocalDate.now())} · ${user.designation}", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (state.syncing) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                else IconButton(onClick = vm::refresh, modifier = Modifier.testTag("refresh")) { Icon(Icons.Outlined.Refresh, "Refresh") }
            }
        }
        item { OfflineBanner(state.pendingChanges) }
        item {
            TodayCard(
                record = state.today, nowState = state, step = step, dayNote = state.dayNote,
                onCheckIn = {
                    if (vm.hasLocationPermission()) vm.startCheckIn()
                    else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                },
                onCheckOut = vm::checkOut
            )
        }
        if (user.isManager && state.approvals > 0) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenTeam).testTag("approvals_card")
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.HowToReg, null)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (state.approvals == 1) "1 leave request to review" else "${state.approvals} leave requests to review",
                                style = MaterialTheme.typography.titleMedium)
                            Text("Approve or reject from the Team tab", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = onOpenTeam) { Text("Review") }
                    }
                }
            }
        }
        item {
            SectionCard("Leave balance", action = { TextButton(onClick = onApplyLeave, modifier = Modifier.testTag("home_apply_leave")) { Text("Apply") } }) {
                if (state.balances.isEmpty()) Text("Balances will appear after the first sync.", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    state.balances.forEach { BalanceTile(it, Modifier.weight(1f).clickable(onClick = onOpenLeave)) }
                }
                state.upcomingLeave?.let { l ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Icon(Icons.Outlined.EventAvailable, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Next: ${l.type.label} leave, ${Format.range(l.from, l.to)}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        LeaveStatusPill(l.status)
                    }
                }
            }
        }
        item {
            SectionCard("Announcements", action = { TextButton(onClick = { onOpenNews(null) }) { Text("See all") } }) {
                if (state.announcements.isEmpty()) Text("No announcements yet.", style = MaterialTheme.typography.bodyMedium)
                state.announcements.forEach { (a, read) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpenNews(a.id) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Campaign, null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${a.author} · ${Format.relative(a.publishedAt)}", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!read) Box(Modifier.size(8.dp).semantics { contentDescription = "Unread" }) {
                            Surface(color = MaterialTheme.colorScheme.primary, shape = CircleShape, modifier = Modifier.fillMaxSize()) {}
                        }
                    }
                }
            }
        }
    }

    (step as? CheckInStep.NeedsNote)?.let { s -> RemoteNoteDialog(s, onConfirm = vm::confirmRemote, onDismiss = vm::cancelCheckIn) }
}

@Composable
private fun TodayCard(
    record: AttendanceRecord?,
    nowState: HomeUiState,
    step: CheckInStep,
    dayNote: String?,
    onCheckIn: () -> Unit,
    onCheckOut: () -> Unit
) {
    SectionCard("Today", modifier = Modifier.testTag("today_card")) {
        dayNote?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary) }
        when {
            record == null -> {
                Text("You haven't checked in yet", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("today_status"))
                nowState.officeName?.let { Text("Office: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                val busy = step == CheckInStep.Locating || step == CheckInStep.Saving
                Button(onClick = onCheckIn, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("checkin_button")) {
                    if (busy) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)) }
                    else { Icon(Icons.AutoMirrored.Outlined.Login, null); Spacer(Modifier.width(8.dp)) }
                    Text(if (step == CheckInStep.Locating) "Finding your location…" else "Check in")
                }
            }
            else -> {
                val worked = AttendanceRules.hoursWorked(record, nowState.now)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (record.checkOut == null) "Checked in at ${Format.time(record.checkIn)}"
                            else "${Format.time(record.checkIn)} – ${Format.time(record.checkOut)}",
                            style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("today_status")
                        )
                        Text(
                            buildString {
                                append(record.mode.label)
                                if (record.mode == WorkMode.OFFICE && record.distanceMeters != null) append(" · ${record.distanceMeters} m from office")
                                if (record.note.isNotBlank()) append(" · ${record.note}")
                            },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Format.hours(worked), style = NumberStyle, modifier = Modifier.testTag("hours_worked"))
                        Text(if (record.checkOut == null) "so far" else "worked", style = MaterialTheme.typography.bodySmall)
                    }
                }
                SyncPill(record.syncState)
                if (record.checkOut == null) {
                    FilledTonalButton(onClick = onCheckOut, modifier = Modifier.fillMaxWidth().testTag("checkout_button")) {
                        Icon(Icons.AutoMirrored.Outlined.Logout, null); Spacer(Modifier.width(8.dp)); Text("Check out")
                    }
                } else {
                    Text("Day complete. See you tomorrow!", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.testTag("day_complete"))
                }
            }
        }
    }
}

@Composable
private fun BalanceTile(b: LeaveBalance, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(14.dp), modifier = modifier.testTag("balance_${b.type.name}")) {
        Column(Modifier.padding(12.dp).semantics(mergeDescendants = true) {}) {
            Text(Format.number(b.available), style = NumberStyle)
            Text("${b.type.label} left", style = MaterialTheme.typography.bodySmall)
            Text("of ${Format.number(b.total)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RemoteNoteDialog(step: CheckInStep.NeedsNote, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var note by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Checking in remotely") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    step.geo.distanceMeters?.let { "You're about ${Format.number(it / 1000.0)} km from the office. Add a short note for your manager." }
                        ?: "Your location isn't available, so this will be recorded as remote work. Add a short note for your manager."
                )
                OutlinedTextField(
                    value = note, onValueChange = { note = it.take(120) }, label = { Text("Note") },
                    placeholder = { Text("e.g. Working from home, client call") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("remote_note_field")
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(note) }, enabled = note.isNotBlank(), modifier = Modifier.testTag("remote_confirm")) { Text("Check in as remote") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

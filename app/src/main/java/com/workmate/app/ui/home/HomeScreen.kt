package com.workmate.app.ui.home

import com.workmate.app.ui.components.relativeTime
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
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.HowToReg
import androidx.compose.material.icons.outlined.ReceiptLong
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workmate.app.R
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
import com.workmate.app.ui.components.label
import com.workmate.app.ui.theme.LocalStatusColors
import com.workmate.app.ui.theme.NumberStyle

/** Where Home's quick actions and cards can take the user. */
data class HomeNavigation(
    val openLeave: () -> Unit = {},
    val applyLeave: () -> Unit = {},
    val openTeam: () -> Unit = {},
    val openNews: (String?) -> Unit = {},
    val openExpenses: () -> Unit = {},
    val openDirectory: () -> Unit = {},
    val openCalendar: () -> Unit = {},
    val openAttendance: () -> Unit = {}
)

@Composable
fun HomeScreen(
    nav: HomeNavigation,
    startCheckIn: Boolean = false,
    onCheckInStarted: () -> Unit = {},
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
    val checkIn = {
        if (vm.hasLocationPermission()) vm.startCheckIn()
        else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    // Arrived from the widget away from the office: continue straight into the check-in step
    LaunchedEffect(startCheckIn, state.user) {
        if (startCheckIn && state.user != null) { onCheckInStarted(); if (state.today == null) checkIn() }
    }

    val user = state.user ?: return
    val local = state.now.atZone(java.time.ZoneId.systemDefault())
    val greeting = when (local.hour) {
        in 5..11 -> R.string.greeting_morning
        in 12..16 -> R.string.greeting_afternoon
        else -> R.string.greeting_evening
    }
    LazyColumn(
        Modifier.fillMaxSize().testTag("home_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(greeting, user.firstName), style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.semantics { heading() }.testTag("greeting"))
                    Text("${Format.day(local.toLocalDate())} · ${user.designation}", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (state.syncing) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                else IconButton(onClick = vm::refresh, modifier = Modifier.testTag("refresh")) { Icon(Icons.Outlined.Refresh, stringResource(R.string.refresh)) }
            }
        }
        if (vm.rooted) item { RootedWarning() }
        item { OfflineBanner(state.pendingChanges) }
        item { TodayCard(state.today, state, step, onCheckIn = checkIn, onCheckOut = vm::checkOut) }
        item { QuickActions(nav) }
        if (user.isManager && state.approvals > 0) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth().clickable(onClick = nav.openTeam).testTag("approvals_card")
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.HowToReg, null)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(LocalContext.current.resources.getQuantityString(R.plurals.requests_to_review, state.approvals, state.approvals),
                                style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.approvals_hint), style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = nav.openTeam) { Text(stringResource(R.string.review)) }
                    }
                }
            }
        }
        item {
            SectionCard(stringResource(R.string.leave_balance), action = {
                TextButton(onClick = nav.applyLeave, modifier = Modifier.testTag("home_apply_leave")) { Text(stringResource(R.string.apply)) }
            }) {
                if (state.balances.isEmpty()) Text(stringResource(R.string.balances_after_sync), style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    state.balances.forEach { BalanceTile(it, Modifier.weight(1f).clickable(onClick = nav.openLeave)) }
                }
                state.upcomingLeave?.let { l ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Icon(Icons.Outlined.EventAvailable, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.next_leave, label(l.type), Format.range(l.from, l.to)),
                            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        LeaveStatusPill(l.status)
                    }
                }
            }
        }
        item {
            SectionCard(stringResource(R.string.announcements), action = { TextButton(onClick = { nav.openNews(null) }) { Text(stringResource(R.string.see_all)) } }) {
                if (state.announcements.isEmpty()) Text(stringResource(R.string.no_announcements), style = MaterialTheme.typography.bodyMedium)
                val unread = stringResource(R.string.unread)
                state.announcements.forEach { (a, read) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { nav.openNews(a.id) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Campaign, null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${a.author} · ${relativeTime(a.publishedAt, state.now)}", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!read) Box(Modifier.size(8.dp).semantics { contentDescription = unread }) {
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
private fun RootedWarning() {
    Surface(color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().testTag("rooted_warning")) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.GppMaybe, null)
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.rooted_warning), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun QuickActions(nav: HomeNavigation) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().testTag("quick_actions")) {
        QuickAction(Icons.Outlined.ReceiptLong, stringResource(R.string.qa_expenses), "qa_expenses", nav.openExpenses, Modifier.weight(1f))
        QuickAction(Icons.Outlined.EditCalendar, stringResource(R.string.qa_fix_attendance), "qa_fix", nav.openAttendance, Modifier.weight(1f))
        QuickAction(Icons.Outlined.CalendarMonth, stringResource(R.string.qa_calendar), "qa_calendar", nav.openCalendar, Modifier.weight(1f))
        QuickAction(Icons.Outlined.Badge, stringResource(R.string.qa_directory), "qa_directory", nav.openDirectory, Modifier.weight(1f))
    }
}

@Composable
private fun QuickAction(icon: ImageVector, text: String, tag: String, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        onClick = onClick, color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(16.dp),
        modifier = modifier.testTag(tag)
    ) {
        Column(Modifier.padding(vertical = 12.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.size(4.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2)
        }
    }
}

@Composable
private fun TodayCard(record: AttendanceRecord?, nowState: HomeUiState, step: CheckInStep, onCheckIn: () -> Unit, onCheckOut: () -> Unit) {
    SectionCard(stringResource(R.string.today), modifier = Modifier.testTag("today_card")) {
        nowState.holidayName?.let { Text(stringResource(R.string.holiday_note, it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary) }
        if (nowState.weekend) Text(stringResource(R.string.weekend_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
        when {
            record == null -> {
                Text(stringResource(R.string.not_checked_in), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("today_status"))
                nowState.officeName?.let {
                    Text(stringResource(R.string.office_label, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val busy = step == CheckInStep.Locating || step == CheckInStep.Saving
                Button(onClick = onCheckIn, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("checkin_button")) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp))
                    } else {
                        Icon(Icons.AutoMirrored.Outlined.Login, null); Spacer(Modifier.width(8.dp))
                    }
                    Text(stringResource(if (step == CheckInStep.Locating) R.string.finding_location else R.string.check_in))
                }
            }
            else -> {
                val worked = AttendanceRules.hoursWorked(record, nowState.now)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        val out = record.checkOut
                        Text(
                            if (out == null) stringResource(R.string.checked_in_at, Format.time(record.checkIn))
                            else stringResource(R.string.time_range, Format.time(record.checkIn), Format.time(out)),
                            style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("today_status")
                        )
                        val meters = record.distanceMeters
                        val distance = if (record.mode == WorkMode.OFFICE && meters != null) " · " + stringResource(R.string.m_from_office, meters) else ""
                        Text(
                            label(record.mode) + distance + if (record.note.isNotBlank()) " · ${record.note}" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("today_detail")
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Format.hours(worked), style = NumberStyle, modifier = Modifier.testTag("hours_worked"))
                        Text(stringResource(if (record.checkOut == null) R.string.so_far else R.string.worked), style = MaterialTheme.typography.bodySmall)
                    }
                }
                SyncPill(record.syncState)
                if (record.checkOut == null) {
                    FilledTonalButton(onClick = onCheckOut, modifier = Modifier.fillMaxWidth().testTag("checkout_button")) {
                        Icon(Icons.AutoMirrored.Outlined.Logout, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.check_out))
                    }
                } else {
                    Text(stringResource(R.string.day_complete), style = MaterialTheme.typography.bodyMedium, color = LocalStatusColors.current.onSuccess,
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
            Text(stringResource(R.string.left_of, label(b.type)), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.of_total, Format.number(b.total)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RemoteNoteDialog(step: CheckInStep.NeedsNote, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var note by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.remote_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(step.geo.distanceMeters?.let { stringResource(R.string.remote_far, Format.number(it / 1000.0)) } ?: stringResource(R.string.remote_unknown))
                OutlinedTextField(
                    value = note, onValueChange = { note = it.take(120) }, label = { Text(stringResource(R.string.note)) },
                    placeholder = { Text(stringResource(R.string.remote_note_hint)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("remote_note_field")
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(note) }, enabled = note.isNotBlank(), modifier = Modifier.testTag("remote_confirm")) { Text(stringResource(R.string.remote_confirm)) }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

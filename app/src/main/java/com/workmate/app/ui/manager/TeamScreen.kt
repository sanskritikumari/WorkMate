package com.workmate.app.ui.manager

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workmate.app.core.model.LeaveRequest
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.PresenceStatus
import com.workmate.app.core.model.TeamMemberToday
import com.workmate.app.ui.components.EmptyState
import com.workmate.app.ui.components.ErrorBox
import com.workmate.app.ui.components.Format
import com.workmate.app.ui.components.LeaveStatusPill
import com.workmate.app.ui.components.LoadingBox
import com.workmate.app.ui.components.Pill
import com.workmate.app.ui.components.SectionCard
import com.workmate.app.ui.components.ShowMessages
import com.workmate.app.ui.theme.LocalStatusColors

@Composable
fun TeamScreen(vm: TeamViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var rejecting by remember { mutableStateOf<LeaveRequest?>(null) }
    ShowMessages(vm.messages.flow)

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp)) {
            Text("My team", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            IconButton(onClick = vm::refresh, modifier = Modifier.testTag("team_refresh")) { Icon(Icons.Outlined.Refresh, "Refresh") }
        }
        TabRow(selectedTabIndex = state.tab) {
            Tab(selected = state.tab == 0, onClick = { vm.selectTab(0) }, text = { Text("Approvals") }, modifier = Modifier.testTag("tab_approvals"))
            Tab(selected = state.tab == 1, onClick = { vm.selectTab(1) }, text = { Text("Today") }, modifier = Modifier.testTag("tab_today"))
        }
        if (state.tab == 0) Approvals(state, vm, onReject = { rejecting = it }) else Today(state.today, vm::refresh)
    }

    rejecting?.let { r ->
        var comment by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { rejecting = null },
            title = { Text("Reject ${r.employeeName.substringBefore(' ')}'s leave?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${r.type.label} leave, ${Format.range(r.from, r.to)}. The employee will see your reason.")
                    OutlinedTextField(comment, { comment = it.take(200) }, label = { Text("Reason") }, modifier = Modifier.fillMaxWidth().testTag("reject_comment"))
                }
            },
            confirmButton = {
                Button(onClick = { vm.decide(r, false, comment); rejecting = null }, enabled = comment.isNotBlank(),
                    modifier = Modifier.testTag("reject_confirm")) { Text("Reject") }
            },
            dismissButton = { OutlinedButton(onClick = { rejecting = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun Approvals(state: TeamUiState, vm: TeamViewModel, onReject: (LeaveRequest) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().testTag("approvals_list"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            FilterChip(selected = state.showHistory, onClick = vm::toggleHistory, label = { Text("Include decided requests") },
                modifier = Modifier.testTag("history_toggle"))
        }
        when (val r = state.requests) {
            Remote.Loading -> item { LoadingBox() }
            is Remote.Error -> item {
                if (r.offline) EmptyState(Icons.Outlined.CloudOff, "You're offline", "Approvals need a connection so that you always act on the latest request.")
                else ErrorBox(r.message, vm::refresh)
            }
            is Remote.Ready -> {
                if (r.value.isEmpty()) item { EmptyState(Icons.Outlined.CheckCircle, "All caught up", "No leave requests are waiting for you.") }
                items(r.value, key = { it.id }) { req ->
                    ApprovalCard(req, deciding = req.id in state.deciding, onApprove = { vm.decide(req, true, "") }, onReject = { onReject(req) })
                }
            }
        }
    }
}

@Composable
private fun ApprovalCard(r: LeaveRequest, deciding: Boolean, onApprove: () -> Unit, onReject: () -> Unit) {
    SectionCard(null, modifier = Modifier.testTag("approval_${r.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.employeeName, style = MaterialTheme.typography.titleMedium)
                Text("${r.type.label} · ${Format.range(r.from, r.to)} · ${Format.days(r.days)}", style = MaterialTheme.typography.bodyMedium)
            }
            LeaveStatusPill(r.status)
        }
        Text("“${r.reason}”", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Applied ${Format.relative(r.appliedAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        r.managerComment?.let { Text("Your comment: $it", style = MaterialTheme.typography.bodySmall) }
        if (r.status == LeaveStatus.PENDING) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onReject, enabled = !deciding, modifier = Modifier.weight(1f).testTag("reject_${r.id}")) { Text("Reject") }
                Button(onClick = onApprove, enabled = !deciding, modifier = Modifier.weight(1f).testTag("approve_${r.id}")) { Text("Approve") }
            }
        }
    }
}

@Composable
private fun Today(today: Remote<List<TeamMemberToday>>, onRetry: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().testTag("team_today"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (today) {
            Remote.Loading -> item { LoadingBox() }
            is Remote.Error -> item {
                if (today.offline) EmptyState(Icons.Outlined.CloudOff, "You're offline", "Connect to see who's in today.") else ErrorBox(today.message, onRetry)
            }
            is Remote.Ready -> {
                item {
                    SectionCard("At a glance") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PresenceStatus.entries.forEach { p ->
                                Column(Modifier.weight(1f).testTag("count_${p.name}").semantics(mergeDescendants = true) {}) {
                                    Text("${today.value.count { it.status == p }}", style = MaterialTheme.typography.titleLarge)
                                    Text(p.label, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                if (today.value.isEmpty()) item { EmptyState(Icons.Outlined.Groups, "No team members", "People who report to you will appear here.") }
                items(today.value, key = { it.id }) { m -> MemberRow(m) }
            }
        }
    }
}

@Composable
private fun MemberRow(m: TeamMemberToday) {
    val s = LocalStatusColors.current
    val (bg, fg) = when (m.status) {
        PresenceStatus.IN_OFFICE -> s.success to s.onSuccess
        PresenceStatus.REMOTE -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        PresenceStatus.ON_LEAVE -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        PresenceStatus.NOT_CHECKED_IN -> s.neutral to s.onNeutral
    }
    SectionCard(null, modifier = Modifier.testTag("member_${m.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(m.name.split(' ').mapNotNull { it.firstOrNull() }.take(2).joinToString(""), color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.titleSmall)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(m.name, style = MaterialTheme.typography.titleMedium)
                Text(m.designation + (m.checkIn?.let { " · in at ${Format.time(it)}" } ?: ""), style = MaterialTheme.typography.bodySmall)
            }
            Pill(m.status.label, bg, fg)
        }
    }
}

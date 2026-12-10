package com.workmate.app.ui.manager

import com.workmate.app.ui.components.relativeTime
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workmate.app.R
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.PresenceStatus
import com.workmate.app.core.model.TeamMemberToday
import com.workmate.app.core.rules.Money
import com.workmate.app.ui.components.EmptyState
import com.workmate.app.ui.components.ErrorBox
import com.workmate.app.ui.components.Format
import com.workmate.app.ui.components.LeaveStatusPill
import com.workmate.app.ui.components.LoadingBox
import com.workmate.app.ui.components.Pill
import com.workmate.app.ui.components.SectionCard
import com.workmate.app.ui.components.ShowMessages
import com.workmate.app.ui.components.daysText
import com.workmate.app.ui.components.label
import com.workmate.app.ui.components.res
import com.workmate.app.ui.theme.LocalStatusColors

@Composable
fun TeamScreen(vm: TeamViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var rejecting by remember { mutableStateOf<ApprovalItem?>(null) }
    ShowMessages(vm.messages.flow)

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp)) {
            Text(stringResource(R.string.my_team), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            IconButton(onClick = vm::refresh, modifier = Modifier.testTag("team_refresh")) { Icon(Icons.Outlined.Refresh, stringResource(R.string.refresh)) }
        }
        TabRow(selectedTabIndex = state.tab) {
            Tab(selected = state.tab == 0, onClick = { vm.selectTab(0) }, text = { Text(stringResource(R.string.tab_approvals)) }, modifier = Modifier.testTag("tab_approvals"))
            Tab(selected = state.tab == 1, onClick = { vm.selectTab(1) }, text = { Text(stringResource(R.string.tab_today)) }, modifier = Modifier.testTag("tab_today"))
        }
        if (state.tab == 0) Approvals(state, vm, onReject = { rejecting = it }) else Today(state.today, vm::refresh)
    }

    rejecting?.let { item ->
        var comment by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { rejecting = null },
            title = { Text(stringResource(R.string.reject_title, item.employeeName.substringBefore(' '))) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.reject_body))
                    OutlinedTextField(comment, { comment = it.take(200) }, label = { Text(stringResource(R.string.reason)) },
                        modifier = Modifier.fillMaxWidth().testTag("reject_comment"))
                }
            },
            confirmButton = {
                Button(onClick = { vm.decide(item, false, comment); rejecting = null }, enabled = comment.isNotBlank(),
                    modifier = Modifier.testTag("reject_confirm")) { Text(stringResource(R.string.reject)) }
            },
            dismissButton = { OutlinedButton(onClick = { rejecting = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    state.receipt?.let { r ->
        AlertDialog(
            onDismissRequest = vm::closeReceipt,
            confirmButton = { TextButton(onClick = vm::closeReceipt) { Text(stringResource(R.string.ok)) } },
            title = { Text(stringResource(R.string.receipt)) },
            text = {
                Box(Modifier.fillMaxWidth().heightIn(min = 120.dp).testTag("receipt_dialog"), contentAlignment = Alignment.Center) {
                    when (r) {
                        Remote.Loading -> CircularProgressIndicator()
                        is Remote.Error -> Text(r.message)
                        is Remote.Ready -> {
                            val bmp = remember(r.value) { BitmapFactory.decodeByteArray(r.value, 0, r.value.size)?.asImageBitmap() }
                            if (bmp != null) Image(bmp, stringResource(R.string.receipt), Modifier.fillMaxWidth().heightIn(max = 420.dp), contentScale = ContentScale.Fit)
                            else Text(stringResource(R.string.no_receipt))
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun Approvals(state: TeamUiState, vm: TeamViewModel, onReject: (ApprovalItem) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().testTag("approvals_list"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            FilterChip(selected = state.showHistory, onClick = vm::toggleHistory, label = { Text(stringResource(R.string.include_decided)) },
                modifier = Modifier.testTag("history_toggle"))
        }
        when (val r = state.items) {
            Remote.Loading -> item { LoadingBox() }
            is Remote.Error -> item {
                if (r.offline) EmptyState(Icons.Outlined.CloudOff, stringResource(R.string.offline_title), stringResource(R.string.approvals_need_connection))
                else ErrorBox(r.message, vm::refresh)
            }
            is Remote.Ready -> {
                if (r.value.isEmpty()) item { EmptyState(Icons.Outlined.CheckCircle, stringResource(R.string.all_caught_up), stringResource(R.string.no_requests_waiting)) }
                items(r.value, key = { it.id }) { item ->
                    ApprovalCard(item, deciding = item.id in state.deciding, onApprove = { vm.decide(item, true, "") }, onReject = { onReject(item) },
                        onReceipt = { if (item is ApprovalItem.Expense) vm.showReceipt(item) })
                }
            }
        }
    }
}

@Composable
private fun ApprovalCard(item: ApprovalItem, deciding: Boolean, onApprove: () -> Unit, onReject: () -> Unit, onReceipt: () -> Unit) {
    val s = LocalStatusColors.current
    SectionCard(null, modifier = Modifier.testTag("approval_${item.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.employeeName, style = MaterialTheme.typography.titleMedium)
                val kind = when (item) {
                    is ApprovalItem.Leave -> R.string.kind_leave
                    is ApprovalItem.Correction -> R.string.kind_correction
                    is ApprovalItem.Expense -> R.string.kind_expense
                }
                Pill(stringResource(kind), s.neutral, s.onNeutral)
            }
            LeaveStatusPill(item.status)
        }
        when (item) {
            is ApprovalItem.Leave -> {
                val r = item.r
                Text("${label(r.type)} · ${Format.range(r.from, r.to)} · ${daysText(r.days)}", style = MaterialTheme.typography.bodyMedium)
                Text("“${r.reason}”", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            is ApprovalItem.Correction -> {
                val r = item.r
                Text("${Format.day(r.date)} · ${"%02d:%02d".format(r.checkIn.hour, r.checkIn.minute)}–${"%02d:%02d".format(r.checkOut.hour, r.checkOut.minute)}",
                    style = MaterialTheme.typography.bodyMedium)
                Text("“${r.reason}”", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            is ApprovalItem.Expense -> {
                val r = item.r
                Text("${stringResource(r.category.res())} · ${Money.format(r.amountPaise)} · ${Format.day(r.date)}", style = MaterialTheme.typography.bodyMedium)
                Text("“${r.description}”", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (r.hasReceipt) TextButton(onClick = onReceipt, modifier = Modifier.testTag("receipt_${r.id}")) { Text(stringResource(R.string.view_receipt)) }
            }
        }
        Text(stringResource(R.string.applied_ago, relativeTime(item.appliedAt)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        item.managerComment?.let { Text(stringResource(R.string.your_comment, it), style = MaterialTheme.typography.bodySmall) }
        if (item.status == LeaveStatus.PENDING) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onReject, enabled = !deciding, modifier = Modifier.weight(1f).testTag("reject_${item.id}")) { Text(stringResource(R.string.reject)) }
                Button(onClick = onApprove, enabled = !deciding, modifier = Modifier.weight(1f).testTag("approve_${item.id}")) { Text(stringResource(R.string.approve)) }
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
                if (today.offline) EmptyState(Icons.Outlined.CloudOff, stringResource(R.string.offline_title), stringResource(R.string.team_today_offline))
                else ErrorBox(today.message, onRetry)
            }
            is Remote.Ready -> {
                item {
                    SectionCard(stringResource(R.string.at_a_glance)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PresenceStatus.entries.forEach { p ->
                                Column(Modifier.weight(1f).testTag("count_${p.name}").semantics(mergeDescendants = true) {}) {
                                    Text("${today.value.count { it.status == p }}", style = MaterialTheme.typography.titleLarge)
                                    Text(stringResource(p.res()), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                if (today.value.isEmpty()) item { EmptyState(Icons.Outlined.Groups, stringResource(R.string.no_team), stringResource(R.string.no_team_body)) }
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
                Box(contentAlignment = Alignment.Center) {
                    Text(m.name.split(' ').mapNotNull { it.firstOrNull() }.take(2).joinToString(""), color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.titleSmall)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(m.name, style = MaterialTheme.typography.titleMedium)
                Text(m.designation + (m.checkIn?.let { stringResource(R.string.in_at_short, Format.time(it)) } ?: ""), style = MaterialTheme.typography.bodySmall)
            }
            Pill(stringResource(m.status.res()), bg, fg)
        }
    }
}

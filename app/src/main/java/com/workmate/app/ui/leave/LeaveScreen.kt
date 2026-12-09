package com.workmate.app.ui.leave

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workmate.app.core.model.LeaveBalance
import com.workmate.app.core.model.LeaveRequest
import com.workmate.app.core.model.SyncState
import com.workmate.app.ui.components.EmptyState
import com.workmate.app.ui.components.Format
import com.workmate.app.ui.components.LeaveStatusPill
import com.workmate.app.ui.components.SectionCard
import com.workmate.app.ui.components.ShowMessages
import com.workmate.app.ui.components.SyncPill

@Composable
fun LeaveScreen(onApply: () -> Unit, vm: LeaveViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var confirmCancel by remember { mutableStateOf<LeaveRequest?>(null) }
    ShowMessages(vm.messages.flow)

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().testTag("leave_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { BalancesCard(state.balances) }
            if (state.loaded && state.upcoming.isEmpty() && state.past.isEmpty()) {
                item { EmptyState(Icons.Outlined.BeachAccess, "No leave requests yet", "Requests you apply for will appear here with their status.") }
            }
            if (state.upcoming.isNotEmpty()) item { Header("Upcoming and pending") }
            items(state.upcoming, key = { it.id }) { r ->
                RequestCard(r, canCancel = vm.canCancel(r), onCancel = { confirmCancel = r }, onRetry = { vm.retry(r) }, onDiscard = { vm.discard(r) })
            }
            if (state.past.isNotEmpty()) item { Header("History") }
            items(state.past, key = { it.id }) { r ->
                RequestCard(r, canCancel = false, onCancel = {}, onRetry = { vm.retry(r) }, onDiscard = { vm.discard(r) })
            }
        }
        ExtendedFloatingActionButton(
            onClick = onApply, icon = { Icon(Icons.Outlined.Add, null) }, text = { Text("Apply leave") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("apply_leave_fab")
        )
    }

    confirmCancel?.let { r ->
        AlertDialog(
            onDismissRequest = { confirmCancel = null },
            title = { Text("Cancel this leave?") },
            text = { Text("${r.type.label} leave, ${Format.range(r.from, r.to)} (${Format.days(r.days)}). Your balance will be restored.") },
            confirmButton = { Button(onClick = { vm.cancel(r); confirmCancel = null }, modifier = Modifier.testTag("confirm_cancel")) { Text("Cancel leave") } },
            dismissButton = { OutlinedButton(onClick = { confirmCancel = null }) { Text("Keep") } }
        )
    }
}

@Composable
private fun Header(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp).semantics { heading() })

@Composable
private fun BalancesCard(balances: List<LeaveBalance>) {
    SectionCard("Balances") {
        if (balances.isEmpty()) Text("Balances appear after the first sync.", style = MaterialTheme.typography.bodyMedium)
        balances.forEach { b ->
            Column(Modifier.testTag("leave_balance_${b.type.name}").semantics(mergeDescendants = true) {}) {
                Row {
                    Text(b.type.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text("${Format.number(b.available)} of ${Format.number(b.total)} left", style = MaterialTheme.typography.bodyMedium)
                }
                LinearProgressIndicator(
                    progress = { if (b.total > 0) ((b.used + b.pending) / b.total).toFloat().coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                )
                if (b.pending > 0) Text("${Format.days(b.pending)} awaiting approval", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun RequestCard(r: LeaveRequest, canCancel: Boolean, onCancel: () -> Unit, onRetry: () -> Unit, onDiscard: () -> Unit) {
    SectionCard(null, modifier = Modifier.testTag("leave_${r.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${r.type.label} leave · ${Format.days(r.days)}", style = MaterialTheme.typography.titleMedium)
                Text(Format.range(r.from, r.to) + if (r.halfDay) " (half day)" else "", style = MaterialTheme.typography.bodyMedium)
            }
            LeaveStatusPill(r.status)
        }
        Text(r.reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        r.managerComment?.let { Text("Manager: “$it”", style = MaterialTheme.typography.bodySmall) }
        val syncLabel = when {
            r.syncState == SyncState.FAILED -> null
            r.cancelRequested -> "Cancellation waiting to sync"
            else -> null
        }
        SyncPill(r.syncState, label = syncLabel)
        if (r.syncState == SyncState.FAILED) {
            Text("The server didn't accept this request. Fix the dates or remove it.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onRetry) { Text("Try again") }
                TextButton(onClick = onDiscard, modifier = Modifier.testTag("discard_${r.id}")) { Text("Remove") }
            }
        } else if (canCancel) {
            TextButton(onClick = onCancel, modifier = Modifier.testTag("cancel_${r.id}")) { Text("Cancel request") }
        }
    }
}

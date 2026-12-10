package com.workmate.app.ui.leave

import com.workmate.app.ui.components.daysText
import com.workmate.app.ui.components.label
import androidx.compose.ui.res.stringResource
import com.workmate.app.R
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
                item { EmptyState(Icons.Outlined.BeachAccess, stringResource(R.string.no_leave_title), stringResource(R.string.no_leave_body)) }
            }
            if (state.upcoming.isNotEmpty()) item { Header(stringResource(R.string.upcoming_pending)) }
            items(state.upcoming, key = { it.id }) { r ->
                RequestCard(r, canCancel = vm.canCancel(r), onCancel = { confirmCancel = r }, onRetry = { vm.retry(r) }, onDiscard = { vm.discard(r) })
            }
            if (state.past.isNotEmpty()) item { Header(stringResource(R.string.history)) }
            items(state.past, key = { it.id }) { r ->
                RequestCard(r, canCancel = false, onCancel = {}, onRetry = { vm.retry(r) }, onDiscard = { vm.discard(r) })
            }
        }
        ExtendedFloatingActionButton(
            onClick = onApply, icon = { Icon(Icons.Outlined.Add, null) }, text = { Text(stringResource(R.string.apply_leave)) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("apply_leave_fab")
        )
    }

    confirmCancel?.let { r ->
        AlertDialog(
            onDismissRequest = { confirmCancel = null },
            title = { Text(stringResource(R.string.cancel_leave_q)) },
            text = { Text(stringResource(R.string.cancel_leave_body, label(r.type), Format.range(r.from, r.to), daysText(r.days))) },
            confirmButton = { Button(onClick = { vm.cancel(r); confirmCancel = null }, modifier = Modifier.testTag("confirm_cancel")) { Text(stringResource(R.string.cancel_leave)) } },
            dismissButton = { OutlinedButton(onClick = { confirmCancel = null }) { Text(stringResource(R.string.keep)) } }
        )
    }
}

@Composable
private fun Header(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp).semantics { heading() })

@Composable
private fun BalancesCard(balances: List<LeaveBalance>) {
    SectionCard(stringResource(R.string.balances)) {
        if (balances.isEmpty()) Text(stringResource(R.string.balances_after_sync), style = MaterialTheme.typography.bodyMedium)
        balances.forEach { b ->
            Column(Modifier.testTag("leave_balance_${b.type.name}").semantics(mergeDescendants = true) {}) {
                Row {
                    Text(label(b.type), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.of_left, Format.number(b.available), Format.number(b.total)), style = MaterialTheme.typography.bodyMedium)
                }
                LinearProgressIndicator(
                    progress = { if (b.total > 0) ((b.used + b.pending) / b.total).toFloat().coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                )
                if (b.pending > 0) Text(stringResource(R.string.days_awaiting, daysText(b.pending)), style = MaterialTheme.typography.bodySmall,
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
                Text(stringResource(R.string.leave_title, label(r.type), daysText(r.days)), style = MaterialTheme.typography.titleMedium)
                Text(Format.range(r.from, r.to) + if (r.halfDay) stringResource(R.string.half_day_suffix) else "", style = MaterialTheme.typography.bodyMedium)
            }
            LeaveStatusPill(r.status)
        }
        Text(r.reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        r.managerComment?.let { Text(stringResource(R.string.manager_said, it), style = MaterialTheme.typography.bodySmall) }
        val syncLabel = when {
            r.syncState == SyncState.FAILED -> null
            r.cancelRequested -> stringResource(R.string.cancellation_waiting)
            else -> null
        }
        SyncPill(r.syncState, label = syncLabel)
        if (r.syncState == SyncState.FAILED) {
            Text(stringResource(R.string.server_refused), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onRetry) { Text(stringResource(R.string.try_again)) }
                TextButton(onClick = onDiscard, modifier = Modifier.testTag("discard_${r.id}")) { Text(stringResource(R.string.remove)) }
            }
        } else if (canCancel) {
            TextButton(onClick = onCancel, modifier = Modifier.testTag("cancel_${r.id}")) { Text(stringResource(R.string.cancel_request)) }
        }
    }
}

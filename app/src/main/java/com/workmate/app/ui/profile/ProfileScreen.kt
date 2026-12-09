package com.workmate.app.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workmate.app.core.security.ThemeMode
import com.workmate.app.ui.components.Format
import com.workmate.app.ui.components.SectionCard
import com.workmate.app.ui.components.ShowMessages
import com.workmate.app.ui.lock.canUseAppLock
import com.workmate.app.ui.lock.showUnlockPrompt

@Composable
fun ProfileScreen(vm: ProfileViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val activity = LocalContext.current as FragmentActivity
    var confirmLogout by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    ShowMessages(vm.messages.flow)
    val user = state.user ?: return

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("profile"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text(user.name.split(' ').mapNotNull { it.firstOrNull() }.take(2).joinToString(""),
                        style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimary)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(user.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("profile_name"))
                Text("${user.designation} · ${user.id}", style = MaterialTheme.typography.bodyMedium)
                Text(user.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        SectionCard("Work details") {
            Detail("Department", user.department)
            Detail("Role", if (user.isManager) "Manager" else "Employee")
            user.managerName?.let { Detail("Reports to", it) }
        }
        SectionCard("Sync") {
            Text(
                if (state.pendingChanges > 0) "${state.pendingChanges} change(s) waiting to be sent" else "All changes are synced",
                style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("sync_status")
            )
            Text("Last sync: " + (state.settings.lastSync?.let { Format.relative(it) } ?: "never"), style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = vm::syncNow, enabled = !state.syncing, modifier = Modifier.testTag("sync_now")) {
                Icon(Icons.Outlined.Sync, null); Spacer(Modifier.width(8.dp)); Text(if (state.syncing) "Syncing…" else "Sync now")
            }
        }
        SectionCard("Security and appearance") {
            val lockAvailable = remember { canUseAppLock(activity) }
            SettingRow("App lock", if (lockAvailable) "Ask for fingerprint, face or screen lock when opening WorkMate"
                else "Set up a screen lock on this phone to use app lock") {
                Switch(
                    checked = state.settings.biometricLock, enabled = lockAvailable || state.settings.biometricLock,
                    onCheckedChange = { on ->
                        if (on) showUnlockPrompt(activity, "Turn on app lock", onSuccess = { vm.setBiometric(true) })
                        else vm.setBiometric(false)
                    },
                    modifier = Modifier.testTag("biometric_switch")
                )
            }
            HorizontalDivider()
            Text("Theme", style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { t ->
                    FilterChip(selected = state.settings.theme == t, onClick = { vm.setTheme(t) },
                        label = { Text(t.name.lowercase().replaceFirstChar { it.uppercase() }) }, modifier = Modifier.testTag("theme_${t.name}"))
                }
            }
        }
        if (state.demo) {
            SectionCard("Demo controls", modifier = Modifier.testTag("demo_controls")) {
                Text("Only in the demo build: simulate situations that are hard to create on a desk.", style = MaterialTheme.typography.bodySmall)
                SettingRow("I'm at the office", "Off = you're about 5 km away, so check-in is remote") {
                    Switch(state.atOffice, vm::setAtOffice, modifier = Modifier.testTag("demo_at_office"))
                }
                SettingRow("Simulate no network", "Changes are saved on the phone and synced when you turn this off") {
                    Switch(state.offline, vm::setOffline, modifier = Modifier.testTag("demo_offline"))
                }
                TextButton(onClick = { confirmReset = true }, modifier = Modifier.testTag("demo_reset")) { Text("Reset demo data") }
            }
        }
        Button(
            onClick = { if (state.pendingChanges > 0) confirmLogout = true else vm.logout() },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
            modifier = Modifier.fillMaxWidth().testTag("logout")
        ) { Icon(Icons.AutoMirrored.Outlined.Logout, null); Spacer(Modifier.width(8.dp)); Text("Sign out") }
        Text("WorkMate ${state.version}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally))
    }

    if (confirmLogout) AlertDialog(
        onDismissRequest = { confirmLogout = false },
        title = { Text("Sign out with unsynced changes?") },
        text = { Text("${state.pendingChanges} change(s) haven't reached the server yet and will be lost. Connect and tap Sync now first to keep them.") },
        confirmButton = { Button(onClick = { confirmLogout = false; vm.logout() }, modifier = Modifier.testTag("logout_anyway")) { Text("Sign out anyway") } },
        dismissButton = { OutlinedButton(onClick = { confirmLogout = false }) { Text("Stay signed in") } }
    )
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text("Reset demo data?") },
        text = { Text("All demo attendance and leave go back to the starting state, and you'll be signed out.") },
        confirmButton = { Button(onClick = { confirmReset = false; vm.resetDemo() }) { Text("Reset") } },
        dismissButton = { OutlinedButton(onClick = { confirmReset = false }) { Text("Cancel") } }
    )
}

@Composable
private fun Detail(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SettingRow(title: String, subtitle: String, control: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        control()
    }
}

package com.workmate.app.ui.profile

import com.workmate.app.ui.components.relativeTime
import androidx.core.os.LocaleListCompat
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.res.stringResource
import com.workmate.app.R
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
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
        SectionCard(stringResource(R.string.work_details)) {
            Detail(stringResource(R.string.department), user.department)
            Detail(stringResource(R.string.role), stringResource(if (user.isManager) R.string.role_manager else R.string.role_employee))
            user.managerName?.let { Detail(stringResource(R.string.reports_to), it) }
        }
        SectionCard(stringResource(R.string.sync)) {
            Text(
                if (state.pendingChanges > 0) {
                    LocalContext.current.resources.getQuantityString(R.plurals.changes_waiting, state.pendingChanges, state.pendingChanges)
                } else {
                    stringResource(R.string.all_synced)
                },
                style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("sync_status")
            )
            Text(stringResource(R.string.last_sync, state.settings.lastSync?.let { relativeTime(it) } ?: stringResource(R.string.never)), style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = vm::syncNow, enabled = !state.syncing, modifier = Modifier.testTag("sync_now")) {
                Icon(Icons.Outlined.Sync, null); Spacer(Modifier.width(8.dp)); Text(stringResource(if (state.syncing) R.string.syncing else R.string.sync_now))
            }
        }
        SectionCard(stringResource(R.string.security_appearance)) {
            val lockAvailable = remember { canUseAppLock(activity) }
            SwitchRow(
                stringResource(R.string.app_lock), stringResource(if (lockAvailable) R.string.app_lock_on else R.string.app_lock_unavailable),
                checked = state.settings.biometricLock, enabled = lockAvailable || state.settings.biometricLock, tag = "biometric_switch"
            ) { on ->
                if (on) showUnlockPrompt(activity, activity.getString(R.string.lock_enable_title), onSuccess = { vm.setBiometric(true) })
                else vm.setBiometric(false)
            }
            HorizontalDivider()
            Text(stringResource(R.string.theme), style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { t ->
                    FilterChip(selected = state.settings.theme == t, onClick = { vm.setTheme(t) },
                        label = { Text(stringResource(when (t) { ThemeMode.SYSTEM -> R.string.theme_system; ThemeMode.LIGHT -> R.string.theme_light; ThemeMode.DARK -> R.string.theme_dark })) },
                        modifier = Modifier.testTag("theme_${t.name}"))
                }
            }
            HorizontalDivider()
            Text(stringResource(R.string.language), style = MaterialTheme.typography.bodyLarge)
            val current = remember { AppCompatDelegate.getApplicationLocales().toLanguageTags() }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("" to stringResource(R.string.language_system), "en" to "English", "hi" to "हिन्दी").forEach { (tag, name) ->
                    FilterChip(selected = current.substringBefore('-') == tag, onClick = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) },
                        label = { Text(name) }, modifier = Modifier.testTag("lang_${tag.ifEmpty { "system" }}"))
                }
            }
        }
        if (state.demo) {
            SectionCard(stringResource(R.string.demo_controls), modifier = Modifier.testTag("demo_controls")) {
                Text(stringResource(R.string.demo_intro), style = MaterialTheme.typography.bodySmall)
                SwitchRow(stringResource(R.string.demo_at_office), stringResource(R.string.demo_at_office_body), state.atOffice, tag = "demo_at_office",
                    onChange = vm::setAtOffice)
                SwitchRow(stringResource(R.string.demo_offline), stringResource(R.string.demo_offline_body), state.offline, tag = "demo_offline",
                    onChange = vm::setOffline)
                TextButton(onClick = { confirmReset = true }, modifier = Modifier.testTag("demo_reset")) { Text(stringResource(R.string.demo_reset)) }
            }
        }
        Button(
            onClick = { if (state.pendingChanges > 0) confirmLogout = true else vm.logout() },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
            modifier = Modifier.fillMaxWidth().testTag("logout")
        ) { Icon(Icons.AutoMirrored.Outlined.Logout, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.sign_out)) }
        Text(stringResource(R.string.version, state.version), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally))
    }

    if (confirmLogout) AlertDialog(
        onDismissRequest = { confirmLogout = false },
        title = { Text(stringResource(R.string.logout_unsynced_title)) },
        text = { Text(stringResource(R.string.logout_unsynced_body, state.pendingChanges)) },
        confirmButton = { Button(onClick = { confirmLogout = false; vm.logout() }, modifier = Modifier.testTag("logout_anyway")) { Text(stringResource(R.string.logout_anyway)) } },
        dismissButton = { OutlinedButton(onClick = { confirmLogout = false }) { Text(stringResource(R.string.stay_signed_in)) } }
    )
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text(stringResource(R.string.reset_title)) },
        text = { Text(stringResource(R.string.reset_body)) },
        confirmButton = { Button(onClick = { confirmReset = false; vm.resetDemo() }) { Text(stringResource(R.string.reset)) } },
        dismissButton = { OutlinedButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun Detail(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

/** The whole row is one switch for TalkBack ("App lock, switch, off") and one big touch target. */
@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, enabled: Boolean = true, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).testTag(tag)
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

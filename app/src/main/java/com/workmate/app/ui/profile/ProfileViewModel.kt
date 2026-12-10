package com.workmate.app.ui.profile

import com.workmate.app.R
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workmate.app.BuildConfig
import com.workmate.app.core.model.User
import com.workmate.app.core.security.AppSettings
import com.workmate.app.core.security.SessionStore
import com.workmate.app.core.security.ThemeMode
import com.workmate.app.core.util.DemoControls
import com.workmate.app.core.util.DevSettings
import com.workmate.app.data.AuthRepository
import com.workmate.app.data.SyncCoordinator
import com.workmate.app.data.SyncOutcome
import com.workmate.app.ui.components.MessageQueue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProfileUiState(
    val user: User? = null,
    val settings: AppSettings = AppSettings(),
    val pendingChanges: Int = 0,
    val syncing: Boolean = false,
    val demo: Boolean = false,
    val atOffice: Boolean = true,
    val offline: Boolean = false,
    val version: String = BuildConfig.VERSION_NAME
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val session: SessionStore,
    private val auth: AuthRepository,
    private val sync: SyncCoordinator,
    private val dev: DevSettings,
    private val demoControls: DemoControls
) : ViewModel() {
    val messages = MessageQueue()

    val state: StateFlow<ProfileUiState> = combine(
        combine(session.session, session.settings, sync.pendingChanges, sync.running) { s, st, p, r -> ProfileUiState(s?.user, st, p, r) },
        dev.atOffice, dev.offline
    ) { base, atOffice, offline -> base.copy(demo = demoControls.available, atOffice = atOffice, offline = offline) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())

    fun setBiometric(enabled: Boolean) = viewModelScope.launch {
        session.setBiometricLock(enabled)
        messages.send(if (enabled) R.string.msg_lock_on else R.string.msg_lock_off)
    }

    fun setTheme(t: ThemeMode) = viewModelScope.launch { session.setTheme(t) }

    fun syncNow() = viewModelScope.launch {
        when (val r = sync.syncAll()) {
            SyncOutcome.Success -> messages.send(R.string.msg_up_to_date)
            SyncOutcome.Offline -> messages.send(R.string.msg_sync_offline)
            is SyncOutcome.Failed -> messages.send(r.message)
            SyncOutcome.NotSignedIn -> messages.send(R.string.error_session)
        }
    }

    fun setAtOffice(v: Boolean) { dev.atOffice.value = v }

    fun setOffline(v: Boolean) {
        dev.offline.value = v
        if (!v) sync.requestSync()                // back online: send what was saved
    }

    fun resetDemo() = viewModelScope.launch {
        dev.offline.value = false
        demoControls.resetDemoData()
        auth.logout()
    }

    fun logout() = viewModelScope.launch { auth.logout() }
}

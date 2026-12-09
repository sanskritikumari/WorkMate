package com.workmate.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workmate.app.core.security.AppLock
import com.workmate.app.core.security.Session
import com.workmate.app.core.security.SessionStore
import com.workmate.app.core.security.ThemeMode
import com.workmate.app.data.AuthRepository
import com.workmate.app.data.SyncCoordinator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val lock: AppLock,
    session: SessionStore,
    sync: SyncCoordinator
) : ViewModel() {
    val loaded: StateFlow<Boolean> = auth.loaded
    val session: StateFlow<Session?> = auth.currentSession
    val locked: StateFlow<Boolean> = lock.locked
    val theme: StateFlow<ThemeMode> = session.settings.map { it.theme }.stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.SYSTEM)

    /** Where a notification asked to go ("leave", "home"); consumed by the navigation host. */
    private val _destination = MutableStateFlow<String?>(null)
    val destination: StateFlow<String?> = _destination.asStateFlow()

    init {
        viewModelScope.launch { auth.restore() }
        // Fresh data whenever someone signs in (or the app starts already signed in)
        viewModelScope.launch {
            auth.currentSession.map { it?.user?.id }.distinctUntilChanged().collect { if (it != null) sync.requestSync() }
        }
    }

    fun openDestination(d: String?) { if (d != null) _destination.value = d }
    fun consumeDestination() { _destination.value = null }
    fun unlock() = lock.unlock()
    fun logout() = viewModelScope.launch { auth.logout(); lock.unlock() }
}

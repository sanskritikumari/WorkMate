package com.workmate.app.core.security

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.workmate.app.core.util.TimeProvider
import com.workmate.app.di.AppScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Biometric app lock: when enabled, the app locks on a cold start and after it has been in the
 * background for [TIMEOUT]. Observes the process lifecycle (registered in WorkMateApp).
 */
@Singleton
class AppLock @Inject constructor(
    private val session: SessionStore,
    private val time: TimeProvider,
    @AppScope scope: CoroutineScope
) : DefaultLifecycleObserver {
    companion object {
        val TIMEOUT: Duration = Duration.ofSeconds(30)

        fun shouldLock(enabled: Boolean, signedIn: Boolean, backgroundedAt: Instant, now: Instant) =
            enabled && signedIn && Duration.between(backgroundedAt, now) >= TIMEOUT
    }

    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    @Volatile private var enabled = false
    @Volatile private var coldStartHandled = false
    private var backgroundedAt: Instant? = null

    init {
        scope.launch {
            session.settings.collect { s ->
                enabled = s.biometricLock
                if (!coldStartHandled) {
                    coldStartHandled = true
                    session.ensureLoaded()
                    if (enabled && session.currentUser() != null) _locked.value = true
                }
                if (!enabled) _locked.value = false
            }
        }
    }

    override fun onStop(owner: LifecycleOwner) { backgroundedAt = time.now() }

    override fun onStart(owner: LifecycleOwner) {
        val since = backgroundedAt ?: return
        backgroundedAt = null
        if (shouldLock(enabled, session.currentUser() != null, since, time.now())) _locked.value = true
    }

    fun unlock() { _locked.value = false }
}

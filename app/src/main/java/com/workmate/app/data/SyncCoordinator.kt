package com.workmate.app.data

import com.workmate.app.core.network.AppError
import com.workmate.app.core.network.WorkMateApi
import com.workmate.app.core.network.apiCall
import com.workmate.app.core.security.SessionStore
import com.workmate.app.core.util.TimeProvider
import com.workmate.app.core.work.WorkScheduler
import com.workmate.app.di.AppScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SyncOutcome {
    data object Success : SyncOutcome
    data object Offline : SyncOutcome
    data object NotSignedIn : SyncOutcome
    data class Failed(val message: String) : SyncOutcome
}

/**
 * One place that runs a full sync: push local changes first (attendance, then the leave outbox), then
 * pull fresh data. A mutex makes sure the screen and the background worker never sync at the same time.
 */
@Singleton
class SyncCoordinator @Inject constructor(
    private val api: WorkMateApi,
    private val attendance: AttendanceRepository,
    private val leave: LeaveRepository,
    private val announcements: AnnouncementRepository,
    private val team: TeamRepository,
    private val regularizations: RegularizationRepository,
    private val expenses: ExpenseRepository,
    private val directory: DirectoryRepository,
    private val widgets: com.workmate.app.widget.WidgetRefresher,
    private val session: SessionStore,
    private val time: TimeProvider,
    private val scheduler: WorkScheduler,
    @AppScope private val scope: CoroutineScope
) {
    private val mutex = Mutex()
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _lastOutcome = MutableStateFlow<SyncOutcome?>(null)
    val lastOutcome: StateFlow<SyncOutcome?> = _lastOutcome.asStateFlow()

    val pendingChanges: Flow<Int> = combine(
        attendance.observeUnsyncedCount(), leave.observePendingSyncCount(),
        regularizations.observePendingSyncCount(), expenses.observePendingSyncCount()
    ) { a, b, c, d -> a + b + c + d }

    suspend fun syncAll(): SyncOutcome = mutex.withLock {
        session.ensureLoaded()
        val user = session.currentUser() ?: return SyncOutcome.NotSignedIn
        _running.value = true
        try {
            val outcome = run {
                listOf<suspend () -> Result<*>>(
                    { attendance.push() },
                    { leave.push() },
                    { regularizations.push() },
                    { expenses.push() },
                    { apiCall { api.config() }.onSuccess { session.saveConfig(it) } },
                    { leave.pull() },
                    { regularizations.pull() },
                    { expenses.pull() },
                    { attendance.pull(YearMonth.from(time.today())) },
                    { announcements.refresh() },
                    { directory.refresh() },
                    { if (user.isManager) team.refreshPendingCount() else Result.success(Unit) }
                ).forEach { step ->
                    step().exceptionOrNull()?.let { e ->
                        return@run if (e is AppError.Offline) SyncOutcome.Offline else SyncOutcome.Failed(e.message ?: "Sync failed")
                    }
                }
                session.setLastSync(time.now())
                SyncOutcome.Success
            }
            _lastOutcome.value = outcome
            widgets.refresh()
            outcome
        } finally {
            _running.value = false
        }
    }

    /** Sync now in the background; if we're offline, WorkManager retries once the network is back. */
    fun requestSync() {
        scope.launch {
            when (syncAll()) {
                SyncOutcome.Offline, is SyncOutcome.Failed -> scheduler.enqueueSync()
                else -> Unit
            }
        }
    }
}

package com.workmate.app.data

import com.workmate.app.core.database.WorkMateDatabase
import com.workmate.app.core.model.User
import com.workmate.app.core.network.AppError
import com.workmate.app.core.network.LoginRequest
import com.workmate.app.core.network.RefreshRequest
import com.workmate.app.core.network.WorkMateApi
import com.workmate.app.core.network.apiCall
import com.workmate.app.core.network.toModel
import com.workmate.app.core.security.Session
import com.workmate.app.core.security.SessionStore
import com.workmate.app.core.work.WorkScheduler
import com.workmate.app.di.AppScope
import com.workmate.app.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepository @Inject constructor(
    private val api: WorkMateApi,
    private val session: SessionStore,
    private val db: WorkMateDatabase,
    private val scheduler: WorkScheduler,
    @AppScope private val scope: CoroutineScope,
    @IoDispatcher private val io: CoroutineDispatcher,
    private val widgets: com.workmate.app.widget.WidgetRefresher,
    private val receipts: com.workmate.app.core.receipts.ReceiptStore,
    private val calendar: CalendarRepository
) {
    val currentSession: StateFlow<Session?> = session.session
    val loaded: StateFlow<Boolean> = session.loaded

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 1)
    /** One-off messages for the login screen, such as "session expired". */
    val messages: SharedFlow<String> = _messages

    init {
        scope.launch {
            session.unauthorized.collect {
                if (session.currentUser() != null) {
                    logout()
                    _messages.tryEmit(AppError.SessionExpired().message)
                }
            }
        }
    }

    suspend fun restore() = session.ensureLoaded()

    suspend fun login(employeeId: String, password: String): Result<User> {
        if (employeeId.isBlank() || password.isBlank()) return Result.failure(AppError.Validation("Enter your employee ID and password"))
        val response = apiCall { api.login(LoginRequest(employeeId.trim().uppercase(), password)) }
            .recoverCatching { e -> throw if (e is AppError.SessionExpired) AppError.Validation(e.message) else e }
            .getOrElse { return Result.failure(it) }
        val user = response.user.toModel()
        withContext(io) { db.clearAllTables() }      // never show a previous user's data
        session.save(response.token, user, response.refreshToken)
        apiCall { api.config() }.onSuccess { session.saveConfig(it) }
        scheduler.onSignedIn()
        return Result.success(user)
    }

    suspend fun logout() {
        // Revoke the refresh token on the server (best effort: signing out works offline too)
        session.cachedRefreshToken()?.let { rt -> withTimeoutOrNull(3_000) { apiCall { api.logout(RefreshRequest(rt)) } } }
        scheduler.cancelAll()
        withContext(io) { db.clearAllTables(); receipts.clearAll() }
        calendar.clear()
        session.clear()
        widgets.refresh()
    }
}

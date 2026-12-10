package com.workmate.app.integration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.workmate.app.core.network.DecisionDto
import com.workmate.app.core.network.LoginRequest
import com.workmate.app.core.network.LoginResponse
import com.workmate.app.core.security.SessionStore
import com.workmate.app.core.util.DevSettings
import com.workmate.app.data.AnnouncementRepository
import com.workmate.app.data.AttendanceRepository
import com.workmate.app.data.AuthRepository
import com.workmate.app.data.LeaveRepository
import com.workmate.app.data.SyncCoordinator
import com.workmate.app.data.TeamRepository
import com.workmate.app.di.RecordingNotifier
import com.workmate.app.mock.MockBackend
import com.workmate.app.mock.MockData
import com.workmate.app.util.TestTime
import dagger.hilt.android.testing.HiltAndroidRule
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Rule
import javax.inject.Inject

/**
 * Wires the real app graph (repositories, Retrofit, OkHttp, auth interceptor, Room DAOs, sync) against
 * the in-app MockBackend. Only storage, the clock and notifications are replaced (see TestModules).
 */
abstract class IntegrationTestBase {
    @get:Rule val hilt = HiltAndroidRule(this)

    @Inject lateinit var auth: AuthRepository
    @Inject lateinit var attendance: AttendanceRepository
    @Inject lateinit var announcements: AnnouncementRepository
    @Inject lateinit var leave: LeaveRepository
    @Inject lateinit var team: TeamRepository
    @Inject lateinit var sync: SyncCoordinator
    @Inject lateinit var session: SessionStore
    @Inject lateinit var backend: MockBackend
    @Inject lateinit var dev: DevSettings
    @Inject lateinit var notifier: RecordingNotifier
    @Inject lateinit var time: TestTime
    @Inject lateinit var json: Json

    protected val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun baseSetUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
        hilt.inject()
        backend.latencyMs = 0
        backend.resetDemoData()
        dev.offline.value = false
        dev.atOffice.value = true
    }

    /** Acts as another person's phone: talks to the server directly. */
    protected fun serverLogin(id: String): String {
        val r = backend.handle("POST", "/auth/login", emptyMap(), json.encodeToString(LoginRequest.serializer(), LoginRequest(id, MockData.PASSWORD)), null)
        return json.decodeFromString(LoginResponse.serializer(), r.body).token
    }

    /** [path] is "requests" (leave), "regularizations" or "expenses". */
    protected fun serverDecide(token: String, id: String, approve: Boolean, comment: String = "", path: String = "requests") =
        backend.handle("POST", "/team/$path/$id/decision", emptyMap(), json.encodeToString(DecisionDto.serializer(), DecisionDto(approve, comment)), token)

    protected suspend fun eventually(timeoutMs: Long = 5_000, condition: suspend () -> Boolean) {
        withTimeout(timeoutMs) { while (!condition()) delay(20) }
    }
}

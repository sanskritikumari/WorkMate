package com.workmate.app.integration

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.workmate.app.core.database.AttendanceDao
import com.workmate.app.core.database.LeaveDao
import com.workmate.app.core.model.LeaveType
import com.workmate.app.core.model.SyncState
import com.workmate.app.core.model.WorkMode
import com.workmate.app.core.rules.LeaveError
import com.workmate.app.core.work.CheckInReminderWorker
import com.workmate.app.core.work.SyncWorker
import com.workmate.app.ui.home.CheckInStep
import com.workmate.app.ui.home.HomeViewModel
import com.workmate.app.ui.leave.ApplyLeaveViewModel
import com.workmate.app.ui.leave.LeaveViewModel
import com.workmate.app.ui.login.LoginViewModel
import com.workmate.app.util.TestData.TODAY
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class ViewModelAndWorkerTest : IntegrationTestBase() {
    @Inject lateinit var attendanceDao: AttendanceDao
    @Inject lateinit var leaveDao: LeaveDao
    private val notRooted = com.workmate.app.core.security.RootDetector({ false }, "release-keys")

    // viewModelScope runs on Main; the test thread blocks, so Main must not be Robolectric's paused looper
    @Before fun mainDispatcher() = Dispatchers.setMain(Dispatchers.Unconfined)
    @After fun resetMainDispatcher() { runBlocking { eventually { !sync.running.value } }; Dispatchers.resetMain() }

    private fun signIn(id: String = "E1001") = runBlocking { auth.login(id, "demo123").getOrThrow(); sync.syncAll() }

    @Test fun `login view model signs in with a demo account`() = runBlocking {
        val vm = LoginViewModel(auth)
        assertEquals(3, vm.state.value.demoAccounts.size)
        vm.useDemo(vm.state.value.demoAccounts.first { it.id == "M2001" })
        vm.login()
        // The session is saved first; login then also fetches the office settings before it finishes
        eventually { auth.currentSession.value?.user?.id == "M2001" && !vm.state.value.loading }
        assertEquals("", vm.state.value.password)          // not kept in memory after use
    }

    @Test fun `login view model shows the server error`() = runBlocking {
        val vm = LoginViewModel(auth)
        vm.onIdChange("E1001"); vm.onPasswordChange("bad")
        vm.login()
        eventually { vm.state.value.error != null }
        assertEquals("Incorrect employee ID or password", (vm.state.value.error as com.workmate.app.ui.components.UiText.Plain).text)
    }

    @Test fun `home - office check-in goes straight through`() = runBlocking {
        signIn()
        val vm = HomeViewModel(attendance, leave, announcements, team, sync, session, time, notRooted)
        vm.startCheckIn()
        val s = withTimeout(5_000) { vm.state.first { it.today != null } }
        assertEquals(WorkMode.OFFICE, s.today!!.mode)
        eventually { vm.step.value == CheckInStep.Idle }
    }

    @Test fun `home - remote check-in asks for a note first`() = runBlocking {
        signIn()
        dev.atOffice.value = false
        val vm = HomeViewModel(attendance, leave, announcements, team, sync, session, time, notRooted)
        vm.startCheckIn()
        eventually { vm.step.value is CheckInStep.NeedsNote }
        assertTrue(attendance.observeToday().first() == null)       // nothing saved yet
        vm.confirmRemote("Client visit")
        val s = withTimeout(5_000) { vm.state.first { it.today != null } }
        assertEquals(WorkMode.REMOTE, s.today!!.mode)
        assertEquals("Client visit", s.today!!.note)
    }

    @Test fun `home - dashboard shows balances, announcements and pending changes`() = runBlocking {
        signIn()
        val vm = HomeViewModel(attendance, leave, announcements, team, sync, session, time, notRooted)
        val s = withTimeout(5_000) { vm.state.first { it.balances.size == 3 && it.announcements.isNotEmpty() } }
        assertEquals(11.0, s.balances.first { it.type == LeaveType.CASUAL }.available, 0.0)   // 12 minus 1 approved
        assertEquals("Year-end townhall on Friday", s.announcements.first().first.title)        // pinned first
        assertEquals(null, s.holidayName)                                                       // a normal Wednesday
        assertEquals(false, s.weekend)

        dev.offline.value = true
        attendance.checkIn(attendance.locate(), "").getOrThrow()
        val after = withTimeout(5_000) { vm.state.first { it.pendingChanges == 1 } }
        assertEquals(1, after.pendingChanges)
    }

    @Test fun `apply leave - live validation, then a valid submit`() = runBlocking {
        signIn()
        val vm = ApplyLeaveViewModel(leave, sync, session, time)
        eventually { vm.state.value.from == TODAY.plusDays(1) && vm.state.value.days == 1.0 }   // next working day

        vm.setReason("abc")
        eventually { LeaveError.ReasonTooShort in vm.state.value.errors }
        vm.setType(LeaveType.EARNED)
        eventually { LeaveError.NoticeRequired(3) in vm.state.value.errors }
        vm.submit()
        assertTrue(vm.state.value.showAllErrors)
        assertFalse(vm.state.value.submitted)

        vm.setType(LeaveType.CASUAL)
        vm.setReason("Family function")
        eventually { vm.state.value.errors.isEmpty() && vm.state.value.balance?.type == LeaveType.CASUAL }
        vm.submit()
        eventually { vm.state.value.submitted }
        assertTrue(leave.observeMine().first().any { it.reason == "Family function" })
    }

    @Test fun `apply leave - half day forces a single date`() = runBlocking {
        signIn()
        val vm = ApplyLeaveViewModel(leave, sync, session, time)
        eventually { vm.state.value.from == TODAY.plusDays(1) }
        vm.setTo(TODAY.plusDays(2))
        vm.setHalfDay(true)
        assertEquals(vm.state.value.from, vm.state.value.to)
        eventually { vm.state.value.days == 0.5 }
    }

    @Test fun `leave list - cancel offline marks the request as cancelling`() = runBlocking {
        signIn()
        val vm = LeaveViewModel(leave, sync, time)
        val created = leave.apply(com.workmate.app.core.rules.LeaveInput(LeaveType.CASUAL, TODAY.plusDays(1), TODAY.plusDays(1), false, "Bank work")).getOrThrow()
        sync.syncAll()
        val r = withTimeout(5_000) { vm.state.first { s -> s.upcoming.any { it.id == created.id && it.syncState == SyncState.SYNCED } } }
            .upcoming.first { it.id == created.id }
        assertTrue(vm.canCancel(r))
        dev.offline.value = true
        vm.cancel(r)
        val after = withTimeout(5_000) { vm.state.first { s -> s.upcoming.any { it.id == created.id && it.cancelRequested } } }
        assertFalse(vm.canCancel(after.upcoming.first { it.id == created.id }))
    }

    private val factory = object : WorkerFactory() {
        override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker? = when (workerClassName) {
            CheckInReminderWorker::class.java.name -> CheckInReminderWorker(appContext, workerParameters, session, attendanceDao, leaveDao, time, notifier)
            SyncWorker::class.java.name -> SyncWorker(appContext, workerParameters, sync)
            else -> null
        }
    }

    @Test fun `reminder worker reminds only when not checked in`() = runBlocking {
        signIn()
        val worker = TestListenableWorkerBuilder<CheckInReminderWorker>(context).setWorkerFactory(factory).build()
        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertEquals(1, notifier.reminders)
        attendance.checkIn(attendance.locate(), "").getOrThrow()
        worker.doWork()
        assertEquals(1, notifier.reminders)
    }

    @Test fun `reminder worker does nothing when signed out`() = runBlocking {
        val worker = TestListenableWorkerBuilder<CheckInReminderWorker>(context).setWorkerFactory(factory).build()
        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertEquals(0, notifier.reminders)
    }

    @Test fun `sync worker retries while offline and gives up after 8 attempts`() = runBlocking {
        signIn()
        dev.offline.value = true
        attendance.checkIn(attendance.locate(), "").getOrThrow()
        val first = TestListenableWorkerBuilder<SyncWorker>(context).setWorkerFactory(factory).build()
        assertEquals(ListenableWorker.Result.retry(), first.doWork())
        val last = TestListenableWorkerBuilder<SyncWorker>(context).setWorkerFactory(factory).setRunAttemptCount(8).build()
        assertEquals(ListenableWorker.Result.failure(), last.doWork())
        dev.offline.value = false
        assertEquals(ListenableWorker.Result.success(), first.doWork())
        assertEquals(SyncState.SYNCED, attendance.observeToday().first()!!.syncState)
    }
}

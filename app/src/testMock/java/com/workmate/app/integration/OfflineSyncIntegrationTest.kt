package com.workmate.app.integration

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.LeaveType
import com.workmate.app.core.model.SyncState
import com.workmate.app.core.model.WorkMode
import com.workmate.app.core.network.AppError
import com.workmate.app.core.network.AttendanceDto
import com.workmate.app.core.network.NewLeaveDto
import com.workmate.app.core.rules.LeaveInput
import com.workmate.app.core.work.WorkScheduler
import com.workmate.app.data.SyncOutcome
import com.workmate.app.util.TestData.TODAY
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class OfflineSyncIntegrationTest : IntegrationTestBase() {

    private val tomorrow = TODAY.plusDays(1)       // Thursday 10 Dec 2026

    private fun casual(reason: String = "Doctor appointment") = LeaveInput(LeaveType.CASUAL, tomorrow, tomorrow, false, reason)

    @Test fun `leave applied offline syncs later, manager approves, employee is notified once`() = runBlocking {
        auth.login("E1001", "demo123").getOrThrow()
        assertEquals(SyncOutcome.Success, sync.syncAll())
        val casualBefore = leave.observeBalances().first().first { it.type == LeaveType.CASUAL }

        dev.offline.value = true
        val created = leave.apply(casual()).getOrThrow()
        assertEquals(SyncState.PENDING, created.syncState)
        // Counts against the balance straight away, even offline
        assertEquals(casualBefore.pending + 1, leave.observeBalances().first().first { it.type == LeaveType.CASUAL }.pending, 0.0)

        assertEquals(SyncOutcome.Offline, sync.syncAll())
        assertEquals(1, sync.pendingChanges.first())

        dev.offline.value = false
        assertEquals(SyncOutcome.Success, sync.syncAll())
        val synced = leave.observeMine().first().first { it.id == created.id }
        assertEquals(SyncState.SYNCED, synced.syncState)
        assertEquals(0, sync.pendingChanges.first())

        // The manager approves from her own phone
        assertEquals(200, serverDecide(serverLogin("M2001"), created.id, approve = true, comment = "Take care").code)
        sync.syncAll()
        assertEquals(1, notifier.decided.size)
        assertEquals(LeaveStatus.APPROVED, notifier.decided.single().status)
        assertEquals("Take care", notifier.decided.single().managerComment)
        assertEquals(LeaveStatus.APPROVED, leave.observeMine().first().first { it.id == created.id }.status)

        sync.syncAll()
        assertEquals("no duplicate notification", 1, notifier.decided.size)
    }

    @Test fun `failed sync schedules a background retry`() = runBlocking {
        auth.login("E1001", "demo123").getOrThrow()
        dev.offline.value = true
        leave.apply(casual()).getOrThrow()
        sync.requestSync()
        eventually {
            WorkManager.getInstance(context).getWorkInfosForUniqueWork(WorkScheduler.SYNC_ONCE).get().any { it.state == WorkInfo.State.ENQUEUED }
        }
        val periodic = WorkManager.getInstance(context).getWorkInfosForUniqueWork(WorkScheduler.SYNC_PERIODIC).get()
        assertTrue("periodic sync scheduled at sign-in", periodic.isNotEmpty())
    }

    @Test fun `remote check-in needs a note, check-in and check-out sync as one record`() = runBlocking {
        auth.login("E1001", "demo123").getOrThrow()
        sync.syncAll()
        dev.atOffice.value = false
        dev.offline.value = true

        val geo = attendance.locate()
        assertEquals(WorkMode.REMOTE, geo.mode)
        assertTrue(geo.distanceMeters!! in 4_000..7_000)
        assertTrue(attendance.checkIn(geo, "  ").exceptionOrNull() is AppError.Validation)
        attendance.checkIn(geo, "Working from home").getOrThrow()
        assertTrue("second check-in refused", attendance.checkIn(geo, "again").isFailure)

        time.advanceMinutes(8 * 60)
        attendance.checkOut().getOrThrow()
        assertTrue("second check-out refused", attendance.checkOut().isFailure)
        assertEquals(SyncOutcome.Offline, sync.syncAll())
        assertEquals(SyncState.PENDING, attendance.observeToday().first()!!.syncState)

        dev.offline.value = false
        assertEquals(SyncOutcome.Success, sync.syncAll())
        val local = attendance.observeToday().first()!!
        assertEquals(SyncState.SYNCED, local.syncState)

        val token = session.cachedToken()
        val server = json.decodeFromString(ListSerializer(AttendanceDto.serializer()),
            backend.handle("GET", "/attendance", mapOf("month" to "2026-12"), null, token).body).single { it.date == TODAY.toString() }
        assertEquals("REMOTE", server.mode)
        assertEquals("Working from home", server.note)
        assertNotNull(server.checkOut)
    }

    @Test fun `office check-in records the distance`() = runBlocking {
        auth.login("E1001", "demo123").getOrThrow()
        sync.syncAll()
        val geo = attendance.locate()
        assertEquals(WorkMode.OFFICE, geo.mode)
        assertEquals(0, geo.distanceMeters)
        attendance.checkIn(geo, "").getOrThrow()
        assertEquals(SyncOutcome.Success, sync.syncAll())
        assertEquals(SyncState.SYNCED, attendance.observeToday().first()!!.syncState)
    }

    @Test fun `cancelling while the manager rejects - the server wins and the user is told`() = runBlocking {
        auth.login("E1001", "demo123").getOrThrow()
        val r = leave.apply(casual()).getOrThrow()
        sync.syncAll()

        dev.offline.value = true
        leave.cancel(r.id).getOrThrow()
        assertTrue(leave.observeMine().first().first { it.id == r.id }.cancelRequested)

        serverDecide(serverLogin("M2001"), r.id, approve = false, comment = "Release week")
        dev.offline.value = false
        assertEquals(SyncOutcome.Success, sync.syncAll())

        val local = leave.observeMine().first().first { it.id == r.id }
        assertEquals(LeaveStatus.REJECTED, local.status)
        assertEquals(SyncState.SYNCED, local.syncState)
        assertEquals(1, notifier.conflicts.size)
        assertTrue(notifier.conflicts.single().contains("rejected"))
    }

    @Test fun `withdrawing a request that never reached the server just deletes it`() = runBlocking {
        auth.login("E1001", "demo123").getOrThrow()
        dev.offline.value = true
        val r = leave.apply(casual()).getOrThrow()
        leave.cancel(r.id).getOrThrow()
        assertTrue(leave.observeMine().first().none { it.id == r.id })
        dev.offline.value = false
        sync.syncAll()
        val serverSide = backend.handle("GET", "/leave/requests", emptyMap(), null, session.cachedToken()).body
        assertTrue(!serverSide.contains(r.id))
    }

    @Test fun `request the server refuses is kept as failed and can be removed`() = runBlocking {
        auth.login("E1001", "demo123").getOrThrow()
        sync.syncAll()
        dev.offline.value = true
        val r = leave.apply(casual()).getOrThrow()
        // Meanwhile the same day was booked from another device
        val other = serverLogin("E1001")
        backend.handle("POST", "/leave/requests", emptyMap(),
            json.encodeToString(NewLeaveDto.serializer(), NewLeaveDto("web-1", "SICK", tomorrow.toString(), tomorrow.toString(), false, "Booked on the web")), other)

        dev.offline.value = false
        sync.syncAll()
        val failed = leave.observeMine().first().first { it.id == r.id }
        assertEquals(SyncState.FAILED, failed.syncState)
        assertEquals(1, notifier.conflicts.size)
        // A failed request no longer reserves balance
        val casual = leave.observeBalances().first().first { it.type == LeaveType.CASUAL }
        assertEquals(0.0, casual.pending, 0.0)

        leave.discard(r.id)
        assertTrue(leave.observeMine().first().none { it.id == r.id })
    }

    @Test fun `local validation stops invalid requests before they are stored`() = runBlocking {
        auth.login("E1001", "demo123").getOrThrow()
        sync.syncAll()
        val e = leave.apply(LeaveInput(LeaveType.EARNED, tomorrow, tomorrow, false, "Short notice trip")).exceptionOrNull()
        assertTrue(e is AppError.Validation)
        assertTrue(e!!.message!!.contains("3 days in advance"))
        assertEquals(0, sync.pendingChanges.first())
    }

    @Test fun `manager approves in the app, a second decision is a conflict`() = runBlocking {
        auth.login("M2001", "demo123").getOrThrow()
        val inbox = team.approvals(pendingOnly = true).getOrThrow()
        val pending = inbox.leaves
        assertEquals(2, pending.size)
        assertEquals(1, inbox.regularizations.size)
        assertEquals(1, inbox.expenses.size)
        assertEquals(4, team.pendingCount.value)

        val rahul = pending.first { it.employeeId == "E1002" }
        assertEquals(LeaveStatus.APPROVED, team.decide(rahul.id, true, "").getOrThrow().status)
        assertEquals(3, team.pendingCount.value)
        assertTrue(team.decide(rahul.id, false, "too late").exceptionOrNull() is AppError.Conflict)
        assertTrue(team.decide(pending.first { it.employeeId == "E1003" }.id, false, "").exceptionOrNull() is AppError.Validation)

        val today = team.today().getOrThrow()
        assertEquals(3, today.size)
    }

    @Test fun `employees cannot use manager endpoints`() = runBlocking {
        auth.login("E1002", "demo123").getOrThrow()
        assertTrue(team.requests(pendingOnly = true).isFailure)
        assertTrue(team.today().isFailure)
    }

    @Test fun `wrong password is a clear validation error`() = runBlocking {
        val e = auth.login("E1001", "wrong").exceptionOrNull()
        assertTrue(e is AppError.Validation)
        assertEquals("Incorrect employee ID or password", e!!.message)
        assertTrue(auth.login("", "").exceptionOrNull() is AppError.Validation)
        assertNull(auth.currentSession.value)
    }

    @Test fun `expired token signs the user out and clears local data`() = runBlocking {
        auth.login("E1001", "demo123").getOrThrow()
        sync.syncAll()
        assertTrue(leave.observeMine().first().isNotEmpty())

        backend.resetDemoData()             // server forgets every session
        sync.syncAll()
        eventually { auth.currentSession.value == null }
        assertTrue(leave.observeMine().first().isEmpty())
    }
}

package com.workmate.app.integration

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workmate.app.core.database.WorkMateDatabase
import com.workmate.app.core.model.ExpenseCategory
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.SyncState
import com.workmate.app.core.network.AppError
import com.workmate.app.core.network.AttendanceDto
import com.workmate.app.core.network.DecisionDto
import com.workmate.app.core.network.ReceiptDto
import com.workmate.app.core.rules.ExpenseInput
import com.workmate.app.core.rules.RegularizationInput
import com.workmate.app.data.CalendarRepository
import com.workmate.app.data.DirectoryRepository
import com.workmate.app.data.ExpenseRepository
import com.workmate.app.data.RegularizationRepository
import com.workmate.app.data.SyncOutcome
import com.workmate.app.util.TestData.TODAY
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalTime
import java.time.YearMonth
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class FeatureIntegrationTest : IntegrationTestBase() {
    @Inject lateinit var regularizations: RegularizationRepository
    @Inject lateinit var expenses: ExpenseRepository
    @Inject lateinit var directory: DirectoryRepository
    @Inject lateinit var calendar: CalendarRepository

    /** Asha's seeded day without attendance (DemoData leaves one out). */
    private fun ashaMissedDay() = runBlocking {
        val recorded = attendance.observeMonth(YearMonth.from(TODAY)).first().map { it.date }.toSet()
        generateSequence(TODAY.minusDays(1)) { it.minusDays(1) }.take(10)
            .first { it.dayOfWeek.value <= 5 && it !in recorded && it.monthValue == TODAY.monthValue }
    }

    @Test fun `attendance correction - applied offline, approved by the manager, the day is filled in`() = runBlocking {
        auth.login("E1001", "demo123").getOrThrow()
        sync.syncAll()
        val day = ashaMissedDay()
        dev.offline.value = true
        val r = regularizations.apply(RegularizationInput(day, LocalTime.of(9, 20), LocalTime.of(18, 10), "Forgot to check in")).getOrThrow()
        assertEquals(SyncState.PENDING, r.syncState)
        // A second request for the same day is refused locally
        assertTrue(regularizations.apply(RegularizationInput(day, LocalTime.of(9, 0), LocalTime.of(18, 0), "Again please")).exceptionOrNull() is AppError.Validation)

        dev.offline.value = false
        assertEquals(SyncOutcome.Success, sync.syncAll())
        assertEquals(SyncState.SYNCED, regularizations.observeMine().first().first { it.id == r.id }.syncState)

        serverDecide(serverLogin("M2001"), r.id, approve = true, path = "regularizations")
        sync.syncAll()
        assertEquals(1, notifier.decidedRegularizations.size)
        assertEquals(LeaveStatus.APPROVED, regularizations.observeMine().first().first { it.id == r.id }.status)
        val filled = attendance.observeMonth(YearMonth.from(day)).first().single { it.date == day }
        assertTrue(filled.note.startsWith("Regularized"))
    }

    @Test fun `expense with a receipt photo - synced, the manager sees the photo, approval notifies`() = runBlocking {
        auth.login("E1001", "demo123").getOrThrow()
        sync.syncAll()
        val photo = File(context.cacheDir, "receipt-test.jpg").apply { writeBytes(com.workmate.app.server.DemoData.SAMPLE_RECEIPT.let { java.util.Base64.getDecoder().decode(it) }) }
        dev.offline.value = true
        val claim = expenses.apply(ExpenseInput(ExpenseCategory.TRAVEL, 1_284_50, TODAY.minusDays(1), "Cab to client office", false), photo).getOrThrow()
        assertTrue(claim.hasReceipt)
        assertTrue("photo moved into app storage", expenses.localReceipt(claim.id)!!.exists())
        assertEquals(SyncOutcome.Offline, sync.syncAll())

        dev.offline.value = false
        assertEquals(SyncOutcome.Success, sync.syncAll())
        val manager = serverLogin("M2001")
        val receipt = backend.handle("GET", "/team/expenses/${claim.id}/receipt", emptyMap(), null, manager)
        assertEquals(200, receipt.code)
        assertEquals(com.workmate.app.server.DemoData.SAMPLE_RECEIPT, json.decodeFromString(ReceiptDto.serializer(), receipt.body).jpegBase64)

        serverDecide(manager, claim.id, approve = false, comment = "Please use the corporate cab", path = "expenses")
        sync.syncAll()
        assertEquals(LeaveStatus.REJECTED, notifier.decidedExpenses.single().status)
        assertEquals("Please use the corporate cab", notifier.decidedExpenses.single().managerComment)
    }

    @Test fun `expense rules are checked before anything is stored`() = runBlocking {
        auth.login("E1001", "demo123").getOrThrow()
        val e = expenses.apply(ExpenseInput(ExpenseCategory.FOOD, 900_00, TODAY, "Team dinner", false), null).exceptionOrNull()
        assertTrue(e is AppError.Validation && e.message.contains("receipt"))
        assertTrue(expenses.observeMine().first().isEmpty())
    }

    @Test fun `directory is cached for offline search`() = runBlocking {
        auth.login("E1001", "demo123").getOrThrow()
        sync.syncAll()
        dev.offline.value = true
        assertEquals(listOf("Fatima Sheikh", "Neha Kapoor", "Vikram Shah"), directory.search("pune").first().map { it.name })
        assertEquals("Priya Nair", directory.search("engineering manager").first().single().name)
    }

    @Test fun `team calendar shows peers' leave and works offline for a month already seen`() = runBlocking {
        auth.login("E1001", "demo123").getOrThrow()
        val month = YearMonth.from(TODAY)
        val leaves = calendar.teamLeaves(month).getOrThrow()
        assertEquals(setOf("Rahul Mehta", "Kiran Rao"), leaves.map { it.employeeName }.toSet())
        dev.offline.value = true
        assertEquals(leaves, calendar.teamLeaves(month).getOrThrow())
        assertTrue(calendar.teamLeaves(month.plusMonths(3)).isFailure)
    }

    @Test fun `expired access token is renewed transparently with the refresh token`() = runBlocking {
        auth.login("E1001", "demo123").getOrThrow()
        val firstToken = session.cachedToken()
        val firstRefresh = session.cachedRefreshToken()
        time.advanceMinutes(20)                                     // access tokens last 15 minutes
        assertEquals(SyncOutcome.Success, sync.syncAll())
        assertNotEquals(firstToken, session.cachedToken())
        assertNotEquals(firstRefresh, session.cachedRefreshToken())
        assertEquals("E1001", auth.currentSession.value?.user?.id)
    }

    @Test fun `signing out revokes the refresh token on the server`() = runBlocking {
        auth.login("E1001", "demo123").getOrThrow()
        val refresh = session.cachedRefreshToken()!!
        auth.logout()
        val r = backend.handle("POST", "/auth/refresh", emptyMap(), """{"refreshToken":"$refresh"}""", null)
        assertEquals(401, r.code)
    }

    @Test fun `manager inbox decisions for corrections and expenses`() = runBlocking {
        auth.login("M2001", "demo123").getOrThrow()
        val inbox = team.approvals(pendingOnly = true).getOrThrow()
        val correction = inbox.regularizations.single()
        assertEquals(LeaveStatus.APPROVED, team.decideRegularization(correction.id, true, "").getOrThrow().status)
        val expense = inbox.expenses.single()
        assertTrue(team.receipt(expense.id).getOrThrow().size > 100)
        assertTrue(team.decideExpense(expense.id, false, "").exceptionOrNull() is AppError.Validation)
        assertEquals(LeaveStatus.REJECTED, team.decideExpense(expense.id, false, "Over the internet limit").getOrThrow().status)
        assertEquals(2, team.pendingCount.value)
        // The approved correction is now Rahul's attendance
        val rahul = serverLogin("E1002")
        val att = json.decodeFromString(ListSerializer(AttendanceDto.serializer()),
            backend.handle("GET", "/attendance", mapOf("month" to correction.date.toString().take(7)), null, rahul).body)
        assertTrue(att.single { it.date == correction.date.toString() }.note.startsWith("Regularized"))
    }

    /**
     * Upgrading from version 1 keeps existing data and adds the new tables. The version 1 schema
     * below is exactly what Room generated for the first release.
     */
    @Test fun `database migration 1 to 2 keeps data`() {
        val name = "migration-test.db"
        context.deleteDatabase(name)
        val v1 = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `attendance` (`userId` TEXT NOT NULL, `date` TEXT NOT NULL, `checkIn` INTEGER NOT NULL, `checkOut` INTEGER, `mode` TEXT NOT NULL, `distanceMeters` INTEGER, `note` TEXT NOT NULL, `syncState` TEXT NOT NULL, PRIMARY KEY(`userId`, `date`))")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_attendance_syncState` ON `attendance` (`syncState`)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `leave_requests` (`id` TEXT NOT NULL, `employeeId` TEXT NOT NULL, `employeeName` TEXT NOT NULL, `type` TEXT NOT NULL, `fromDate` TEXT NOT NULL, `toDate` TEXT NOT NULL, `halfDay` INTEGER NOT NULL, `days` REAL NOT NULL, `reason` TEXT NOT NULL, `status` TEXT NOT NULL, `managerComment` TEXT, `appliedAt` INTEGER NOT NULL, `pendingAction` TEXT NOT NULL, `syncError` TEXT, PRIMARY KEY(`id`))")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_leave_requests_employeeId` ON `leave_requests` (`employeeId`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_leave_requests_pendingAction` ON `leave_requests` (`pendingAction`)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `leave_balances` (`userId` TEXT NOT NULL, `type` TEXT NOT NULL, `total` REAL NOT NULL, `used` REAL NOT NULL, `pending` REAL NOT NULL, PRIMARY KEY(`userId`, `type`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `announcements` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `author` TEXT NOT NULL, `publishedAt` INTEGER NOT NULL, `pinned` INTEGER NOT NULL, `read` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                    db.execSQL("INSERT INTO attendance VALUES ('E1001','2026-12-08',1765165800000,1765197000000,'OFFICE',40,'','PENDING')")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build())
        v1.writableDatabase.close()

        // Room validates every table against the entities when it opens: a wrong migration throws here
        val db = Room.databaseBuilder(context, WorkMateDatabase::class.java, name).addMigrations(WorkMateDatabase.MIGRATION_1_2).allowMainThreadQueries().build()
        runBlocking {
            val kept = db.attendanceDao().day("E1001", "2026-12-08")!!
            assertEquals("PENDING", kept.syncState)
            assertTrue(db.regularizationDao().mine("E1001").isEmpty())
            assertTrue(db.expenseDao().mine("E1001").isEmpty())
        }
        db.close()
    }
}

package com.workmate.app.server

import com.workmate.app.core.network.DecisionDto
import com.workmate.app.core.network.LoginRequest
import com.workmate.app.core.network.NewExpenseDto
import com.workmate.app.core.network.NewRegularizationDto
import com.workmate.app.util.TestTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** The server behaviour shared by the demo app and the Spring Boot server. */
class WorkMateServiceTest {
    private val time = TestTime()
    private val store = InMemoryStore(DemoData.seed(time))
    private var issued = 0
    private val service = WorkMateService(store, time, { raw, hash -> raw == hash }, { u -> IssuedToken("access-${u.id}-${++issued}", 900) })

    private fun user(id: String) = store.user(id)!!
    private fun <T> ApiResult<T>.ok(): T = (this as? ApiResult.Ok<T>)?.value ?: error("expected Ok but was $this")
    private fun ApiResult<*>.status() = when (this) { is ApiResult.Ok<*> -> status; is ApiResult.Err -> status }

    // ---------------------------------------------------------------- auth

    @Test fun `login returns an access token and a refresh token`() {
        val r = service.login(LoginRequest("e1001", DemoData.PASSWORD)).ok()
        assertEquals("E1001", r.user.id)
        assertEquals(900, r.expiresInSeconds)
        assertEquals(64, r.refreshToken.length)
        assertEquals(401, service.login(LoginRequest("E1001", "nope")).status())
        assertEquals(401, service.login(LoginRequest("X9999", DemoData.PASSWORD)).status())
    }

    @Test fun `refresh rotates the token and a replayed token ends the session`() {
        val first = service.login(LoginRequest("E1001", DemoData.PASSWORD)).ok().refreshToken
        val second = service.refresh(first).ok()
        assertNotEquals(first, second.refreshToken)
        val third = service.refresh(second.refreshToken).ok()

        // An attacker replays the first (already used) token: the whole family is revoked
        val replay = service.refresh(first) as ApiResult.Err
        assertEquals("REFRESH_REUSED", replay.code)
        assertEquals(401, service.refresh(third.refreshToken).status())
    }

    @Test fun `refresh tokens expire after 30 days`() {
        val rt = service.login(LoginRequest("E1001", DemoData.PASSWORD)).ok().refreshToken
        time.advanceMinutes(31L * 24 * 60)
        assertEquals("REFRESH_EXPIRED", (service.refresh(rt) as ApiResult.Err).code)
    }

    @Test fun `logout revokes the refresh token`() {
        val rt = service.login(LoginRequest("E1001", DemoData.PASSWORD)).ok().refreshToken
        assertEquals(204, service.logout(rt).status())
        assertEquals(401, service.refresh(rt).status())
    }

    // ---------------------------------------------------------------- attendance corrections

    private fun missedDay(): String {
        // DemoData leaves out one past working day for Asha: find it
        val worked = store.attendance("E1001").map { it.date }.toSet()
        return listOf("2026-12-08", "2026-12-07", "2026-12-04", "2026-12-03", "2026-12-02", "2026-12-01").first { it !in worked }
    }

    @Test fun `approving a correction writes the day into attendance`() {
        val day = missedDay()
        val created = service.applyRegularization(user("E1001"), NewRegularizationDto("r1", day, "09:15", "18:05", "Forgot to check in")).ok()
        assertEquals("PENDING", created.status)
        // idempotent retry
        assertEquals(200, service.applyRegularization(user("E1001"), NewRegularizationDto("r1", day, "09:15", "18:05", "Forgot to check in")).status())

        assertEquals(403, service.decideRegularization(user("E1002"), "r1", DecisionDto(true)).status())
        assertEquals("APPROVED", service.decideRegularization(user("M2001"), "r1", DecisionDto(true)).ok().status)
        assertEquals(409, service.decideRegularization(user("M2001"), "r1", DecisionDto(false, "no")).status())

        val att = store.attendance("E1001").single { it.date == day }
        assertTrue(att.note.startsWith("Regularized"))
        // 09:15 in India is 03:45 UTC: times are stored as instants in the office's time zone
        assertEquals(java.time.LocalDate.parse(day).atTime(9, 15).atZone(time.zone()).toInstant().toString(), att.checkIn)
        assertTrue(att.checkOut != null)
    }

    @Test fun `correction rules are enforced by the server`() {
        val r = service.applyRegularization(user("E1001"), NewRegularizationDto("r2", "2026-12-09", "09:00", "18:00", "Today")) as ApiResult.Err
        assertEquals(422, r.status)
        assertTrue(r.message.contains("past"))
        assertEquals(400, service.applyRegularization(user("E1001"), NewRegularizationDto("r3", "yesterday", "09:00", "18:00", "Bad date")).status())
    }

    // ---------------------------------------------------------------- expenses

    private val receipt = Base64.getEncoder().encodeToString(ByteArray(2_000) { it.toByte() })

    @Test fun `expense with receipt - visible to the employee and their manager only`() {
        val e = service.applyExpense(user("E1001"), NewExpenseDto("x1", "TRAVEL", 2_400_00, "2026-12-08", "Airport cab", receipt)).ok()
        assertTrue(e.hasReceipt)
        assertEquals(receipt, service.receipt(user("M2001"), "x1").ok().jpegBase64)
        assertEquals(receipt, service.receipt(user("E1001"), "x1").ok().jpegBase64)
        assertEquals(403, service.receipt(user("E1002"), "x1").status())
        assertEquals(403, service.receipt(user("M2002"), "x1").status())         // another team's manager
        assertEquals(1, service.teamExpenses(user("M2001"), "PENDING").ok().count { it.id == "x1" })
        assertEquals("APPROVED", service.decideExpense(user("M2001"), "x1", DecisionDto(true)).ok().status)
    }

    @Test fun `expense policy - receipt required above 500, limits, size`() {
        val noReceipt = service.applyExpense(user("E1001"), NewExpenseDto("x2", "TRAVEL", 600_00, "2026-12-08", "Cab ride", null)) as ApiResult.Err
        assertEquals(422, noReceipt.status)
        assertTrue(noReceipt.message.contains("receipt"))
        assertEquals(422, service.applyExpense(user("E1001"), NewExpenseDto("x3", "FOOD", 2_000_00, "2026-12-08", "Dinner", receipt)).status())
        val huge = "A".repeat(WorkMateService.MAX_RECEIPT_BASE64 + 4)
        assertEquals("RECEIPT_TOO_LARGE", (service.applyExpense(user("E1001"), NewExpenseDto("x4", "TRAVEL", 900_00, "2026-12-08", "Cab ride", huge)) as ApiResult.Err).code)
        assertEquals(400, service.applyExpense(user("E1001"), NewExpenseDto("x5", "TRAVEL", 900_00, "2026-12-08", "Cab ride", "%%%not base64")).status())
        assertEquals(201, service.applyExpense(user("E1001"), NewExpenseDto("x6", "FOOD", 350_00, "2026-12-08", "Team snacks", null)).status())
    }

    // ---------------------------------------------------------------- directory and calendar

    @Test fun `directory lists everyone in the company`() {
        val people = service.directory().ok()
        assertEquals(store.users().size, people.size)
        assertEquals(people.map { it.name }.sorted(), people.map { it.name })
        assertTrue(people.all { it.phone.startsWith("+91") && it.location.isNotEmpty() })
    }

    @Test fun `team calendar - employees see peers, managers see reports, never other teams`() {
        val peers = service.teamCalendar(user("E1001"), "2026-12").ok()
        assertEquals(setOf("E1002", "E1003"), peers.map { it.employeeId }.toSet())
        assertTrue(peers.none { it.employeeId == "E1001" })
        val reports = service.teamCalendar(user("M2001"), "2026-12").ok()
        assertTrue(reports.map { it.employeeId }.toSet().containsAll(setOf("E1002", "E1003")))
        assertTrue(service.teamCalendar(user("E2001"), "2026-12").ok().none { it.employeeId.startsWith("E1") })
        assertEquals(400, service.teamCalendar(user("E1001"), "December").status())
    }

    @Test fun `manager endpoints are forbidden to employees`() {
        assertEquals(403, service.teamLeaves(user("E1001"), null).status())
        assertEquals(403, service.teamRegularizations(user("E1001"), null).status())
        assertEquals(403, service.teamExpenses(user("E1001"), null).status())
        assertEquals(403, service.teamToday(user("E1001")).status())
    }

    @Test fun `demo seed has work waiting for the manager`() {
        assertEquals(2, service.teamLeaves(user("M2001"), "PENDING").ok().size)
        assertEquals(1, service.teamRegularizations(user("M2001"), "PENDING").ok().size)
        assertEquals(1, service.teamExpenses(user("M2001"), "PENDING").ok().size)
        // the seeded receipt is a real JPEG
        val bytes = Base64.getDecoder().decode(service.receipt(user("M2001"), "seed-x2").ok().jpegBase64)
        assertEquals(0xFF.toByte(), bytes[0]); assertEquals(0xD8.toByte(), bytes[1])
    }
}

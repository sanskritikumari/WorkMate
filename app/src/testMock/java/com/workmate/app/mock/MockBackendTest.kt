package com.workmate.app.mock

import com.workmate.app.core.network.AttendanceDto
import com.workmate.app.core.network.DecisionDto
import com.workmate.app.core.network.LeaveBalanceDto
import com.workmate.app.core.network.LeaveRequestDto
import com.workmate.app.core.network.LoginRequest
import com.workmate.app.core.network.LoginResponse
import com.workmate.app.core.network.NewLeaveDto
import com.workmate.app.core.network.TeamMemberDto
import com.workmate.app.util.TestData
import com.workmate.app.util.TestTime
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MockBackendTest {
    @get:Rule val tmp = TemporaryFolder()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }
    private val time = TestTime()
    private lateinit var file: File
    private lateinit var backend: MockBackend

    @Before fun setUp() {
        file = File(tmp.root, "state.json")
        backend = MockBackend(file, time, json)
    }

    private fun login(id: String): String {
        val r = backend.handle("POST", "/auth/login", emptyMap(), json.encodeToString(LoginRequest.serializer(), LoginRequest(id, MockData.PASSWORD)), null)
        assertEquals(200, r.code)
        return json.decodeFromString(LoginResponse.serializer(), r.body).token
    }

    private fun applyLeave(token: String, dto: NewLeaveDto) =
        backend.handle("POST", "/leave/requests", emptyMap(), json.encodeToString(NewLeaveDto.serializer(), dto), token)

    private fun leave(id: String = "c1", type: String = "CASUAL", from: String = "2026-12-10", to: String = from) =
        NewLeaveDto(id, type, from, to, false, "Personal work")

    @Test fun `wrong password and missing token are 401`() {
        val bad = backend.handle("POST", "/auth/login", emptyMap(), """{"employeeId":"E1001","password":"nope"}""", null)
        assertEquals(401, bad.code)
        assertTrue(bad.body.contains("Incorrect"))
        assertEquals(401, backend.handle("GET", "/me", emptyMap(), null, null).code)
        assertEquals(401, backend.handle("GET", "/me", emptyMap(), null, "forged").code)
    }

    @Test fun `login is case-insensitive on the employee id`() { login("e1001") }

    @Test fun `malformed body is 400 and unknown route is 404`() {
        val t = login("E1001")
        assertEquals(400, backend.handle("POST", "/leave/requests", emptyMap(), "{not json", t).code)
        assertEquals(404, backend.handle("GET", "/salary", emptyMap(), null, t).code)
    }

    @Test fun `seed data is relative to today and includes a pending request for the manager`() {
        val m = login("M2001")
        val r = backend.handle("GET", "/team/requests", mapOf("status" to "PENDING"), null, m)
        val pending = json.decodeFromString(ListSerializer(LeaveRequestDto.serializer()), r.body)
        assertEquals(setOf("E1002", "E1003"), pending.map { it.employeeId }.toSet())
        val att = backend.handle("GET", "/attendance", mapOf("month" to "2026-12"), null, login("E1001"))
        val days = json.decodeFromString(ListSerializer(AttendanceDto.serializer()), att.body)
        assertTrue("some December history expected", days.isNotEmpty())
        assertTrue(days.all { it.date < "2026-12-09" })
    }

    @Test fun `applying is idempotent by client id`() {
        val t = login("E1001")
        assertEquals(201, applyLeave(t, leave()).code)
        assertEquals(200, applyLeave(t, leave()).code)                 // retry after a lost response
        val mine = json.decodeFromString(ListSerializer(LeaveRequestDto.serializer()),
            backend.handle("GET", "/leave/requests", emptyMap(), null, t).body)
        assertEquals(1, mine.count { it.id == "c1" })
        // Another user can't reuse the id
        assertEquals(409, applyLeave(login("E1002"), leave()).code)
    }

    @Test fun `server enforces the same leave rules`() {
        val t = login("E1001")
        val past = applyLeave(t, leave(from = "2026-12-01"))
        assertEquals(422, past.code)
        assertTrue(past.body.contains("past"))
        val tooLong = applyLeave(t, leave(id = "c2", from = "2026-12-10", to = "2026-12-16"))
        assertEquals(422, tooLong.code)
        applyLeave(t, leave(id = "c3", from = "2026-12-10"))
        val overlap = applyLeave(t, leave(id = "c4", from = "2026-12-10"))
        assertEquals(422, overlap.code)
        assertTrue(overlap.body.contains("Overlaps"))
    }

    @Test fun `balances reflect pending and approved requests`() {
        val t = login("E1001")
        fun casual() = json.decodeFromString(ListSerializer(LeaveBalanceDto.serializer()),
            backend.handle("GET", "/leave/balances", emptyMap(), null, t).body).first { it.type == "CASUAL" }
        val before = casual()
        assertEquals(1.0, before.used, 0.0)                 // seeded approved day
        applyLeave(t, leave(from = "2026-12-10", to = "2026-12-11"))
        assertEquals(2.0, casual().pending, 0.0)
    }

    @Test fun `manager decisions - only for own team, only once, reason needed to reject`() {
        val e = login("E1001")
        applyLeave(e, leave())
        val m = login("M2001")
        val body = { approve: Boolean, c: String -> json.encodeToString(DecisionDto.serializer(), DecisionDto(approve, c)) }
        assertEquals(403, backend.handle("POST", "/team/requests/c1/decision", emptyMap(), body(true, ""), login("E1002")).code)
        assertEquals(422, backend.handle("POST", "/team/requests/c1/decision", emptyMap(), body(false, " "), m).code)
        val ok = backend.handle("POST", "/team/requests/c1/decision", emptyMap(), body(true, "OK"), m)
        assertEquals(200, ok.code)
        assertEquals("APPROVED", json.decodeFromString(LeaveRequestDto.serializer(), ok.body).status)
        val again = backend.handle("POST", "/team/requests/c1/decision", emptyMap(), body(false, "changed my mind"), m)
        assertEquals(409, again.code)
        assertEquals(404, backend.handle("POST", "/team/requests/nope/decision", emptyMap(), body(true, ""), m).code)
    }

    @Test fun `cancel - pending yes, rejected is a conflict, repeated cancel is idempotent`() {
        val e = login("E1001")
        applyLeave(e, leave("p1", from = "2026-12-10"))
        assertEquals(200, backend.handle("POST", "/leave/requests/p1/cancel", emptyMap(), null, e).code)
        assertEquals(200, backend.handle("POST", "/leave/requests/p1/cancel", emptyMap(), null, e).code)

        applyLeave(e, leave("r1", from = "2026-12-11"))
        backend.handle("POST", "/team/requests/r1/decision", emptyMap(), """{"approve":false,"comment":"Release week"}""", login("M2001"))
        val conflict = backend.handle("POST", "/leave/requests/r1/cancel", emptyMap(), null, e)
        assertEquals(409, conflict.code)
        assertTrue(conflict.body.contains("rejected"))
    }

    @Test fun `approved leave in the future can be cancelled, already started cannot`() {
        val e = login("E1001")
        applyLeave(e, leave("f1", type = "SICK", from = "2026-12-09"))           // today
        applyLeave(e, leave("f2", from = "2026-12-14"))
        val m = login("M2001")
        listOf("f1", "f2").forEach { backend.handle("POST", "/team/requests/$it/decision", emptyMap(), """{"approve":true}""", m) }
        assertEquals(409, backend.handle("POST", "/leave/requests/f1/cancel", emptyMap(), null, e).code)
        assertEquals(200, backend.handle("POST", "/leave/requests/f2/cancel", emptyMap(), null, e).code)
    }

    @Test fun `attendance upsert is idempotent and validated`() {
        val t = login("E1001")
        val d = AttendanceDto("2026-12-09", TestData.at(TestData.TODAY, 9, 10).toString(), null, "OFFICE", 30, "")
        val put = { dto: AttendanceDto, path: String -> backend.handle("PUT", "/attendance/$path", emptyMap(), json.encodeToString(AttendanceDto.serializer(), dto), t) }
        assertEquals(200, put(d, "2026-12-09").code)
        assertEquals(200, put(d.copy(checkOut = TestData.at(TestData.TODAY, 18, 0).toString()), "2026-12-09").code)
        val month = json.decodeFromString(ListSerializer(AttendanceDto.serializer()),
            backend.handle("GET", "/attendance", mapOf("month" to "2026-12"), null, t).body)
        assertEquals(1, month.count { it.date == "2026-12-09" })
        assertNotEquals(null, month.first { it.date == "2026-12-09" }.checkOut)

        assertEquals(422, put(d, "2026-12-08").code)                                         // path/body mismatch
        assertEquals(422, put(d.copy(date = "2026-12-10"), "2026-12-10").code)               // future
        assertEquals(422, put(d.copy(checkOut = TestData.at(TestData.TODAY, 8, 0).toString()), "2026-12-09").code)
        assertEquals(400, backend.handle("GET", "/attendance", mapOf("month" to "Dec"), null, t).code)
    }

    @Test fun `team today shows checked-in, on leave and absent members`() {
        val m = login("M2001")
        val e3 = login("E1003")
        // Kiran's seeded sick leave for today gets approved
        backend.handle("POST", "/team/requests/seed-l3/decision", emptyMap(), """{"approve":true}""", m)
        val team = json.decodeFromString(ListSerializer(TeamMemberDto.serializer()), backend.handle("GET", "/team/today", emptyMap(), null, m).body)
        assertEquals("IN_OFFICE", team.first { it.id == "E1002" }.status)          // seeded check-in
        assertEquals("ON_LEAVE", team.first { it.id == "E1003" }.status)
        assertEquals("NOT_CHECKED_IN", team.first { it.id == "E1001" }.status)
        assertEquals(403, backend.handle("GET", "/team/today", emptyMap(), null, e3).code)
    }

    @Test fun `state survives a restart and reset restores the seed`() {
        val t = login("E1001")
        applyLeave(t, leave("keep"))
        val restarted = MockBackend(file, time, json)
        val mine = restarted.handle("GET", "/leave/requests", emptyMap(), null, t)        // same token still valid
        assertEquals(200, mine.code)
        assertTrue(mine.body.contains("\"keep\""))
        restarted.resetDemoData()
        assertEquals(401, restarted.handle("GET", "/leave/requests", emptyMap(), null, t).code)
    }
}

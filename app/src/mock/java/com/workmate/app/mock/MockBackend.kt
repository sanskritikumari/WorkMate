package com.workmate.app.mock

import com.workmate.app.core.model.Holiday
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.LeaveType
import com.workmate.app.core.network.AnnouncementDto
import com.workmate.app.core.network.AttendanceDto
import com.workmate.app.core.network.DecisionDto
import com.workmate.app.core.network.ErrorDto
import com.workmate.app.core.network.HolidayDto
import com.workmate.app.core.network.LeaveBalanceDto
import com.workmate.app.core.network.LeaveRequestDto
import com.workmate.app.core.network.LoginRequest
import com.workmate.app.core.network.LoginResponse
import com.workmate.app.core.network.NewLeaveDto
import com.workmate.app.core.network.OfficeConfigDto
import com.workmate.app.core.network.TeamMemberDto
import com.workmate.app.core.network.UserDto
import com.workmate.app.core.network.toModel
import com.workmate.app.core.rules.LeaveInput
import com.workmate.app.core.rules.LeaveRules
import com.workmate.app.core.util.DemoControls
import com.workmate.app.core.util.TimeProvider
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.UUID
import kotlin.random.Random

@Serializable
data class MockUser(val user: UserDto, val managerId: String? = null)

@Serializable
data class MockState(
    val users: List<MockUser>,
    val tokens: MutableMap<String, String> = mutableMapOf(),
    val attendance: MutableMap<String, MutableList<AttendanceDto>> = mutableMapOf(),
    val leaves: MutableList<LeaveRequestDto> = mutableListOf(),
    val entitlements: Map<String, Double>,
    val announcements: List<AnnouncementDto>,
    val holidays: List<HolidayDto>
)

class MockResponse(val code: Int, val body: String)

/**
 * The WorkMate server, simulated inside the demo app. It enforces the same business rules as the app
 * (LeaveRules), checks the bearer token and roles, returns proper status codes (401, 403, 404, 409, 422),
 * and keeps its state in a JSON file so that data survives restarts and can be shared between the
 * employee and manager accounts on one phone.
 */
class MockBackend(
    private val stateFile: File?,
    private val time: TimeProvider,
    private val json: Json
) : DemoControls {

    @Volatile var latencyMs: Long = 0
    private lateinit var state: MockState

    init { state = load() ?: seed().also { save(it) } }

    override val available = true

    @Synchronized override fun resetDemoData() { state = seed(); save(state) }

    // ---------------------------------------------------------------- routing

    @Synchronized
    fun handle(method: String, path: String, query: Map<String, String>, body: String?, token: String?): MockResponse {
        val segments = path.trim('/').split('/').filter { it.isNotEmpty() }
        try {
            if (method == "POST" && segments == listOf("auth", "login")) return login(decode(LoginRequest.serializer(), body))

            val me = token?.let { state.tokens[it] }?.let { id -> state.users.firstOrNull { it.user.id == id } }
                ?: return error(401, "UNAUTHORIZED", "Missing or invalid token")

            return when {
                method == "GET" && segments == listOf("me") -> ok(UserDto.serializer(), me.user)
                method == "GET" && segments == listOf("config") -> ok(OfficeConfigDto.serializer(), config())
                method == "PUT" && segments.size == 2 && segments[0] == "attendance" ->
                    putAttendance(me, segments[1], decode(AttendanceDto.serializer(), body))
                method == "GET" && segments == listOf("attendance") -> attendance(me, query["month"])
                method == "GET" && segments == listOf("leave", "balances") ->
                    ok(ListSerializer(LeaveBalanceDto.serializer()), balances(me.user.id))
                method == "GET" && segments == listOf("leave", "requests") ->
                    okList(LeaveRequestDto.serializer(), state.leaves.filter { it.employeeId == me.user.id }.sortedByDescending { it.from })
                method == "POST" && segments == listOf("leave", "requests") -> applyLeave(me, decode(NewLeaveDto.serializer(), body))
                method == "POST" && segments.size == 4 && segments[0] == "leave" && segments[3] == "cancel" -> cancel(me, segments[2])
                method == "GET" && segments == listOf("team", "requests") -> teamRequests(me, query["status"])
                method == "POST" && segments.size == 4 && segments[0] == "team" && segments[3] == "decision" ->
                    decide(me, segments[2], decode(DecisionDto.serializer(), body))
                method == "GET" && segments == listOf("team", "today") -> teamToday(me)
                method == "GET" && segments == listOf("announcements") ->
                    okList(AnnouncementDto.serializer(), state.announcements.sortedByDescending { it.publishedAt })
                else -> error(404, "NOT_FOUND", "No route for $method /$path")
            }
        } catch (e: BadRequest) {
            return error(400, "BAD_REQUEST", e.message ?: "Bad request")
        }
    }

    private class BadRequest(message: String) : Exception(message)

    private fun <T> decode(serializer: KSerializer<T>, body: String?): T =
        runCatching { json.decodeFromString(serializer, body ?: "") }.getOrElse { throw BadRequest("Malformed JSON body") }

    private fun <T> ok(serializer: KSerializer<T>, value: T, code: Int = 200) = MockResponse(code, json.encodeToString(serializer, value))
    private fun <T> okList(serializer: KSerializer<T>, value: List<T>) = ok(ListSerializer(serializer), value)
    private fun error(code: Int, err: String, message: String) = MockResponse(code, json.encodeToString(ErrorDto.serializer(), ErrorDto(err, message)))

    // ---------------------------------------------------------------- endpoints

    private fun login(req: LoginRequest): MockResponse {
        val u = state.users.firstOrNull { it.user.id.equals(req.employeeId.trim(), ignoreCase = true) }
        if (u == null || req.password != MockData.PASSWORD) return error(401, "BAD_CREDENTIALS", "Incorrect employee ID or password")
        val token = "wm_" + UUID.randomUUID().toString().replace("-", "")
        state.tokens[token] = u.user.id
        save(state)
        return ok(LoginResponse.serializer(), LoginResponse(token, u.user))
    }

    private fun config() = OfficeConfigDto(
        officeName = "WorkMate HQ, Bengaluru",
        latitude = MockData.OFFICE.latitude, longitude = MockData.OFFICE.longitude, radiusMeters = MockData.RADIUS_M,
        workdayStart = "09:30", graceMinutes = 15, standardHours = 8.0, holidays = state.holidays
    )

    private fun holidays() = state.holidays.map { Holiday(LocalDate.parse(it.date), it.name) }

    private fun putAttendance(me: MockUser, date: String, dto: AttendanceDto): MockResponse {
        val day = runCatching { LocalDate.parse(date) }.getOrElse { throw BadRequest("Invalid date $date") }
        if (dto.date != date) return error(422, "DATE_MISMATCH", "Body date ${dto.date} does not match $date")
        if (day.isAfter(time.today())) return error(422, "FUTURE_DATE", "Cannot record attendance for a future date")
        val checkIn = Instant.parse(dto.checkIn)
        val checkOut = dto.checkOut?.let(Instant::parse)
        if (checkOut != null && checkOut.isBefore(checkIn)) return error(422, "CHECKOUT_BEFORE_CHECKIN", "Check-out is before check-in")
        val list = state.attendance.getOrPut(me.user.id) { mutableListOf() }
        val existing = list.indexOfFirst { it.date == date }
        // Idempotent upsert: the same body twice leaves one record
        if (existing >= 0) list[existing] = dto else list += dto
        save(state)
        return ok(AttendanceDto.serializer(), dto)
    }

    private fun attendance(me: MockUser, month: String?): MockResponse {
        val ym = runCatching { YearMonth.parse(month ?: "") }.getOrElse { throw BadRequest("month must be yyyy-MM") }
        val items = state.attendance[me.user.id].orEmpty().filter { YearMonth.from(LocalDate.parse(it.date)) == ym }.sortedBy { it.date }
        return okList(AttendanceDto.serializer(), items)
    }

    private fun balances(userId: String) = LeaveRules
        .balances(state.entitlements.mapKeys { LeaveType.valueOf(it.key) }, state.leaves.filter { it.employeeId == userId }.map { it.toModel() })
        .map { LeaveBalanceDto(it.type.name, it.total, it.used, it.pending) }

    private fun applyLeave(me: MockUser, dto: NewLeaveDto): MockResponse {
        state.leaves.firstOrNull { it.id == dto.id }?.let { existing ->
            // Idempotency: a retried POST returns what the first one created
            return if (existing.employeeId == me.user.id) ok(LeaveRequestDto.serializer(), existing)
            else error(409, "ID_TAKEN", "Request id already used")
        }
        val type = runCatching { LeaveType.valueOf(dto.type) }.getOrElse { throw BadRequest("Unknown leave type ${dto.type}") }
        val input = LeaveInput(type, LocalDate.parse(dto.from), LocalDate.parse(dto.to), dto.halfDay, dto.reason)
        val mine = state.leaves.filter { it.employeeId == me.user.id }.map { it.toModel() }
        val balance = balances(me.user.id).first { it.type == type.name }.toModel()
        val errors = LeaveRules.validate(input, time.today(), holidays(), balance, mine)
        if (errors.isNotEmpty()) return error(422, "LEAVE_RULE", errors.first().message)
        val created = LeaveRequestDto(
            id = dto.id, employeeId = me.user.id, employeeName = me.user.name, type = type.name,
            from = dto.from, to = dto.to, halfDay = dto.halfDay,
            days = LeaveRules.workingDays(input.from, input.to, input.halfDay, holidays()),
            reason = dto.reason.trim(), status = LeaveStatus.PENDING.name, appliedAt = time.now().toString()
        )
        state.leaves += created
        save(state)
        return ok(LeaveRequestDto.serializer(), created, 201)
    }

    private fun cancel(me: MockUser, id: String): MockResponse {
        val idx = state.leaves.indexOfFirst { it.id == id && it.employeeId == me.user.id }
        if (idx < 0) return error(404, "NOT_FOUND", "Leave request not found")
        val r = state.leaves[idx]
        val status = LeaveStatus.valueOf(r.status)
        val canCancel = status == LeaveStatus.PENDING ||
            (status == LeaveStatus.APPROVED && LocalDate.parse(r.from).isAfter(time.today()))
        return when {
            status == LeaveStatus.CANCELLED -> ok(LeaveRequestDto.serializer(), r)      // idempotent
            !canCancel -> error(409, "NOT_CANCELLABLE",
                if (status == LeaveStatus.REJECTED) "This request was already rejected by your manager"
                else "Leave that has already started cannot be cancelled")
            else -> {
                val updated = r.copy(status = LeaveStatus.CANCELLED.name)
                state.leaves[idx] = updated
                save(state)
                ok(LeaveRequestDto.serializer(), updated)
            }
        }
    }

    private fun teamIds(manager: MockUser) = state.users.filter { it.managerId == manager.user.id }.map { it.user.id }.toSet()

    private fun teamRequests(me: MockUser, status: String?): MockResponse {
        if (me.user.role != "MANAGER") return error(403, "FORBIDDEN", "Only managers can view team requests")
        val team = teamIds(me)
        val items = state.leaves.filter { it.employeeId in team && (status == null || it.status == status) }
            .sortedWith(compareBy<LeaveRequestDto> { it.status != "PENDING" }.thenBy { it.from })
        return okList(LeaveRequestDto.serializer(), items)
    }

    private fun decide(me: MockUser, id: String, decision: DecisionDto): MockResponse {
        if (me.user.role != "MANAGER") return error(403, "FORBIDDEN", "Only managers can approve leave")
        val idx = state.leaves.indexOfFirst { it.id == id }
        if (idx < 0) return error(404, "NOT_FOUND", "Leave request not found")
        val r = state.leaves[idx]
        if (r.employeeId !in teamIds(me)) return error(403, "FORBIDDEN", "${r.employeeName} is not in your team")
        if (r.status != LeaveStatus.PENDING.name) {
            return error(409, "ALREADY_DECIDED", "This request is already ${r.status.lowercase()}")
        }
        if (!decision.approve && decision.comment.isBlank()) return error(422, "COMMENT_REQUIRED", "Please add a reason for rejecting")
        val updated = r.copy(
            status = if (decision.approve) LeaveStatus.APPROVED.name else LeaveStatus.REJECTED.name,
            managerComment = decision.comment.trim().ifEmpty { null }
        )
        state.leaves[idx] = updated
        save(state)
        return ok(LeaveRequestDto.serializer(), updated)
    }

    private fun teamToday(me: MockUser): MockResponse {
        if (me.user.role != "MANAGER") return error(403, "FORBIDDEN", "Only managers can view the team")
        val today = time.today()
        val items = state.users.filter { it.managerId == me.user.id }.map { m ->
            val onLeave = state.leaves.any {
                it.employeeId == m.user.id && it.status == "APPROVED" &&
                    !today.isBefore(LocalDate.parse(it.from)) && !today.isAfter(LocalDate.parse(it.to))
            }
            val att = state.attendance[m.user.id].orEmpty().firstOrNull { it.date == today.toString() }
            val status = when {
                att != null -> if (att.mode == "OFFICE") "IN_OFFICE" else "REMOTE"
                onLeave -> "ON_LEAVE"
                else -> "NOT_CHECKED_IN"
            }
            TeamMemberDto(m.user.id, m.user.name, m.user.designation, status, att?.checkIn)
        }
        return okList(TeamMemberDto.serializer(), items)
    }

    // ---------------------------------------------------------------- persistence and seed data

    private fun load(): MockState? = stateFile?.takeIf { it.exists() }?.let {
        runCatching { json.decodeFromString(MockState.serializer(), it.readText()) }.getOrNull()
    }

    private fun save(s: MockState) {
        val f = stateFile ?: return
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(json.encodeToString(MockState.serializer(), s))
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    /** Deterministic demo data relative to "today": about four weeks of history, a few leave requests. */
    internal fun seed(): MockState {
        val today = time.today()
        val zone = time.zone()
        val users = listOf(
            MockUser(UserDto("E1001", "Asha Verma", "asha.verma@workmate.example", "EMPLOYEE", "Software Engineer", "Mobile Engineering", "Priya Nair"), "M2001"),
            MockUser(UserDto("E1002", "Rahul Mehta", "rahul.mehta@workmate.example", "EMPLOYEE", "QA Engineer", "Mobile Engineering", "Priya Nair"), "M2001"),
            MockUser(UserDto("E1003", "Kiran Rao", "kiran.rao@workmate.example", "EMPLOYEE", "UI Designer", "Mobile Engineering", "Priya Nair"), "M2001"),
            MockUser(UserDto("M2001", "Priya Nair", "priya.nair@workmate.example", "MANAGER", "Engineering Manager", "Mobile Engineering", null), null)
        )
        val holidays = listOf(
            "2026-01-26" to "Republic Day", "2026-08-15" to "Independence Day", "2026-10-02" to "Gandhi Jayanti",
            "2026-11-09" to "Diwali", "2026-12-25" to "Christmas", "2027-01-01" to "New Year's Day",
            "2027-01-26" to "Republic Day", "2027-03-22" to "Holi", "2027-08-16" to "Independence Day (observed)"
        ).map { HolidayDto(it.first, it.second) }
        val holidayModels = holidays.map { Holiday(LocalDate.parse(it.date), it.name) }

        fun workingDaysBack(n: Int): List<LocalDate> {
            val out = mutableListOf<LocalDate>()
            var d = today.minusDays(1)
            while (out.size < n) { if (LeaveRules.isWorkingDay(d, holidayModels)) out += d; d = d.minusDays(1) }
            return out
        }
        fun workingDayAhead(n: Int): LocalDate {
            var d = today; var c = 0
            while (true) { d = d.plusDays(1); if (LeaveRules.isWorkingDay(d, holidayModels) && ++c == n) return d }
        }

        val past = workingDaysBack(20)
        val ashaLeaveDay = past[6]
        val leaves = mutableListOf(
            LeaveRequestDto("seed-l1", "E1001", "Asha Verma", "CASUAL", ashaLeaveDay.toString(), ashaLeaveDay.toString(), false, 1.0,
                "Family function", "APPROVED", "Enjoy!", ashaLeaveDay.minusDays(5).atTime(10, 0).atZone(zone).toInstant().toString()),
            LeaveRequestDto("seed-l2", "E1002", "Rahul Mehta", "EARNED", workingDayAhead(6).toString(), workingDayAhead(7).toString(), false, 2.0,
                "Trip to hometown", "PENDING", null, today.minusDays(1).atTime(16, 20).atZone(zone).toInstant().toString()),
            LeaveRequestDto("seed-l3", "E1003", "Kiran Rao", "SICK", today.toString(), today.toString(), false, 1.0,
                "Fever, resting at home", "PENDING", null, today.atTime(8, 5).atZone(zone).toInstant().toString())
        )

        val attendance = mutableMapOf<String, MutableList<AttendanceDto>>()
        listOf("E1001", "E1002", "E1003").forEachIndexed { i, uid ->
            val rnd = Random(uid.hashCode() + today.toEpochDay().toInt())
            attendance[uid] = past.filter { !(uid == "E1001" && it == ashaLeaveDay) }.map { day ->
                val remote = rnd.nextInt(5) == 0
                val minutesIn = 9 * 60 + 5 + rnd.nextInt(45) + (if (rnd.nextInt(8) == 0) 30 else 0)   // sometimes late
                val checkIn = day.atTime(LocalTime.of(minutesIn / 60, minutesIn % 60)).atZone(zone).toInstant()
                val checkOut = checkIn.plusSeconds((8 * 3600 + rnd.nextInt(90) * 60 - 1800).toLong())
                AttendanceDto(day.toString(), checkIn.toString(), checkOut.toString(), if (remote) "REMOTE" else "OFFICE",
                    if (remote) 5000 + i * 700 else 20 + rnd.nextInt(120), if (remote) "Working from home" else "")
            }.sortedBy { it.date }.toMutableList()
        }
        // Rahul has already checked in today (for the manager's "team today" view)
        attendance["E1002"]!! += AttendanceDto(today.toString(), today.atTime(9, 12).atZone(zone).toInstant().toString(), null, "OFFICE", 45, "")

        val announcements = listOf(
            AnnouncementDto("a1", "Year-end townhall on Friday", "Join the leadership team in the main auditorium at 4 PM, or on the live stream. Questions can be submitted in advance on the intranet.",
                "Internal Communications", time.now().minusSeconds(3600 * 5).toString(), pinned = true),
            AnnouncementDto("a2", "Security awareness training due", "Please finish the annual information security module before the end of the month. It takes about 25 minutes.",
                "Information Security", time.now().minusSeconds(3600 * 30).toString()),
            AnnouncementDto("a3", "New cafeteria menu", "The cafeteria now serves millet-based breakfast options and a salad bar at lunch.",
                "Facilities", time.now().minusSeconds(3600 * 72).toString())
        )

        return MockState(
            users = users, attendance = attendance, leaves = leaves,
            entitlements = mapOf("CASUAL" to 12.0, "SICK" to 10.0, "EARNED" to 18.0),
            announcements = announcements, holidays = holidays
        )
    }
}

package com.workmate.app.server

import com.workmate.app.core.model.ExpenseCategory
import com.workmate.app.core.model.Holiday
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.LeaveType
import com.workmate.app.core.network.AttendanceDto
import com.workmate.app.core.network.DecisionDto
import com.workmate.app.core.network.ExpenseDto
import com.workmate.app.core.network.LeaveBalanceDto
import com.workmate.app.core.network.LeaveRequestDto
import com.workmate.app.core.network.LoginRequest
import com.workmate.app.core.network.LoginResponse
import com.workmate.app.core.network.NewExpenseDto
import com.workmate.app.core.network.NewLeaveDto
import com.workmate.app.core.network.NewRegularizationDto
import com.workmate.app.core.network.PersonDto
import com.workmate.app.core.network.ReceiptDto
import com.workmate.app.core.network.RegularizationDto
import com.workmate.app.core.network.TeamLeaveDto
import com.workmate.app.core.network.TeamMemberDto
import com.workmate.app.core.network.TokenResponse
import com.workmate.app.core.network.UserDto
import com.workmate.app.core.network.toModel
import com.workmate.app.core.rules.ExpenseInput
import com.workmate.app.core.rules.ExpenseRules
import com.workmate.app.core.rules.LeaveInput
import com.workmate.app.core.rules.LeaveRules
import com.workmate.app.core.rules.RegularizationInput
import com.workmate.app.core.rules.RegularizationRules
import com.workmate.app.core.util.TimeProvider
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeParseException
import java.util.UUID

/**
 * The WorkMate server's behaviour, independent of HTTP framework and database:
 * authentication with rotating refresh tokens, role checks, idempotent creates, decide-once
 * approvals (409), and every business rule from the shared rules package (422).
 * Used by the in-app demo server and by the Spring Boot server.
 */
class WorkMateService(
    private val store: WorkMateStore,
    private val time: TimeProvider,
    private val passwords: PasswordVerifier,
    private val tokens: AccessTokenIssuer
) {
    companion object {
        const val REFRESH_DAYS = 30L
        const val MAX_RECEIPT_BASE64 = 400_000
    }

    private val random = SecureRandom()

    /** Millisecond precision: what every database stores, so a retried request returns identical data. */
    private fun now(): Instant = time.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS)

    // ------------------------------------------------------------------ auth

    fun login(req: LoginRequest): ApiResult<LoginResponse> {
        val u = store.user(req.employeeId.trim().uppercase())
        if (u == null || !passwords.matches(req.password, u.passwordHash)) return err(401, "BAD_CREDENTIALS", "Incorrect employee ID or password")
        val access = tokens.issue(u)
        val refresh = newRefresh(u.id, UUID.randomUUID().toString())
        return ok(LoginResponse(access.token, u.user, refresh.token, access.expiresInSeconds))
    }

    fun refresh(refreshToken: String): ApiResult<TokenResponse> {
        val stored = store.refreshToken(refreshToken) ?: return err(401, "INVALID_REFRESH", "Please sign in again")
        if (stored.used) {
            // Someone replayed an old token: assume it was stolen and end every session in this family
            store.revokeRefreshFamily(stored.family)
            return err(401, "REFRESH_REUSED", "Please sign in again")
        }
        if (Instant.parse(stored.expiresAt).isBefore(time.now())) return err(401, "REFRESH_EXPIRED", "Please sign in again")
        val user = store.user(stored.userId) ?: return err(401, "INVALID_REFRESH", "Please sign in again")
        store.putRefreshToken(stored.copy(used = true))
        val next = newRefresh(user.id, stored.family)
        val access = tokens.issue(user)
        return ok(TokenResponse(access.token, next.token, access.expiresInSeconds))
    }

    fun logout(refreshToken: String): ApiResult<Unit> {
        store.refreshToken(refreshToken)?.let { store.revokeRefreshFamily(it.family) }
        return ok(Unit, 204)
    }

    private fun newRefresh(userId: String, family: String): StoredRefresh {
        val bytes = ByteArray(32).also(random::nextBytes)
        val token = bytes.joinToString("") { "%02x".format(it) }
        return StoredRefresh(token, userId, family, time.now().plusSeconds(REFRESH_DAYS * 86_400).toString()).also(store::putRefreshToken)
    }

    // ------------------------------------------------------------------ profile, config, news

    fun me(me: StoredUser) = ok(me.user)
    fun config() = ok(store.office().copy(holidays = store.holidays()))
    fun announcements() = ok(store.announcements().sortedByDescending { it.publishedAt })

    fun directory(): ApiResult<List<PersonDto>> = ok(
        store.users().map { s ->
            val u = s.user
            PersonDto(u.id, u.name, u.designation, u.department, u.email, u.phone, u.location, u.managerName)
        }.sortedBy { it.name }
    )

    private fun holidays() = store.holidays().map { Holiday(LocalDate.parse(it.date), it.name) }
    private fun teamOf(manager: StoredUser) = store.users().filter { it.managerId == manager.id }.map { it.id }.toSet()
    private fun forbiddenUnlessManager(me: StoredUser) = if (!me.isManager) err(403, "FORBIDDEN", "Only managers can do this") else null

    // ------------------------------------------------------------------ attendance

    fun putAttendance(me: StoredUser, date: String, dto: AttendanceDto): ApiResult<AttendanceDto> {
        val day = parseDate(date) ?: return err(400, "BAD_REQUEST", "Invalid date $date")
        if (dto.date != date) return err(422, "DATE_MISMATCH", "Body date ${dto.date} does not match $date")
        if (day.isAfter(time.today())) return err(422, "FUTURE_DATE", "Cannot record attendance for a future date")
        val checkIn = parseInstant(dto.checkIn) ?: return err(400, "BAD_REQUEST", "Invalid check-in time")
        val checkOut = dto.checkOut?.let { parseInstant(it) ?: return err(400, "BAD_REQUEST", "Invalid check-out time") }
        if (checkOut != null && checkOut.isBefore(checkIn)) return err(422, "CHECKOUT_BEFORE_CHECKIN", "Check-out is before check-in")
        store.putAttendance(me.id, dto)     // idempotent upsert of the day
        return ok(dto)
    }

    fun attendance(me: StoredUser, month: String?): ApiResult<List<AttendanceDto>> {
        val ym = runCatching { YearMonth.parse(month ?: "") }.getOrNull() ?: return err(400, "BAD_REQUEST", "month must be yyyy-MM")
        return ok(store.attendance(me.id).filter { YearMonth.from(LocalDate.parse(it.date)) == ym }.sortedBy { it.date })
    }

    // ------------------------------------------------------------------ leave

    private fun balances(userId: String) = LeaveRules
        .balances(store.entitlements().mapKeys { LeaveType.valueOf(it.key) }, store.leavesOf(setOf(userId)).map { it.toModel() })
        .map { LeaveBalanceDto(it.type.name, it.total, it.used, it.pending) }

    fun leaveBalances(me: StoredUser) = ok(balances(me.id))
    fun myLeaves(me: StoredUser) = ok(store.leavesOf(setOf(me.id)).sortedByDescending { it.from })

    fun applyLeave(me: StoredUser, dto: NewLeaveDto): ApiResult<LeaveRequestDto> {
        store.leave(dto.id)?.let { existing ->
            return if (existing.employeeId == me.id) ok(existing) else err(409, "ID_TAKEN", "Request id already used")
        }
        val type = runCatching { LeaveType.valueOf(dto.type) }.getOrNull() ?: return err(400, "BAD_REQUEST", "Unknown leave type ${dto.type}")
        val from = parseDate(dto.from) ?: return err(400, "BAD_REQUEST", "Invalid date")
        val to = parseDate(dto.to) ?: return err(400, "BAD_REQUEST", "Invalid date")
        val input = LeaveInput(type, from, to, dto.halfDay, dto.reason)
        val balance = balances(me.id).first { it.type == type.name }.toModel()
        LeaveRules.validate(input, time.today(), holidays(), balance, store.leavesOf(setOf(me.id)).map { it.toModel() })
            .firstOrNull()?.let { return err(422, "LEAVE_RULE", it.message) }
        val created = LeaveRequestDto(
            id = dto.id, employeeId = me.id, employeeName = me.user.name, type = type.name, from = dto.from, to = dto.to,
            halfDay = dto.halfDay, days = LeaveRules.workingDays(from, to, dto.halfDay, holidays()),
            reason = dto.reason.trim(), status = LeaveStatus.PENDING.name, appliedAt = now().toString()
        )
        store.putLeave(created)
        return ok(created, 201)
    }

    fun cancelLeave(me: StoredUser, id: String): ApiResult<LeaveRequestDto> {
        val r = store.leave(id)?.takeIf { it.employeeId == me.id } ?: return err(404, "NOT_FOUND", "Leave request not found")
        val status = LeaveStatus.valueOf(r.status)
        if (status == LeaveStatus.CANCELLED) return ok(r)                                    // idempotent
        val cancellable = status == LeaveStatus.PENDING || (status == LeaveStatus.APPROVED && LocalDate.parse(r.from).isAfter(time.today()))
        if (!cancellable) {
            return err(409, "NOT_CANCELLABLE",
                if (status == LeaveStatus.REJECTED) "This request was already rejected by your manager" else "Leave that has already started cannot be cancelled")
        }
        return ok(r.copy(status = LeaveStatus.CANCELLED.name).also(store::putLeave))
    }

    fun teamLeaves(me: StoredUser, status: String?): ApiResult<List<LeaveRequestDto>> {
        forbiddenUnlessManager(me)?.let { return it }
        return ok(store.leavesOf(teamOf(me)).filter { status == null || it.status == status }
            .sortedWith(compareBy<LeaveRequestDto> { it.status != "PENDING" }.thenBy { it.from }))
    }

    fun decideLeave(me: StoredUser, id: String, d: DecisionDto): ApiResult<LeaveRequestDto> =
        decide(me, store.leave(id), { it.employeeId }, { it.employeeName }, { it.status }, d) { r, s, c ->
            r.copy(status = s, managerComment = c).also(store::putLeave)
        }

    fun teamToday(me: StoredUser): ApiResult<List<TeamMemberDto>> {
        forbiddenUnlessManager(me)?.let { return it }
        val today = time.today()
        val team = store.users().filter { it.managerId == me.id }
        val leaves = store.leavesOf(team.map { it.id }.toSet())
        return ok(team.map { m ->
            val onLeave = leaves.any { it.employeeId == m.id && it.status == "APPROVED" && !today.isBefore(LocalDate.parse(it.from)) && !today.isAfter(LocalDate.parse(it.to)) }
            val att = store.attendance(m.id).firstOrNull { it.date == today.toString() }
            val status = when {
                att != null -> if (att.mode == "OFFICE") "IN_OFFICE" else "REMOTE"
                onLeave -> "ON_LEAVE"
                else -> "NOT_CHECKED_IN"
            }
            TeamMemberDto(m.id, m.user.name, m.user.designation, status, att?.checkIn)
        })
    }

    /** Teammates' approved and pending leave in a month: a manager sees reports, an employee sees peers. */
    fun teamCalendar(me: StoredUser, month: String?): ApiResult<List<TeamLeaveDto>> {
        val ym = runCatching { YearMonth.parse(month ?: "") }.getOrNull() ?: return err(400, "BAD_REQUEST", "month must be yyyy-MM")
        val people = if (me.isManager) teamOf(me) else store.users().filter { it.managerId != null && it.managerId == me.managerId && it.id != me.id }.map { it.id }.toSet()
        val start = ym.atDay(1); val end = ym.atEndOfMonth()
        return ok(store.leavesOf(people)
            .filter { (it.status == "APPROVED" || it.status == "PENDING") && LeaveRules.overlaps(LocalDate.parse(it.from), LocalDate.parse(it.to), start, end) }
            .sortedBy { it.from }
            .map { TeamLeaveDto(it.employeeId, it.employeeName, it.from, it.to, it.halfDay, it.status) })
    }

    // ------------------------------------------------------------------ attendance regularization

    fun myRegularizations(me: StoredUser) = ok(store.regularizationsOf(setOf(me.id)).sortedByDescending { it.date })

    fun applyRegularization(me: StoredUser, dto: NewRegularizationDto): ApiResult<RegularizationDto> {
        store.regularization(dto.id)?.let { return if (it.employeeId == me.id) ok(it) else err(409, "ID_TAKEN", "Request id already used") }
        val date = parseDate(dto.date) ?: return err(400, "BAD_REQUEST", "Invalid date")
        val inT = parseTime(dto.checkIn) ?: return err(400, "BAD_REQUEST", "Invalid check-in time")
        val outT = parseTime(dto.checkOut) ?: return err(400, "BAD_REQUEST", "Invalid check-out time")
        val recorded = store.attendance(me.id).firstOrNull { it.date == dto.date }?.toModel()
        RegularizationRules.validate(
            RegularizationInput(date, inT, outT, dto.reason), time.today(), holidays(), recorded,
            store.leavesOf(setOf(me.id)).map { it.toModel() }, store.regularizationsOf(setOf(me.id)).map { it.toModel() }, time.zone()
        ).firstOrNull()?.let { return err(422, "REGULARIZATION_RULE", it.message) }
        val created = RegularizationDto(dto.id, me.id, me.user.name, dto.date, dto.checkIn, dto.checkOut, dto.reason.trim(),
            LeaveStatus.PENDING.name, null, now().toString())
        store.putRegularization(created)
        return ok(created, 201)
    }

    fun teamRegularizations(me: StoredUser, status: String?): ApiResult<List<RegularizationDto>> {
        forbiddenUnlessManager(me)?.let { return it }
        return ok(store.regularizationsOf(teamOf(me)).filter { status == null || it.status == status }.sortedBy { it.date })
    }

    /** Approving a correction writes the corrected day into the employee's attendance. */
    fun decideRegularization(me: StoredUser, id: String, d: DecisionDto): ApiResult<RegularizationDto> =
        decide(me, store.regularization(id), { it.employeeId }, { it.employeeName }, { it.status }, d) { r, s, c ->
            if (s == LeaveStatus.APPROVED.name) {
                val day = LocalDate.parse(r.date)
                val zone = time.zone()
                store.putAttendance(r.employeeId, AttendanceDto(
                    r.date, day.atTime(LocalTime.parse(r.checkIn)).atZone(zone).toInstant().toString(),
                    day.atTime(LocalTime.parse(r.checkOut)).atZone(zone).toInstant().toString(), "OFFICE", null, "Regularized: ${r.reason}"
                ))
            }
            r.copy(status = s, managerComment = c).also(store::putRegularization)
        }

    // ------------------------------------------------------------------ expenses

    fun myExpenses(me: StoredUser) = ok(store.expensesOf(setOf(me.id)).sortedByDescending { it.date })

    fun applyExpense(me: StoredUser, dto: NewExpenseDto): ApiResult<ExpenseDto> {
        store.expense(dto.id)?.let { return if (it.employeeId == me.id) ok(it) else err(409, "ID_TAKEN", "Request id already used") }
        val category = runCatching { ExpenseCategory.valueOf(dto.category) }.getOrNull() ?: return err(400, "BAD_REQUEST", "Unknown category")
        val date = parseDate(dto.date) ?: return err(400, "BAD_REQUEST", "Invalid date")
        val receipt = dto.receiptJpegBase64?.takeIf { it.isNotBlank() }
        if (receipt != null && receipt.length > MAX_RECEIPT_BASE64) return err(422, "RECEIPT_TOO_LARGE", "The receipt image is too large")
        if (receipt != null && runCatching { java.util.Base64.getDecoder().decode(receipt) }.isFailure) return err(400, "BAD_REQUEST", "Receipt is not valid base64")
        ExpenseRules.validate(ExpenseInput(category, dto.amountPaise, date, dto.description, receipt != null), time.today())
            .firstOrNull()?.let { return err(422, "EXPENSE_RULE", it.message) }
        val created = ExpenseDto(dto.id, me.id, me.user.name, category.name, dto.amountPaise, dto.date, dto.description.trim(),
            receipt != null, LeaveStatus.PENDING.name, null, now().toString())
        store.putExpense(created)
        receipt?.let { store.putReceipt(dto.id, it) }        // after the claim: the receipt row references it
        return ok(created, 201)
    }

    fun teamExpenses(me: StoredUser, status: String?): ApiResult<List<ExpenseDto>> {
        forbiddenUnlessManager(me)?.let { return it }
        return ok(store.expensesOf(teamOf(me)).filter { status == null || it.status == status }.sortedBy { it.appliedAt })
    }

    fun decideExpense(me: StoredUser, id: String, d: DecisionDto): ApiResult<ExpenseDto> =
        decide(me, store.expense(id), { it.employeeId }, { it.employeeName }, { it.status }, d) { r, s, c ->
            r.copy(status = s, managerComment = c).also(store::putExpense)
        }

    /** The employee and their manager may see a receipt; nobody else. */
    fun receipt(me: StoredUser, expenseId: String): ApiResult<ReceiptDto> {
        val e = store.expense(expenseId) ?: return err(404, "NOT_FOUND", "Expense not found")
        val owner = store.user(e.employeeId)
        if (e.employeeId != me.id && owner?.managerId != me.id) return err(403, "FORBIDDEN", "Not your team's expense")
        return store.receipt(expenseId)?.let { ok(ReceiptDto(it)) } ?: err(404, "NO_RECEIPT", "No receipt was attached")
    }

    // ------------------------------------------------------------------ shared approval logic

    private fun <T> decide(
        me: StoredUser,
        item: T?,
        employeeId: (T) -> String,
        employeeName: (T) -> String,
        status: (T) -> String,
        d: DecisionDto,
        apply: (T, String, String?) -> T
    ): ApiResult<T> {
        forbiddenUnlessManager(me)?.let { return it }
        item ?: return err(404, "NOT_FOUND", "Request not found")
        if (store.user(employeeId(item))?.managerId != me.id) return err(403, "FORBIDDEN", "${employeeName(item)} is not in your team")
        if (status(item) != LeaveStatus.PENDING.name) return err(409, "ALREADY_DECIDED", "This request is already ${status(item).lowercase()}")
        if (!d.approve && d.comment.isBlank()) return err(422, "COMMENT_REQUIRED", "Please add a reason for rejecting")
        return ok(apply(item, if (d.approve) LeaveStatus.APPROVED.name else LeaveStatus.REJECTED.name, d.comment.trim().ifEmpty { null }))
    }

    private fun parseDate(s: String) = try { LocalDate.parse(s) } catch (e: DateTimeParseException) { null }
    private fun parseTime(s: String) = try { LocalTime.parse(s) } catch (e: DateTimeParseException) { null }
    private fun parseInstant(s: String) = try { Instant.parse(s) } catch (e: DateTimeParseException) { null }
}

/** Convenience used by adapters. */
fun UserDto.isManager() = role == "MANAGER"

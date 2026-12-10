package com.workmate.server.persistence

import com.workmate.app.core.network.AnnouncementDto
import com.workmate.app.core.network.AttendanceDto
import com.workmate.app.core.network.ExpenseDto
import com.workmate.app.core.network.HolidayDto
import com.workmate.app.core.network.LeaveRequestDto
import com.workmate.app.core.network.OfficeConfigDto
import com.workmate.app.core.network.RegularizationDto
import com.workmate.app.core.network.UserDto
import com.workmate.app.server.StoredRefresh
import com.workmate.app.server.StoredUser
import com.workmate.app.server.WorkMateStore
import com.workmate.server.config.WorkMateProperties
import org.springframework.stereotype.Component
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** The shared server core's storage port, backed by PostgreSQL through Spring Data JPA. */
@Component
class JpaStore(
    private val props: WorkMateProperties,
    private val users: UserRepository,
    private val holidays: HolidayRepository,
    private val announcements: AnnouncementRepository,
    private val attendance: AttendanceRepository,
    private val leaves: LeaveRequestRepository,
    private val regularizations: RegularizationRepository,
    private val expenses: ExpenseRepository,
    private val receipts: ReceiptRepository,
    private val refreshTokens: RefreshTokenRepository
) : WorkMateStore {

    private fun UserEntity.toStored() = StoredUser(
        UserDto(id, name, email, role, designation, department, managerName, phone, location), managerId, passwordHash
    )

    override fun users() = users.findAll().map { it.toStored() }
    override fun user(id: String) = users.findById(id.uppercase()).orElse(null)?.toStored()

    fun putUser(u: StoredUser) {
        val d = u.user
        users.save(UserEntity(d.id, d.name, d.email, d.role, d.designation, d.department, u.managerId, d.managerName, d.phone, d.location, u.passwordHash))
    }

    override fun office() = props.office.let { o ->
        OfficeConfigDto(o.name, o.latitude, o.longitude, o.radiusMeters, o.workdayStart, o.graceMinutes, o.standardHours, emptyList())
    }
    override fun holidays() = holidays.findAll().sortedBy { it.day }.map { HolidayDto(it.day.toString(), it.name) }
    fun putHoliday(h: HolidayDto) { holidays.save(HolidayEntity(LocalDate.parse(h.date), h.name)) }
    override fun entitlements() = props.entitlements
    override fun announcements() = announcements.findAll().map { AnnouncementDto(it.id, it.title, it.body, it.author, it.publishedAt.toString(), it.pinned) }
    fun putAnnouncement(a: AnnouncementDto) { announcements.save(AnnouncementEntity(a.id, a.title, a.body, a.author, Instant.parse(a.publishedAt), a.pinned)) }

    // ---- attendance

    private fun AttendanceEntity.toDto() = AttendanceDto(day.toString(), checkIn.toString(), checkOut?.toString(), mode, distanceMeters, note)
    override fun attendance(userId: String) = attendance.findByUserId(userId).map { it.toDto() }
    override fun putAttendance(userId: String, record: AttendanceDto) {
        val day = LocalDate.parse(record.date)
        val e = attendance.findByUserIdAndDay(userId, day) ?: AttendanceEntity(userId = userId, day = day)
        e.checkIn = Instant.parse(record.checkIn)
        e.checkOut = record.checkOut?.let(Instant::parse)
        e.mode = record.mode
        e.distanceMeters = record.distanceMeters
        e.note = record.note
        attendance.save(e)
    }

    // ---- leave

    private fun LeaveRequestEntity.toDto() = LeaveRequestDto(id, employeeId, employeeName, type, fromDate.toString(), toDate.toString(),
        halfDay, days, reason, status, managerComment, appliedAt.toString())
    override fun leavesOf(employeeIds: Set<String>) = if (employeeIds.isEmpty()) emptyList() else leaves.findByEmployeeIdIn(employeeIds).map { it.toDto() }
    override fun leave(id: String) = leaves.findById(id).orElse(null)?.toDto()
    override fun putLeave(request: LeaveRequestDto) {
        val e = leaves.findById(request.id).orElse(null) ?: LeaveRequestEntity(id = request.id)
        e.employeeId = request.employeeId; e.employeeName = request.employeeName; e.type = request.type
        e.fromDate = LocalDate.parse(request.from); e.toDate = LocalDate.parse(request.to); e.halfDay = request.halfDay
        e.days = request.days; e.reason = request.reason; e.status = request.status; e.managerComment = request.managerComment
        e.appliedAt = Instant.parse(request.appliedAt)
        leaves.save(e)
    }

    // ---- attendance corrections

    private fun RegularizationEntity.toDto() = RegularizationDto(id, employeeId, employeeName, day.toString(), "%02d:%02d".format(checkIn.hour, checkIn.minute),
        "%02d:%02d".format(checkOut.hour, checkOut.minute), reason, status, managerComment, appliedAt.toString())
    override fun regularizationsOf(employeeIds: Set<String>) =
        if (employeeIds.isEmpty()) emptyList() else regularizations.findByEmployeeIdIn(employeeIds).map { it.toDto() }
    override fun regularization(id: String) = regularizations.findById(id).orElse(null)?.toDto()
    override fun putRegularization(request: RegularizationDto) {
        val e = regularizations.findById(request.id).orElse(null) ?: RegularizationEntity(id = request.id)
        e.employeeId = request.employeeId; e.employeeName = request.employeeName; e.day = LocalDate.parse(request.date)
        e.checkIn = LocalTime.parse(request.checkIn); e.checkOut = LocalTime.parse(request.checkOut); e.reason = request.reason
        e.status = request.status; e.managerComment = request.managerComment; e.appliedAt = Instant.parse(request.appliedAt)
        regularizations.save(e)
    }

    // ---- expenses

    private fun ExpenseEntity.toDto() = ExpenseDto(id, employeeId, employeeName, category, amountPaise, day.toString(), description, hasReceipt,
        status, managerComment, appliedAt.toString())
    override fun expensesOf(employeeIds: Set<String>) = if (employeeIds.isEmpty()) emptyList() else expenses.findByEmployeeIdIn(employeeIds).map { it.toDto() }
    override fun expense(id: String) = expenses.findById(id).orElse(null)?.toDto()
    override fun putExpense(claim: ExpenseDto) {
        val e = expenses.findById(claim.id).orElse(null) ?: ExpenseEntity(id = claim.id)
        e.employeeId = claim.employeeId; e.employeeName = claim.employeeName; e.category = claim.category; e.amountPaise = claim.amountPaise
        e.day = LocalDate.parse(claim.date); e.description = claim.description; e.hasReceipt = claim.hasReceipt; e.status = claim.status
        e.managerComment = claim.managerComment; e.appliedAt = Instant.parse(claim.appliedAt)
        expenses.saveAndFlush(e)          // flushed now so the receipt row can reference it
    }
    override fun receipt(expenseId: String) = receipts.findById(expenseId).orElse(null)?.jpegBase64
    override fun putReceipt(expenseId: String, jpegBase64: String) { receipts.save(ReceiptEntity(expenseId, jpegBase64)) }

    // ---- refresh tokens

    override fun refreshToken(token: String) = refreshTokens.findById(token).orElse(null)?.let {
        StoredRefresh(it.token, it.userId, it.family, it.expiresAt.toString(), it.used)
    }
    override fun putRefreshToken(token: StoredRefresh) {
        refreshTokens.save(RefreshTokenEntity(token.token, token.userId, token.family, Instant.parse(token.expiresAt), token.used))
    }
    override fun revokeRefreshFamily(family: String) = refreshTokens.deleteByFamily(family)
}

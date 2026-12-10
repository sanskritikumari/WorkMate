package com.workmate.app.core.network

import com.workmate.app.core.model.Announcement
import com.workmate.app.core.model.ExpenseCategory
import com.workmate.app.core.model.ExpenseClaim
import com.workmate.app.core.model.Person
import com.workmate.app.core.model.RegularizationRequest
import com.workmate.app.core.model.TeamLeave
import com.workmate.app.core.model.AttendanceRecord
import com.workmate.app.core.model.Holiday
import com.workmate.app.core.model.LeaveBalance
import com.workmate.app.core.model.LeaveRequest
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.LeaveType
import com.workmate.app.core.model.OfficeConfig
import com.workmate.app.core.model.PresenceStatus
import com.workmate.app.core.model.Role
import com.workmate.app.core.model.SyncState
import com.workmate.app.core.model.TeamMemberToday
import com.workmate.app.core.model.User
import com.workmate.app.core.model.WorkMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

fun UserDto.toModel() = User(id, name, email, Role.valueOf(role), designation, department, managerName)
fun User.toDto() = UserDto(id, name, email, role.name, designation, department, managerName)

fun OfficeConfigDto.toModel() = OfficeConfig(
    officeName, latitude, longitude, radiusMeters, LocalTime.parse(workdayStart), graceMinutes, standardHours,
    holidays.map { Holiday(LocalDate.parse(it.date), it.name) }
)

fun AttendanceDto.toModel() = AttendanceRecord(
    LocalDate.parse(date), Instant.parse(checkIn), checkOut?.let(Instant::parse), WorkMode.valueOf(mode),
    distanceMeters, note, SyncState.SYNCED
)

fun AttendanceRecord.toDto() = AttendanceDto(date.toString(), checkIn.toString(), checkOut?.toString(), mode.name, distanceMeters, note)

fun LeaveBalanceDto.toModel() = LeaveBalance(LeaveType.valueOf(type), total, used, pending)

fun LeaveRequestDto.toModel() = LeaveRequest(
    id, employeeId, employeeName, LeaveType.valueOf(type), LocalDate.parse(from), LocalDate.parse(to), halfDay, days,
    reason, LeaveStatus.valueOf(status), managerComment, Instant.parse(appliedAt), SyncState.SYNCED
)

fun LeaveRequest.toDto() = LeaveRequestDto(
    id, employeeId, employeeName, type.name, from.toString(), to.toString(), halfDay, days, reason, status.name,
    managerComment, appliedAt.toString()
)

fun AnnouncementDto.toModel() = Announcement(id, title, body, author, Instant.parse(publishedAt), pinned)

fun TeamMemberDto.toModel() = TeamMemberToday(id, name, designation, PresenceStatus.valueOf(status), checkIn?.let(Instant::parse))

private val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

fun RegularizationDto.toModel() = RegularizationRequest(
    id, employeeId, employeeName, LocalDate.parse(date), LocalTime.parse(checkIn), LocalTime.parse(checkOut), reason,
    LeaveStatus.valueOf(status), managerComment, Instant.parse(appliedAt), SyncState.SYNCED
)

fun RegularizationRequest.toDto() = RegularizationDto(
    id, employeeId, employeeName, date.toString(), checkIn.format(HHMM), checkOut.format(HHMM), reason, status.name,
    managerComment, appliedAt.toString()
)

fun ExpenseDto.toModel() = ExpenseClaim(
    id, employeeId, employeeName, ExpenseCategory.valueOf(category), amountPaise, LocalDate.parse(date), description, hasReceipt,
    LeaveStatus.valueOf(status), managerComment, Instant.parse(appliedAt), SyncState.SYNCED
)

fun ExpenseClaim.toDto() = ExpenseDto(
    id, employeeId, employeeName, category.name, amountPaise, date.toString(), description, hasReceipt, status.name,
    managerComment, appliedAt.toString()
)

fun PersonDto.toModel() = Person(id, name, designation, department, email, phone, location, managerName)
fun Person.toDto() = PersonDto(id, name, designation, department, email, phone, location, managerName)

fun TeamLeaveDto.toModel() = TeamLeave(employeeId, employeeName, LocalDate.parse(from), LocalDate.parse(to), halfDay, LeaveStatus.valueOf(status))
fun TeamLeave.toDto() = TeamLeaveDto(employeeId, employeeName, from.toString(), to.toString(), halfDay, status.name)

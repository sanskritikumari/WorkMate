package com.workmate.app.core.network

import com.workmate.app.core.model.Announcement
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

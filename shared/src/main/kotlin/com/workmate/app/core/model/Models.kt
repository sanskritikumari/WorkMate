package com.workmate.app.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

enum class Role { EMPLOYEE, MANAGER }

data class User(
    val id: String,
    val name: String,
    val email: String,
    val role: Role,
    val designation: String,
    val department: String,
    val managerName: String?
) {
    val isManager get() = role == Role.MANAGER
    val firstName get() = name.substringBefore(' ')
}

data class Holiday(val date: LocalDate, val name: String)

/** Company settings delivered by the server: where the office is and how the workday is defined. */
data class OfficeConfig(
    val officeName: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Double,
    val workdayStart: LocalTime,
    val graceMinutes: Long,
    val standardHours: Double,
    val holidays: List<Holiday>
)

data class GeoPoint(val latitude: Double, val longitude: Double)

enum class WorkMode(val label: String) { OFFICE("Office"), REMOTE("Remote") }

/** Where a local change stands with respect to the server. */
enum class SyncState { SYNCED, PENDING, FAILED }

data class AttendanceRecord(
    val date: LocalDate,
    val checkIn: Instant,
    val checkOut: Instant?,
    val mode: WorkMode,
    val distanceMeters: Int?,
    val note: String,
    val syncState: SyncState
)

enum class LeaveType(val label: String) { CASUAL("Casual"), SICK("Sick"), EARNED("Earned") }

enum class LeaveStatus(val label: String) {
    PENDING("Pending"), APPROVED("Approved"), REJECTED("Rejected"), CANCELLED("Cancelled");
    val isFinal get() = this != PENDING
}

data class LeaveBalance(val type: LeaveType, val total: Double, val used: Double, val pending: Double) {
    val available get() = total - used - pending
}

data class LeaveRequest(
    val id: String,                 // client-generated UUID: the same id locally and on the server (idempotent sync)
    val employeeId: String,
    val employeeName: String,
    val type: LeaveType,
    val from: LocalDate,
    val to: LocalDate,
    val halfDay: Boolean,
    val days: Double,
    val reason: String,
    val status: LeaveStatus,
    val managerComment: String?,
    val appliedAt: Instant,
    val syncState: SyncState = SyncState.SYNCED,
    val cancelRequested: Boolean = false
)

data class Announcement(val id: String, val title: String, val body: String, val author: String, val publishedAt: Instant, val pinned: Boolean)

enum class PresenceStatus(val label: String) {
    IN_OFFICE("In office"), REMOTE("Remote"), ON_LEAVE("On leave"), NOT_CHECKED_IN("Not checked in")
}

data class TeamMemberToday(val id: String, val name: String, val designation: String, val status: PresenceStatus, val checkIn: Instant?)

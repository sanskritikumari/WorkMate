package com.workmate.app.core.network

import kotlinx.serialization.Serializable

// Wire format of the WorkMate REST API. Dates are ISO-8601 strings ("2026-12-09", "2026-12-09T04:10:00Z").

@Serializable data class LoginRequest(val employeeId: String, val password: String)
/** Short-lived access token (sent as Bearer) plus a refresh token that is rotated on every use. */
@Serializable data class LoginResponse(val token: String, val user: UserDto, val refreshToken: String = "", val expiresInSeconds: Long = 0)
@Serializable data class RefreshRequest(val refreshToken: String)
@Serializable data class TokenResponse(val token: String, val refreshToken: String, val expiresInSeconds: Long)

@Serializable data class UserDto(
    val id: String, val name: String, val email: String, val role: String,
    val designation: String, val department: String, val managerName: String? = null,
    val phone: String = "", val location: String = ""
)

@Serializable data class HolidayDto(val date: String, val name: String)

@Serializable data class OfficeConfigDto(
    val officeName: String, val latitude: Double, val longitude: Double, val radiusMeters: Double,
    val workdayStart: String, val graceMinutes: Long, val standardHours: Double, val holidays: List<HolidayDto>
)

@Serializable data class AttendanceDto(
    val date: String, val checkIn: String, val checkOut: String? = null,
    val mode: String, val distanceMeters: Int? = null, val note: String = ""
)

@Serializable data class LeaveBalanceDto(val type: String, val total: Double, val used: Double, val pending: Double)

@Serializable data class LeaveRequestDto(
    val id: String, val employeeId: String, val employeeName: String, val type: String,
    val from: String, val to: String, val halfDay: Boolean, val days: Double, val reason: String,
    val status: String, val managerComment: String? = null, val appliedAt: String
)

@Serializable data class NewLeaveDto(val id: String, val type: String, val from: String, val to: String, val halfDay: Boolean, val reason: String)
@Serializable data class DecisionDto(val approve: Boolean, val comment: String = "")
@Serializable data class AnnouncementDto(val id: String, val title: String, val body: String, val author: String, val publishedAt: String, val pinned: Boolean = false)
@Serializable data class TeamMemberDto(val id: String, val name: String, val designation: String, val status: String, val checkIn: String? = null)
@Serializable data class ErrorDto(val code: String, val message: String)

@Serializable data class RegularizationDto(
    val id: String, val employeeId: String, val employeeName: String, val date: String,
    val checkIn: String, val checkOut: String, val reason: String, val status: String,
    val managerComment: String? = null, val appliedAt: String
)
@Serializable data class NewRegularizationDto(val id: String, val date: String, val checkIn: String, val checkOut: String, val reason: String)

@Serializable data class ExpenseDto(
    val id: String, val employeeId: String, val employeeName: String, val category: String,
    val amountPaise: Long, val date: String, val description: String, val hasReceipt: Boolean,
    val status: String, val managerComment: String? = null, val appliedAt: String
)
/** The receipt travels as a compressed JPEG in base64 (at most ~300 KB). */
@Serializable data class NewExpenseDto(
    val id: String, val category: String, val amountPaise: Long, val date: String,
    val description: String, val receiptJpegBase64: String? = null
)
@Serializable data class ReceiptDto(val jpegBase64: String)

@Serializable data class PersonDto(
    val id: String, val name: String, val designation: String, val department: String,
    val email: String, val phone: String, val location: String, val managerName: String? = null
)
@Serializable data class TeamLeaveDto(
    val employeeId: String, val employeeName: String, val from: String, val to: String, val halfDay: Boolean, val status: String
)

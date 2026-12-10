package com.workmate.app.server

import com.workmate.app.core.network.AnnouncementDto
import com.workmate.app.core.network.AttendanceDto
import com.workmate.app.core.network.ExpenseDto
import com.workmate.app.core.network.HolidayDto
import com.workmate.app.core.network.LeaveRequestDto
import com.workmate.app.core.network.OfficeConfigDto
import com.workmate.app.core.network.RegularizationDto
import com.workmate.app.core.network.UserDto
import kotlinx.serialization.Serializable

@Serializable
data class StoredUser(val user: UserDto, val managerId: String? = null, val passwordHash: String) {
    val id get() = user.id
    val isManager get() = user.role == "MANAGER"
}

/** A refresh token. Rotated on every use; a used token presented again revokes its whole family. */
@Serializable
data class StoredRefresh(val token: String, val userId: String, val family: String, val expiresAt: String, val used: Boolean = false)

/**
 * Persistence port of the WorkMate server. Implemented in memory (demo app, tests) and with
 * JPA/PostgreSQL (Spring Boot server). Records are kept in their wire format (DTOs).
 */
interface WorkMateStore {
    fun users(): List<StoredUser>
    fun user(id: String): StoredUser?

    fun office(): OfficeConfigDto
    fun holidays(): List<HolidayDto>
    fun entitlements(): Map<String, Double>
    fun announcements(): List<AnnouncementDto>

    fun attendance(userId: String): List<AttendanceDto>
    fun putAttendance(userId: String, record: AttendanceDto)

    fun leavesOf(employeeIds: Set<String>): List<LeaveRequestDto>
    fun leave(id: String): LeaveRequestDto?
    fun putLeave(request: LeaveRequestDto)

    fun regularizationsOf(employeeIds: Set<String>): List<RegularizationDto>
    fun regularization(id: String): RegularizationDto?
    fun putRegularization(request: RegularizationDto)

    fun expensesOf(employeeIds: Set<String>): List<ExpenseDto>
    fun expense(id: String): ExpenseDto?
    fun putExpense(claim: ExpenseDto)
    fun receipt(expenseId: String): String?
    fun putReceipt(expenseId: String, jpegBase64: String)

    fun refreshToken(token: String): StoredRefresh?
    fun putRefreshToken(token: StoredRefresh)
    fun revokeRefreshFamily(family: String)
}

/** What a request handler returns; adapters turn it into an HTTP response. */
sealed interface ApiResult<out T> {
    data class Ok<T>(val value: T, val status: Int = 200) : ApiResult<T>
    data class Err(val status: Int, val code: String, val message: String) : ApiResult<Nothing>
}

fun <T> ok(value: T, status: Int = 200): ApiResult<T> = ApiResult.Ok(value, status)
fun err(status: Int, code: String, message: String): ApiResult<Nothing> = ApiResult.Err(status, code, message)

/** How passwords are checked (plain demo password in the app, BCrypt on the server). */
fun interface PasswordVerifier { fun matches(raw: String, hash: String): Boolean }

data class IssuedToken(val token: String, val expiresInSeconds: Long)

/** How short-lived access tokens are made (opaque in the demo app, signed JWT on the server). */
fun interface AccessTokenIssuer { fun issue(user: StoredUser): IssuedToken }

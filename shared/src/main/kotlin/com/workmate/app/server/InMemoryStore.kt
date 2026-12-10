package com.workmate.app.server

import com.workmate.app.core.network.AnnouncementDto
import com.workmate.app.core.network.AttendanceDto
import com.workmate.app.core.network.ExpenseDto
import com.workmate.app.core.network.HolidayDto
import com.workmate.app.core.network.LeaveRequestDto
import com.workmate.app.core.network.OfficeConfigDto
import com.workmate.app.core.network.RegularizationDto
import kotlinx.serialization.Serializable

/** Everything the demo server knows, serializable so it can be saved to a JSON file. */
@Serializable
data class StoreState(
    val users: List<StoredUser>,
    val office: OfficeConfigDto,
    val holidays: List<HolidayDto>,
    val entitlements: Map<String, Double>,
    val announcements: List<AnnouncementDto>,
    val attendance: MutableMap<String, MutableList<AttendanceDto>> = mutableMapOf(),
    val leaves: MutableList<LeaveRequestDto> = mutableListOf(),
    val regularizations: MutableList<RegularizationDto> = mutableListOf(),
    val expenses: MutableList<ExpenseDto> = mutableListOf(),
    val receipts: MutableMap<String, String> = mutableMapOf(),
    val refreshTokens: MutableMap<String, StoredRefresh> = mutableMapOf(),
    /** Opaque access tokens of the demo server: token to "userId|expiresAt". */
    val accessTokens: MutableMap<String, String> = mutableMapOf()
)

class InMemoryStore(var state: StoreState) : WorkMateStore {
    override fun users() = state.users
    override fun user(id: String) = state.users.firstOrNull { it.id.equals(id, ignoreCase = true) }
    override fun office() = state.office
    override fun holidays() = state.holidays
    override fun entitlements() = state.entitlements
    override fun announcements() = state.announcements

    override fun attendance(userId: String): List<AttendanceDto> = state.attendance[userId].orEmpty().toList()
    override fun putAttendance(userId: String, record: AttendanceDto) {
        val list = state.attendance.getOrPut(userId) { mutableListOf() }
        val i = list.indexOfFirst { it.date == record.date }
        if (i >= 0) list[i] = record else list += record
    }

    override fun leavesOf(employeeIds: Set<String>) = state.leaves.filter { it.employeeId in employeeIds }
    override fun leave(id: String) = state.leaves.firstOrNull { it.id == id }
    override fun putLeave(request: LeaveRequestDto) = upsert(state.leaves, request) { it.id == request.id }

    override fun regularizationsOf(employeeIds: Set<String>) = state.regularizations.filter { it.employeeId in employeeIds }
    override fun regularization(id: String) = state.regularizations.firstOrNull { it.id == id }
    override fun putRegularization(request: RegularizationDto) = upsert(state.regularizations, request) { it.id == request.id }

    override fun expensesOf(employeeIds: Set<String>) = state.expenses.filter { it.employeeId in employeeIds }
    override fun expense(id: String) = state.expenses.firstOrNull { it.id == id }
    override fun putExpense(claim: ExpenseDto) = upsert(state.expenses, claim) { it.id == claim.id }
    override fun receipt(expenseId: String) = state.receipts[expenseId]
    override fun putReceipt(expenseId: String, jpegBase64: String) { state.receipts[expenseId] = jpegBase64 }

    override fun refreshToken(token: String) = state.refreshTokens[token]
    override fun putRefreshToken(token: StoredRefresh) { state.refreshTokens[token.token] = token }
    override fun revokeRefreshFamily(family: String) {
        val revoked = state.refreshTokens.values.filter { it.family == family }
        revoked.forEach { state.refreshTokens.remove(it.token) }
        // Their access tokens die with them (the demo server can do this because its tokens are opaque)
        val users = revoked.map { it.userId }.toSet()
        if (users.isNotEmpty() && state.refreshTokens.values.none { it.userId in users }) {
            state.accessTokens.entries.removeIf { it.value.substringBefore('|') in users }
        }
    }

    private fun <T> upsert(list: MutableList<T>, item: T, same: (T) -> Boolean) {
        val i = list.indexOfFirst(same)
        if (i >= 0) list[i] = item else list += item
    }
}

package com.workmate.app.data

import com.workmate.app.core.model.ExpenseClaim
import com.workmate.app.core.model.LeaveRequest
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.RegularizationRequest
import com.workmate.app.core.model.TeamMemberToday
import com.workmate.app.core.network.AppError
import com.workmate.app.core.network.DecisionDto
import com.workmate.app.core.network.WorkMateApi
import com.workmate.app.core.network.apiCall
import com.workmate.app.core.network.toModel
import com.workmate.app.core.security.SessionStore
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/** Everything waiting for a manager's decision. */
data class Approvals(
    val leaves: List<LeaveRequest> = emptyList(),
    val regularizations: List<RegularizationRequest> = emptyList(),
    val expenses: List<ExpenseClaim> = emptyList()
) {
    val pendingCount get() = leaves.count { it.status == LeaveStatus.PENDING } +
        regularizations.count { it.status == LeaveStatus.PENDING } + expenses.count { it.status == LeaveStatus.PENDING }
}

/** Manager features. Decisions are deliberately online-only: a decision must be checked against the latest state. */
@Singleton
class TeamRepository @Inject constructor(private val api: WorkMateApi, private val session: SessionStore) {
    private val _pendingCount = MutableStateFlow(0)
    val pendingCount: StateFlow<Int> = _pendingCount.asStateFlow()

    private fun requireManager() { if (session.currentUser()?.isManager != true) throw AppError.Validation("Managers only") }

    suspend fun requests(pendingOnly: Boolean): Result<List<LeaveRequest>> = runCatching { requireManager() }
        .mapCatching { apiCall { api.teamRequests(if (pendingOnly) "PENDING" else null) }.getOrThrow().map { it.toModel() } }

    /** Leave, attendance corrections and expense claims, fetched in parallel. */
    suspend fun approvals(pendingOnly: Boolean): Result<Approvals> = runCatching {
        requireManager()
        val status = if (pendingOnly) "PENDING" else null
        coroutineScope {
            val l = async { apiCall { api.teamRequests(status) }.getOrThrow().map { it.toModel() } }
            val r = async { apiCall { api.teamRegularizations(status) }.getOrThrow().map { it.toModel() } }
            val e = async { apiCall { api.teamExpenses(status) }.getOrThrow().map { it.toModel() } }
            Approvals(l.await(), r.await(), e.await())
        }
    }.onSuccess { _pendingCount.value = it.pendingCount }

    suspend fun refreshPendingCount(): Result<Unit> =
        if (session.currentUser()?.isManager == true) approvals(pendingOnly = true).map { } else Result.success(Unit)

    private fun <T> Result<T>.decremented() = onSuccess { _pendingCount.value = (_pendingCount.value - 1).coerceAtLeast(0) }
    private fun needsComment(approve: Boolean, comment: String) =
        if (!approve && comment.isBlank()) Result.failure<Nothing>(AppError.Validation("Please add a reason for rejecting")) else null

    suspend fun decide(id: String, approve: Boolean, comment: String): Result<LeaveRequest> =
        needsComment(approve, comment) ?: apiCall { api.decide(id, DecisionDto(approve, comment.trim())) }.map { it.toModel() }.decremented()

    suspend fun decideRegularization(id: String, approve: Boolean, comment: String): Result<RegularizationRequest> =
        needsComment(approve, comment) ?: apiCall { api.decideRegularization(id, DecisionDto(approve, comment.trim())) }.map { it.toModel() }.decremented()

    suspend fun decideExpense(id: String, approve: Boolean, comment: String): Result<ExpenseClaim> =
        needsComment(approve, comment) ?: apiCall { api.decideExpense(id, DecisionDto(approve, comment.trim())) }.map { it.toModel() }.decremented()

    suspend fun receipt(expenseId: String): Result<ByteArray> = apiCall { api.receipt(expenseId) }.map { Base64.getDecoder().decode(it.jpegBase64) }

    suspend fun today(): Result<List<TeamMemberToday>> = apiCall { api.teamToday() }.map { l -> l.map { it.toModel() } }
}

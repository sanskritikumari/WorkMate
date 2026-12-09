package com.workmate.app.data

import com.workmate.app.core.model.LeaveRequest
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.TeamMemberToday
import com.workmate.app.core.network.AppError
import com.workmate.app.core.network.DecisionDto
import com.workmate.app.core.network.WorkMateApi
import com.workmate.app.core.network.apiCall
import com.workmate.app.core.network.toModel
import com.workmate.app.core.security.SessionStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Manager features. Approvals are deliberately online-only: a decision must be checked against the latest state. */
@Singleton
class TeamRepository @Inject constructor(private val api: WorkMateApi, private val session: SessionStore) {
    private val _pendingCount = MutableStateFlow(0)
    val pendingCount: StateFlow<Int> = _pendingCount.asStateFlow()

    private fun requireManager() { if (session.currentUser()?.isManager != true) throw AppError.Validation("Managers only") }

    suspend fun requests(pendingOnly: Boolean): Result<List<LeaveRequest>> = runCatching { requireManager() }
        .mapCatching { apiCall { api.teamRequests(if (pendingOnly) "PENDING" else null) }.getOrThrow().map { it.toModel() } }
        .onSuccess { list -> if (pendingOnly) _pendingCount.value = list.size else _pendingCount.value = list.count { it.status == LeaveStatus.PENDING } }

    suspend fun refreshPendingCount() { if (session.currentUser()?.isManager == true) requests(pendingOnly = true) }

    suspend fun decide(id: String, approve: Boolean, comment: String): Result<LeaveRequest> {
        if (!approve && comment.isBlank()) return Result.failure(AppError.Validation("Please add a reason for rejecting"))
        return apiCall { api.decide(id, DecisionDto(approve, comment.trim())) }.map { it.toModel() }
            .onSuccess { _pendingCount.value = (_pendingCount.value - 1).coerceAtLeast(0) }
    }

    suspend fun today(): Result<List<TeamMemberToday>> = apiCall { api.teamToday() }.map { l -> l.map { it.toModel() } }
}

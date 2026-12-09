package com.workmate.app.data

import com.workmate.app.core.database.BalanceDao
import com.workmate.app.core.database.LeaveBalanceEntity
import com.workmate.app.core.database.LeaveDao
import com.workmate.app.core.database.LeaveRequestEntity
import com.workmate.app.core.database.PendingAction
import com.workmate.app.core.model.LeaveBalance
import com.workmate.app.core.model.LeaveRequest
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.LeaveType
import com.workmate.app.core.network.AppError
import com.workmate.app.core.network.NewLeaveDto
import com.workmate.app.core.network.WorkMateApi
import com.workmate.app.core.network.apiCall
import com.workmate.app.core.network.toModel
import com.workmate.app.core.notify.Notifier
import com.workmate.app.core.rules.LeaveError
import com.workmate.app.core.rules.LeaveInput
import com.workmate.app.core.rules.LeaveRules
import com.workmate.app.core.security.SessionStore
import com.workmate.app.core.util.TimeProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Leave requests are offline-first with an outbox: a new request or a cancellation is stored with a
 * pending action and sent later. The request id is generated on the phone, and the server treats a
 * repeated POST with the same id as the same request, so retries are safe.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class LeaveRepository @Inject constructor(
    private val api: WorkMateApi,
    private val leaveDao: LeaveDao,
    private val balanceDao: BalanceDao,
    private val session: SessionStore,
    private val time: TimeProvider,
    private val notifier: Notifier
) {
    private fun user() = session.currentUser() ?: throw AppError.SessionExpired()

    fun observeMine(): Flow<List<LeaveRequest>> = session.session.flatMapLatest { s ->
        if (s == null) flowOf(emptyList()) else leaveDao.observeMine(s.user.id).map { l -> l.map { it.toModel() } }
    }

    fun observePendingSyncCount(): Flow<Int> = session.session.flatMapLatest { s ->
        if (s == null) flowOf(0) else leaveDao.observePendingCount(s.user.id)
    }

    /** Entitlements come from the server; used/pending are recomputed locally so offline requests count at once. */
    fun observeBalances(): Flow<List<LeaveBalance>> = session.session.flatMapLatest { s ->
        if (s == null) flowOf(emptyList())
        else combine(balanceDao.observe(s.user.id), leaveDao.observeMine(s.user.id)) { balances, requests ->
            if (balances.isEmpty()) emptyList()
            else LeaveRules.balances(
                balances.associate { LeaveType.valueOf(it.type) to it.total },
                requests.filter { it.syncError == null }.map { it.toModel() }
            )
        }
    }

    suspend fun validate(input: LeaveInput): List<LeaveError> {
        val me = user()
        val holidays = session.officeConfig.first()?.holidays.orEmpty()
        val balance = observeBalances().first().firstOrNull { it.type == input.type }
        val mine = leaveDao.mine(me.id).filter { it.syncError == null }.map { it.toModel() }
        return LeaveRules.validate(input, time.today(), holidays, balance, mine)
    }

    suspend fun apply(input: LeaveInput): Result<LeaveRequest> = runCatching {
        val me = user()
        validate(input).firstOrNull()?.let { throw AppError.Validation(it.message) }
        val holidays = session.officeConfig.first()?.holidays.orEmpty()
        val request = LeaveRequest(
            id = UUID.randomUUID().toString(), employeeId = me.id, employeeName = me.name, type = input.type,
            from = input.from, to = input.to, halfDay = input.halfDay,
            days = LeaveRules.workingDays(input.from, input.to, input.halfDay, holidays),
            reason = input.reason.trim(), status = LeaveStatus.PENDING, managerComment = null, appliedAt = time.now()
        )
        leaveDao.upsert(LeaveRequestEntity.from(request, PendingAction.CREATE))
        leaveDao.byId(request.id)!!.toModel()
    }

    suspend fun cancel(id: String): Result<Unit> = runCatching {
        val e = leaveDao.byId(id) ?: throw AppError.NotFound("Leave request not found")
        val r = e.toModel()
        when {
            e.pendingAction == PendingAction.CREATE.name -> leaveDao.delete(id)          // never reached the server
            r.status == LeaveStatus.PENDING || (r.status == LeaveStatus.APPROVED && r.from.isAfter(time.today())) ->
                leaveDao.upsert(e.copy(pendingAction = PendingAction.CANCEL.name, syncError = null))
            else -> throw AppError.Validation("This leave can no longer be cancelled")
        }
    }

    /** A request the server rejected: try again (after fixing nothing) or drop it. */
    suspend fun retry(id: String) { leaveDao.byId(id)?.let { leaveDao.upsert(it.copy(syncError = null)) } }

    suspend fun discard(id: String) {
        val e = leaveDao.byId(id) ?: return
        if (e.pendingAction == PendingAction.CREATE.name) leaveDao.delete(id)
        else leaveDao.upsert(e.copy(pendingAction = PendingAction.NONE.name, syncError = null))
    }

    /** Sends the outbox. Business-rule rejections are kept and shown; a network failure stops the push. */
    suspend fun push(): Result<Unit> {
        val me = session.currentUser() ?: return Result.success(Unit)
        for (e in leaveDao.outbox(me.id)) {
            val result = when (e.pendingAction) {
                PendingAction.CREATE.name -> apiCall {
                    api.applyLeave(NewLeaveDto(e.id, e.type, e.fromDate, e.toDate, e.halfDay, e.reason))
                }
                else -> apiCall { api.cancelLeave(e.id) }
            }
            result.onSuccess { dto ->
                leaveDao.upsert(LeaveRequestEntity.from(dto.toModel()))
            }.onFailure { err ->
                when (err) {
                    is AppError.Validation -> {
                        // The server's rules said no (e.g. balance used up from another device): keep it visible
                        leaveDao.upsert(e.copy(syncError = err.message))
                        notifier.syncConflict("Leave ${e.fromDate} to ${e.toDate}: ${err.message}")
                    }
                    is AppError.Conflict, is AppError.NotFound -> {
                        // Someone else changed it first (e.g. the manager rejected it): the server wins
                        leaveDao.upsert(e.copy(pendingAction = PendingAction.NONE.name))
                        notifier.syncConflict(err.message ?: "This request was changed on the server")
                    }
                    else -> return Result.failure(err)
                }
            }
        }
        return Result.success(Unit)
    }

    /** Fetches requests and balances. Returns my requests that a manager decided since the last pull. */
    suspend fun pull(): Result<List<LeaveRequest>> {
        val me = session.currentUser() ?: return Result.success(emptyList())
        val requests = apiCall { api.leaveRequests() }.getOrElse { return Result.failure(it) }
        val balances = apiCall { api.leaveBalances() }.getOrElse { return Result.failure(it) }
        balanceDao.upsertAll(balances.map { LeaveBalanceEntity(me.id, it.type, it.total, it.used, it.pending) })
        val changed = leaveDao.mergeFromServer(me.id, requests.map { LeaveRequestEntity.from(it.toModel()) })
        val decided = changed
            .filter { (old, new) -> old.status == LeaveStatus.PENDING.name && new.status in setOf("APPROVED", "REJECTED") }
            .map { it.second.toModel() }
        decided.forEach(notifier::leaveDecided)
        return Result.success(decided)
    }
}

package com.workmate.app.data

import com.workmate.app.core.database.AttendanceDao
import com.workmate.app.core.database.LeaveDao
import com.workmate.app.core.database.PendingAction
import com.workmate.app.core.database.RegularizationDao
import com.workmate.app.core.database.RegularizationEntity
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.RegularizationRequest
import com.workmate.app.core.network.AppError
import com.workmate.app.core.network.NewRegularizationDto
import com.workmate.app.core.network.WorkMateApi
import com.workmate.app.core.network.apiCall
import com.workmate.app.core.network.toModel
import com.workmate.app.core.notify.Notifier
import com.workmate.app.core.rules.RegularizationError
import com.workmate.app.core.rules.RegularizationInput
import com.workmate.app.core.rules.RegularizationRules
import com.workmate.app.core.security.SessionStore
import com.workmate.app.core.util.TimeProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Attendance corrections: validated locally, queued offline, approved by the manager. */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class RegularizationRepository @Inject constructor(
    private val api: WorkMateApi,
    private val dao: RegularizationDao,
    private val attendanceDao: AttendanceDao,
    private val leaveDao: LeaveDao,
    private val session: SessionStore,
    private val time: TimeProvider,
    private val notifier: Notifier
) {
    private fun user() = session.currentUser() ?: throw AppError.SessionExpired()

    fun observeMine(): Flow<List<RegularizationRequest>> = session.session.flatMapLatest { s ->
        if (s == null) flowOf(emptyList()) else dao.observeMine(s.user.id).map { l -> l.map { it.toModel() } }
    }

    fun observePendingSyncCount(): Flow<Int> = session.session.flatMapLatest { s -> if (s == null) flowOf(0) else dao.observePendingCount(s.user.id) }

    suspend fun validate(input: RegularizationInput): List<RegularizationError> {
        val me = user()
        val holidays = session.officeConfig.first()?.holidays.orEmpty()
        val recorded = attendanceDao.day(me.id, input.date.toString())?.toModel()
        val leaves = leaveDao.mine(me.id).map { it.toModel() }
        val existing = dao.mine(me.id).filter { it.syncError == null }.map { it.toModel() }
        return RegularizationRules.validate(input, time.today(), holidays, recorded, leaves, existing, time.zone())
    }

    suspend fun apply(input: RegularizationInput): Result<RegularizationRequest> = runCatching {
        val me = user()
        validate(input).firstOrNull()?.let { throw AppError.Validation(it.message) }
        val r = RegularizationRequest(UUID.randomUUID().toString(), me.id, me.name, input.date, input.checkIn, input.checkOut,
            input.reason.trim(), LeaveStatus.PENDING, null, time.now())
        dao.upsert(RegularizationEntity.from(r, PendingAction.CREATE))
        dao.byId(r.id)!!.toModel()
    }

    suspend fun discard(id: String) { dao.delete(id) }
    suspend fun retry(id: String) { dao.byId(id)?.let { dao.upsert(it.copy(syncError = null)) } }

    suspend fun push(): Result<Unit> {
        val me = session.currentUser() ?: return Result.success(Unit)
        for (e in dao.outbox(me.id)) {
            apiCall { api.applyRegularization(NewRegularizationDto(e.id, e.date, e.checkIn, e.checkOut, e.reason)) }
                .onSuccess { dao.upsert(RegularizationEntity.from(it.toModel())) }
                .onFailure { err ->
                    when (err) {
                        is AppError.Validation, is AppError.Conflict -> {
                            dao.upsert(e.copy(syncError = err.message))
                            notifier.syncConflict("Correction for ${e.date}: ${err.message}")
                        }
                        else -> return Result.failure(err)
                    }
                }
        }
        return Result.success(Unit)
    }

    suspend fun pull(): Result<Unit> {
        val me = session.currentUser() ?: return Result.success(Unit)
        val list = apiCall { api.regularizations() }.getOrElse { return Result.failure(it) }
        dao.mergeFromServer(me.id, list.map { RegularizationEntity.from(it.toModel()) })
            .filter { (old, new) -> old.status == LeaveStatus.PENDING.name && new.status != old.status && new.status != LeaveStatus.CANCELLED.name }
            .forEach { notifier.regularizationDecided(it.second.toModel()) }
        return Result.success(Unit)
    }
}

package com.workmate.app.data

import com.workmate.app.core.database.AttendanceDao
import com.workmate.app.core.database.AttendanceEntity
import com.workmate.app.core.location.LocationProvider
import com.workmate.app.core.model.AttendanceRecord
import com.workmate.app.core.model.SyncState
import com.workmate.app.core.model.WorkMode
import com.workmate.app.core.network.AppError
import com.workmate.app.core.network.WorkMateApi
import com.workmate.app.core.network.apiCall
import com.workmate.app.core.network.toDto
import com.workmate.app.core.network.toModel
import com.workmate.app.core.rules.AttendanceRules
import com.workmate.app.core.rules.GeofenceResult
import com.workmate.app.core.security.SessionStore
import com.workmate.app.core.util.TimeProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Attendance is offline-first: check-in and check-out are written to Room immediately (PENDING)
 * and pushed with an idempotent PUT, so a retry after a dropped connection can never duplicate a day.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class AttendanceRepository @Inject constructor(
    private val api: WorkMateApi,
    private val dao: AttendanceDao,
    private val session: SessionStore,
    private val time: TimeProvider,
    private val location: LocationProvider
) {
    private fun uid() = session.currentUser()?.id ?: throw AppError.SessionExpired()

    fun observeToday(): Flow<AttendanceRecord?> = session.session.flatMapLatest { s ->
        if (s == null) flowOf(null) else dao.observeDay(s.user.id, time.today().toString()).map { it?.toModel() }
    }

    fun observeMonth(month: YearMonth): Flow<List<AttendanceRecord>> = session.session.flatMapLatest { s ->
        if (s == null) flowOf(emptyList())
        else dao.observeRange(s.user.id, month.atDay(1).toString(), month.atEndOfMonth().toString()).map { l -> l.map { it.toModel() } }
    }

    fun observeUnsyncedCount(): Flow<Int> = session.session.flatMapLatest { s ->
        if (s == null) flowOf(0) else dao.observeUnsyncedCount(s.user.id)
    }

    fun hasLocationPermission() = location.hasPermission()

    /** Where am I relative to the office? Remote check-ins need a note. */
    suspend fun locate(): GeofenceResult {
        val office = session.officeConfig.first() ?: throw AppError.Server("Office settings are not loaded yet. Pull to refresh.")
        return AttendanceRules.geofence(location.current(), office)
    }

    suspend fun checkIn(geo: GeofenceResult, note: String): Result<AttendanceRecord> = runCatching {
        val user = uid()
        val today = time.today()
        if (!AttendanceRules.canCheckIn(dao.day(user, today.toString())?.toModel())) throw AppError.Validation("You have already checked in today")
        if (geo.mode == WorkMode.REMOTE && note.isBlank()) throw AppError.Validation("Add a short note when working remotely")
        val record = AttendanceRecord(today, time.now(), null, geo.mode, geo.distanceMeters, note.trim(), SyncState.PENDING)
        dao.upsert(AttendanceEntity.from(user, record))
        record
    }

    suspend fun checkOut(): Result<AttendanceRecord> = runCatching {
        val user = uid()
        val current = dao.day(user, time.today().toString())?.toModel()
        if (!AttendanceRules.canCheckOut(current)) throw AppError.Validation(if (current == null) "Check in first" else "You have already checked out")
        val updated = current!!.copy(checkOut = time.now(), syncState = SyncState.PENDING)
        dao.upsert(AttendanceEntity.from(user, updated))
        updated
    }

    /** Sends every unsynced day. Stops at the first network failure (we're offline; try later). */
    suspend fun push(): Result<Unit> {
        val user = session.currentUser()?.id ?: return Result.success(Unit)
        for (entity in dao.unsynced(user)) {
            val sent = entity.toModel()
            val result = apiCall { api.putAttendance(sent.date.toString(), sent.toDto()) }
            result.onSuccess {
                // Only mark synced if nothing changed locally while the request was in flight (e.g. a check-out)
                val now = dao.day(user, entity.date)
                if (now != null && now.checkOut == entity.checkOut && now.checkIn == entity.checkIn) {
                    dao.setSyncState(user, entity.date, SyncState.SYNCED.name)
                }
            }.onFailure { e ->
                when (e) {
                    is AppError.Validation, is AppError.Conflict -> dao.setSyncState(user, entity.date, SyncState.FAILED.name)
                    else -> return Result.failure(e)
                }
            }
        }
        return Result.success(Unit)
    }

    suspend fun pull(month: YearMonth = YearMonth.from(time.today())): Result<Unit> {
        val user = session.currentUser()?.id ?: return Result.success(Unit)
        return apiCall { api.attendance(month.toString()) }.map { list ->
            dao.mergeFromServer(user, list.map { AttendanceEntity.from(user, it.toModel()) })
        }
    }
}

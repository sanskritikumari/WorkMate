package com.workmate.app.core.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AttendanceDao {
    @Query("SELECT * FROM attendance WHERE userId = :userId AND date = :date")
    fun observeDay(userId: String, date: String): Flow<AttendanceEntity?>

    @Query("SELECT * FROM attendance WHERE userId = :userId AND date = :date")
    suspend fun day(userId: String, date: String): AttendanceEntity?

    /** Dates are ISO strings, so string comparison is date order. */
    @Query("SELECT * FROM attendance WHERE userId = :userId AND date BETWEEN :from AND :to ORDER BY date DESC")
    fun observeRange(userId: String, from: String, to: String): Flow<List<AttendanceEntity>>

    @Query("SELECT * FROM attendance WHERE userId = :userId AND syncState != 'SYNCED'")
    suspend fun unsynced(userId: String): List<AttendanceEntity>

    @Query("SELECT COUNT(*) FROM attendance WHERE userId = :userId AND syncState != 'SYNCED'")
    fun observeUnsyncedCount(userId: String): Flow<Int>

    @Upsert suspend fun upsert(entity: AttendanceEntity)
    @Upsert suspend fun upsertAll(entities: List<AttendanceEntity>)

    @Query("UPDATE attendance SET syncState = :state WHERE userId = :userId AND date = :date")
    suspend fun setSyncState(userId: String, date: String, state: String)

    /** Server copy wins, except for days that still have local changes waiting to be sent. */
    @Transaction
    suspend fun mergeFromServer(userId: String, server: List<AttendanceEntity>) {
        val pending = unsynced(userId).map { it.date }.toSet()
        upsertAll(server.filter { it.date !in pending })
    }
}

@Dao
interface LeaveDao {
    @Query("SELECT * FROM leave_requests WHERE employeeId = :userId ORDER BY fromDate DESC, appliedAt DESC")
    fun observeMine(userId: String): Flow<List<LeaveRequestEntity>>

    @Query("SELECT * FROM leave_requests WHERE employeeId = :userId")
    suspend fun mine(userId: String): List<LeaveRequestEntity>

    @Query("SELECT * FROM leave_requests WHERE id = :id")
    suspend fun byId(id: String): LeaveRequestEntity?

    @Query("SELECT * FROM leave_requests WHERE employeeId = :userId AND pendingAction != 'NONE' AND syncError IS NULL")
    suspend fun outbox(userId: String): List<LeaveRequestEntity>

    @Query("SELECT COUNT(*) FROM leave_requests WHERE employeeId = :userId AND pendingAction != 'NONE'")
    fun observePendingCount(userId: String): Flow<Int>

    @Upsert suspend fun upsert(entity: LeaveRequestEntity)

    @Query("DELETE FROM leave_requests WHERE id = :id") suspend fun delete(id: String)

    @Query("DELETE FROM leave_requests WHERE employeeId = :userId AND pendingAction = 'NONE' AND id NOT IN (:keep)")
    suspend fun deleteSyncedExcept(userId: String, keep: List<String>)

    /**
     * Replace the synced part with the server's list; rows with an unsent change (the outbox) are kept.
     * Returns the rows whose status the server changed (used for "approved / rejected" notifications).
     */
    @Transaction
    suspend fun mergeFromServer(userId: String, server: List<LeaveRequestEntity>): List<Pair<LeaveRequestEntity, LeaveRequestEntity>> {
        val local = mine(userId).associateBy { it.id }
        val changed = mutableListOf<Pair<LeaveRequestEntity, LeaveRequestEntity>>()
        server.forEach { s ->
            val l = local[s.id]
            if (l != null && l.pendingAction != PendingAction.NONE.name) {
                // Local change still unsent. If the manager already decided, a pending CANCEL is moot only when
                // the server says it is final: keep the server status and let the sync resolve the conflict.
                return@forEach
            }
            if (l != null && l.status != s.status) changed += l to s
            upsert(s)
        }
        deleteSyncedExcept(userId, server.map { it.id }.ifEmpty { listOf("") })
        return changed
    }
}

@Dao
interface BalanceDao {
    @Query("SELECT * FROM leave_balances WHERE userId = :userId ORDER BY type")
    fun observe(userId: String): Flow<List<LeaveBalanceEntity>>

    @Query("SELECT * FROM leave_balances WHERE userId = :userId")
    suspend fun get(userId: String): List<LeaveBalanceEntity>

    @Upsert suspend fun upsertAll(items: List<LeaveBalanceEntity>)
}

@Dao
interface AnnouncementDao {
    @Query("SELECT * FROM announcements ORDER BY pinned DESC, publishedAt DESC")
    fun observeAll(): Flow<List<AnnouncementEntity>>

    @Query("SELECT * FROM announcements WHERE id = :id") suspend fun byId(id: String): AnnouncementEntity?
    @Query("SELECT id FROM announcements WHERE read = 1") suspend fun readIds(): List<String>
    @Query("SELECT COUNT(*) FROM announcements WHERE read = 0") fun observeUnread(): Flow<Int>
    @Query("UPDATE announcements SET read = 1 WHERE id = :id") suspend fun markRead(id: String)
    @Query("DELETE FROM announcements") suspend fun clear()
    @Upsert suspend fun upsertAll(items: List<AnnouncementEntity>)

    /** Replace with the server list but remember what the user has already read. */
    @Transaction
    suspend fun replaceAll(items: List<AnnouncementEntity>) {
        val read = readIds().toSet()
        clear()
        upsertAll(items.map { it.copy(read = it.id in read) })
    }
}

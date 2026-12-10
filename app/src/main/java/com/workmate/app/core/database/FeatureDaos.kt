package com.workmate.app.core.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface RegularizationDao {
    @Query("SELECT * FROM regularizations WHERE employeeId = :userId ORDER BY date DESC")
    fun observeMine(userId: String): Flow<List<RegularizationEntity>>
    @Query("SELECT * FROM regularizations WHERE employeeId = :userId") suspend fun mine(userId: String): List<RegularizationEntity>
    @Query("SELECT * FROM regularizations WHERE id = :id") suspend fun byId(id: String): RegularizationEntity?
    @Query("SELECT * FROM regularizations WHERE employeeId = :userId AND pendingAction != 'NONE' AND syncError IS NULL")
    suspend fun outbox(userId: String): List<RegularizationEntity>
    @Query("SELECT COUNT(*) FROM regularizations WHERE employeeId = :userId AND pendingAction != 'NONE'")
    fun observePendingCount(userId: String): Flow<Int>
    @Upsert suspend fun upsert(e: RegularizationEntity)
    @Query("DELETE FROM regularizations WHERE id = :id") suspend fun delete(id: String)
    @Query("DELETE FROM regularizations WHERE employeeId = :userId AND pendingAction = 'NONE' AND id NOT IN (:keep)")
    suspend fun deleteSyncedExcept(userId: String, keep: List<String>)

    /** Server list replaces synced rows; unsent ones stay. Returns (old, new) pairs whose status changed. */
    @Transaction
    suspend fun mergeFromServer(userId: String, server: List<RegularizationEntity>): List<Pair<RegularizationEntity, RegularizationEntity>> {
        val local = mine(userId).associateBy { it.id }
        val changed = mutableListOf<Pair<RegularizationEntity, RegularizationEntity>>()
        server.forEach { s ->
            val l = local[s.id]
            if (l != null && l.pendingAction != PendingAction.NONE.name) return@forEach
            if (l != null && l.status != s.status) changed += l to s
            upsert(s)
        }
        deleteSyncedExcept(userId, server.map { it.id }.ifEmpty { listOf("") })
        return changed
    }
}

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses WHERE employeeId = :userId ORDER BY date DESC, appliedAt DESC")
    fun observeMine(userId: String): Flow<List<ExpenseEntity>>
    @Query("SELECT * FROM expenses WHERE employeeId = :userId") suspend fun mine(userId: String): List<ExpenseEntity>
    @Query("SELECT * FROM expenses WHERE id = :id") suspend fun byId(id: String): ExpenseEntity?
    @Query("SELECT * FROM expenses WHERE employeeId = :userId AND pendingAction != 'NONE' AND syncError IS NULL")
    suspend fun outbox(userId: String): List<ExpenseEntity>
    @Query("SELECT COUNT(*) FROM expenses WHERE employeeId = :userId AND pendingAction != 'NONE'")
    fun observePendingCount(userId: String): Flow<Int>
    @Upsert suspend fun upsert(e: ExpenseEntity)
    @Query("DELETE FROM expenses WHERE id = :id") suspend fun delete(id: String)
    @Query("DELETE FROM expenses WHERE employeeId = :userId AND pendingAction = 'NONE' AND id NOT IN (:keep)")
    suspend fun deleteSyncedExcept(userId: String, keep: List<String>)

    @Transaction
    suspend fun mergeFromServer(userId: String, server: List<ExpenseEntity>): List<Pair<ExpenseEntity, ExpenseEntity>> {
        val local = mine(userId).associateBy { it.id }
        val changed = mutableListOf<Pair<ExpenseEntity, ExpenseEntity>>()
        server.forEach { s ->
            val l = local[s.id]
            if (l != null && l.pendingAction != PendingAction.NONE.name) return@forEach
            if (l != null && l.status != s.status) changed += l to s
            upsert(s.copy(localReceiptPath = l?.localReceiptPath))
        }
        deleteSyncedExcept(userId, server.map { it.id }.ifEmpty { listOf("") })
        return changed
    }
}

@Dao
interface PersonDao {
    @Query("SELECT * FROM people ORDER BY name") fun observeAll(): Flow<List<PersonEntity>>
    @Query("DELETE FROM people") suspend fun clear()
    @Upsert suspend fun upsertAll(items: List<PersonEntity>)
    @Transaction suspend fun replaceAll(items: List<PersonEntity>) { clear(); upsertAll(items) }
}

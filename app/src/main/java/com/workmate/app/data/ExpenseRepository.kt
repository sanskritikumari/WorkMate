package com.workmate.app.data

import com.workmate.app.core.database.ExpenseDao
import com.workmate.app.core.database.ExpenseEntity
import com.workmate.app.core.database.PendingAction
import com.workmate.app.core.model.ExpenseClaim
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.network.AppError
import com.workmate.app.core.network.NewExpenseDto
import com.workmate.app.core.network.WorkMateApi
import com.workmate.app.core.network.apiCall
import com.workmate.app.core.network.toModel
import com.workmate.app.core.notify.Notifier
import com.workmate.app.core.receipts.ReceiptStore
import com.workmate.app.core.rules.ExpenseError
import com.workmate.app.core.rules.ExpenseInput
import com.workmate.app.core.rules.ExpenseRules
import com.workmate.app.core.security.SessionStore
import com.workmate.app.core.util.TimeProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Expense claims with an optional receipt photo, queued offline like everything else. */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class ExpenseRepository @Inject constructor(
    private val api: WorkMateApi,
    private val dao: ExpenseDao,
    private val receipts: ReceiptStore,
    private val session: SessionStore,
    private val time: TimeProvider,
    private val notifier: Notifier
) {
    private fun user() = session.currentUser() ?: throw AppError.SessionExpired()

    fun observeMine(): Flow<List<ExpenseClaim>> = session.session.flatMapLatest { s ->
        if (s == null) flowOf(emptyList()) else dao.observeMine(s.user.id).map { l -> l.map { it.toModel() } }
    }

    fun observePendingSyncCount(): Flow<Int> = session.session.flatMapLatest { s -> if (s == null) flowOf(0) else dao.observePendingCount(s.user.id) }

    fun validate(input: ExpenseInput): List<ExpenseError> = ExpenseRules.validate(input, time.today())

    suspend fun localReceipt(id: String): File? = dao.byId(id)?.localReceiptPath?.let(::File)?.takeIf { it.exists() }

    /** [receipt] is an already-compressed JPEG (see ReceiptImages); it's moved into app storage. */
    suspend fun apply(input: ExpenseInput, receipt: File?): Result<ExpenseClaim> = runCatching {
        val me = user()
        validate(input.copy(hasReceipt = receipt != null)).firstOrNull()?.let { throw AppError.Validation(it.message) }
        val id = UUID.randomUUID().toString()
        val stored = receipt?.let { receipts.keep(id, it) }
        val claim = ExpenseClaim(id, me.id, me.name, input.category, input.amountPaise, input.date, input.description.trim(),
            stored != null, LeaveStatus.PENDING, null, time.now())
        dao.upsert(ExpenseEntity.from(claim, stored?.absolutePath, PendingAction.CREATE))
        dao.byId(id)!!.toModel()
    }

    suspend fun discard(id: String) {
        dao.byId(id)?.localReceiptPath?.let { File(it).delete() }
        dao.delete(id)
    }

    suspend fun retry(id: String) { dao.byId(id)?.let { dao.upsert(it.copy(syncError = null)) } }

    suspend fun push(): Result<Unit> {
        val me = session.currentUser() ?: return Result.success(Unit)
        for (e in dao.outbox(me.id)) {
            val base64 = e.localReceiptPath?.let { receipts.base64(File(it)) }
            apiCall { api.applyExpense(NewExpenseDto(e.id, e.category, e.amountPaise, e.date, e.description, base64)) }
                .onSuccess { dao.upsert(ExpenseEntity.from(it.toModel(), e.localReceiptPath)) }
                .onFailure { err ->
                    when (err) {
                        is AppError.Validation, is AppError.Conflict -> {
                            dao.upsert(e.copy(syncError = err.message))
                            notifier.syncConflict("Expense of ${e.date}: ${err.message}")
                        }
                        else -> return Result.failure(err)
                    }
                }
        }
        return Result.success(Unit)
    }

    suspend fun pull(): Result<Unit> {
        val me = session.currentUser() ?: return Result.success(Unit)
        val list = apiCall { api.expenses() }.getOrElse { return Result.failure(it) }
        dao.mergeFromServer(me.id, list.map { ExpenseEntity.from(it.toModel()) })
            .filter { (old, new) -> old.status == LeaveStatus.PENDING.name && new.status != old.status && new.status != LeaveStatus.CANCELLED.name }
            .forEach { notifier.expenseDecided(it.second.toModel()) }
        return Result.success(Unit)
    }
}

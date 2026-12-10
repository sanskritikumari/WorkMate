package com.workmate.app.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.workmate.app.core.model.ExpenseCategory
import com.workmate.app.core.model.ExpenseClaim
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.Person
import com.workmate.app.core.model.RegularizationRequest
import com.workmate.app.core.model.SyncState
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

private fun syncStateOf(pendingAction: String, syncError: String?) = when {
    syncError != null -> SyncState.FAILED
    pendingAction != PendingAction.NONE.name -> SyncState.PENDING
    else -> SyncState.SYNCED
}

@Entity(tableName = "regularizations", indices = [Index("employeeId")])
data class RegularizationEntity(
    @PrimaryKey val id: String,
    val employeeId: String,
    val employeeName: String,
    val date: String,
    val checkIn: String,         // HH:mm
    val checkOut: String,
    val reason: String,
    val status: String,
    val managerComment: String?,
    val appliedAt: Long,
    val pendingAction: String,
    val syncError: String?
) {
    fun toModel() = RegularizationRequest(
        id, employeeId, employeeName, LocalDate.parse(date), LocalTime.parse(checkIn), LocalTime.parse(checkOut), reason,
        LeaveStatus.valueOf(status), managerComment, Instant.ofEpochMilli(appliedAt), syncStateOf(pendingAction, syncError)
    )

    companion object {
        fun from(r: RegularizationRequest, action: PendingAction = PendingAction.NONE) = RegularizationEntity(
            r.id, r.employeeId, r.employeeName, r.date.toString(), "%02d:%02d".format(java.util.Locale.ROOT, r.checkIn.hour, r.checkIn.minute),
            "%02d:%02d".format(java.util.Locale.ROOT, r.checkOut.hour, r.checkOut.minute), r.reason, r.status.name, r.managerComment,
            r.appliedAt.toEpochMilli(), action.name, null
        )
    }
}

@Entity(tableName = "expenses", indices = [Index("employeeId")])
data class ExpenseEntity(
    @PrimaryKey val id: String,
    val employeeId: String,
    val employeeName: String,
    val category: String,
    val amountPaise: Long,
    val date: String,
    val description: String,
    val hasReceipt: Boolean,
    val localReceiptPath: String?,     // the photo on this phone, kept until the claim is synced
    val status: String,
    val managerComment: String?,
    val appliedAt: Long,
    val pendingAction: String,
    val syncError: String?
) {
    fun toModel() = ExpenseClaim(
        id, employeeId, employeeName, ExpenseCategory.valueOf(category), amountPaise, LocalDate.parse(date), description, hasReceipt,
        LeaveStatus.valueOf(status), managerComment, Instant.ofEpochMilli(appliedAt), syncStateOf(pendingAction, syncError)
    )

    companion object {
        fun from(e: ExpenseClaim, localReceiptPath: String? = null, action: PendingAction = PendingAction.NONE) = ExpenseEntity(
            e.id, e.employeeId, e.employeeName, e.category.name, e.amountPaise, e.date.toString(), e.description, e.hasReceipt,
            localReceiptPath, e.status.name, e.managerComment, e.appliedAt.toEpochMilli(), action.name, null
        )
    }
}

@Entity(tableName = "people")
data class PersonEntity(
    @PrimaryKey val id: String,
    val name: String,
    val designation: String,
    val department: String,
    val email: String,
    val phone: String,
    val location: String,
    val managerName: String?
) {
    fun toModel() = Person(id, name, designation, department, email, phone, location, managerName)
    companion object {
        fun from(p: Person) = PersonEntity(p.id, p.name, p.designation, p.department, p.email, p.phone, p.location, p.managerName)
    }
}

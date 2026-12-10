package com.workmate.app.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** A request to correct a past day's attendance (forgot to check in, wrong times). */
data class RegularizationRequest(
    val id: String,
    val employeeId: String,
    val employeeName: String,
    val date: LocalDate,
    val checkIn: LocalTime,
    val checkOut: LocalTime,
    val reason: String,
    val status: LeaveStatus,
    val managerComment: String?,
    val appliedAt: Instant,
    val syncState: SyncState = SyncState.SYNCED
)

/** Expense categories with the company's per-claim limit, in paise (1 rupee = 100 paise). */
enum class ExpenseCategory(val label: String, val limitPaise: Long) {
    TRAVEL("Travel", 10_000_00),
    FOOD("Food", 1_500_00),
    ACCOMMODATION("Accommodation", 8_000_00),
    INTERNET("Internet", 1_000_00),
    OTHER("Other", 5_000_00)
}

data class ExpenseClaim(
    val id: String,
    val employeeId: String,
    val employeeName: String,
    val category: ExpenseCategory,
    val amountPaise: Long,
    val date: LocalDate,
    val description: String,
    val hasReceipt: Boolean,
    val status: LeaveStatus,
    val managerComment: String?,
    val appliedAt: Instant,
    val syncState: SyncState = SyncState.SYNCED
)

/** Someone in the company directory. */
data class Person(
    val id: String,
    val name: String,
    val designation: String,
    val department: String,
    val email: String,
    val phone: String,
    val location: String,
    val managerName: String?
) {
    val initials get() = name.split(' ').mapNotNull { it.firstOrNull() }.take(2).joinToString("")
}

/** A teammate's leave for the team calendar (no reason or leave type: that stays private). */
data class TeamLeave(
    val employeeId: String,
    val employeeName: String,
    val from: LocalDate,
    val to: LocalDate,
    val halfDay: Boolean,
    val status: LeaveStatus
) {
    fun covers(date: LocalDate) = !date.isBefore(from) && !date.isAfter(to)
}

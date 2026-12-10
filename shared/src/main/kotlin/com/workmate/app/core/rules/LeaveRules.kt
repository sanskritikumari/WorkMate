package com.workmate.app.core.rules

import com.workmate.app.core.model.Holiday
import com.workmate.app.core.model.LeaveBalance
import com.workmate.app.core.model.LeaveRequest
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.LeaveType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** What the user filled in on the "Apply leave" form. */
data class LeaveInput(
    val type: LeaveType,
    val from: LocalDate,
    val to: LocalDate,
    val halfDay: Boolean,
    val reason: String
)

sealed interface LeaveError {
    val message: String
    data object EndBeforeStart : LeaveError { override val message = "End date is before the start date" }
    data object NoWorkingDays : LeaveError { override val message = "The selected dates are all weekends or holidays" }
    data object HalfDayNeedsOneDay : LeaveError { override val message = "A half day must start and end on the same date" }
    data object ReasonTooShort : LeaveError { override val message = "Please give a reason (at least ${LeaveRules.MIN_REASON} characters)" }
    data class InPast(val allowedDays: Long) : LeaveError {
        override val message = if (allowedDays == 0L) "Leave cannot start in the past" else "Sick leave can be backdated by at most $allowedDays days"
    }
    data class NoticeRequired(val days: Long) : LeaveError { override val message = "Earned leave must be applied at least $days days in advance" }
    data class TooLong(val maxDays: Int) : LeaveError { override val message = "Casual leave is limited to $maxDays working days per request" }
    data class InsufficientBalance(val available: Double, val requested: Double) : LeaveError {
        override val message = "Only ${fmt(available)} day(s) available, ${fmt(requested)} requested"
    }
    data class Overlaps(val other: LeaveRequest) : LeaveError {
        override val message = "Overlaps your ${other.type.label.lowercase()} leave ${other.from} to ${other.to} (${other.status.label.lowercase()})"
    }
}

private fun fmt(d: Double) = if (d % 1.0 == 0.0) d.toInt().toString() else d.toString()

/** Company leave policy. Pure functions: the app and the (mock) server use exactly the same rules. */
object LeaveRules {
    const val MIN_REASON = 5
    const val SICK_BACKDATE_DAYS = 7L
    const val EARNED_NOTICE_DAYS = 3L
    const val CASUAL_MAX_DAYS = 3

    fun isWorkingDay(date: LocalDate, holidays: Collection<Holiday>): Boolean =
        date.dayOfWeek != DayOfWeek.SATURDAY && date.dayOfWeek != DayOfWeek.SUNDAY && holidays.none { it.date == date }

    /** Working days in [from, to] inclusive; a half day counts 0.5. */
    fun workingDays(from: LocalDate, to: LocalDate, halfDay: Boolean, holidays: Collection<Holiday>): Double {
        if (to.isBefore(from)) return 0.0
        var count = 0
        var d = from
        while (!d.isAfter(to)) {
            if (isWorkingDay(d, holidays)) count++
            d = d.plusDays(1)
        }
        return if (halfDay && count == 1) 0.5 else count.toDouble()
    }

    fun overlaps(aFrom: LocalDate, aTo: LocalDate, bFrom: LocalDate, bTo: LocalDate) = !aTo.isBefore(bFrom) && !bTo.isBefore(aFrom)

    /** All problems with the input, empty when it can be submitted. */
    fun validate(
        input: LeaveInput,
        today: LocalDate,
        holidays: Collection<Holiday>,
        balance: LeaveBalance?,
        existing: Collection<LeaveRequest>,
        ignoreId: String? = null
    ): List<LeaveError> {
        val errors = mutableListOf<LeaveError>()
        if (input.to.isBefore(input.from)) return listOf(LeaveError.EndBeforeStart)
        if (input.halfDay && input.from != input.to) errors += LeaveError.HalfDayNeedsOneDay

        val daysAgo = ChronoUnit.DAYS.between(input.from, today)
        when (input.type) {
            LeaveType.SICK -> if (daysAgo > SICK_BACKDATE_DAYS) errors += LeaveError.InPast(SICK_BACKDATE_DAYS)
            else -> if (daysAgo > 0) errors += LeaveError.InPast(0)
        }
        if (input.type == LeaveType.EARNED && ChronoUnit.DAYS.between(today, input.from) < EARNED_NOTICE_DAYS && daysAgo <= 0) {
            errors += LeaveError.NoticeRequired(EARNED_NOTICE_DAYS)
        }

        val days = workingDays(input.from, input.to, input.halfDay, holidays)
        if (days == 0.0) errors += LeaveError.NoWorkingDays
        if (input.type == LeaveType.CASUAL && days > CASUAL_MAX_DAYS) errors += LeaveError.TooLong(CASUAL_MAX_DAYS)
        if (balance != null && days > 0 && days > balance.available) errors += LeaveError.InsufficientBalance(balance.available, days)

        existing.firstOrNull {
            it.id != ignoreId && (it.status == LeaveStatus.PENDING || it.status == LeaveStatus.APPROVED) &&
                overlaps(input.from, input.to, it.from, it.to)
        }?.let { errors += LeaveError.Overlaps(it) }

        if (input.reason.trim().length < MIN_REASON) errors += LeaveError.ReasonTooShort
        return errors
    }

    /** Balances after applying requests: approved count as used, pending as reserved. */
    fun balances(entitlement: Map<LeaveType, Double>, requests: Collection<LeaveRequest>): List<LeaveBalance> =
        LeaveType.entries.map { type ->
            val ofType = requests.filter { it.type == type }
            LeaveBalance(
                type = type,
                total = entitlement[type] ?: 0.0,
                used = ofType.filter { it.status == LeaveStatus.APPROVED }.sumOf { it.days },
                pending = ofType.filter { it.status == LeaveStatus.PENDING }.sumOf { it.days }
            )
        }
}

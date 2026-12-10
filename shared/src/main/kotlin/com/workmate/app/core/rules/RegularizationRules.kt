package com.workmate.app.core.rules

import com.workmate.app.core.model.AttendanceRecord
import com.workmate.app.core.model.Holiday
import com.workmate.app.core.model.LeaveRequest
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.RegularizationRequest
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

data class RegularizationInput(val date: LocalDate, val checkIn: LocalTime, val checkOut: LocalTime, val reason: String)

sealed interface RegularizationError {
    val message: String
    data object NotInPast : RegularizationError { override val message = "Only past days can be corrected" }
    data class TooOld(val days: Long) : RegularizationError { override val message = "Corrections are allowed for the last $days days only" }
    data object NotWorkingDay : RegularizationError { override val message = "That date is a weekend or holiday" }
    data object OnLeave : RegularizationError { override val message = "You were on approved leave that day" }
    data object CheckOutBeforeCheckIn : RegularizationError { override val message = "Check-out must be after check-in" }
    data class TooLong(val hours: Long) : RegularizationError { override val message = "A working day can't be longer than $hours hours" }
    data object AlreadyRequested : RegularizationError { override val message = "A correction for this date is already waiting for approval" }
    data object NothingToChange : RegularizationError { override val message = "These are already the recorded times" }
    data object ReasonTooShort : RegularizationError { override val message = "Please give a reason (at least ${RegularizationRules.MIN_REASON} characters)" }
}

/** Attendance correction policy, shared by the app and the server. */
object RegularizationRules {
    const val MAX_AGE_DAYS = 30L
    const val MAX_HOURS = 16L
    const val MIN_REASON = 5

    fun validate(
        input: RegularizationInput,
        today: LocalDate,
        holidays: Collection<Holiday>,
        recorded: AttendanceRecord?,
        leaves: Collection<LeaveRequest>,
        existing: Collection<RegularizationRequest>,
        zone: java.time.ZoneId
    ): List<RegularizationError> {
        val errors = mutableListOf<RegularizationError>()
        if (!input.date.isBefore(today)) errors += RegularizationError.NotInPast
        if (ChronoUnit.DAYS.between(input.date, today) > MAX_AGE_DAYS) errors += RegularizationError.TooOld(MAX_AGE_DAYS)
        if (!LeaveRules.isWorkingDay(input.date, holidays)) errors += RegularizationError.NotWorkingDay
        if (leaves.any { it.status == LeaveStatus.APPROVED && !it.halfDay && !input.date.isBefore(it.from) && !input.date.isAfter(it.to) }) {
            errors += RegularizationError.OnLeave
        }
        if (!input.checkOut.isAfter(input.checkIn)) errors += RegularizationError.CheckOutBeforeCheckIn
        else if (Duration.between(input.checkIn, input.checkOut).toHours() >= MAX_HOURS) errors += RegularizationError.TooLong(MAX_HOURS)
        if (existing.any { it.date == input.date && it.status == LeaveStatus.PENDING }) errors += RegularizationError.AlreadyRequested
        if (recorded?.checkOut != null) {
            val inT = recorded.checkIn.atZone(zone).toLocalTime().withSecond(0).withNano(0)
            val outT = recorded.checkOut.atZone(zone).toLocalTime().withSecond(0).withNano(0)
            if (inT == input.checkIn && outT == input.checkOut) errors += RegularizationError.NothingToChange
        }
        if (input.reason.trim().length < MIN_REASON) errors += RegularizationError.ReasonTooShort
        return errors
    }
}

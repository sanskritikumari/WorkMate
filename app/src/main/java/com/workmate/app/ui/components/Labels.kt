package com.workmate.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.workmate.app.R
import com.workmate.app.core.model.ExpenseCategory
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.LeaveType
import com.workmate.app.core.model.PresenceStatus
import com.workmate.app.core.model.WorkMode
import com.workmate.app.core.network.AppError
import com.workmate.app.core.rules.ExpenseError
import com.workmate.app.core.rules.LeaveError
import com.workmate.app.core.rules.Money
import com.workmate.app.core.rules.RegularizationError

// Domain enums carry English labels for logs and the server; the UI shows these translated ones.

fun LeaveStatus.res() = when (this) {
    LeaveStatus.PENDING -> R.string.status_pending
    LeaveStatus.APPROVED -> R.string.status_approved
    LeaveStatus.REJECTED -> R.string.status_rejected
    LeaveStatus.CANCELLED -> R.string.status_cancelled
}

fun LeaveType.res() = when (this) {
    LeaveType.CASUAL -> R.string.type_casual
    LeaveType.SICK -> R.string.type_sick
    LeaveType.EARNED -> R.string.type_earned
}

fun ExpenseCategory.res() = when (this) {
    ExpenseCategory.TRAVEL -> R.string.cat_travel
    ExpenseCategory.FOOD -> R.string.cat_food
    ExpenseCategory.ACCOMMODATION -> R.string.cat_accommodation
    ExpenseCategory.INTERNET -> R.string.cat_internet
    ExpenseCategory.OTHER -> R.string.cat_other
}

fun WorkMode.res() = if (this == WorkMode.OFFICE) R.string.mode_office else R.string.mode_remote

fun PresenceStatus.res() = when (this) {
    PresenceStatus.IN_OFFICE -> R.string.presence_in_office
    PresenceStatus.REMOTE -> R.string.presence_remote
    PresenceStatus.ON_LEAVE -> R.string.presence_on_leave
    PresenceStatus.NOT_CHECKED_IN -> R.string.presence_not_in
}

@Composable fun label(s: LeaveStatus) = stringResource(s.res())
@Composable fun label(t: LeaveType) = stringResource(t.res())
@Composable fun label(c: ExpenseCategory) = stringResource(c.res())
@Composable fun label(m: WorkMode) = stringResource(m.res())

/** "1 day", "2.5 days" in the current language. */
@Composable
fun daysText(d: Double): String {
    val n = Format.number(d)
    return LocalContext.current.resources.getQuantityString(R.plurals.days, if (d == 1.0) 1 else 2, n)
}

fun LeaveError.uiText(): UiText = when (this) {
    LeaveError.EndBeforeStart -> UiText.Res(R.string.err_end_before_start)
    LeaveError.NoWorkingDays -> UiText.Res(R.string.err_no_working_days)
    LeaveError.HalfDayNeedsOneDay -> UiText.Res(R.string.err_half_day)
    LeaveError.ReasonTooShort -> UiText.Res(R.string.err_reason, com.workmate.app.core.rules.LeaveRules.MIN_REASON)
    is LeaveError.InPast -> if (allowedDays == 0L) UiText.Res(R.string.err_past) else UiText.Res(R.string.err_sick_backdate, allowedDays.toInt())
    is LeaveError.NoticeRequired -> UiText.Res(R.string.err_notice, days.toInt())
    is LeaveError.TooLong -> UiText.Res(R.string.err_too_long, maxDays)
    is LeaveError.InsufficientBalance -> UiText.Res(R.string.err_balance, Format.number(available), Format.number(requested))
    is LeaveError.Overlaps -> UiText.Res(R.string.err_overlap, Format.day(other.from), Format.day(other.to))
}

fun RegularizationError.uiText(): UiText = when (this) {
    RegularizationError.NotInPast -> UiText.Res(R.string.err_reg_past)
    is RegularizationError.TooOld -> UiText.Res(R.string.err_reg_old, days.toInt())
    RegularizationError.NotWorkingDay -> UiText.Res(R.string.err_reg_weekend)
    RegularizationError.OnLeave -> UiText.Res(R.string.err_reg_leave)
    RegularizationError.CheckOutBeforeCheckIn -> UiText.Res(R.string.err_reg_order)
    is RegularizationError.TooLong -> UiText.Res(R.string.err_reg_long, hours.toInt())
    RegularizationError.AlreadyRequested -> UiText.Res(R.string.err_reg_pending)
    RegularizationError.NothingToChange -> UiText.Res(R.string.err_reg_same)
    RegularizationError.ReasonTooShort -> UiText.Res(R.string.err_reason, com.workmate.app.core.rules.RegularizationRules.MIN_REASON)
}

fun ExpenseError.uiText(): UiText = when (this) {
    ExpenseError.AmountNotPositive -> UiText.Res(R.string.err_exp_amount)
    is ExpenseError.OverLimit -> UiText.Res(R.string.err_exp_limit, UiText.Res(category.res()), Money.format(category.limitPaise))
    ExpenseError.FutureDate -> UiText.Res(R.string.err_exp_future)
    is ExpenseError.TooOld -> UiText.Res(R.string.err_exp_old, days.toInt())
    ExpenseError.ReceiptRequired -> UiText.Res(R.string.err_exp_receipt, Money.format(com.workmate.app.core.rules.ExpenseRules.RECEIPT_REQUIRED_ABOVE_PAISE))
    ExpenseError.DescriptionTooShort -> UiText.Res(R.string.err_exp_description, com.workmate.app.core.rules.ExpenseRules.MIN_DESCRIPTION)
}

/** Generic failures get translated text; anything else is the server's own message. */
fun Throwable.uiText(): UiText = when (this) {
    is AppError.Offline -> UiText.Res(R.string.error_offline)
    is AppError.SessionExpired -> UiText.Res(R.string.error_session)
    else -> UiText.Plain(message ?: "Error")
}

/** "5 min ago", "3 h ago" in the current language. */
@Composable
fun relativeTime(i: java.time.Instant, now: java.time.Instant = java.time.Instant.now()): String {
    val minutes = java.time.Duration.between(i, now).toMinutes()
    return when {
        minutes < 1 -> stringResource(R.string.rel_now)
        minutes < 60 -> stringResource(R.string.rel_minutes, minutes.toInt())
        minutes < 60 * 24 -> stringResource(R.string.rel_hours, (minutes / 60).toInt())
        minutes < 60 * 24 * 7 -> stringResource(R.string.rel_days, (minutes / (60 * 24)).toInt())
        else -> Format.dayYear(i.atZone(java.time.ZoneId.systemDefault()).toLocalDate())
    }
}

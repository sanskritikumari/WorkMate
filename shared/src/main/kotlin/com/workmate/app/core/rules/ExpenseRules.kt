package com.workmate.app.core.rules

import com.workmate.app.core.model.ExpenseCategory
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class ExpenseInput(
    val category: ExpenseCategory,
    val amountPaise: Long,
    val date: LocalDate,
    val description: String,
    val hasReceipt: Boolean
)

sealed interface ExpenseError {
    val message: String
    data object AmountNotPositive : ExpenseError { override val message = "Enter an amount greater than zero" }
    data class OverLimit(val category: ExpenseCategory) : ExpenseError {
        override val message = "${category.label} claims are limited to ${Money.format(category.limitPaise)}"
    }
    data object FutureDate : ExpenseError { override val message = "The expense date can't be in the future" }
    data class TooOld(val days: Long) : ExpenseError { override val message = "Claims must be filed within $days days" }
    data object ReceiptRequired : ExpenseError {
        override val message = "Attach a receipt for claims above ${Money.format(ExpenseRules.RECEIPT_REQUIRED_ABOVE_PAISE)}"
    }
    data object DescriptionTooShort : ExpenseError { override val message = "Describe the expense (at least ${ExpenseRules.MIN_DESCRIPTION} characters)" }
}

/** Reimbursement policy, shared by the app and the server. */
object ExpenseRules {
    const val RECEIPT_REQUIRED_ABOVE_PAISE = 500_00L
    const val MAX_AGE_DAYS = 60L
    const val MIN_DESCRIPTION = 5

    fun validate(input: ExpenseInput, today: LocalDate): List<ExpenseError> {
        val errors = mutableListOf<ExpenseError>()
        if (input.amountPaise <= 0) errors += ExpenseError.AmountNotPositive
        else if (input.amountPaise > input.category.limitPaise) errors += ExpenseError.OverLimit(input.category)
        if (input.date.isAfter(today)) errors += ExpenseError.FutureDate
        else if (ChronoUnit.DAYS.between(input.date, today) > MAX_AGE_DAYS) errors += ExpenseError.TooOld(MAX_AGE_DAYS)
        if (input.amountPaise > RECEIPT_REQUIRED_ABOVE_PAISE && !input.hasReceipt) errors += ExpenseError.ReceiptRequired
        if (input.description.trim().length < MIN_DESCRIPTION) errors += ExpenseError.DescriptionTooShort
        return errors
    }
}

/** Rupee amounts kept as whole paise (never floating point), formatted the Indian way: ₹1,23,456.50 */
object Money {
    fun format(paise: Long): String {
        val negative = paise < 0
        val abs = kotlin.math.abs(paise)
        val rupees = (abs / 100).toString()
        val grouped = if (rupees.length <= 3) rupees else {
            val last3 = rupees.takeLast(3)
            val rest = rupees.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
            "$rest,$last3"
        }
        val p = abs % 100
        return (if (negative) "-" else "") + "₹" + grouped + if (p == 0L) "" else ".%02d".format(java.util.Locale.ROOT, p)
    }

    /** Parses what the user typed ("1,250.5", "₹ 300") into paise; null if it isn't a valid amount. */
    fun parse(text: String): Long? {
        val clean = text.replace("₹", "").replace(",", "").trim()
        if (clean.isEmpty() || !Regex("""\d+(\.\d{1,2})?""").matches(clean)) return null
        val parts = clean.split('.')
        val rupees = parts[0].toLongOrNull() ?: return null
        val paise = parts.getOrNull(1)?.padEnd(2, '0')?.toLong() ?: 0
        if (rupees > 99_99_999) return null
        return rupees * 100 + paise
    }
}

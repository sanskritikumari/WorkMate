package com.workmate.app.ui.components

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Display formatting in one place (current app language, device time zone). Formatters are made per
 * call so that switching the app language takes effect immediately.
 */
object Format {
    private val day get() = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())
    private val dayYear get() = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
    private val shortDay get() = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
    private val time get() = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
    private val month get() = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())

    fun day(d: LocalDate): String = day.format(d)
    fun dayYear(d: LocalDate): String = dayYear.format(d)
    fun time(i: Instant, zone: ZoneId = ZoneId.systemDefault()): String = time.format(i.atZone(zone))
    fun month(m: YearMonth): String = month.format(m)

    fun range(from: LocalDate, to: LocalDate): String = when {
        from == to -> day(from)
        from.year == to.year && from.month == to.month -> "${from.dayOfMonth}–${shortDay.format(to)}"
        else -> "${shortDay.format(from)} – ${shortDay.format(to)}"
    }

    fun days(d: Double): String {
        val n = if (d % 1.0 == 0.0) d.toInt().toString() else String.format(Locale.US, "%.1f", d)
        return if (d == 1.0) "$n day" else "$n days"
    }

    fun number(d: Double): String = if (d % 1.0 == 0.0) d.toInt().toString() else String.format(Locale.US, "%.1f", d)

    fun hours(h: Double): String {
        val totalMin = kotlin.math.round(h * 60).toInt()
        return "${totalMin / 60}h ${"%02d".format(totalMin % 60)}m"
    }

    fun relative(i: Instant, now: Instant = Instant.now()): String {
        val minutes = java.time.Duration.between(i, now).toMinutes()
        return when {
            minutes < 1 -> "just now"
            minutes < 60 -> "$minutes min ago"
            minutes < 60 * 24 -> "${minutes / 60} h ago"
            minutes < 60 * 24 * 7 -> "${minutes / (60 * 24)} d ago"
            else -> dayYear(i.atZone(ZoneId.systemDefault()).toLocalDate())
        }
    }

    fun greeting(hour: Int) = when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
}

package com.workmate.app.core.rules

import com.workmate.app.core.model.AttendanceRecord
import com.workmate.app.core.model.GeoPoint
import com.workmate.app.core.model.LeaveRequest
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.OfficeConfig
import com.workmate.app.core.model.WorkMode
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class GeofenceResult(val mode: WorkMode, val distanceMeters: Int?)

data class MonthSummary(
    val workingDays: Int,          // working days in the month up to today
    val present: Int,
    val office: Int,
    val remote: Int,
    val late: Int,
    val leaveDays: Double,
    val absent: Int,
    val averageHours: Double
)

/** Attendance policy: geofence, lateness, hours, monthly summary. Pure and unit-tested. */
object AttendanceRules {
    private const val EARTH_RADIUS_M = 6_371_000.0

    /** Great-circle distance (haversine formula). */
    fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
        val dLat = Math.toRadians(b.latitude - a.latitude)
        val dLon = Math.toRadians(b.longitude - a.longitude)
        val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sin(dLon / 2).pow(2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(h))
    }

    /** Inside the office radius = OFFICE; outside, or no location fix = REMOTE (which needs a note). */
    fun geofence(location: GeoPoint?, office: OfficeConfig): GeofenceResult {
        location ?: return GeofenceResult(WorkMode.REMOTE, null)
        val d = distanceMeters(location, GeoPoint(office.latitude, office.longitude))
        return GeofenceResult(if (d <= office.radiusMeters) WorkMode.OFFICE else WorkMode.REMOTE, d.roundToInt())
    }

    fun isLate(checkIn: Instant, office: OfficeConfig, zone: ZoneId): Boolean {
        val local = checkIn.atZone(zone).toLocalTime()
        return local.isAfter(office.workdayStart.plusMinutes(office.graceMinutes))
    }

    /** Hours worked; a running day counts up to `now`. */
    fun hoursWorked(record: AttendanceRecord, now: Instant): Double {
        val end = record.checkOut ?: now
        if (end.isBefore(record.checkIn)) return 0.0
        return Duration.between(record.checkIn, end).toMinutes() / 60.0
    }

    fun canCheckIn(today: AttendanceRecord?) = today == null
    fun canCheckOut(today: AttendanceRecord?) = today != null && today.checkOut == null

    fun onApprovedLeave(date: LocalDate, leaves: Collection<LeaveRequest>) =
        leaves.any { it.status == LeaveStatus.APPROVED && !date.isBefore(it.from) && !date.isAfter(it.to) }

    /** The 9:45 reminder fires only on a working day, when not on approved leave and not yet checked in. */
    fun shouldRemind(today: LocalDate, record: AttendanceRecord?, leaves: Collection<LeaveRequest>, office: OfficeConfig): Boolean =
        record == null && LeaveRules.isWorkingDay(today, office.holidays) && !onApprovedLeave(today, leaves)

    fun monthSummary(
        month: YearMonth,
        records: Collection<AttendanceRecord>,
        leaves: Collection<LeaveRequest>,
        office: OfficeConfig,
        today: LocalDate,
        zone: ZoneId,
        now: Instant
    ): MonthSummary {
        val last = minOf(month.atEndOfMonth(), today)
        val inMonth = records.filter { YearMonth.from(it.date) == month && !it.date.isAfter(last) }
        var workingDays = 0
        var absent = 0
        var leaveDays = 0.0
        var d = month.atDay(1)
        while (!d.isAfter(last)) {
            if (LeaveRules.isWorkingDay(d, office.holidays)) {
                workingDays++
                val present = inMonth.any { it.date == d }
                val leave = leaves.firstOrNull { it.status == LeaveStatus.APPROVED && !d.isBefore(it.from) && !d.isAfter(it.to) }
                if (leave != null) leaveDays += if (leave.halfDay) 0.5 else 1.0
                // today is not "absent" yet: the day is not over
                if (!present && leave == null && d != today) absent++
            }
            d = d.plusDays(1)
        }
        val finished = inMonth.filter { it.checkOut != null }
        return MonthSummary(
            workingDays = workingDays,
            present = inMonth.size,
            office = inMonth.count { it.mode == WorkMode.OFFICE },
            remote = inMonth.count { it.mode == WorkMode.REMOTE },
            late = inMonth.count { isLate(it.checkIn, office, zone) },
            leaveDays = leaveDays,
            absent = absent,
            averageHours = if (finished.isEmpty()) 0.0 else finished.sumOf { hoursWorked(it, now) } / finished.size
        )
    }
}

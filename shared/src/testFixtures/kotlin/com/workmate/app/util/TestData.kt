package com.workmate.app.util

import com.workmate.app.core.model.AttendanceRecord
import com.workmate.app.core.model.Holiday
import com.workmate.app.core.model.LeaveRequest
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.LeaveType
import com.workmate.app.core.model.OfficeConfig
import com.workmate.app.core.model.SyncState
import com.workmate.app.core.model.WorkMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

object TestData {
    val ZONE: ZoneId = ZoneId.of("Asia/Kolkata")
    /** Wednesday 9 December 2026 */
    val TODAY: LocalDate = LocalDate.of(2026, 12, 9)
    val CHRISTMAS = Holiday(LocalDate.of(2026, 12, 25), "Christmas")

    val OFFICE = OfficeConfig(
        officeName = "HQ", latitude = 12.9716, longitude = 77.5946, radiusMeters = 200.0,
        workdayStart = LocalTime.of(9, 30), graceMinutes = 15, standardHours = 8.0, holidays = listOf(CHRISTMAS)
    )

    fun at(date: LocalDate, h: Int, m: Int): Instant = date.atTime(h, m).atZone(ZONE).toInstant()

    fun record(date: LocalDate, inH: Int, inM: Int, outH: Int? = null, outM: Int = 0, mode: WorkMode = WorkMode.OFFICE) =
        AttendanceRecord(date, at(date, inH, inM), outH?.let { at(date, it, outM) }, mode, 50, "", SyncState.SYNCED)

    fun leave(
        from: LocalDate, to: LocalDate = from, type: LeaveType = LeaveType.CASUAL, status: LeaveStatus = LeaveStatus.APPROVED,
        days: Double = 1.0, halfDay: Boolean = false, id: String = "L-$from"
    ) = LeaveRequest(id, "E1", "Test", type, from, to, halfDay, days, "reason", status, null, at(from.minusDays(3), 10, 0))
}

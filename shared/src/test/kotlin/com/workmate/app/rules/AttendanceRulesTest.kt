package com.workmate.app.rules

import com.workmate.app.core.model.GeoPoint
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.WorkMode
import com.workmate.app.core.rules.AttendanceRules
import com.workmate.app.util.TestData
import com.workmate.app.util.TestData.OFFICE
import com.workmate.app.util.TestData.TODAY
import com.workmate.app.util.TestData.ZONE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class AttendanceRulesTest {
    private val office = GeoPoint(OFFICE.latitude, OFFICE.longitude)

    @Test fun `haversine distance matches a known value`() {
        // Two points in Bengaluru about 5.2 km apart (checked with an online great-circle calculator)
        val d = AttendanceRules.distanceMeters(GeoPoint(12.9716, 77.5946), GeoPoint(12.9352, 77.6245))
        assertEquals(5_200.0, d, 300.0)
        assertEquals(0.0, AttendanceRules.distanceMeters(office, office), 0.001)
    }

    @Test fun `inside the radius is office, outside is remote`() {
        val near = GeoPoint(OFFICE.latitude + 0.001, OFFICE.longitude)          // ~111 m north
        val far = GeoPoint(OFFICE.latitude + 0.003, OFFICE.longitude)           // ~333 m north
        assertEquals(WorkMode.OFFICE, AttendanceRules.geofence(near, OFFICE).mode)
        assertEquals(111.0, AttendanceRules.geofence(near, OFFICE).distanceMeters!!.toDouble(), 2.0)
        assertEquals(WorkMode.REMOTE, AttendanceRules.geofence(far, OFFICE).mode)
    }

    @Test fun `no location fix means remote with unknown distance`() {
        val r = AttendanceRules.geofence(null, OFFICE)
        assertEquals(WorkMode.REMOTE, r.mode)
        assertNull(r.distanceMeters)
    }

    @Test fun `late only after the grace period`() {
        assertFalse(AttendanceRules.isLate(TestData.at(TODAY, 9, 45), OFFICE, ZONE))   // 9:30 + 15 min exactly
        assertTrue(AttendanceRules.isLate(TestData.at(TODAY, 9, 46), OFFICE, ZONE))
        assertFalse(AttendanceRules.isLate(TestData.at(TODAY, 8, 55), OFFICE, ZONE))
    }

    @Test fun `hours worked for a finished and a running day`() {
        assertEquals(8.5, AttendanceRules.hoursWorked(TestData.record(TODAY, 9, 30, 18, 0), TestData.at(TODAY, 23, 0)), 0.001)
        assertEquals(2.25, AttendanceRules.hoursWorked(TestData.record(TODAY, 9, 30), TestData.at(TODAY, 11, 45)), 0.001)
        // Clock skew: "now" before check-in never gives negative hours
        assertEquals(0.0, AttendanceRules.hoursWorked(TestData.record(TODAY, 9, 30), TestData.at(TODAY, 9, 0)), 0.0)
    }

    @Test fun `check-in and check-out are allowed once each`() {
        assertTrue(AttendanceRules.canCheckIn(null))
        assertFalse(AttendanceRules.canCheckIn(TestData.record(TODAY, 9, 0)))
        assertFalse(AttendanceRules.canCheckOut(null))
        assertTrue(AttendanceRules.canCheckOut(TestData.record(TODAY, 9, 0)))
        assertFalse(AttendanceRules.canCheckOut(TestData.record(TODAY, 9, 0, 18)))
    }

    @Test fun `reminder only on working days without attendance or leave`() {
        assertTrue(AttendanceRules.shouldRemind(TODAY, null, emptyList(), OFFICE))
        assertFalse(AttendanceRules.shouldRemind(TODAY, TestData.record(TODAY, 9, 0), emptyList(), OFFICE))
        assertFalse(AttendanceRules.shouldRemind(LocalDate.of(2026, 12, 12), null, emptyList(), OFFICE))     // Saturday
        assertFalse(AttendanceRules.shouldRemind(TestData.CHRISTMAS.date, null, emptyList(), OFFICE))
        assertFalse(AttendanceRules.shouldRemind(TODAY, null, listOf(TestData.leave(TODAY)), OFFICE))
        assertTrue(AttendanceRules.shouldRemind(TODAY, null, listOf(TestData.leave(TODAY, status = LeaveStatus.PENDING)), OFFICE))
    }

    @Test fun `month summary counts present, late, leave and absent`() {
        // December 2026 up to Wed 9th: working days 1,2,3,4,7,8,9 = 7
        val records = listOf(
            TestData.record(LocalDate.of(2026, 12, 1), 9, 20, 18),
            TestData.record(LocalDate.of(2026, 12, 2), 10, 5, 18),                         // late
            TestData.record(LocalDate.of(2026, 12, 3), 9, 0, 17, 0, WorkMode.REMOTE),
            TestData.record(LocalDate.of(2026, 12, 8), 9, 40, 18, 40),
            TestData.record(TODAY, 9, 10)                                                  // today, still running
        )
        val leaves = listOf(TestData.leave(LocalDate.of(2026, 12, 4)))                     // Fri 4th on leave
        val s = AttendanceRules.monthSummary(YearMonth.of(2026, 12), records, leaves, OFFICE, TODAY, ZONE, TestData.at(TODAY, 12, 0))
        assertEquals(7, s.workingDays)
        assertEquals(5, s.present)
        assertEquals(4, s.office)
        assertEquals(1, s.remote)
        assertEquals(1, s.late)
        assertEquals(1.0, s.leaveDays, 0.0)
        assertEquals(1, s.absent)              // Mon 7th: nothing recorded
        // average over the 4 finished days: 8h40, 7h55, 8h00, 9h00 → 8.3958
        assertEquals((8 + 40 / 60.0 + 7 + 55 / 60.0 + 8 + 9) / 4, s.averageHours, 0.001)
    }

    @Test fun `summary of an empty past month marks every working day absent`() {
        val s = AttendanceRules.monthSummary(YearMonth.of(2026, 11), emptyList(), emptyList(), OFFICE, TODAY, ZONE, TestData.at(TODAY, 12, 0))
        assertEquals(21, s.workingDays)        // November 2026 has 21 weekdays
        assertEquals(21, s.absent)
        assertEquals(0.0, s.averageHours, 0.0)
    }

    @Test fun `half day leave counts half`() {
        val half = TestData.leave(LocalDate.of(2026, 12, 1), halfDay = true, days = 0.5)
        val s = AttendanceRules.monthSummary(YearMonth.of(2026, 12), emptyList(), listOf(half), OFFICE, TODAY, ZONE, TestData.at(TODAY, 12, 0))
        assertEquals(0.5, s.leaveDays, 0.0)
    }
}

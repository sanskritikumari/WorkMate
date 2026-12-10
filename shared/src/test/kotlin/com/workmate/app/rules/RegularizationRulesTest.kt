package com.workmate.app.rules

import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.RegularizationRequest
import com.workmate.app.core.rules.RegularizationError
import com.workmate.app.core.rules.RegularizationInput
import com.workmate.app.core.rules.RegularizationRules
import com.workmate.app.util.TestData
import com.workmate.app.util.TestData.OFFICE
import com.workmate.app.util.TestData.TODAY
import com.workmate.app.util.TestData.ZONE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class RegularizationRulesTest {
    private val monday = LocalDate.of(2026, 12, 7)
    private fun input(date: LocalDate = monday, inT: String = "09:30", outT: String = "18:00", reason: String = "Forgot to check in") =
        RegularizationInput(date, LocalTime.parse(inT), LocalTime.parse(outT), reason)

    private fun errors(i: RegularizationInput, recorded: com.workmate.app.core.model.AttendanceRecord? = null,
                       leaves: List<com.workmate.app.core.model.LeaveRequest> = emptyList(), existing: List<RegularizationRequest> = emptyList()) =
        RegularizationRules.validate(i, TODAY, OFFICE.holidays, recorded, leaves, existing, ZONE)

    @Test fun `a missed past working day can be corrected`() = assertTrue(errors(input()).isEmpty())

    @Test fun `today and future are refused`() {
        assertTrue(errors(input(TODAY)).contains(RegularizationError.NotInPast))
        assertTrue(errors(input(TODAY.plusDays(1))).contains(RegularizationError.NotInPast))
    }

    @Test fun `only the last 30 days`() {
        assertTrue(errors(input(TODAY.minusDays(31))).any { it is RegularizationError.TooOld })
        // 30 days back is Monday 9 Nov 2026, a working day
        assertTrue(errors(input(TODAY.minusDays(30))).isEmpty())
    }

    @Test fun `weekends and holidays are refused`() {
        assertTrue(errors(input(LocalDate.of(2026, 12, 6))).contains(RegularizationError.NotWorkingDay))
    }

    @Test fun `full-day approved leave blocks a correction, half day does not`() {
        assertTrue(errors(input(), leaves = listOf(TestData.leave(monday))).contains(RegularizationError.OnLeave))
        assertTrue(errors(input(), leaves = listOf(TestData.leave(monday, halfDay = true, days = 0.5))).isEmpty())
        assertTrue(errors(input(), leaves = listOf(TestData.leave(monday, status = LeaveStatus.REJECTED))).isEmpty())
    }

    @Test fun `times must make sense`() {
        assertTrue(errors(input(inT = "18:00", outT = "09:00")).contains(RegularizationError.CheckOutBeforeCheckIn))
        assertTrue(errors(input(inT = "09:00", outT = "09:00")).contains(RegularizationError.CheckOutBeforeCheckIn))
        assertTrue(errors(input(inT = "06:00", outT = "22:30")).any { it is RegularizationError.TooLong })
    }

    @Test fun `one pending correction per date`() {
        val pending = RegularizationRequest("r", "E1", "T", monday, LocalTime.of(9, 0), LocalTime.of(18, 0), "x", LeaveStatus.PENDING, null, TestData.at(TODAY, 9, 0))
        assertTrue(errors(input(), existing = listOf(pending)).contains(RegularizationError.AlreadyRequested))
        assertTrue(errors(input(), existing = listOf(pending.copy(status = LeaveStatus.REJECTED))).isEmpty())
    }

    @Test fun `correcting to the same times is pointless`() {
        val recorded = TestData.record(monday, 9, 30, 18, 0)
        assertEquals(listOf(RegularizationError.NothingToChange), errors(input(), recorded = recorded))
        assertTrue(errors(input(outT = "19:00"), recorded = recorded).isEmpty())
    }

    @Test fun `reason is required`() = assertTrue(errors(input(reason = " ok ")).contains(RegularizationError.ReasonTooShort))
}

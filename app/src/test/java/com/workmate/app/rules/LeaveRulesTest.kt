package com.workmate.app.rules

import com.workmate.app.core.model.LeaveBalance
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.LeaveType
import com.workmate.app.core.rules.LeaveError
import com.workmate.app.core.rules.LeaveInput
import com.workmate.app.core.rules.LeaveRules
import com.workmate.app.util.TestData
import com.workmate.app.util.TestData.CHRISTMAS
import com.workmate.app.util.TestData.TODAY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LeaveRulesTest {
    private val holidays = listOf(CHRISTMAS)
    private val plenty = LeaveBalance(LeaveType.CASUAL, 12.0, 0.0, 0.0)

    private fun input(type: LeaveType = LeaveType.CASUAL, from: LocalDate = TODAY.plusDays(1), to: LocalDate = from, half: Boolean = false, reason: String = "Family function") =
        LeaveInput(type, from, to, half, reason)

    private fun errors(i: LeaveInput, balance: LeaveBalance? = plenty, existing: List<com.workmate.app.core.model.LeaveRequest> = emptyList()) =
        LeaveRules.validate(i, TODAY, holidays, balance, existing)

    // ---- working days

    @Test fun `weekdays count, weekends do not`() {
        // Mon 7 Dec – Sun 13 Dec 2026 → 5 working days
        assertEquals(5.0, LeaveRules.workingDays(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 13), false, holidays), 0.0)
    }

    @Test fun `public holiday is not a working day`() {
        // Mon 21 – Fri 25 Dec: Christmas on Friday → 4
        assertEquals(4.0, LeaveRules.workingDays(LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 25), false, holidays), 0.0)
        assertFalse(LeaveRules.isWorkingDay(CHRISTMAS.date, holidays))
    }

    @Test fun `half day counts 0_5 and end before start counts 0`() {
        assertEquals(0.5, LeaveRules.workingDays(TODAY, TODAY, true, holidays), 0.0)
        assertEquals(0.0, LeaveRules.workingDays(TODAY, TODAY.minusDays(1), false, holidays), 0.0)
    }

    @Test fun `half day on a weekend is zero`() {
        val saturday = LocalDate.of(2026, 12, 12)
        assertEquals(0.0, LeaveRules.workingDays(saturday, saturday, true, holidays), 0.0)
    }

    // ---- validation

    @Test fun `valid casual leave has no errors`() = assertTrue(errors(input()).isEmpty())

    @Test fun `end before start is the only error reported`() =
        assertEquals(listOf(LeaveError.EndBeforeStart), errors(input(from = TODAY.plusDays(3), to = TODAY.plusDays(1))))

    @Test fun `casual leave cannot start in the past`() =
        assertTrue(errors(input(from = TODAY.minusDays(1))).contains(LeaveError.InPast(0)))

    @Test fun `sick leave may be backdated up to 7 days but not 8`() {
        assertTrue(errors(input(LeaveType.SICK, from = TODAY.minusDays(7), to = TODAY.minusDays(7))).none { it is LeaveError.InPast })
        assertTrue(errors(input(LeaveType.SICK, from = TODAY.minusDays(8), to = TODAY.minusDays(8))).contains(LeaveError.InPast(7)))
    }

    @Test fun `earned leave needs 3 days notice`() {
        val b = LeaveBalance(LeaveType.EARNED, 18.0, 0.0, 0.0)
        assertTrue(errors(input(LeaveType.EARNED, from = TODAY.plusDays(2)), b).contains(LeaveError.NoticeRequired(3)))
        assertTrue(errors(input(LeaveType.EARNED, from = TODAY.plusDays(5)), b).isEmpty())   // Mon 14 Dec
    }

    @Test fun `casual leave longer than 3 working days is refused`() {
        // Thu 10 – Tue 15 Dec = 4 working days
        assertTrue(errors(input(from = TODAY.plusDays(1), to = TODAY.plusDays(6))).contains(LeaveError.TooLong(3)))
        // Fri 11 – Tue 15 = 3 working days (weekend in between does not count)
        assertTrue(errors(input(from = TODAY.plusDays(2), to = TODAY.plusDays(6))).none { it is LeaveError.TooLong })
    }

    @Test fun `only weekend selected means no working days`() {
        val sat = LocalDate.of(2026, 12, 12)
        assertTrue(errors(input(from = sat, to = sat.plusDays(1))).contains(LeaveError.NoWorkingDays))
    }

    @Test fun `half day must be a single date`() =
        assertTrue(errors(input(from = TODAY.plusDays(1), to = TODAY.plusDays(2), half = true)).contains(LeaveError.HalfDayNeedsOneDay))

    @Test fun `insufficient balance includes pending days`() {
        val tight = LeaveBalance(LeaveType.CASUAL, 12.0, 10.0, 1.5)        // 0.5 available
        val e = errors(input(), tight)
        assertTrue(e.any { it is LeaveError.InsufficientBalance && it.available == 0.5 && it.requested == 1.0 })
        assertTrue(errors(input(half = true), tight).none { it is LeaveError.InsufficientBalance })   // a half day still fits
    }

    @Test fun `overlap with pending or approved leave is refused, cancelled and rejected are ignored`() {
        val day = TODAY.plusDays(1)
        listOf(LeaveStatus.PENDING, LeaveStatus.APPROVED).forEach { s ->
            assertTrue(errors(input(from = day), existing = listOf(TestData.leave(day, status = s))).any { it is LeaveError.Overlaps })
        }
        listOf(LeaveStatus.CANCELLED, LeaveStatus.REJECTED).forEach { s ->
            assertTrue(errors(input(from = day), existing = listOf(TestData.leave(day, status = s))).none { it is LeaveError.Overlaps })
        }
    }

    @Test fun `editing a request ignores itself for overlap`() {
        val day = TODAY.plusDays(1)
        val existing = TestData.leave(day, status = LeaveStatus.PENDING, id = "same")
        assertTrue(LeaveRules.validate(input(from = day), TODAY, holidays, plenty, listOf(existing), ignoreId = "same").isEmpty())
    }

    @Test fun `reason must have at least 5 characters ignoring spaces`() {
        assertTrue(errors(input(reason = "   abc   ")).contains(LeaveError.ReasonTooShort))
        assertTrue(errors(input(reason = "Fever")).none { it == LeaveError.ReasonTooShort })
    }

    @Test fun `ranges overlap including touching edges`() {
        val d = TODAY
        assertTrue(LeaveRules.overlaps(d, d.plusDays(2), d.plusDays(2), d.plusDays(4)))
        assertFalse(LeaveRules.overlaps(d, d.plusDays(1), d.plusDays(2), d.plusDays(4)))
    }

    // ---- balances

    @Test fun `balances count approved as used and pending as reserved`() {
        val requests = listOf(
            TestData.leave(TODAY.minusDays(10), status = LeaveStatus.APPROVED, days = 2.0, id = "a"),
            TestData.leave(TODAY.plusDays(5), status = LeaveStatus.PENDING, days = 1.0, id = "b"),
            TestData.leave(TODAY.plusDays(8), status = LeaveStatus.CANCELLED, days = 3.0, id = "c"),
            TestData.leave(TODAY.plusDays(9), type = LeaveType.SICK, status = LeaveStatus.REJECTED, days = 1.0, id = "d")
        )
        val b = LeaveRules.balances(mapOf(LeaveType.CASUAL to 12.0, LeaveType.SICK to 10.0), requests)
        val casual = b.first { it.type == LeaveType.CASUAL }
        assertEquals(2.0, casual.used, 0.0)
        assertEquals(1.0, casual.pending, 0.0)
        assertEquals(9.0, casual.available, 0.0)
        assertEquals(10.0, b.first { it.type == LeaveType.SICK }.available, 0.0)
        assertEquals(0.0, b.first { it.type == LeaveType.EARNED }.total, 0.0)      // no entitlement given
    }

    @Test fun `every error has a readable message`() {
        val all = listOf(
            LeaveError.EndBeforeStart, LeaveError.NoWorkingDays, LeaveError.HalfDayNeedsOneDay, LeaveError.ReasonTooShort,
            LeaveError.InPast(0), LeaveError.InPast(7), LeaveError.NoticeRequired(3), LeaveError.TooLong(3),
            LeaveError.InsufficientBalance(1.5, 2.0), LeaveError.Overlaps(TestData.leave(TODAY))
        )
        all.forEach { assertTrue(it.message, it.message.length > 10) }
        assertEquals("Only 1.5 day(s) available, 2 requested", LeaveError.InsufficientBalance(1.5, 2.0).message)
    }
}

package com.workmate.app.server

import com.workmate.app.core.model.Holiday
import com.workmate.app.core.network.AnnouncementDto
import com.workmate.app.core.network.AttendanceDto
import com.workmate.app.core.network.ExpenseDto
import com.workmate.app.core.network.HolidayDto
import com.workmate.app.core.network.LeaveRequestDto
import com.workmate.app.core.network.OfficeConfigDto
import com.workmate.app.core.network.RegularizationDto
import com.workmate.app.core.network.UserDto
import com.workmate.app.core.rules.LeaveRules
import com.workmate.app.core.util.TimeProvider
import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random

/**
 * Demo company used by the demo app and by the server's "demo" profile: one engineering team
 * (Priya manages Asha, Rahul and Kiran) plus colleagues for the directory, about four weeks of
 * attendance relative to today, and a few requests waiting for approval.
 */
object DemoData {
    const val PASSWORD = "demo123"
    const val OFFICE_LAT = 12.9716
    const val OFFICE_LNG = 77.5946
    const val HOME_LAT = 12.9352            // ~5 km away: outside the geofence
    const val HOME_LNG = 77.6245
    const val RADIUS_M = 200.0

    /** [passwordHash] lets the server store a BCrypt hash; the demo app compares plain text. */
    fun seed(time: TimeProvider, passwordHash: String = PASSWORD): StoreState {
        val today = time.today()
        val zone = time.zone()
        fun u(id: String, name: String, role: String, title: String, dept: String, manager: String?, managerId: String?, phone: String, city: String) =
            StoredUser(UserDto(id, name, "${name.lowercase().replace(' ', '.')}@workmate.example", role, title, dept, manager, phone, city), managerId, passwordHash)

        val users = listOf(
            u("E1001", "Asha Verma", "EMPLOYEE", "Software Engineer", "Mobile Engineering", "Priya Nair", "M2001", "+91 98450 11001", "Bengaluru"),
            u("E1002", "Rahul Mehta", "EMPLOYEE", "QA Engineer", "Mobile Engineering", "Priya Nair", "M2001", "+91 98450 11002", "Bengaluru"),
            u("E1003", "Kiran Rao", "EMPLOYEE", "UI Designer", "Mobile Engineering", "Priya Nair", "M2001", "+91 98450 11003", "Bengaluru"),
            u("M2001", "Priya Nair", "MANAGER", "Engineering Manager", "Mobile Engineering", "Arjun Iyer", "M3001", "+91 98450 12001", "Bengaluru"),
            u("M3001", "Arjun Iyer", "MANAGER", "Director, Digital", "Digital Delivery", null, null, "+91 98450 13001", "Bengaluru"),
            u("E2001", "Vikram Shah", "EMPLOYEE", "Data Analyst", "Analytics", "Neha Kapoor", "M2002", "+91 98220 21001", "Pune"),
            u("E2002", "Fatima Sheikh", "EMPLOYEE", "Data Engineer", "Analytics", "Neha Kapoor", "M2002", "+91 98220 21002", "Pune"),
            u("M2002", "Neha Kapoor", "MANAGER", "Analytics Lead", "Analytics", "Arjun Iyer", "M3001", "+91 98220 22001", "Pune"),
            u("E3001", "Ananya Das", "EMPLOYEE", "HR Business Partner", "Human Resources", "Sanjay Gupta", "M2003", "+91 99000 31001", "Hyderabad"),
            u("E3002", "Rohan Kulkarni", "EMPLOYEE", "IT Support Engineer", "IT Services", "Sanjay Gupta", "M2003", "+91 99000 31002", "Hyderabad"),
            u("M2003", "Sanjay Gupta", "MANAGER", "Head of People Operations", "Human Resources", "Arjun Iyer", "M3001", "+91 99000 32001", "Hyderabad"),
            u("E4001", "Meera Pillai", "EMPLOYEE", "Finance Executive", "Finance", "Sanjay Gupta", "M2003", "+91 99000 41001", "Chennai")
        )
        val holidays = listOf(
            "2026-01-26" to "Republic Day", "2026-08-15" to "Independence Day", "2026-10-02" to "Gandhi Jayanti",
            "2026-11-09" to "Diwali", "2026-12-25" to "Christmas", "2027-01-01" to "New Year's Day",
            "2027-01-26" to "Republic Day", "2027-03-22" to "Holi", "2027-08-16" to "Independence Day (observed)"
        ).map { HolidayDto(it.first, it.second) }
        val holidayModels = holidays.map { Holiday(LocalDate.parse(it.date), it.name) }

        fun workingDaysBack(n: Int): List<LocalDate> {
            val out = mutableListOf<LocalDate>(); var d = today.minusDays(1)
            while (out.size < n) {
                if (LeaveRules.isWorkingDay(d, holidayModels)) out += d
                d = d.minusDays(1)
            }
            return out
        }
        fun workingDayAhead(n: Int): LocalDate {
            var d = today; var c = 0
            while (true) {
                d = d.plusDays(1)
                if (LeaveRules.isWorkingDay(d, holidayModels) && ++c == n) return d
            }
        }
        fun at(day: LocalDate, h: Int, m: Int) = day.atTime(h, m).atZone(zone).toInstant().toString()

        val past = workingDaysBack(20)
        val ashaLeaveDay = past[6]
        val ashaMissedDay = past[2]          // a day Asha forgot to check in: shows "Fix" in the app
        val leaves = mutableListOf(
            LeaveRequestDto("seed-l1", "E1001", "Asha Verma", "CASUAL", ashaLeaveDay.toString(), ashaLeaveDay.toString(), false, 1.0,
                "Family function", "APPROVED", "Enjoy!", at(ashaLeaveDay.minusDays(5), 10, 0)),
            LeaveRequestDto("seed-l2", "E1002", "Rahul Mehta", "EARNED", workingDayAhead(6).toString(), workingDayAhead(7).toString(), false, 2.0,
                "Trip to hometown", "PENDING", null, at(today.minusDays(1), 16, 20)),
            LeaveRequestDto("seed-l3", "E1003", "Kiran Rao", "SICK", today.toString(), today.toString(), false, 1.0,
                "Fever, resting at home", "PENDING", null, at(today, 8, 5)),
            LeaveRequestDto("seed-l4", "E1003", "Kiran Rao", "CASUAL", workingDayAhead(3).toString(), workingDayAhead(3).toString(), false, 1.0,
                "Bank work", "APPROVED", null, at(today.minusDays(2), 11, 0))
        )

        val attendance = mutableMapOf<String, MutableList<AttendanceDto>>()
        listOf("E1001", "E1002", "E1003").forEachIndexed { i, uid ->
            val rnd = Random(uid.hashCode() + today.toEpochDay().toInt())
            attendance[uid] = past.filter { !(uid == "E1001" && (it == ashaLeaveDay || it == ashaMissedDay)) }.map { day ->
                val remote = rnd.nextInt(5) == 0
                val minutesIn = 9 * 60 + 5 + rnd.nextInt(45) + (if (rnd.nextInt(8) == 0) 30 else 0)
                val checkIn = day.atTime(LocalTime.of(minutesIn / 60, minutesIn % 60)).atZone(zone).toInstant()
                val checkOut = checkIn.plusSeconds((8 * 3600 + rnd.nextInt(90) * 60 - 1800).toLong())
                AttendanceDto(day.toString(), checkIn.toString(), checkOut.toString(), if (remote) "REMOTE" else "OFFICE",
                    if (remote) 5000 + i * 700 else 20 + rnd.nextInt(120), if (remote) "Working from home" else "")
            }.sortedBy { it.date }.toMutableList()
        }
        attendance["E1002"]!! += AttendanceDto(today.toString(), at(today, 9, 12), null, "OFFICE", 45, "")

        val regDay = past[4]
        val regularizations = mutableListOf(
            RegularizationDto("seed-r1", "E1002", "Rahul Mehta", regDay.toString(), "09:20", "18:40",
                "Badge reader was down, checked in late in the app", "PENDING", null, at(today.minusDays(1), 10, 30))
        )
        val expenses = mutableListOf(
            ExpenseDto("seed-x1", "E1001", "Asha Verma", "TRAVEL", 1_284_50, past[3].toString(), "Cab to client office", true,
                "APPROVED", null, at(past[3], 19, 0)),
            ExpenseDto("seed-x2", "E1002", "Rahul Mehta", "INTERNET", 899_00, past[1].toString(), "Home broadband, November", true,
                "PENDING", null, at(past[1], 20, 15))
        )
        val receipts = mutableMapOf("seed-x1" to SAMPLE_RECEIPT, "seed-x2" to SAMPLE_RECEIPT)

        val announcements = listOf(
            AnnouncementDto("a1", "Year-end townhall on Friday",
                "Join the leadership team in the main auditorium at 4 PM, or on the live stream. " +
                    "Questions can be submitted in advance on the intranet.",
                "Internal Communications", time.now().minusSeconds(3600 * 5).toString(), pinned = true),
            AnnouncementDto("a2", "Security awareness training due",
                "Please finish the annual information security module before the end of the month. It takes about 25 minutes.",
                "Information Security", time.now().minusSeconds(3600 * 30).toString()),
            AnnouncementDto("a3", "New cafeteria menu", "The cafeteria now serves millet-based breakfast options and a salad bar at lunch.",
                "Facilities", time.now().minusSeconds(3600 * 72).toString())
        )

        return StoreState(
            users = users,
            office = OfficeConfigDto("WorkMate HQ, Bengaluru", OFFICE_LAT, OFFICE_LNG, RADIUS_M, "09:30", 15, 8.0, holidays),
            holidays = holidays,
            entitlements = mapOf("CASUAL" to 12.0, "SICK" to 10.0, "EARNED" to 18.0),
            announcements = announcements,
            attendance = attendance, leaves = leaves, regularizations = regularizations, expenses = expenses, receipts = receipts
        )
    }

    /** A small generated JPEG of a cab receipt, standing in for seeded receipt photos. */
    const val SAMPLE_RECEIPT =
        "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"
}

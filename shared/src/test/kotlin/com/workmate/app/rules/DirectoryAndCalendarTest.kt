package com.workmate.app.rules

import com.workmate.app.core.model.Person
import com.workmate.app.core.rules.CalendarRules
import com.workmate.app.core.rules.DirectorySearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class DirectoryAndCalendarTest {
    private val people = listOf(
        Person("E1001", "Asha Verma", "Software Engineer", "Mobile Engineering", "a@x", "+91", "Bengaluru", "Priya Nair"),
        Person("E2001", "Vikram Shah", "Data Analyst", "Analytics", "v@x", "+91", "Pune", null),
        Person("E2002", "Ashok Kumar", "HR Partner", "Human Resources", "k@x", "+91", "Bengaluru", null)
    )

    @Test fun `search matches name, id, department and location, every word must match`() {
        assertEquals(listOf("E1001", "E2002"), DirectorySearch.search(people, "ash").map { it.id })
        assertEquals(listOf("E2001"), DirectorySearch.search(people, "pune").map { it.id })
        assertEquals(listOf("E1001"), DirectorySearch.search(people, "mobile bengaluru").map { it.id })
        assertEquals(listOf("E2002"), DirectorySearch.search(people, "e2002").map { it.id })
        assertEquals(3, DirectorySearch.search(people, "  ").size)
        assertTrue(DirectorySearch.search(people, "nobody").isEmpty())
    }

    @Test fun `names starting with the query come first`() {
        assertEquals("Ashok Kumar", DirectorySearch.search(people, "kumar").first().name)
        assertEquals(listOf("Asha Verma", "Ashok Kumar"), DirectorySearch.search(people, "as").map { it.name })
    }

    @Test fun `initials`() = assertEquals("AV", people[0].initials)

    @Test fun `month grid starts on Monday and fills whole weeks`() {
        val dec = CalendarRules.monthGrid(YearMonth.of(2026, 12))     // 1 Dec 2026 is a Tuesday
        assertEquals(35, dec.size)
        assertNull(dec[0])
        assertEquals(LocalDate.of(2026, 12, 1), dec[1])
        assertEquals(LocalDate.of(2026, 12, 31), dec[31])
        assertNull(dec[34])
        val feb = CalendarRules.monthGrid(YearMonth.of(2027, 2))      // 1 Feb 2027 is a Monday, 28 days
        assertEquals(28, feb.size)
        assertEquals(LocalDate.of(2027, 2, 1), feb[0])
    }
}

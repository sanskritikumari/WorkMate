package com.workmate.app.core.rules

import com.workmate.app.core.model.Person
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

object DirectorySearch {
    /** Every word of the query must match the name, ID, designation, department or location. */
    fun matches(p: Person, query: String): Boolean {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val haystack = listOf(p.name, p.id, p.designation, p.department, p.location).joinToString(" ").lowercase()
        return words.all { haystack.contains(it) }
    }

    fun search(people: List<Person>, query: String): List<Person> =
        people.filter { matches(it, query) }.sortedWith(compareBy({ !it.name.lowercase().startsWith(query.trim().lowercase()) }, { it.name }))
}

object CalendarRules {
    /** The month as whole weeks starting on Monday; days outside the month are null. */
    fun monthGrid(month: YearMonth, firstDay: DayOfWeek = DayOfWeek.MONDAY): List<LocalDate?> {
        val first = month.atDay(1)
        val lead = (first.dayOfWeek.value - firstDay.value + 7) % 7
        val cells = MutableList<LocalDate?>(lead) { null }
        for (d in 1..month.lengthOfMonth()) cells += month.atDay(d)
        while (cells.size % 7 != 0) cells += null
        return cells
    }
}

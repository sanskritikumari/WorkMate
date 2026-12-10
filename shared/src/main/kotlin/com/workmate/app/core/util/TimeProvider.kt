package com.workmate.app.core.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Every "now" goes through here, so business rules can be tested at any date and time. */
interface TimeProvider {
    fun now(): Instant
    fun zone(): ZoneId
    fun today(): LocalDate = now().atZone(zone()).toLocalDate()
}

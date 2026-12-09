package com.workmate.app.util

import com.workmate.app.core.util.TimeProvider
import java.time.Instant
import java.time.ZoneId

/** A clock the test controls. Starts on Wednesday 9 December 2026, 10:00 IST. */
class TestTime(var current: Instant = TestData.at(TestData.TODAY, 10, 0), private val z: ZoneId = TestData.ZONE) : TimeProvider {
    override fun now(): Instant = current
    override fun zone(): ZoneId = z
    fun advanceMinutes(m: Long) { current = current.plusSeconds(m * 60) }
}

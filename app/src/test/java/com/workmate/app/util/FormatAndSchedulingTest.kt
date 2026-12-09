package com.workmate.app.util

import com.workmate.app.core.network.AppError
import com.workmate.app.core.network.toAppError
import com.workmate.app.core.security.AppLock
import com.workmate.app.core.work.WorkScheduler
import com.workmate.app.ui.components.Format
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.time.LocalTime
import java.time.ZonedDateTime

class FormatAndSchedulingTest {
    @Test fun `reminder delay lands on the next 9_45`() {
        val zone = TestData.ZONE
        val before = ZonedDateTime.of(2026, 12, 9, 8, 0, 0, 0, zone)
        assertEquals(105, WorkScheduler.delayUntil(before, LocalTime.of(9, 45)).toMinutes())
        val after = ZonedDateTime.of(2026, 12, 9, 10, 0, 0, 0, zone)
        assertEquals(23 * 60 + 45, WorkScheduler.delayUntil(after, LocalTime.of(9, 45)).toMinutes())
        val exactly = ZonedDateTime.of(2026, 12, 9, 9, 45, 0, 0, zone)
        assertEquals(24 * 60, WorkScheduler.delayUntil(exactly, LocalTime.of(9, 45)).toMinutes())
    }

    @Test fun `app locks only after 30 seconds in the background`() {
        val t = TestData.at(TestData.TODAY, 10, 0)
        assertFalse(AppLock.shouldLock(true, true, t, t.plusSeconds(29)))
        assertTrue(AppLock.shouldLock(true, true, t, t.plusSeconds(30)))
        assertFalse(AppLock.shouldLock(false, true, t, t.plusSeconds(300)))
        assertFalse(AppLock.shouldLock(true, false, t, t.plusSeconds(300)))
    }

    @Test fun `formatting helpers`() {
        assertEquals("1 day", Format.days(1.0))
        assertEquals("2.5 days", Format.days(2.5))
        assertEquals("8h 05m", Format.hours(8 + 5 / 60.0))
        assertEquals("12", Format.number(12.0))
        assertEquals("Good morning", Format.greeting(9))
        assertEquals("Good afternoon", Format.greeting(13))
        assertEquals("Good evening", Format.greeting(20))
    }

    private fun http(code: Int, body: String) = HttpException(Response.error<Any>(code, body.toResponseBody("application/json".toMediaType())))

    @Test fun `HTTP and network failures map to app errors with the server's message`() {
        assertTrue(IOException("boom").toAppError() is AppError.Offline)
        val conflict = http(409, """{"code":"ALREADY_DECIDED","message":"This request is already approved"}""").toAppError()
        assertTrue(conflict is AppError.Conflict)
        assertEquals("This request is already approved", conflict.message)
        assertTrue(http(422, """{"code":"X","message":"Nope"}""").toAppError() is AppError.Validation)
        assertTrue(http(401, """{"code":"X","message":"bad"}""").toAppError() is AppError.SessionExpired)
        assertTrue(http(404, "not json").toAppError() is AppError.NotFound)
        assertTrue(http(500, "oops").toAppError().message.startsWith("Server error 500"))
    }
}

package com.workmate.app.contract

import com.workmate.app.core.network.DecisionDto
import com.workmate.app.core.network.LoginRequest
import com.workmate.app.core.network.NewExpenseDto
import com.workmate.app.core.network.NewLeaveDto
import com.workmate.app.core.network.NewRegularizationDto
import com.workmate.app.core.network.RefreshRequest
import com.workmate.app.core.network.TokenResponse
import com.workmate.app.core.network.WorkMateApi
import com.workmate.app.core.rules.LeaveRules
import com.workmate.app.core.network.toModel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * The app's real Retrofit interface against the real Spring Boot server (started by CI with the
 * demo data). Proves that the app and the server agree on every path, payload and status code.
 * Skipped unless WORKMATE_SERVER_URL is set.
 */
class ServerContractTest {
    private val base = System.getenv("WORKMATE_SERVER_URL")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

    @Before fun requireServer() = assumeTrue("WORKMATE_SERVER_URL not set", !base.isNullOrBlank())

    private fun api(token: String?): WorkMateApi {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().apply { token?.let { header("Authorization", "Bearer $it") } }.build())
        }.build()
        return Retrofit.Builder().baseUrl(base!!).client(client).addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build().create(WorkMateApi::class.java)
    }

    private suspend fun login(id: String) = api(null).login(LoginRequest(id, "demo123"))
    private fun httpCode(block: suspend () -> Unit): Int = runBlocking { try { block(); 200 } catch (e: HttpException) { e.code() } }

    @Test fun `auth - login, me, refresh rotation, logout`() = runBlocking {
        val r = login("E1001")
        assertEquals("Asha Verma", api(r.token).me().name)
        val refreshed = OkHttpClient().newCall(Request.Builder().url(base + "auth/refresh")
            .post(json.encodeToString(RefreshRequest.serializer(), RefreshRequest(r.refreshToken)).toRequestBody("application/json".toMediaType())).build())
            .execute().use { json.decodeFromString(TokenResponse.serializer(), it.body!!.string()) }
        assertNotEquals(r.refreshToken, refreshed.refreshToken)
        assertEquals("E1001", api(refreshed.token).me().id)
        api(refreshed.token).logout(RefreshRequest(refreshed.refreshToken))
        assertEquals(401, httpCode { api(null).login(LoginRequest("E1001", "wrong")) })
    }

    @Test fun `employee and manager - leave round trip with idempotent create and 409 on second decision`() = runBlocking {
        val e = api(login("E1001").token)
        val config = e.config().toModel()
        var day = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(1)
        while (!LeaveRules.isWorkingDay(day, config.holidays)) day = day.plusDays(1)
        val id = UUID.randomUUID().toString()
        val body = NewLeaveDto(id, "CASUAL", day.toString(), day.toString(), true, "Contract test")
        val created = e.applyLeave(body)
        assertEquals(created, e.applyLeave(body))                 // the same request twice = one request
        assertEquals(0.5, created.days, 0.0)

        val m = api(login("M2001").token)
        assertTrue(m.teamRequests("PENDING").any { it.id == id })
        assertEquals("APPROVED", m.decide(id, DecisionDto(true, "ok")).status)
        assertEquals(409, httpCode { m.decide(id, DecisionDto(false, "no")) })
        assertEquals("APPROVED", e.leaveRequests().single { it.id == id }.status)
        assertEquals(403, httpCode { e.teamToday() })
    }

    @Test fun `corrections, expenses with receipts, directory, calendar`() = runBlocking {
        val e = api(login("E1001").token)
        val zone = ZoneId.of("Asia/Kolkata")
        val month = java.time.YearMonth.now(zone)
        val recorded = (e.attendance(month.toString()) + e.attendance(month.minusMonths(1).toString())).map { it.date }.toSet()
        val holidays = e.config().toModel().holidays
        val missed = generateSequence(LocalDate.now(zone).minusDays(1)) { it.minusDays(1) }.take(25)
            .first { LeaveRules.isWorkingDay(it, holidays) && it.toString() !in recorded }
        val reg = e.applyRegularization(NewRegularizationDto(UUID.randomUUID().toString(), missed.toString(), "09:30", "18:00", "Contract test correction"))
        assertEquals("PENDING", reg.status)

        val receipt = java.util.Base64.getEncoder().encodeToString(ByteArray(1500) { 1 })
        val claim = e.applyExpense(NewExpenseDto(UUID.randomUUID().toString(), "TRAVEL", 800_00, LocalDate.now(zone).toString(), "Contract test cab", receipt))
        assertTrue(claim.hasReceipt)
        val m = api(login("M2001").token)
        assertEquals(receipt, m.receipt(claim.id).jpegBase64)
        assertTrue(m.teamExpenses("PENDING").any { it.id == claim.id })
        assertTrue(m.teamRegularizations("PENDING").any { it.id == reg.id })
        assertEquals(422, httpCode { e.applyExpense(NewExpenseDto(UUID.randomUUID().toString(), "FOOD", 900_00, LocalDate.now(zone).toString(), "No receipt dinner")) })

        assertTrue(e.directory().size >= 12)
        assertTrue(e.teamCalendar(month.toString()).none { it.employeeId == "E1001" })
        assertTrue(m.teamToday().isNotEmpty())
    }
}

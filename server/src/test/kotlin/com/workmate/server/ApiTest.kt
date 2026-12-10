package com.workmate.server

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.workmate.app.core.network.ExpenseDto
import com.workmate.app.core.network.LeaveRequestDto
import com.workmate.app.core.network.LoginResponse
import com.workmate.app.core.network.TokenResponse
import com.workmate.app.util.TestTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.boot.DefaultApplicationArguments
import org.springframework.jdbc.core.JdbcTemplate
import com.workmate.server.demo.DemoSeeder
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.MvcResult
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import org.testcontainers.containers.PostgreSQLContainer
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The real server (Spring Security, JPA, Flyway, PostgreSQL in Docker) on a fixed clock: Wednesday
 * 9 December 2026, 10:00 IST, seeded with the demo company.
 */
@SpringBootTest(properties = ["workmate.demo-data=true", "workmate.jwt-secret=test-secret-0123456789abcdef0123456789"])
@AutoConfigureMockMvc
class ApiTest {
    companion object {
        /** CI provides PostgreSQL as a service container (TEST_DATABASE_URL); locally Testcontainers starts one. */
        private val external: String? = System.getenv("TEST_DATABASE_URL")
        private val container: PostgreSQLContainer<*>? by lazy {
            if (external == null) PostgreSQLContainer("postgres:16-alpine").also { it.start() } else null
        }

        @JvmStatic @DynamicPropertySource
        fun database(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { external ?: container!!.jdbcUrl }
            registry.add("spring.datasource.username") { if (external != null) System.getenv("TEST_DATABASE_USER") ?: "workmate" else container!!.username }
            registry.add("spring.datasource.password") { if (external != null) System.getenv("TEST_DATABASE_PASSWORD") ?: "workmate" else container!!.password }
        }
    }

    @TestConfiguration
    class FixedClock {
        @Bean @Primary fun testTime(): TestTime = TestTime()
    }

    @Autowired lateinit var mvc: MockMvc
    @Autowired lateinit var mapper: ObjectMapper
    @Autowired lateinit var time: TestTime
    @Autowired lateinit var jdbc: JdbcTemplate
    @Autowired lateinit var seeder: DemoSeeder

    /** Every test starts from the freshly seeded demo company at the same moment. */
    @BeforeEach fun resetDatabase() {
        time.current = TestTime().now()
        jdbc.execute("truncate table receipts, refresh_tokens, expenses, regularizations, leave_requests, attendance, announcements, holidays, users cascade")
        seeder.run(DefaultApplicationArguments())
    }

    private fun MvcResult.body() = response.contentAsString
    private fun login(id: String, password: String = "demo123"): LoginResponse =
        mapper.readValue(mvc.post("/auth/login") { contentType = MediaType.APPLICATION_JSON; content = """{"employeeId":"$id","password":"$password"}""" }
            .andExpect { status { isOk() } }.andReturn().body())

    private fun postJson(path: String, token: String?, json: String) = mvc.post(path) {
        contentType = MediaType.APPLICATION_JSON; content = json
        token?.let { header("Authorization", "Bearer $it") }
    }.andReturn()

    private fun getAs(path: String, token: String) = mvc.get(path) { header("Authorization", "Bearer $token") }.andReturn()

    @Test fun `login, wrong password, missing and forged tokens`() {
        val r = login("E1001")
        assertEquals("Asha Verma", r.user.name)
        assertEquals(401, postJson("/auth/login", null, """{"employeeId":"E1001","password":"nope"}""").response.status)
        assertEquals(401, mvc.get("/me").andReturn().response.status)
        val forged = getAs("/me", "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJNMjAwMSJ9.invalid")
        assertEquals(401, forged.response.status)
        assertTrue(forged.body().contains("UNAUTHORIZED"))
        assertEquals(200, getAs("/me", r.token).response.status)
    }

    @Test fun `access tokens expire after 15 minutes and refresh tokens rotate`() {
        val r = login("E1001")
        time.advanceMinutes(16)
        assertEquals(401, getAs("/me", r.token).response.status)
        val refreshed: TokenResponse = mapper.readValue(postJson("/auth/refresh", null, """{"refreshToken":"${r.refreshToken}"}""").body())
        assertEquals(200, getAs("/me", refreshed.token).response.status)
        assertNotEquals(r.refreshToken, refreshed.refreshToken)
        // Replaying the old refresh token revokes the session
        assertEquals(401, postJson("/auth/refresh", null, """{"refreshToken":"${r.refreshToken}"}""").response.status)
        assertEquals(401, postJson("/auth/refresh", null, """{"refreshToken":"${refreshed.refreshToken}"}""").response.status)
    }

    @Test fun `employee applies for leave, idempotently, and business rules are enforced`() {
        val t = login("E1001").token
        val body = """{"id":"c-1","type":"CASUAL","from":"2026-12-10","to":"2026-12-10","halfDay":false,"reason":"Doctor appointment"}"""
        assertEquals(201, postJson("/leave/requests", t, body).response.status)
        assertEquals(200, postJson("/leave/requests", t, body).response.status)
        val mine: List<LeaveRequestDto> = mapper.readValue(getAs("/leave/requests", t).body())
        assertEquals(1, mine.count { it.id == "c-1" })
        val tooLong = postJson("/leave/requests", t, """{"id":"c-2","type":"CASUAL","from":"2026-12-14","to":"2026-12-18","halfDay":false,"reason":"Holiday trip"}""")
        assertEquals(422, tooLong.response.status)
        assertTrue(tooLong.body().contains("limited to 3"))
        assertEquals(400, postJson("/leave/requests", t, "{nope").response.status)
    }

    @Test fun `manager decides once, others get 403 or 409`() {
        val e = login("E1001").token
        postJson("/leave/requests", e, """{"id":"c-3","type":"CASUAL","from":"2026-12-10","to":"2026-12-10","halfDay":false,"reason":"Doctor appointment"}""")
        assertEquals(403, postJson("/team/requests/c-3/decision", login("E1002").token, """{"approve":true}""").response.status)
        assertEquals(403, postJson("/team/requests/c-3/decision", login("M2002").token, """{"approve":true}""").response.status)   // another team
        val m = login("M2001").token
        assertEquals(200, postJson("/team/requests/c-3/decision", m, """{"approve":true,"comment":"OK"}""").response.status)
        assertEquals(409, postJson("/team/requests/c-3/decision", m, """{"approve":false,"comment":"Changed my mind"}""").response.status)
    }

    @Test fun `two simultaneous decisions - exactly one wins`() {
        val m1 = login("M2001").token
        val m2 = login("M2001").token          // the same manager on two devices
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        val results = listOf(m1 to "true", m2 to "false").map { (token, approve) ->
            pool.submit<Int> { start.await(); postJson("/team/requests/seed-l2/decision", token, """{"approve":$approve,"comment":"race"}""").response.status }
        }
        start.countDown()
        val codes = results.map { it.get(30, TimeUnit.SECONDS) }.sorted()
        pool.shutdown()
        assertEquals(listOf(200, 409), codes)
    }

    @Test fun `attendance upsert, corrections, expenses with receipts`() {
        val e = login("E1001").token
        val day = """{"date":"2026-12-09","checkIn":"2026-12-09T03:40:00Z","mode":"OFFICE","distanceMeters":30,"note":""}"""
        assertEquals(200, mvc.put("/attendance/2026-12-09") { contentType = MediaType.APPLICATION_JSON; content = day; header("Authorization", "Bearer $e") }.andReturn().response.status)
        assertTrue(getAs("/attendance?month=2026-12", e).body().contains("2026-12-09T03:40:00Z"))

        val receipt = java.util.Base64.getEncoder().encodeToString(ByteArray(3000) { 7 })
        val created = postJson("/expenses", e, """{"id":"x-1","category":"TRAVEL","amountPaise":240000,"date":"2026-12-08","description":"Airport cab","receiptJpegBase64":"$receipt"}""")
        assertEquals(201, created.response.status)
        assertTrue(mapper.readValue<ExpenseDto>(created.body()).hasReceipt)
        val m = login("M2001").token
        assertTrue(getAs("/team/expenses/x-1/receipt", m).body().contains(receipt))
        assertEquals(403, getAs("/team/expenses/x-1/receipt", login("E1002").token).response.status)
        assertEquals(422, postJson("/expenses", e, """{"id":"x-2","category":"FOOD","amountPaise":90000,"date":"2026-12-08","description":"Team dinner"}""").response.status)

        val reg = postJson("/attendance/regularizations", e, """{"id":"r-1","date":"2026-12-07","checkIn":"09:10","checkOut":"18:00","reason":"Wrong times recorded"}""")
        assertEquals(201, reg.response.status)
        assertEquals(200, postJson("/team/regularizations/r-1/decision", m, """{"approve":true}""").response.status)
        assertTrue(getAs("/attendance?month=2026-12", e).body().contains("Regularized"))
    }

    @Test fun `manager views - team today, inbox, calendar, directory`() {
        val m = login("M2001").token
        assertTrue(getAs("/team/today", m).body().contains("IN_OFFICE"))
        assertTrue(getAs("/team/requests?status=PENDING", m).body().contains("seed-l2"))
        assertTrue(getAs("/team/regularizations?status=PENDING", m).body().contains("seed-r1"))
        assertTrue(getAs("/team/expenses?status=PENDING", m).body().contains("seed-x2"))
        assertTrue(getAs("/team/calendar?month=2026-12", m).body().contains("Kiran Rao"))
        assertTrue(getAs("/directory", m).body().contains("Meera Pillai"))
        assertEquals(403, getAs("/team/today", login("E1001").token).response.status)
        assertEquals(200, mvc.get("/actuator/health").andReturn().response.status)
    }
}

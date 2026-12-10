package com.workmate.app.mock

import com.workmate.app.core.network.AttendanceDto
import com.workmate.app.core.network.DecisionDto
import com.workmate.app.core.network.ErrorDto
import com.workmate.app.core.network.NewExpenseDto
import com.workmate.app.core.network.NewLeaveDto
import com.workmate.app.core.network.NewRegularizationDto
import com.workmate.app.core.network.RefreshRequest
import com.workmate.app.core.util.DemoControls
import com.workmate.app.core.util.TimeProvider
import com.workmate.app.server.AccessTokenIssuer
import com.workmate.app.server.ApiResult
import com.workmate.app.server.DemoData
import com.workmate.app.server.InMemoryStore
import com.workmate.app.server.IssuedToken
import com.workmate.app.server.StoreState
import com.workmate.app.server.StoredUser
import com.workmate.app.server.WorkMateService
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import java.io.File
import java.time.Instant
import java.util.UUID

class MockResponse(val code: Int, val body: String)

/**
 * The WorkMate server, running inside the demo app. HTTP routing and opaque access tokens live
 * here; all behaviour comes from the shared [WorkMateService], the same code the Spring Boot
 * server runs. State is saved to a JSON file so it survives restarts and can be shared by the
 * employee and manager accounts on one phone.
 */
class MockBackend(
    private val stateFile: File?,
    private val time: TimeProvider,
    private val json: Json
) : DemoControls {

    companion object { const val ACCESS_TOKEN_SECONDS = 15 * 60L }

    @Volatile var latencyMs: Long = 0
    private val store = InMemoryStore(load() ?: DemoData.seed(time).also { save(it) })

    private val issuer = AccessTokenIssuer { user ->
        val token = "wm_" + UUID.randomUUID().toString().replace("-", "")
        store.state.accessTokens[token] = "${user.id}|${time.now().plusSeconds(ACCESS_TOKEN_SECONDS)}"
        IssuedToken(token, ACCESS_TOKEN_SECONDS)
    }
    private val service = WorkMateService(store, time, { raw, hash -> raw == hash }, issuer)

    override val available = true

    @Synchronized override fun resetDemoData() { store.state = DemoData.seed(time); save(store.state) }

    private fun authenticate(token: String?): StoredUser? {
        val entry = token?.let { store.state.accessTokens[it] } ?: return null
        val (userId, expires) = entry.split('|', limit = 2)
        if (Instant.parse(expires).isBefore(time.now())) return null
        return store.user(userId)
    }

    @Synchronized
    fun handle(method: String, path: String, query: Map<String, String>, body: String?, token: String?): MockResponse {
        val s = path.trim('/').split('/').filter { it.isNotEmpty() }
        val result: MockResponse = try {
            when {
                method == "POST" && s == listOf("auth", "login") -> send(service.login(decode(body)))
                method == "POST" && s == listOf("auth", "refresh") -> send(service.refresh(decode<RefreshRequest>(body).refreshToken))
                else -> {
                    val me = authenticate(token) ?: return error(401, "UNAUTHORIZED", "Missing, invalid or expired token")
                    route(method, s, query, body, me)
                }
            }
        } catch (e: BadRequest) {
            error(400, "BAD_REQUEST", e.message ?: "Bad request")
        }
        if (method != "GET") save(store.state)
        return result
    }

    @Suppress("CyclomaticComplexMethod")      // a flat routing table: one line per endpoint
    private fun route(method: String, s: List<String>, q: Map<String, String>, body: String?, me: StoredUser): MockResponse = when {
        method == "POST" && s == listOf("auth", "logout") -> send(service.logout(decode<RefreshRequest>(body).refreshToken))
        method == "GET" && s == listOf("me") -> send(service.me(me))
        method == "GET" && s == listOf("config") -> send(service.config())
        method == "GET" && s == listOf("announcements") -> send(service.announcements())
        method == "GET" && s == listOf("directory") -> send(service.directory())

        method == "PUT" && s.size == 2 && s[0] == "attendance" && s[1] != "regularizations" -> send(service.putAttendance(me, s[1], decode<AttendanceDto>(body)))
        method == "GET" && s == listOf("attendance") -> send(service.attendance(me, q["month"]))
        method == "GET" && s == listOf("attendance", "regularizations") -> send(service.myRegularizations(me))
        method == "POST" && s == listOf("attendance", "regularizations") -> send(service.applyRegularization(me, decode<NewRegularizationDto>(body)))

        method == "GET" && s == listOf("leave", "balances") -> send(service.leaveBalances(me))
        method == "GET" && s == listOf("leave", "requests") -> send(service.myLeaves(me))
        method == "POST" && s == listOf("leave", "requests") -> send(service.applyLeave(me, decode<NewLeaveDto>(body)))
        method == "POST" && s.size == 4 && s[0] == "leave" && s[1] == "requests" && s[3] == "cancel" -> send(service.cancelLeave(me, s[2]))

        method == "GET" && s == listOf("expenses") -> send(service.myExpenses(me))
        method == "POST" && s == listOf("expenses") -> send(service.applyExpense(me, decode<NewExpenseDto>(body)))

        method == "GET" && s == listOf("team", "requests") -> send(service.teamLeaves(me, q["status"]))
        method == "POST" && s.size == 4 && s[0] == "team" && s[1] == "requests" && s[3] == "decision" -> send(service.decideLeave(me, s[2], decode<DecisionDto>(body)))
        method == "GET" && s == listOf("team", "regularizations") -> send(service.teamRegularizations(me, q["status"]))
        method == "POST" && s.size == 4 && s[0] == "team" && s[1] == "regularizations" && s[3] == "decision" ->
            send(service.decideRegularization(me, s[2], decode<DecisionDto>(body)))
        method == "GET" && s == listOf("team", "expenses") -> send(service.teamExpenses(me, q["status"]))
        method == "POST" && s.size == 4 && s[0] == "team" && s[1] == "expenses" && s[3] == "decision" -> send(service.decideExpense(me, s[2], decode<DecisionDto>(body)))
        method == "GET" && s.size == 4 && s[0] == "team" && s[1] == "expenses" && s[3] == "receipt" -> send(service.receipt(me, s[2]))
        method == "GET" && s == listOf("team", "today") -> send(service.teamToday(me))
        method == "GET" && s == listOf("team", "calendar") -> send(service.teamCalendar(me, q["month"]))
        else -> error(404, "NOT_FOUND", "No route for $method /${s.joinToString("/")}")
    }

    private class BadRequest(message: String) : Exception(message)

    private inline fun <reified T> decode(body: String?): T =
        runCatching { json.decodeFromString<T>(body ?: "") }.getOrElse { throw BadRequest("Malformed JSON body") }

    private inline fun <reified T> send(r: ApiResult<T>): MockResponse = when (r) {
        is ApiResult.Ok -> if (r.value is Unit) MockResponse(r.status, "") else MockResponse(r.status, json.encodeToString(serializer<T>() as KSerializer<T>, r.value))
        is ApiResult.Err -> error(r.status, r.code, r.message)
    }

    private fun error(code: Int, err: String, message: String) = MockResponse(code, json.encodeToString(ErrorDto.serializer(), ErrorDto(err, message)))

    private fun load(): StoreState? = stateFile?.takeIf { it.exists() }?.let {
        runCatching { json.decodeFromString(StoreState.serializer(), it.readText()) }.getOrNull()
    }

    private fun save(s: StoreState) {
        val f = stateFile ?: return
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(json.encodeToString(StoreState.serializer(), s))
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }
}

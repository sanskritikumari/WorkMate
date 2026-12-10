package com.workmate.server.api

import com.workmate.app.core.network.AttendanceDto
import com.workmate.app.core.network.DecisionDto
import com.workmate.app.core.network.ErrorDto
import com.workmate.app.core.network.LoginRequest
import com.workmate.app.core.network.NewExpenseDto
import com.workmate.app.core.network.NewLeaveDto
import com.workmate.app.core.network.NewRegularizationDto
import com.workmate.app.core.network.RefreshRequest
import com.workmate.app.server.ApiResult
import com.workmate.app.server.StoredUser
import com.workmate.app.server.WorkMateService
import com.workmate.server.persistence.JpaStore
import org.slf4j.LoggerFactory
import org.springframework.dao.OptimisticLockingFailureException
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.servlet.resource.NoResourceFoundException

/** Runs each request's work in one database transaction. */
@Service
class Transactions(private val service: WorkMateService, private val store: JpaStore) {
    @Transactional
    fun <T> run(block: WorkMateService.() -> ApiResult<T>): ApiResult<T> = service.block()

    @Transactional
    fun <T> asUser(userId: String, block: WorkMateService.(StoredUser) -> ApiResult<T>): ApiResult<T> {
        val me = store.user(userId) ?: return ApiResult.Err(401, "UNAUTHORIZED", "Unknown user")
        return service.block(me)
    }
}

private fun <T> ApiResult<T>.toResponse(): ResponseEntity<Any> = when (this) {
    is ApiResult.Ok -> if (value is Unit) ResponseEntity.status(status).build() else ResponseEntity.status(status).body(value as Any)
    is ApiResult.Err -> ResponseEntity.status(status).body(ErrorDto(code, message))
}

@RestController
class AuthController(private val tx: Transactions) {
    @PostMapping("/auth/login") fun login(@RequestBody body: LoginRequest) = tx.run { login(body) }.toResponse()
    @PostMapping("/auth/refresh") fun refresh(@RequestBody body: RefreshRequest) = tx.run { refresh(body.refreshToken) }.toResponse()
    @PostMapping("/auth/logout") fun logout(@RequestBody body: RefreshRequest) = tx.run { logout(body.refreshToken) }.toResponse()
}

/** The WorkMate REST API: the same paths and payloads as the app's Retrofit interface. */
@RestController
class WorkMateController(private val tx: Transactions) {
    private fun <T> forUser(jwt: Jwt, block: WorkMateService.(StoredUser) -> ApiResult<T>) = tx.asUser(jwt.subject, block).toResponse()

    @GetMapping("/me") fun me(@AuthenticationPrincipal jwt: Jwt) = forUser(jwt) { me(it) }
    @GetMapping("/config") fun config(@AuthenticationPrincipal jwt: Jwt) = forUser(jwt) { config() }
    @GetMapping("/announcements") fun announcements(@AuthenticationPrincipal jwt: Jwt) = forUser(jwt) { announcements() }
    @GetMapping("/directory") fun directory(@AuthenticationPrincipal jwt: Jwt) = forUser(jwt) { directory() }

    @PutMapping("/attendance/{date}")
    fun putAttendance(@AuthenticationPrincipal jwt: Jwt, @PathVariable date: String, @RequestBody body: AttendanceDto) = forUser(jwt) { putAttendance(it, date, body) }
    @GetMapping("/attendance") fun attendance(@AuthenticationPrincipal jwt: Jwt, @RequestParam month: String?) = forUser(jwt) { attendance(it, month) }
    @GetMapping("/attendance/regularizations") fun regularizations(@AuthenticationPrincipal jwt: Jwt) = forUser(jwt) { myRegularizations(it) }
    @PostMapping("/attendance/regularizations")
    fun applyRegularization(@AuthenticationPrincipal jwt: Jwt, @RequestBody body: NewRegularizationDto) = forUser(jwt) { applyRegularization(it, body) }

    @GetMapping("/leave/balances") fun balances(@AuthenticationPrincipal jwt: Jwt) = forUser(jwt) { leaveBalances(it) }
    @GetMapping("/leave/requests") fun leaves(@AuthenticationPrincipal jwt: Jwt) = forUser(jwt) { myLeaves(it) }
    @PostMapping("/leave/requests") fun applyLeave(@AuthenticationPrincipal jwt: Jwt, @RequestBody body: NewLeaveDto) = forUser(jwt) { applyLeave(it, body) }
    @PostMapping("/leave/requests/{id}/cancel") fun cancelLeave(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: String) = forUser(jwt) { cancelLeave(it, id) }

    @GetMapping("/expenses") fun expenses(@AuthenticationPrincipal jwt: Jwt) = forUser(jwt) { myExpenses(it) }
    @PostMapping("/expenses") fun applyExpense(@AuthenticationPrincipal jwt: Jwt, @RequestBody body: NewExpenseDto) = forUser(jwt) { applyExpense(it, body) }

    @GetMapping("/team/requests") fun teamLeaves(@AuthenticationPrincipal jwt: Jwt, @RequestParam status: String?) = forUser(jwt) { teamLeaves(it, status) }
    @PostMapping("/team/requests/{id}/decision")
    fun decideLeave(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: String, @RequestBody body: DecisionDto) = forUser(jwt) { decideLeave(it, id, body) }
    @GetMapping("/team/regularizations")
    fun teamRegularizations(@AuthenticationPrincipal jwt: Jwt, @RequestParam status: String?) = forUser(jwt) { teamRegularizations(it, status) }
    @PostMapping("/team/regularizations/{id}/decision")
    fun decideRegularization(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: String, @RequestBody body: DecisionDto) = forUser(jwt) { decideRegularization(it, id, body) }
    @GetMapping("/team/expenses") fun teamExpenses(@AuthenticationPrincipal jwt: Jwt, @RequestParam status: String?) = forUser(jwt) { teamExpenses(it, status) }
    @PostMapping("/team/expenses/{id}/decision")
    fun decideExpense(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: String, @RequestBody body: DecisionDto) = forUser(jwt) { decideExpense(it, id, body) }
    @GetMapping("/team/expenses/{id}/receipt") fun receipt(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: String) = forUser(jwt) { receipt(it, id) }
    @GetMapping("/team/today") fun teamToday(@AuthenticationPrincipal jwt: Jwt) = forUser(jwt) { teamToday(it) }
    @GetMapping("/team/calendar") fun teamCalendar(@AuthenticationPrincipal jwt: Jwt, @RequestParam month: String?) = forUser(jwt) { teamCalendar(it, month) }
}

@RestControllerAdvice
class ErrorHandling {
    private val log = LoggerFactory.getLogger(javaClass)

    /** Two people changed the same request at the same moment: the second one loses, like any other conflict. */
    @ExceptionHandler(OptimisticLockingFailureException::class)
    fun conflict(e: OptimisticLockingFailureException) =
        ResponseEntity.status(409).body(ErrorDto("CONCURRENT_UPDATE", "This request was changed by someone else just now. Refresh and try again."))

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun unreadable(e: HttpMessageNotReadableException) = ResponseEntity.status(400).body(ErrorDto("BAD_REQUEST", "Malformed JSON body"))

    @ExceptionHandler(NoResourceFoundException::class)
    fun notFound(e: NoResourceFoundException) = ResponseEntity.status(404).body(ErrorDto("NOT_FOUND", "No route for ${e.resourcePath}"))

    @ExceptionHandler(Exception::class)
    fun unexpected(e: Exception): ResponseEntity<ErrorDto> {
        log.error("Unhandled error", e)
        return ResponseEntity.status(500).body(ErrorDto("INTERNAL", "Something went wrong on the server"))
    }
}

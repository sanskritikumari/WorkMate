package com.workmate.app.core.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/** The WorkMate REST API (served by the in-app mock backend in the "mock" flavor). */
interface WorkMateApi {
    @POST("auth/login") suspend fun login(@Body body: LoginRequest): LoginResponse
    @POST("auth/logout") suspend fun logout(@Body body: RefreshRequest)
    @GET("me") suspend fun me(): UserDto
    @GET("config") suspend fun config(): OfficeConfigDto

    /** Idempotent upsert of one day's attendance: safe to retry after a lost connection. */
    @PUT("attendance/{date}") suspend fun putAttendance(@Path("date") date: String, @Body body: AttendanceDto): AttendanceDto
    @GET("attendance") suspend fun attendance(@Query("month") month: String): List<AttendanceDto>

    @GET("leave/balances") suspend fun leaveBalances(): List<LeaveBalanceDto>
    @GET("leave/requests") suspend fun leaveRequests(): List<LeaveRequestDto>
    /** Idempotent by client id: sending the same request twice creates it once. */
    @POST("leave/requests") suspend fun applyLeave(@Body body: NewLeaveDto): LeaveRequestDto
    @POST("leave/requests/{id}/cancel") suspend fun cancelLeave(@Path("id") id: String): LeaveRequestDto

    @GET("team/requests") suspend fun teamRequests(@Query("status") status: String? = null): List<LeaveRequestDto>
    @POST("team/requests/{id}/decision") suspend fun decide(@Path("id") id: String, @Body body: DecisionDto): LeaveRequestDto
    @GET("team/today") suspend fun teamToday(): List<TeamMemberDto>

    @GET("announcements") suspend fun announcements(): List<AnnouncementDto>
    @GET("directory") suspend fun directory(): List<PersonDto>
    @GET("team/calendar") suspend fun teamCalendar(@Query("month") month: String): List<TeamLeaveDto>

    @GET("attendance/regularizations") suspend fun regularizations(): List<RegularizationDto>
    /** Idempotent by client id, like leave requests. */
    @POST("attendance/regularizations") suspend fun applyRegularization(@Body body: NewRegularizationDto): RegularizationDto
    @GET("team/regularizations") suspend fun teamRegularizations(@Query("status") status: String? = null): List<RegularizationDto>
    @POST("team/regularizations/{id}/decision") suspend fun decideRegularization(@Path("id") id: String, @Body body: DecisionDto): RegularizationDto

    @GET("expenses") suspend fun expenses(): List<ExpenseDto>
    @POST("expenses") suspend fun applyExpense(@Body body: NewExpenseDto): ExpenseDto
    @GET("team/expenses") suspend fun teamExpenses(@Query("status") status: String? = null): List<ExpenseDto>
    @POST("team/expenses/{id}/decision") suspend fun decideExpense(@Path("id") id: String, @Body body: DecisionDto): ExpenseDto
    @GET("team/expenses/{id}/receipt") suspend fun receipt(@Path("id") id: String): ReceiptDto
}

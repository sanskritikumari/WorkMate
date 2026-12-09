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
}

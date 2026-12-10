package com.workmate.server.persistence

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.Version
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

@Entity @Table(name = "users")
class UserEntity(
    @Id var id: String = "",
    var name: String = "",
    var email: String = "",
    var role: String = "EMPLOYEE",
    var designation: String = "",
    var department: String = "",
    @Column(name = "manager_id") var managerId: String? = null,
    @Column(name = "manager_name") var managerName: String? = null,
    var phone: String = "",
    var location: String = "",
    @Column(name = "password_hash") var passwordHash: String = ""
)

@Entity @Table(name = "holidays")
class HolidayEntity(@Id @Column(name = "on_date") var day: LocalDate = LocalDate.MIN, var name: String = "")

@Entity @Table(name = "announcements")
class AnnouncementEntity(
    @Id var id: String = "",
    var title: String = "",
    var body: String = "",
    var author: String = "",
    @Column(name = "published_at") var publishedAt: Instant = Instant.EPOCH,
    var pinned: Boolean = false
)

@Entity @Table(name = "attendance")
class AttendanceEntity(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
    @Column(name = "user_id") var userId: String = "",
    @Column(name = "on_date") var day: LocalDate = LocalDate.MIN,
    @Column(name = "check_in") var checkIn: Instant = Instant.EPOCH,
    @Column(name = "check_out") var checkOut: Instant? = null,
    var mode: String = "OFFICE",
    @Column(name = "distance_m") var distanceMeters: Int? = null,
    var note: String = ""
)

/** Requests use optimistic locking: two managers deciding at once can't both win (the loser gets 409). */
@Entity @Table(name = "leave_requests")
class LeaveRequestEntity(
    @Id var id: String = "",
    @Column(name = "employee_id") var employeeId: String = "",
    @Column(name = "employee_name") var employeeName: String = "",
    var type: String = "",
    @Column(name = "from_date") var fromDate: LocalDate = LocalDate.MIN,
    @Column(name = "to_date") var toDate: LocalDate = LocalDate.MIN,
    @Column(name = "half_day") var halfDay: Boolean = false,
    var days: Double = 0.0,
    var reason: String = "",
    var status: String = "",
    @Column(name = "manager_comment") var managerComment: String? = null,
    @Column(name = "applied_at") var appliedAt: Instant = Instant.EPOCH,
    @Version var version: Long? = null
)

@Entity @Table(name = "regularizations")
class RegularizationEntity(
    @Id var id: String = "",
    @Column(name = "employee_id") var employeeId: String = "",
    @Column(name = "employee_name") var employeeName: String = "",
    @Column(name = "on_date") var day: LocalDate = LocalDate.MIN,
    @Column(name = "check_in") var checkIn: LocalTime = LocalTime.MIDNIGHT,
    @Column(name = "check_out") var checkOut: LocalTime = LocalTime.MIDNIGHT,
    var reason: String = "",
    var status: String = "",
    @Column(name = "manager_comment") var managerComment: String? = null,
    @Column(name = "applied_at") var appliedAt: Instant = Instant.EPOCH,
    @Version var version: Long? = null
)

@Entity @Table(name = "expenses")
class ExpenseEntity(
    @Id var id: String = "",
    @Column(name = "employee_id") var employeeId: String = "",
    @Column(name = "employee_name") var employeeName: String = "",
    var category: String = "",
    @Column(name = "amount_paise") var amountPaise: Long = 0,
    @Column(name = "on_date") var day: LocalDate = LocalDate.MIN,
    var description: String = "",
    @Column(name = "has_receipt") var hasReceipt: Boolean = false,
    var status: String = "",
    @Column(name = "manager_comment") var managerComment: String? = null,
    @Column(name = "applied_at") var appliedAt: Instant = Instant.EPOCH,
    @Version var version: Long? = null
)

@Entity @Table(name = "receipts")
class ReceiptEntity(@Id @Column(name = "expense_id") var expenseId: String = "", @Column(name = "jpeg_base64") var jpegBase64: String = "")

@Entity @Table(name = "refresh_tokens")
class RefreshTokenEntity(
    @Id var token: String = "",
    @Column(name = "user_id") var userId: String = "",
    var family: String = "",
    @Column(name = "expires_at") var expiresAt: Instant = Instant.EPOCH,
    var used: Boolean = false
)

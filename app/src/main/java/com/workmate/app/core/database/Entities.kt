package com.workmate.app.core.database

import androidx.room.Entity
import androidx.room.Index
import com.workmate.app.core.model.Announcement
import com.workmate.app.core.model.AttendanceRecord
import com.workmate.app.core.model.LeaveBalance
import com.workmate.app.core.model.LeaveRequest
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.model.LeaveType
import com.workmate.app.core.model.SyncState
import com.workmate.app.core.model.WorkMode
import java.time.Instant
import java.time.LocalDate

/** What still has to be sent to the server for a leave request (the "outbox"). */
enum class PendingAction { NONE, CREATE, CANCEL }

@Entity(tableName = "attendance", primaryKeys = ["userId", "date"], indices = [Index("syncState")])
data class AttendanceEntity(
    val userId: String,
    val date: String,              // ISO date
    val checkIn: Long,             // epoch millis
    val checkOut: Long?,
    val mode: String,
    val distanceMeters: Int?,
    val note: String,
    val syncState: String
) {
    fun toModel() = AttendanceRecord(
        LocalDate.parse(date), Instant.ofEpochMilli(checkIn), checkOut?.let(Instant::ofEpochMilli),
        WorkMode.valueOf(mode), distanceMeters, note, SyncState.valueOf(syncState)
    )

    companion object {
        fun from(userId: String, r: AttendanceRecord) = AttendanceEntity(
            userId, r.date.toString(), r.checkIn.toEpochMilli(), r.checkOut?.toEpochMilli(), r.mode.name,
            r.distanceMeters, r.note, r.syncState.name
        )
    }
}

@Entity(tableName = "leave_requests", indices = [Index("employeeId"), Index("pendingAction")])
data class LeaveRequestEntity(
    @androidx.room.PrimaryKey val id: String,
    val employeeId: String,
    val employeeName: String,
    val type: String,
    val fromDate: String,
    val toDate: String,
    val halfDay: Boolean,
    val days: Double,
    val reason: String,
    val status: String,
    val managerComment: String?,
    val appliedAt: Long,
    val pendingAction: String,
    val syncError: String? = null
) {
    fun toModel() = LeaveRequest(
        id, employeeId, employeeName, LeaveType.valueOf(type), LocalDate.parse(fromDate), LocalDate.parse(toDate),
        halfDay, days, reason, LeaveStatus.valueOf(status), managerComment, Instant.ofEpochMilli(appliedAt),
        syncState = when {
            syncError != null -> SyncState.FAILED
            pendingAction != PendingAction.NONE.name -> SyncState.PENDING
            else -> SyncState.SYNCED
        },
        cancelRequested = pendingAction == PendingAction.CANCEL.name
    )

    companion object {
        fun from(r: LeaveRequest, action: PendingAction = PendingAction.NONE) = LeaveRequestEntity(
            r.id, r.employeeId, r.employeeName, r.type.name, r.from.toString(), r.to.toString(), r.halfDay, r.days,
            r.reason, r.status.name, r.managerComment, r.appliedAt.toEpochMilli(), action.name
        )
    }
}

@Entity(tableName = "leave_balances", primaryKeys = ["userId", "type"])
data class LeaveBalanceEntity(val userId: String, val type: String, val total: Double, val used: Double, val pending: Double) {
    fun toModel() = LeaveBalance(LeaveType.valueOf(type), total, used, pending)
}

@Entity(tableName = "announcements")
data class AnnouncementEntity(
    @androidx.room.PrimaryKey val id: String,
    val title: String,
    val body: String,
    val author: String,
    val publishedAt: Long,
    val pinned: Boolean,
    val read: Boolean = false
) {
    fun toModel() = Announcement(id, title, body, author, Instant.ofEpochMilli(publishedAt), pinned)
}

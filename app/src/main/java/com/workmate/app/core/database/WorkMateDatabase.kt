package com.workmate.app.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [AttendanceEntity::class, LeaveRequestEntity::class, LeaveBalanceEntity::class, AnnouncementEntity::class],
    version = 1,
    exportSchema = true
)
abstract class WorkMateDatabase : RoomDatabase() {
    abstract fun attendanceDao(): AttendanceDao
    abstract fun leaveDao(): LeaveDao
    abstract fun balanceDao(): BalanceDao
    abstract fun announcementDao(): AnnouncementDao
}

package com.workmate.app.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        AttendanceEntity::class, LeaveRequestEntity::class, LeaveBalanceEntity::class, AnnouncementEntity::class,
        RegularizationEntity::class, ExpenseEntity::class, PersonEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class WorkMateDatabase : RoomDatabase() {
    abstract fun attendanceDao(): AttendanceDao
    abstract fun leaveDao(): LeaveDao
    abstract fun balanceDao(): BalanceDao
    abstract fun announcementDao(): AnnouncementDao
    abstract fun regularizationDao(): RegularizationDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun personDao(): PersonDao

    companion object {
        /** Version 2 adds attendance corrections, expense claims and the directory cache. Existing data is kept. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `regularizations` (`id` TEXT NOT NULL, `employeeId` TEXT NOT NULL, `employeeName` TEXT NOT NULL, `date` TEXT NOT NULL, `checkIn` TEXT NOT NULL, `checkOut` TEXT NOT NULL, `reason` TEXT NOT NULL, `status` TEXT NOT NULL, `managerComment` TEXT, `appliedAt` INTEGER NOT NULL, `pendingAction` TEXT NOT NULL, `syncError` TEXT, PRIMARY KEY(`id`))
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_regularizations_employeeId` ON `regularizations` (`employeeId`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `expenses` (`id` TEXT NOT NULL, `employeeId` TEXT NOT NULL, `employeeName` TEXT NOT NULL, `category` TEXT NOT NULL, `amountPaise` INTEGER NOT NULL, `date` TEXT NOT NULL, `description` TEXT NOT NULL, `hasReceipt` INTEGER NOT NULL, `localReceiptPath` TEXT, `status` TEXT NOT NULL, `managerComment` TEXT, `appliedAt` INTEGER NOT NULL, `pendingAction` TEXT NOT NULL, `syncError` TEXT, PRIMARY KEY(`id`))
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_employeeId` ON `expenses` (`employeeId`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `people` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `designation` TEXT NOT NULL, `department` TEXT NOT NULL, `email` TEXT NOT NULL, `phone` TEXT NOT NULL, `location` TEXT NOT NULL, `managerName` TEXT, PRIMARY KEY(`id`))
                    """.trimIndent()
                )
            }
        }
    }
}

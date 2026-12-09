package com.workmate.app.core.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.workmate.app.core.database.AttendanceDao
import com.workmate.app.core.database.LeaveDao
import com.workmate.app.core.notify.Notifier
import com.workmate.app.core.rules.AttendanceRules
import com.workmate.app.core.security.SessionStore
import com.workmate.app.core.util.TimeProvider
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

/** Daily at about 9:45: remind the user to check in, unless it's a holiday, they're on leave, or already in. */
@HiltWorker
class CheckInReminderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val session: SessionStore,
    private val attendanceDao: AttendanceDao,
    private val leaveDao: LeaveDao,
    private val time: TimeProvider,
    private val notifier: Notifier
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        session.ensureLoaded()
        val user = session.currentUser() ?: return Result.success()
        val office = session.officeConfig.first() ?: return Result.success()
        val today = time.today()
        val record = attendanceDao.day(user.id, today.toString())?.toModel()
        val leaves = leaveDao.mine(user.id).map { it.toModel() }
        if (AttendanceRules.shouldRemind(today, record, leaves, office)) notifier.checkInReminder()
        return Result.success()
    }
}

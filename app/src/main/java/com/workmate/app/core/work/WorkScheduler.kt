package com.workmate.app.core.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.workmate.app.core.util.TimeProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Duration
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WorkScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val time: TimeProvider
) {
    companion object {
        const val SYNC_ONCE = "sync-once"
        const val SYNC_PERIODIC = "sync-periodic"
        const val REMINDER = "checkin-reminder"
        val REMINDER_TIME: LocalTime = LocalTime.of(9, 45)

        /** Time until the next reminder slot, so the daily job lands at about 9:45 local time. */
        fun delayUntil(now: java.time.ZonedDateTime, at: LocalTime): Duration {
            var next = now.with(at).withSecond(0).withNano(0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            return Duration.between(now, next)
        }
    }

    private val wm get() = WorkManager.getInstance(context)
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** One sync as soon as there is a network, retried with exponential backoff. */
    fun enqueueSync() {
        val req = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(online)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        wm.enqueueUniqueWork(SYNC_ONCE, ExistingWorkPolicy.KEEP, req)
    }

    fun onSignedIn() {
        wm.enqueueUniquePeriodicWork(
            SYNC_PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS).setConstraints(online).build()
        )
        val delay = delayUntil(time.now().atZone(time.zone()), REMINDER_TIME)
        wm.enqueueUniquePeriodicWork(
            REMINDER, ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<CheckInReminderWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(delay.toMinutes(), TimeUnit.MINUTES)
                .build()
        )
    }

    fun cancelAll() {
        listOf(SYNC_ONCE, SYNC_PERIODIC, REMINDER).forEach(wm::cancelUniqueWork)
    }
}

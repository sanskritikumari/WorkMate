package com.workmate.app.core.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.workmate.app.data.SyncCoordinator
import com.workmate.app.data.SyncOutcome
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/** Background sync: runs when the network is available; offline or server trouble → retry with backoff. */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val sync: SyncCoordinator
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = when (sync.syncAll()) {
        SyncOutcome.Success, SyncOutcome.NotSignedIn -> Result.success()
        SyncOutcome.Offline, is SyncOutcome.Failed -> if (runAttemptCount < 8) Result.retry() else Result.failure()
    }
}

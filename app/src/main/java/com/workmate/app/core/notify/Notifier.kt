package com.workmate.app.core.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.workmate.app.MainActivity
import com.workmate.app.R
import com.workmate.app.core.model.LeaveRequest
import com.workmate.app.core.model.LeaveStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Everything the app tells the user outside the screen. An interface, so tests can record calls. */
interface Notifier {
    fun leaveDecided(request: LeaveRequest)
    fun checkInReminder()
    fun syncConflict(message: String)
}

class AndroidNotifier @Inject constructor(@ApplicationContext private val context: Context) : Notifier {

    companion object {
        const val CHANNEL_LEAVE = "leave_updates"
        const val CHANNEL_REMINDERS = "reminders"
        const val EXTRA_DESTINATION = "destination"

        fun createChannels(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL_LEAVE, "Leave updates", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "When your manager approves or rejects a leave request" })
            nm.createNotificationChannel(NotificationChannel(CHANNEL_REMINDERS, "Reminders", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Check-in reminders and sync notices" })
        }
    }

    private fun canPost() = android.os.Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun open(destination: String, requestCode: Int): PendingIntent = PendingIntent.getActivity(
        context, requestCode,
        Intent(context, MainActivity::class.java).putExtra(EXTRA_DESTINATION, destination).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun post(id: Int, channel: String, title: String, text: String, destination: String) {
        if (!canPost()) return
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(open(destination, id))
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(id, n)
    }

    override fun leaveDecided(request: LeaveRequest) {
        val verb = if (request.status == LeaveStatus.APPROVED) "approved" else "rejected"
        val comment = request.managerComment?.takeIf { it.isNotBlank() }?.let { " · \"$it\"" } ?: ""
        post(request.id.hashCode(), CHANNEL_LEAVE, "Leave $verb",
            "${request.type.label} leave ${request.from} to ${request.to} was $verb$comment", "leave")
    }

    override fun checkInReminder() =
        post(1001, CHANNEL_REMINDERS, "Don't forget to check in", "You haven't checked in yet today.", "home")

    override fun syncConflict(message: String) =
        post(1002, CHANNEL_REMINDERS, "A change could not be synced", message, "leave")
}

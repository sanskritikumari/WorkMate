package com.workmate.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.ButtonDefaults
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.workmate.app.MainActivity
import com.workmate.app.R
import com.workmate.app.core.location.LocationProvider
import com.workmate.app.core.model.AttendanceRecord
import com.workmate.app.core.model.WorkMode
import com.workmate.app.core.notify.AndroidNotifier
import com.workmate.app.core.rules.AttendanceRules
import com.workmate.app.core.security.SessionStore
import com.workmate.app.core.util.TimeProvider
import com.workmate.app.data.AttendanceRepository
import com.workmate.app.data.SyncCoordinator
import com.workmate.app.ui.components.Format
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun session(): SessionStore
    fun attendance(): AttendanceRepository
    fun location(): LocationProvider
    fun sync(): SyncCoordinator
    fun time(): TimeProvider
}

/** What the widget shows; computed outside the composable so it can be unit-tested. */
sealed interface WidgetState {
    data object SignedOut : WidgetState
    data object NotCheckedIn : WidgetState
    data class Working(val since: String, val mode: WorkMode, val pendingSync: Boolean) : WidgetState
    data class Done(val hours: String) : WidgetState

    companion object {
        fun of(signedIn: Boolean, today: AttendanceRecord?, now: java.time.Instant): WidgetState = when {
            !signedIn -> SignedOut
            today == null -> NotCheckedIn
            today.checkOut == null -> Working(Format.time(today.checkIn), today.mode, today.syncState != com.workmate.app.core.model.SyncState.SYNCED)
            else -> Done(Format.hours(AttendanceRules.hoursWorked(today, now)))
        }
    }
}

/** Home-screen widget: today's status and a one-tap check-in / check-out. */
class WorkMateWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val ep = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        ep.session().ensureLoaded()
        val state = WidgetState.of(ep.session().currentUser() != null, ep.attendance().observeToday().first(), ep.time().now())
        provideContent { GlanceTheme { Content(context, state) } }
    }

    @Composable
    private fun Content(context: Context, state: WidgetState) {
        val brand = ColorProvider(day = Color(0xFF2F3C9E), night = Color(0xFFBAC3FF))
        val onBrand = ColorProvider(day = Color.White, night = Color(0xFF0F1D80))
        val openApp = actionStartActivity<MainActivity>()
        Column(
            modifier = GlanceModifier.fillMaxSize().background(GlanceTheme.colors.surface).cornerRadius(20.dp).padding(14.dp).clickable(openApp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(ImageProvider(R.drawable.ic_notification), null, GlanceModifier.size(18.dp), colorFilter = ColorFilter.tint(brand))
                Spacer(GlanceModifier.width(6.dp))
                Text(context.getString(R.string.widget_title), style = TextStyle(fontWeight = FontWeight.Bold, color = brand, fontSize = 14.sp))
            }
            Spacer(GlanceModifier.height(6.dp))
            val text = when (state) {
                WidgetState.SignedOut -> context.getString(R.string.widget_signed_out)
                WidgetState.NotCheckedIn -> context.getString(R.string.widget_not_checked_in)
                is WidgetState.Working -> context.getString(R.string.widget_working, state.since, state.mode.label) +
                    if (state.pendingSync) " · " + context.getString(R.string.widget_pending) else ""
                is WidgetState.Done -> context.getString(R.string.widget_done, state.hours)
            }
            Text(text, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 15.sp))
            Spacer(GlanceModifier.height(10.dp))
            val colors = ButtonDefaults.buttonColors(backgroundColor = brand, contentColor = onBrand)
            when (state) {
                WidgetState.NotCheckedIn -> Button(context.getString(R.string.check_in), actionRunCallback<CheckInAction>(), GlanceModifier.fillMaxWidth(), colors = colors)
                is WidgetState.Working -> Button(context.getString(R.string.check_out), actionRunCallback<CheckOutAction>(), GlanceModifier.fillMaxWidth(), colors = colors)
                WidgetState.SignedOut -> Button(context.getString(R.string.widget_open), openApp, GlanceModifier.fillMaxWidth(), colors = colors)
                is WidgetState.Done -> Unit
            }
        }
    }
}

class WorkMateWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WorkMateWidget()
}

/**
 * Check in from the home screen. At the office it completes right away; anywhere else a note is
 * needed, so the app opens on the check-in step instead.
 */
class CheckInAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val ep = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        ep.session().ensureLoaded()
        val geo = if (ep.location().hasPermission()) runCatching { ep.attendance().locate() }.getOrNull() else null
        if (geo == null || geo.mode == WorkMode.REMOTE) {
            context.startActivity(Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(AndroidNotifier.EXTRA_DESTINATION, "checkin"))
            return
        }
        ep.attendance().checkIn(geo, "")
        ep.sync().requestSync()
        WorkMateWidget().updateAll(context)
    }
}

class CheckOutAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val ep = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        ep.session().ensureLoaded()
        ep.attendance().checkOut()
        ep.sync().requestSync()
        WorkMateWidget().updateAll(context)
    }
}

/** Redraws every placed widget after attendance or the session changes. */
@Singleton
class WidgetRefresher @Inject constructor(@ApplicationContext private val context: Context) {
    suspend fun refresh() { runCatching { WorkMateWidget().updateAll(context) } }
}

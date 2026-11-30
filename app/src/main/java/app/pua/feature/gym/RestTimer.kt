package app.pua.feature.gym

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.pua.MainActivity
import app.pua.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Rest timer between sets. No foreground service: an ongoing notification shows a live
 * countdown (system chronometer) and an exact alarm posts a buzzing "Rest over" at the end.
 */
class RestTimer(private val context: Context) {
    private val _endsAt = MutableStateFlow<Long?>(null)
    val endsAt: StateFlow<Long?> = _endsAt.asStateFlow()
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val nm = NotificationManagerCompat.from(context)

    init {
        val sys = context.getSystemService(NotificationManager::class.java)
        sys.createNotificationChannel(NotificationChannel(CH_TICK, "Rest timer", NotificationManager.IMPORTANCE_LOW))
        sys.createNotificationChannel(NotificationChannel(CH_DONE, "Rest over", NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) })
    }

    fun start(seconds: Int) {
        val end = System.currentTimeMillis() + seconds * 1000L
        _endsAt.value = end
        if (alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, donePending())
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, donePending())
        post(NotificationCompat.Builder(context, CH_TICK)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Resting")
            .setWhen(end).setUsesChronometer(true).setChronometerCountDown(true).setShowWhen(true)
            .setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .addAction(0, "Skip", actionPending(ACTION_SKIP))
            .addAction(0, "+30 s", actionPending(ACTION_ADD))
            .build(), ID_TICK)
    }

    fun add(seconds: Int) {
        val current = _endsAt.value ?: return
        start(((current - System.currentTimeMillis()) / 1000 + seconds).toInt().coerceAtLeast(1))
    }

    fun cancel() {
        _endsAt.value = null
        alarms.cancel(donePending())
        nm.cancel(ID_TICK)
    }

    internal fun finished() {
        _endsAt.value = null
        nm.cancel(ID_TICK)
        post(NotificationCompat.Builder(context, CH_DONE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Rest over — next set")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true).setTimeoutAfter(30_000)
            .setContentIntent(openApp())
            .build(), ID_DONE)
    }

    private fun post(n: android.app.Notification, id: Int) {
        if (!nm.areNotificationsEnabled()) return
        try { nm.notify(id, n) } catch (_: SecurityException) { }
    }

    private fun openApp() = PendingIntent.getActivity(
        context, 7000, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun donePending() = actionPending(ACTION_DONE)

    private fun actionPending(action: String) = PendingIntent.getBroadcast(
        context, action.hashCode(), Intent(context, RestTimerReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val CH_TICK = "rest_tick"
        const val CH_DONE = "rest_done"
        const val ID_TICK = 7001
        const val ID_DONE = 7002
        const val ACTION_DONE = "app.pua.rest.DONE"
        const val ACTION_SKIP = "app.pua.rest.SKIP"
        const val ACTION_ADD = "app.pua.rest.ADD"
    }
}

class RestTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val timer = (context.applicationContext as app.pua.PuaApp).restTimer
        when (intent.action) {
            RestTimer.ACTION_DONE -> timer.finished()
            RestTimer.ACTION_SKIP -> timer.cancel()
            RestTimer.ACTION_ADD -> timer.add(30)
        }
    }
}

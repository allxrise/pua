package app.pua.feature.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.pua.MainActivity
import app.pua.R
import java.text.DateFormat
import java.util.Date

/** Side effects of reminder state changes. Interface so the repository logic is unit-testable. */
interface ReminderEffects {
    /** Arms (or disarms) everything this reminder needs: its alarm and, for place reminders, its geofence. */
    fun schedule(r: Reminder, place: Place? = null)
    fun cancel(id: Long)
    fun notify(r: Reminder, occurrenceAt: Long, place: Place? = null)
    fun dismiss(id: Long)
}

/** Thin wrapper over AlarmManager + notifications. One alarm and one notification per reminder id. */
class ReminderAlarms(private val context: Context) : ReminderEffects {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val geofencer = Geofencer(context)

    override fun schedule(r: Reminder, place: Place?) {
        if (r.wantsGeofence() && place != null) geofencer.register(r, place) else geofencer.unregister(r.id)
        val at = r.nextAlarmAt()
        if (at == null) {
            alarmManager.cancel(firePending(r.id))
            return
        }
        // USE_EXACT_ALARM is granted at install for reminder apps on Android 13+.
        // If exact alarms are ever revoked, fall back to an inexact alarm rather than crashing.
        if (alarmManager.canScheduleExactAlarms()) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, firePending(r.id))
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, firePending(r.id))
        }
    }

    override fun cancel(id: Long) {
        alarmManager.cancel(firePending(id))
        geofencer.unregister(id)
    }

    private fun firePending(id: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        id.toInt(),
        Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_FIRE).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun actionPending(id: Long, action: String, requestOffset: Int): PendingIntent = PendingIntent.getBroadcast(
        context,
        id.toInt() * 8 + requestOffset,
        Intent(context, ReminderReceiver::class.java).setAction(action).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun ensureChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Time and place reminders"
            enableVibration(true)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /**
     * Action order matters on this phone: the leftmost actions are the reachable ones, so the
     * most-used action (Done) comes first.
     */
    override fun notify(r: Reminder, occurrenceAt: Long, place: Place?) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        val open = PendingIntent.getActivity(
            context,
            r.id.toInt(),
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val time = when {
            place != null && r.placeEvent == PlaceEvent.EXIT -> "Leaving ${place.name}"
            place != null -> "At ${place.name}"
            else -> DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(occurrenceAt))
        }
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(r.title)
            .setContentText(r.details.ifBlank { time })
            .setStyle(NotificationCompat.BigTextStyle().bigText(listOf(r.details, time).filter { it.isNotBlank() }.joinToString("\n")))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setWhen(occurrenceAt)
            .setShowWhen(true)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "Done", actionPending(r.id, ReminderReceiver.ACTION_DONE, 1))
            .addAction(0, "Snooze 10 min", actionPending(r.id, ReminderReceiver.ACTION_SNOOZE_10, 2))
            .addAction(0, "1 hour", actionPending(r.id, ReminderReceiver.ACTION_SNOOZE_60, 3))
            .build()
        try {
            nm.notify(notificationId(r.id), n)
        } catch (_: SecurityException) {
            // Notification permission revoked between the check and the call.
        }
    }

    override fun dismiss(id: Long) = NotificationManagerCompat.from(context).cancel(notificationId(id))

    private fun notificationId(id: Long) = id.toInt()

    companion object {
        const val CHANNEL_ID = "reminders"
        const val EXTRA_ID = "reminder_id"
    }
}

package app.pua.feature.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.pua.PuaApp
import kotlinx.coroutines.launch

/** Alarm fires and notification actions. Work runs on the app scope under goAsync(). */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as PuaApp
        val id = intent.getLongExtra(ReminderAlarms.EXTRA_ID, -1)
        if (id < 0) return
        val pending = goAsync()
        app.appScope.launch {
            try {
                val repo = app.reminders
                when (intent.action) {
                    ACTION_FIRE -> repo.fire(id)
                    ACTION_DONE -> repo.completeFromNotification(id)
                    ACTION_SNOOZE_10 -> repo.snooze(id, minutes = 10)
                    ACTION_SNOOZE_60 -> repo.snooze(id, minutes = 60)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_FIRE = "app.pua.reminder.FIRE"
        const val ACTION_DONE = "app.pua.reminder.DONE"
        const val ACTION_SNOOZE_10 = "app.pua.reminder.SNOOZE_10"
        const val ACTION_SNOOZE_60 = "app.pua.reminder.SNOOZE_60"
    }
}

/** Alarms don't survive reboots, clock changes or app updates: reschedule everything then. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as PuaApp
        val pending = goAsync()
        app.appScope.launch {
            try {
                app.reminders.rescheduleAll()
            } finally {
                pending.finish()
            }
        }
    }
}

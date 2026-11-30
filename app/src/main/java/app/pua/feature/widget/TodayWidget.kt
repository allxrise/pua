package app.pua.feature.widget

import android.content.Context
import android.content.Intent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.pua.MainActivity
import app.pua.PuaApp
import app.pua.feature.reminders.Recurrence
import app.pua.feature.reminders.ReminderFormat
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Home-screen glance at today: due reminders, habits left, and quick actions. */
class TodayWidget : GlanceAppWidget() {
    private data class Data(val reminders: List<String>, val habitsLeft: Int, val habitsTotal: Int)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as PuaApp
        val today = LocalDate.now()
        val end = Recurrence.toEpoch(today.plusDays(1).atStartOfDay())
        val due = app.reminders.all.first().filter { !it.done && !it.isPlace && it.dueAt < end }.sortedBy { it.dueAt }
            .take(4).map { "${ReminderFormat.due(Recurrence.toLocal(it.dueAt)).substringAfter(' ')}  ${it.title}" }
        val habits = app.habits.habits.first()
        val doneToday = app.habits.checksSince(today).first().filter { it.date == today }.map { it.habitId }.toSet()
        val data = Data(due, habits.count { it.id !in doneToday }, habits.size)
        provideContent { GlanceTheme { Content(context, data) } }
    }

    @androidx.compose.runtime.Composable
    private fun Content(context: Context, d: Data) {
        val onSurface = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp)
        val muted = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp)
        Column(
            GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(24.dp).padding(14.dp)
                .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
        ) {
            Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d MMM")),
                style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 16.sp, fontWeight = FontWeight.Bold))
            Spacer(GlanceModifier.height(6.dp))
            if (d.reminders.isEmpty()) Text("Nothing due today", style = muted)
            d.reminders.forEach { Text(it, style = onSurface, maxLines = 1) }
            if (d.habitsTotal > 0) {
                Spacer(GlanceModifier.height(4.dp))
                Text(if (d.habitsLeft == 0) "All habits done ✓" else "${d.habitsLeft} of ${d.habitsTotal} habits left", style = muted)
            }
            Spacer(GlanceModifier.height(8.dp))
            // Actions on the left: reachable on this phone.
            Row {
                Chip(context, "+ Note", ACTION_NEW_NOTE)
                Spacer(GlanceModifier.width(8.dp))
                Chip(context, "+ Reminder", ACTION_NEW_REMINDER)
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Chip(context: Context, label: String, action: String) {
        Text(
            label,
            style = TextStyle(color = GlanceTheme.colors.onPrimaryContainer, fontSize = 13.sp, fontWeight = FontWeight.Medium),
            modifier = GlanceModifier.background(GlanceTheme.colors.primaryContainer).cornerRadius(16.dp).padding(horizontal = 12.dp, vertical = 6.dp)
                .clickable(actionStartActivity(Intent(context, MainActivity::class.java).setAction(action))),
        )
    }

    companion object {
        const val ACTION_NEW_NOTE = "app.pua.NEW_NOTE"
        const val ACTION_NEW_REMINDER = "app.pua.NEW_REMINDER"
        suspend fun refresh(context: Context) = runCatching { TodayWidget().updateAll(context) }
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

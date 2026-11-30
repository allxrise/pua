package app.pua.feature.reminders

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

object ReminderFormat {
    private val time = DateTimeFormatter.ofPattern("HH:mm")
    private val dayMonth = DateTimeFormatter.ofPattern("EEE d MMM")
    private val full = DateTimeFormatter.ofPattern("EEE d MMM yyyy")

    fun due(t: LocalDateTime, today: LocalDate = LocalDate.now()): String {
        val d = t.toLocalDate()
        val day = when {
            d == today -> "Today"
            d == today.plusDays(1) -> "Tomorrow"
            d == today.minusDays(1) -> "Yesterday"
            d.year == today.year -> d.format(dayMonth)
            else -> d.format(full)
        }
        return "$day ${t.format(time)}"
    }

    fun dayChip(d: LocalDate, today: LocalDate = LocalDate.now()): String = when (d) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        else -> d.format(dayMonth)
    }

    fun repeat(r: Reminder): String? {
        val n = r.repeatInterval
        fun every(unit: String) = if (n == 1) "Every $unit" else "Every $n ${unit}s"
        return when (r.repeat) {
            Repeat.NONE -> null
            Repeat.DAILY -> if (n == 1) "Daily" else every("day")
            Repeat.MONTHLY -> if (n == 1) "Monthly" else every("month")
            Repeat.YEARLY -> if (n == 1) "Yearly" else every("year")
            Repeat.WEEKLY -> {
                val days = DayOfWeek.entries.filter { r.weekdays and Recurrence.bit(it) != 0 }
                val names = when {
                    r.weekdays == WEEKDAYS -> "weekdays"
                    days.isEmpty() -> null
                    else -> days.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
                }
                listOfNotNull(if (n == 1) "Weekly" else every("week"), names).joinToString(" · ")
            }
        }
    }

    /** Monday–Friday mask. */
    val WEEKDAYS = (0..4).sumOf { 1 shl it }
}

package app.pua.feature.reminders

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Pure recurrence math: no Android, so it's unit-testable. Times keep the anchor's wall-clock time. */
object Recurrence {
    /**
     * First occurrence strictly after [after] for a rule anchored at [anchor].
     * Returns null for non-repeating rules.
     */
    fun next(
        anchor: LocalDateTime,
        repeat: Repeat,
        interval: Int,
        weekdays: Int,
        after: LocalDateTime,
    ): LocalDateTime? {
        val n = interval.coerceAtLeast(1).toLong()
        return when (repeat) {
            Repeat.NONE -> null
            Repeat.DAILY -> stepFrom(anchor, after) { k -> anchor.plusDays(k * n) }
            Repeat.MONTHLY -> stepFrom(anchor, after) { k -> anchor.plusMonths(k * n) }
            Repeat.YEARLY -> stepFrom(anchor, after) { k -> anchor.plusYears(k * n) }
            Repeat.WEEKLY -> nextWeekly(anchor, n, weekdays, after)
        }
    }

    /** Steps k = 0, 1, 2… computing from the anchor each time, so month-end clamping never drifts. */
    private inline fun stepFrom(
        anchor: LocalDateTime,
        after: LocalDateTime,
        at: (Long) -> LocalDateTime,
    ): LocalDateTime {
        // Jump close to `after` first so old anchors don't loop for years.
        var k = if (after.isAfter(anchor)) {
            val approx = at(1).let { one ->
                val unit = ChronoUnit.MINUTES.between(anchor, one).coerceAtLeast(1)
                ChronoUnit.MINUTES.between(anchor, after) / unit
            }
            (approx - 2).coerceAtLeast(0)
        } else 0L
        while (true) {
            val t = at(k)
            if (t.isAfter(after)) return t
            k++
        }
    }

    private fun nextWeekly(anchor: LocalDateTime, n: Long, weekdays: Int, after: LocalDateTime): LocalDateTime {
        val mask = if (weekdays == 0) bit(anchor.dayOfWeek) else weekdays
        val anchorWeek = anchor.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        var day = maxOf(anchor.toLocalDate(), after.toLocalDate())
        // At most n weeks + 1 to find the next matching day.
        repeat((7 * (n + 1)).toInt() + 7) {
            val week = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val weeksApart = ChronoUnit.WEEKS.between(anchorWeek, week)
            val candidate = day.atTime(anchor.toLocalTime())
            if (weeksApart % n == 0L && mask and bit(day.dayOfWeek) != 0 &&
                candidate.isAfter(after) && !candidate.isBefore(anchor)
            ) return candidate
            day = day.plusDays(1)
        }
        error("unreachable: mask=$mask n=$n")
    }

    fun bit(day: DayOfWeek): Int = 1 shl (day.value - 1)

    // Epoch-millis helpers used by the app.
    fun toLocal(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDateTime =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMs), zone)

    fun toEpoch(t: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): Long =
        t.atZone(zone).toInstant().toEpochMilli()

    fun nextEpoch(r: Reminder, afterMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long? =
        next(toLocal(r.dueAt, zone), r.repeat, r.repeatInterval, r.weekdays, toLocal(afterMs, zone))
            ?.let { toEpoch(it, zone) }
}

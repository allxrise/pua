package app.pua.feature.habits

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class StreaksTest {
    private val today = LocalDate.parse("2026-11-30") // Monday
    private fun days(vararg back: Long) = back.map { today.minusDays(it) }.toSet()

    @Test fun dailyStreak() {
        assertEquals(3, Streaks.current(days(0, 1, 2), today))
        assertEquals("today not done yet keeps yesterday's streak", 2, Streaks.current(days(1, 2), today))
        assertEquals(0, Streaks.current(days(2, 3), today))
    }

    @Test fun weeklyTarget() {
        // Last week (Nov 23–29) had 3 days, the week before 3 days; target 3.
        val d = days(1, 3, 5, 8, 9, 10)
        assertEquals(2, Streaks.weeks(d, 3, today))
        assertEquals(0, Streaks.weeks(d, 4, today))
    }
}

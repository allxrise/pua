package app.pua.feature.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime

class RecurrenceTest {
    private fun t(s: String) = LocalDateTime.parse(s)

    @Test fun noneHasNoNext() {
        assertNull(Recurrence.next(t("2026-12-01T09:00"), Repeat.NONE, 1, 0, t("2026-12-01T10:00")))
    }

    @Test fun dailyKeepsTimeOfDay() {
        assertEquals(t("2026-12-02T09:00"), Recurrence.next(t("2026-12-01T09:00"), Repeat.DAILY, 1, 0, t("2026-12-01T09:00")))
        assertEquals(t("2026-12-10T09:00"), Recurrence.next(t("2026-12-01T09:00"), Repeat.DAILY, 1, 0, t("2026-12-09T09:30")))
    }

    @Test fun everyThreeDays() {
        assertEquals(t("2026-12-07T09:00"), Recurrence.next(t("2026-12-01T09:00"), Repeat.DAILY, 3, 0, t("2026-12-05T00:00")))
    }

    @Test fun monthlyFromJan31ClampsWithoutDrifting() {
        val anchor = t("2026-01-31T08:00")
        assertEquals(t("2026-02-28T08:00"), Recurrence.next(anchor, Repeat.MONTHLY, 1, 0, t("2026-02-01T00:00")))
        // March goes back to the 31st, not the 28th.
        assertEquals(t("2026-03-31T08:00"), Recurrence.next(anchor, Repeat.MONTHLY, 1, 0, t("2026-03-01T00:00")))
    }

    @Test fun yearlyLeapDay() {
        assertEquals(t("2029-02-28T12:00"), Recurrence.next(t("2028-02-29T12:00"), Repeat.YEARLY, 1, 0, t("2028-03-01T00:00")))
    }

    @Test fun weeklyDefaultsToAnchorWeekday() {
        // 2026-12-01 is a Tuesday.
        assertEquals(t("2026-12-08T18:00"), Recurrence.next(t("2026-12-01T18:00"), Repeat.WEEKLY, 1, 0, t("2026-12-01T18:00")))
    }

    @Test fun weekdaysMaskSkipsWeekend() {
        val mask = ReminderFormat.WEEKDAYS
        // Friday 2026-12-04 07:00 → next is Monday 2026-12-07.
        assertEquals(t("2026-12-07T07:00"), Recurrence.next(t("2026-12-01T07:00"), Repeat.WEEKLY, 1, mask, t("2026-12-04T07:00")))
    }

    @Test fun everyOtherWeekOnMonWed() {
        val mask = Recurrence.bit(DayOfWeek.MONDAY) or Recurrence.bit(DayOfWeek.WEDNESDAY)
        val anchor = t("2026-11-30T10:00") // Monday
        assertEquals(t("2026-12-02T10:00"), Recurrence.next(anchor, Repeat.WEEKLY, 2, mask, t("2026-11-30T10:00")))
        // Week of Dec 7 is skipped.
        assertEquals(t("2026-12-14T10:00"), Recurrence.next(anchor, Repeat.WEEKLY, 2, mask, t("2026-12-02T10:00")))
    }

    @Test fun oldAnchorIsFast() {
        assertEquals(t("2026-12-01T09:00"), Recurrence.next(t("1990-01-01T09:00"), Repeat.DAILY, 1, 0, t("2026-11-30T12:00")))
    }
}

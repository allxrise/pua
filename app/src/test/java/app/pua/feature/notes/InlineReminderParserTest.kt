package app.pua.feature.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class InlineReminderParserTest {
    private val now = LocalDateTime.parse("2026-11-30T14:00") // Monday
    private fun p(line: String) = InlineReminderParser.parseLine(line, now, listOf("Home", "Big Gym"))

    @Test fun tomorrowWithTime() {
        val t = p("- [ ] buy milk @tomorrow 9:30")!!
        assertEquals("buy milk", t.title)
        assertEquals(LocalDateTime.parse("2026-12-01T09:30"), t.at)
    }

    @Test fun bareTimePastRollsToTomorrow() {
        assertEquals(LocalDateTime.parse("2026-12-01T08:00"), p("- [ ] stretch @8:00")!!.at)
        assertEquals(LocalDateTime.parse("2026-11-30T21:15"), p("- [ ] call mom @21:15")!!.at)
    }

    @Test fun weekdayAndIsoDate() {
        assertEquals(LocalDateTime.parse("2026-12-04T09:00"), p("- [ ] report @fri")!!.at)
        assertEquals(LocalDateTime.parse("2026-12-07T09:00"), p("- [ ] standup @monday")!!.at)
        assertEquals(LocalDateTime.parse("2026-12-24T18:00"), p("- [ ] gifts @2026-12-24 18:00")!!.at)
    }

    @Test fun placeTokens() {
        val t = p("- [ ] take keys @home")!!
        assertEquals("Home", t.place); assertNull(t.at)
        assertEquals("Big Gym", p("- [ ] log weight @big-gym")!!.place)
    }

    @Test fun checkedAndNonTasks() {
        assertTrue(p("- [x] done thing @today")!!.checked)
        assertNull(p("plain line @today"))
        assertNull(p("- [ ] no tokens here"))
        assertNull("unknown token isn't a reminder", p("- [ ] email @someone"))
        assertEquals("email @someone", p("- [ ] email @someone @today")!!.title)
    }
}

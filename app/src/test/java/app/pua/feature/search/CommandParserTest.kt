package app.pua.feature.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class CommandParserTest {
    private val now = LocalDateTime.parse("2026-11-30T14:00")
    private fun p(s: String) = CommandParser.parse(s, now, listOf("Home"), listOf("Water", "Read"), listOf("Push A", "Pull A"))

    @Test fun remind() {
        val c = p("remind call mom @tomorrow 9:00").single() as Command.Remind
        assertEquals("call mom", c.title)
        assertEquals(LocalDateTime.parse("2026-12-01T09:00"), c.at)
        assertEquals("Home", (p("remind keys @home").single() as Command.Remind).place)
        assertEquals("no time → in an hour", LocalDateTime.parse("2026-11-30T15:00"), (p("remind stretch").single() as Command.Remind).at)
    }

    @Test fun spend() {
        val c = p("spent 120,5 food lunch with ali").single() as Command.Spend
        assertEquals("120,5", c.amount); assertEquals("Food", c.category); assertEquals("lunch with ali", c.note)
        assertEquals("Other", (p("spent 30 coffee").single() as Command.Spend).category)
        assertTrue(p("spent lots").isEmpty())
    }

    @Test fun habitStartNote() {
        assertEquals(listOf(Command.CheckHabit("Water")), p("habit wat"))
        assertEquals(2, p("start a").size)
        assertEquals(Command.NewNote("idea for app"), p("note idea for app").single())
        assertTrue(p("random words").isEmpty())
    }
}

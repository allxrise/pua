package app.pua.feature.search

import app.pua.feature.money.CATEGORIES
import app.pua.feature.notes.InlineReminderParser
import java.time.LocalDateTime

/** A command typed into the search box. */
sealed interface Command {
    val label: String
    data class NewNote(val title: String) : Command { override val label = "New note “$title”" }
    data class Remind(val title: String, val at: LocalDateTime?, val place: String?) : Command {
        override val label = "Remind: $title" + (at?.let { " · ${app.pua.feature.reminders.ReminderFormat.due(it)}" } ?: "") + (place?.let { " · at $it" } ?: "")
    }
    data class Spend(val amount: String, val category: String, val note: String) : Command {
        override val label = "Log expense $amount · $category" + if (note.isNotEmpty()) " · $note" else ""
    }
    data class CheckHabit(val name: String) : Command { override val label = "Check habit “$name”" }
    data class StartWorkout(val routine: String) : Command { override val label = "Start workout “$routine”" }
}

/**
 * Parses palette input. Verbs: note, remind, spent/spend/expense, habit, start.
 * Unknown input yields no command (it's just a search).
 */
object CommandParser {
    fun parse(input: String, now: LocalDateTime, places: List<String>, habits: List<String>, routines: List<String>): List<Command> {
        val text = input.trim()
        val verb = text.substringBefore(' ').lowercase()
        val rest = text.substringAfter(' ', "").trim()
        if (rest.isEmpty()) return emptyList()
        return when (verb) {
            "note", "n" -> listOf(Command.NewNote(rest))
            "remind", "r" -> InlineReminderParser.parseLine("- [ ] $rest", now, places)
                ?.let { listOf(Command.Remind(it.title, it.at, it.place)) }
                ?: listOf(Command.Remind(rest, now.plusHours(1).withSecond(0).withNano(0), null))
            "spent", "spend", "expense", "e" -> {
                val words = rest.split(' ').filter { it.isNotBlank() }
                val amount = words.firstOrNull()?.takeIf { w -> w.replace(',', '.').toDoubleOrNull()?.let { it > 0 } == true } ?: return emptyList()
                val cat = words.drop(1).firstOrNull { w -> CATEGORIES.any { it.equals(w, true) } }
                val category = CATEGORIES.firstOrNull { it.equals(cat, true) } ?: "Other"
                val note = words.drop(1).filterNot { it == cat }.joinToString(" ")
                listOf(Command.Spend(amount, category, note))
            }
            "habit", "h" -> habits.filter { it.contains(rest, true) }.map { Command.CheckHabit(it) }
            "start", "s" -> routines.filter { it.contains(rest, true) }.map { Command.StartWorkout(it) }
            else -> emptyList()
        }
    }
}

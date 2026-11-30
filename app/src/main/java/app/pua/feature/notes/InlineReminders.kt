package app.pua.feature.notes

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import app.pua.feature.reminders.Place
import app.pua.feature.reminders.PlaceEvent
import app.pua.feature.reminders.Recurrence
import app.pua.feature.reminders.Reminder
import app.pua.feature.reminders.RemindersRepository
import kotlinx.coroutines.flow.first
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** A task line in a note that carries an @time or @place token. */
data class InlineTask(
    val title: String,
    val checked: Boolean,
    val at: LocalDateTime? = null,
    val place: String? = null,
)

/**
 * Parses `- [ ] text @token…` lines.
 *
 * Tokens: `@today` `@tomorrow` `@mon`…`@sun` `@2026-12-24`, optionally followed by a time
 * (`@tomorrow 9:00`), a bare time `@21:30` (today, or tomorrow if already past), or a saved
 * place name (`@home`, `@gym`; spaces in place names can be written as `-` or `_`).
 */
object InlineReminderParser {
    private val TASK = Regex("""^\s*[-*+] \[([ xX])\] (.+)$""")
    private val TIME = Regex("""^([01]?\d|2[0-3])[:.]([0-5]\d)$""")
    private val DATE = Regex("""^\d{4}-\d{2}-\d{2}$""")
    private val DAYS = mapOf(
        "mon" to DayOfWeek.MONDAY, "tue" to DayOfWeek.TUESDAY, "wed" to DayOfWeek.WEDNESDAY, "thu" to DayOfWeek.THURSDAY,
        "fri" to DayOfWeek.FRIDAY, "sat" to DayOfWeek.SATURDAY, "sun" to DayOfWeek.SUNDAY,
    )
    private val DEFAULT_TIME: LocalTime = LocalTime.of(9, 0)

    fun parse(body: String, now: LocalDateTime, placeNames: List<String>): List<InlineTask> =
        body.lineSequence().mapNotNull { parseLine(it, now, placeNames) }.toList()

    fun parseLine(line: String, now: LocalDateTime, placeNames: List<String>): InlineTask? {
        val m = TASK.matchEntire(line) ?: return null
        val checked = m.groupValues[1] != " "
        val words = m.groupValues[2].split(' ').filter { it.isNotEmpty() }
        if (words.none { it.startsWith('@') && it.length > 1 }) return null

        val placeKeys = placeNames.associateBy { norm(it) }
        var date: LocalDate? = null
        var time: LocalTime? = null
        var place: String? = null
        val titleWords = mutableListOf<String>()
        var i = 0
        while (i < words.size) {
            val w = words[i]
            if (!w.startsWith('@') || w.length == 1) { titleWords += w; i++; continue }
            val t = w.drop(1).lowercase()
            when {
                t == "today" -> date = now.toLocalDate()
                t == "tomorrow" -> date = now.toLocalDate().plusDays(1)
                t.take(3) in DAYS && (t.length == 3 || DAYS.keys.any { t.startsWith(it) && t.endsWith("day") }) ->
                    date = now.toLocalDate().with(TemporalAdjusters.next(DAYS.getValue(t.take(3))))
                DATE.matches(t) -> date = runCatching { LocalDate.parse(t) }.getOrNull()
                TIME.matches(t) -> time = parseTime(t)
                placeKeys.containsKey(norm(t)) -> place = placeKeys.getValue(norm(t))
                else -> { titleWords += w; i++; continue }
            }
            // A plain time right after a date token belongs to it: "@tomorrow 9:00".
            if (date != null && time == null && i + 1 < words.size && TIME.matches(words[i + 1])) {
                time = parseTime(words[i + 1]); i++
            }
            i++
        }
        val at = when {
            date != null -> date.atTime(time ?: DEFAULT_TIME)
            time != null -> now.toLocalDate().atTime(time).let { if (it.isAfter(now)) it else it.plusDays(1) }
            else -> null
        }
        if (at == null && place == null) return null
        val title = titleWords.joinToString(" ").trim()
        if (title.isEmpty()) return null
        return InlineTask(title, checked, at, place)
    }

    private fun parseTime(s: String): LocalTime? = TIME.matchEntire(s)?.let { LocalTime.of(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
    private fun norm(s: String) = s.lowercase().replace(Regex("[\\s_-]+"), "")
}

/** Links a note task line (by note + title) to the reminder it created. */
@Entity(tableName = "inline_links")
data class InlineLink(
    @PrimaryKey val key: String,
    val reminderId: Long,
)

@Dao
interface InlineLinkDao {
    @Query("SELECT * FROM inline_links WHERE `key` = :key") suspend fun get(key: String): InlineLink?
    @Upsert suspend fun upsert(link: InlineLink)
    @Query("DELETE FROM inline_links WHERE `key` = :key") suspend fun delete(key: String)
}

/** Keeps reminders in sync with the @-tasks of a note after each save (note → reminders). */
class InlineReminderSync(
    private val links: InlineLinkDao,
    private val reminders: RemindersRepository,
) {
    suspend fun sync(noteName: String, body: String) {
        val places = reminders.places.first()
        val tasks = InlineReminderParser.parse(body, LocalDateTime.now(), places.map { it.name })
        for (task in tasks) {
            val key = "$noteName\u0000${task.title}"
            val existing = links.get(key)?.let { reminders.get(it.reminderId) }
            if (task.checked) {
                if (existing != null && !existing.done) reminders.toggleDone(existing)
                continue
            }
            val place: Place? = task.place?.let { n -> places.firstOrNull { it.name == n } }
            val wanted = (existing ?: Reminder(title = task.title, dueAt = 0, details = "From note: $noteName")).copy(
                title = task.title,
                dueAt = task.at?.let(Recurrence::toEpoch) ?: System.currentTimeMillis(),
                placeId = place?.id,
                placeEvent = if (place != null) PlaceEvent.ENTER else null,
                done = false,
                completedAt = null,
            )
            val changed = existing == null || existing.dueAt != wanted.dueAt || existing.placeId != wanted.placeId || existing.done
            if (changed) {
                val id = reminders.save(wanted)
                links.upsert(InlineLink(key, id))
            }
        }
    }
}

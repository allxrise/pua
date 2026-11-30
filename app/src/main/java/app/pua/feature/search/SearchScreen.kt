package app.pua.feature.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import app.pua.PuaApp
import app.pua.feature.reminders.PlaceEvent
import app.pua.feature.reminders.Recurrence
import app.pua.feature.reminders.ReminderFormat
import app.pua.feature.reminders.Reminder as NewReminder
import app.pua.feature.money.Expense
import app.pua.feature.money.MoneyFormat
import app.pua.ui.components.SimpleTopBar
import app.pua.ui.touch.safeScaffoldInsets
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

/** Where a result leads. */
sealed interface Hit {
    val title: String
    val subtitle: String
    data class Note(override val title: String, override val subtitle: String) : Hit
    data class Reminder(val id: Long, override val title: String, override val subtitle: String) : Hit
    data class Exercise(val id: Long, override val title: String, override val subtitle: String) : Hit
    data class Place(val id: Long, override val title: String, override val subtitle: String) : Hit
    data class Habit(override val title: String, override val subtitle: String) : Hit
    data class Money(override val title: String, override val subtitle: String) : Hit
}

/**
 * One box for everything: type to search notes (full text), reminders, exercises, places,
 * habits and recent expenses — or type a command (remind/spent/habit/start/note).
 */
@OptIn(FlowPreview::class)
@Composable
fun SearchScreen(
    app: PuaApp,
    currency: String,
    onOpen: (Hit) -> Unit,
    onNoteCreated: (String) -> Unit,
    onSessionStarted: (Long) -> Unit,
    onBack: () -> Unit,
) {
    val query = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var commands by remember { mutableStateOf<List<Command>>(emptyList()) }
    var hits by remember { mutableStateOf<List<Pair<String, List<Hit>>>>(emptyList()) }
    var toast by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        focus.requestFocus()
        snapshotFlow { query.text.toString().trim() }.debounce(150).collect { q ->
            toast = null
            if (q.length < 2) { commands = emptyList(); hits = emptyList(); return@collect }
            val places = app.reminders.places.first()
            val habits = app.habits.habits.first()
            val routines = app.gym.routines.first()
            commands = CommandParser.parse(q, LocalDateTime.now(), places.map { it.name }, habits.map { it.name }, routines.map { it.name })
            hits = search(app, q, currency)
        }
    }

    fun run(c: Command) = scope.launch {
        toast = when (c) {
            is Command.NewNote -> { val n = app.notes.create(); val final = app.notes.rename(n, c.title); onNoteCreated(final); null }
            is Command.Remind -> {
                val place = c.place?.let { n -> app.reminders.places.first().firstOrNull { it.name == n } }
                app.reminders.save(NewReminder(
                    title = c.title,
                    dueAt = c.at?.let(Recurrence::toEpoch) ?: System.currentTimeMillis(),
                    placeId = place?.id,
                    placeEvent = if (place != null) PlaceEvent.ENTER else null,
                ))
                "Reminder saved"
            }
            is Command.Spend -> {
                val minor = MoneyFormat.parse(c.amount, currency)
                if (minor == null) "Couldn't read the amount" else {
                    app.money.save(Expense(amountMinor = minor, currency = currency, category = c.category, note = c.note, date = LocalDate.now()))
                    "Logged ${MoneyFormat.format(minor, currency)}"
                }
            }
            is Command.CheckHabit -> {
                app.habits.habits.first().firstOrNull { it.name == c.name }?.let { app.habits.toggle(it.id, LocalDate.now(), true) }
                "Checked ${c.name}"
            }
            is Command.StartWorkout -> {
                app.gym.routines.first().firstOrNull { it.name == c.routine }?.let { onSessionStarted(app.gym.start(it)) }
                null
            }
        }
        if (toast != null) query.edit { replace(0, length, "") }
    }

    Scaffold(contentWindowInsets = safeScaffoldInsets(), topBar = { SimpleTopBar("Search", onBack) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp, padding.calculateTopPadding() + 8.dp, 16.dp, padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                OutlinedTextField(
                    state = query,
                    placeholder = { Text("Search, or: remind… / spent… / habit… / start… / note…") },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            toast?.let { item { Text(it, color = MaterialTheme.colorScheme.primary) } }
            items(commands, key = { "c" + it.label }) { c -> FilledTonalButton(onClick = { run(c) }) { Text(c.label) } }
            hits.forEach { (group, list) ->
                item(key = "g$group") { Text(group, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp)) }
                items(list, key = { group + it.title + it.subtitle }) { h ->
                    Column(Modifier.fillMaxWidth().clickable { onOpen(h) }.padding(vertical = 8.dp)) {
                        Text(h.title, style = MaterialTheme.typography.bodyLarge)
                        if (h.subtitle.isNotBlank()) Text(h.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    }
                }
            }
        }
    }
}

private suspend fun search(app: PuaApp, q: String, currency: String): List<Pair<String, List<Hit>>> {
    // FTS prefix match on every word: "gym leg" → "gym* leg*". Quotes/operators are stripped.
    val fts = q.split(Regex("\\s+")).map { it.replace(Regex("[^\\p{L}\\p{N}]"), "") }.filter { it.isNotEmpty() }.joinToString(" ") { "$it*" }
    val notes = if (fts.isEmpty()) emptyList() else runCatching { app.db.noteIndex().search(fts) }.getOrDefault(emptyList())
        .map { Hit.Note(it.name, it.snippet.replace('\n', ' ')) }
    fun has(s: String) = s.contains(q, ignoreCase = true)
    val reminders = app.reminders.all.first().filter { has(it.title) || has(it.details) }.take(20)
        .map { Hit.Reminder(it.id, it.title, if (it.done) "Done" else ReminderFormat.due(Recurrence.toLocal(it.dueAt))) }
    val exercises = app.gym.exercises.first().filter { has(it.name) || has(it.muscle) }.take(10).map { Hit.Exercise(it.id, it.name, it.muscle) }
    val places = app.reminders.places.first().filter { has(it.name) }.map { Hit.Place(it.id, it.name, "Place") }
    val habits = app.habits.habits.first().filter { has(it.name) }.map { Hit.Habit(it.name, "Habit") }
    val money = (0L..2L).flatMap { m -> app.money.month(LocalDate.now().minusMonths(m).withDayOfMonth(1)).first() }.filter { has(it.note) || has(it.category) }.take(10)
    return listOf(
        "Notes" to notes,
        "Reminders" to reminders,
        "Exercises" to exercises,
        "Places" to places,
        "Habits" to habits,
        "Expenses" to money.map { Hit.Money("${MoneyFormat.format(it.amountMinor, it.currency)} · ${it.category}", listOf(it.date.toString(), it.note).filter(String::isNotBlank).joinToString(" · ")) },
    ).filter { it.second.isNotEmpty() }
}

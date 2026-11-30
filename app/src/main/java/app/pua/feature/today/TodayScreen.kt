package app.pua.feature.today

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pua.PuaApp
import app.pua.feature.gym.GymMath
import app.pua.feature.reminders.Recurrence
import app.pua.feature.reminders.ReminderFormat
import app.pua.ui.touch.safeScaffoldInsets
import app.pua.ui.touch.safeTopBarInsets
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Extra sections contributed by optional modules (habits, money…), rendered after the built-ins. */
typealias TodaySection = @Composable ColumnScope.() -> Unit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    app: PuaApp,
    onOpenNote: (String) -> Unit,
    onOpenReminder: (Long?) -> Unit,
    onOpenSession: (Long) -> Unit,
    onSearch: () -> Unit = {},
    showGym: Boolean = true,
    extraSections: List<TodaySection> = emptyList(),
) {
    val scope = rememberCoroutineScope()
    val reminders by app.reminders.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val active by app.gym.activeSession.collectAsStateWithLifecycle(initialValue = null)
    val routines by app.gym.routines.collectAsStateWithLifecycle(initialValue = emptyList())
    val history by app.gym.history.collectAsStateWithLifecycle(initialValue = emptyList())
    val today = remember { LocalDate.now() }
    val endOfToday = remember(today) { Recurrence.toEpoch(today.plusDays(1).atStartOfDay()) }
    val due = remember(reminders) { reminders.filter { !it.done && !it.isPlace && it.dueAt < endOfToday }.sortedBy { it.dueAt } }
    val next = remember(reminders) { reminders.filter { !it.done && !it.isPlace && it.dueAt >= endOfToday }.minByOrNull { it.dueAt } }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val dailyName = today.toString()
    val steps by androidx.compose.runtime.produceState<Long?>(null) { value = app.health.stepsToday() }

    fun openDaily() = scope.launch {
        app.notes.ensure(dailyName, "# ${today.format(DateTimeFormatter.ofPattern("EEEE d MMMM"))}\n\n## Tasks\n- [ ] \n\n## Notes\n")
        onOpenNote(dailyName)
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = safeScaffoldInsets(),
        topBar = {
            LargeTopAppBar(
                title = { Text(today.format(DateTimeFormatter.ofPattern("EEEE, d MMM"))) },
                scrollBehavior = scroll,
                windowInsets = safeTopBarInsets(),
                actions = {
                    androidx.compose.material3.IconButton(onClick = onSearch) {
                        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Search, contentDescription = "Search")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp, padding.calculateTopPadding() + 12.dp, 16.dp, padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Section("Daily note") {
                    Text("Tasks with @time or @place become reminders.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = ::openDaily) { Text("Open today's note") }
                }
            }
            item {
                Section("Reminders") {
                    if (due.isEmpty()) {
                        Text(next?.let { "Nothing left today. Next: ${it.title} · ${ReminderFormat.due(Recurrence.toLocal(it.dueAt))}" } ?: "Nothing left today.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    due.forEach { r ->
                        Row(Modifier.fillMaxWidth().clickable { onOpenReminder(r.id) }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = false, onCheckedChange = { scope.launch { app.reminders.toggleDone(r) } })
                            Column(Modifier.weight(1f)) {
                                Text(r.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val overdue = r.dueAt < System.currentTimeMillis()
                                Text(ReminderFormat.due(Recurrence.toLocal(r.dueAt)), style = MaterialTheme.typography.bodySmall,
                                    color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    FilledTonalButton(onClick = { onOpenReminder(null) }) { Text("+ Reminder") }
                }
            }
            if (showGym) item {
                Section("Gym") {
                    steps?.let { Text("%,d steps today".format(it), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    val a = active
                    if (a != null) {
                        Button(onClick = { onOpenSession(a.id) }) { Text("Resume ${a.name}") }
                    } else {
                        history.firstOrNull()?.let { h ->
                            val days = java.time.temporal.ChronoUnit.DAYS.between(Recurrence.toLocal(h.startedAt).toLocalDate(), today)
                            Text("Last: ${h.name}, ${if (days == 0L) "today" else if (days == 1L) "yesterday" else "$days days ago"} · ${GymMath.fmt(h.volume)} kg",
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            routines.take(4).forEach { r ->
                                FilledTonalButton(onClick = { scope.launch { onOpenSession(app.gym.start(r)) } }) { Text(r.name) }
                            }
                            if (routines.isEmpty()) FilledTonalButton(onClick = { scope.launch { onOpenSession(app.gym.start(null)) } }) { Text("Start workout") }
                        }
                    }
                }
            }
            extraSections.forEach { section -> item { ElevatedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = section) } } }
        }
    }
}

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

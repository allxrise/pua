package app.pua.feature.habits

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.MaterialShapes
import app.pua.ui.components.EmptyState
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pua.ui.components.SimpleTopBar
import app.pua.ui.touch.SafeDialog
import app.pua.ui.touch.safeScaffoldInsets
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

private val REMIND_TIMES = listOf(null, 7 * 60, 9 * 60, 12 * 60, 18 * 60, 21 * 60)

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HabitsScreen(repo: HabitsRepository, onBack: () -> Unit) {
    val today = remember { LocalDate.now() }
    val monday = remember(today) { today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
    val habits by repo.habits.collectAsStateWithLifecycle(initialValue = emptyList())
    val checks by repo.checksSince(today.minusDays(400)).collectAsStateWithLifecycle(initialValue = emptyList())
    val byHabit = remember(checks) { checks.groupBy({ it.habitId }, { it.date }).mapValues { it.value.toSet() } }
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<Habit?>(null) }

    Scaffold(
        contentWindowInsets = safeScaffoldInsets(),
        topBar = { SimpleTopBar("Habits", onBack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { editing = Habit(name = "") }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("New habit") })
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp, padding.calculateTopPadding() + 8.dp, 16.dp, padding.calculateBottomPadding() + 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (habits.isEmpty()) item { EmptyState(Icons.Filled.Check, "No habits yet", "Track something small every day: water, reading, stretching…", shape = MaterialShapes.Clover8Leaf) }
            items(habits, key = { it.id }) { h ->
                val done = byHabit[h.id].orEmpty()
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.clickable { editing = h }.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(h.name, style = MaterialTheme.typography.titleMedium)
                        // This week, Monday first. Each dot toggles that day (future days disabled).
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            (0L..6L).forEach { i ->
                                val day = monday.plusDays(i)
                                DayDot(
                                    label = day.dayOfWeek.name.take(1),
                                    done = day in done,
                                    isToday = day == today,
                                    enabled = !day.isAfter(today),
                                    onClick = { scope.launch { repo.toggle(h.id, day, day !in done) } },
                                )
                            }
                        }
                        val streak = if (h.targetPerWeek >= 7) "${Streaks.current(done, today)} day streak" else "${Streaks.weeks(done, h.targetPerWeek, today)} week streak · ${h.targetPerWeek}×/week"
                        Text(streak, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    editing?.let { h -> HabitDialog(h, onDismiss = { editing = null }, onSave = { scope.launch { repo.save(it) }; editing = null },
        onDelete = { scope.launch { repo.delete(h) }; editing = null }) }
}

@Composable
fun DayDot(label: String, done: Boolean, isToday: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(
        Modifier.size(36.dp).clip(CircleShape)
            .background(if (done) c.primary else c.surfaceContainerHighest)
            .then(if (isToday) Modifier.border(2.dp, c.primary, CircleShape) else Modifier)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (done) c.onPrimary else if (enabled) c.onSurface else c.outline, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun HabitDialog(h: Habit, onDismiss: () -> Unit, onSave: (Habit) -> Unit, onDelete: () -> Unit) {
    val name = rememberTextFieldState(h.name)
    var target by remember { mutableStateOf(h.targetPerWeek) }
    var remind by remember { mutableStateOf(h.remindAtMinute) }
    SafeDialog(onDismiss) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (h.id == 0L) "New habit" else "Edit habit", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(state = name, label = { Text("Name") }, lineLimits = TextFieldLineLimits.SingleLine)
            Text("Days per week", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..7).forEach { n -> FilterChip(selected = target == n, onClick = { target = n }, label = { Text(if (n == 7) "Daily" else "$n") }) }
            }
            Text("Daily reminder", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                REMIND_TIMES.forEach { m ->
                    FilterChip(selected = remind == m, onClick = { remind = m }, label = { Text(m?.let { "%02d:%02d".format(it / 60, it % 60) } ?: "Off") })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = name.text.isNotBlank(), onClick = { onSave(h.copy(name = name.text.toString().trim(), targetPerWeek = target, remindAtMinute = remind)) }) { Text("Save") }
                if (h.id != 0L) TextButton(onClick = onDelete) { Text("Delete") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    }
}

package app.pua.feature.today

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pua.feature.habits.HabitsRepository
import app.pua.feature.money.MoneyFormat
import app.pua.feature.money.MoneyRepository
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Today card: tick off today's habits. */
fun habitsSection(repo: HabitsRepository, onOpen: () -> Unit): TodaySection = {
    val today = remember { LocalDate.now() }
    val habits by repo.habits.collectAsStateWithLifecycle(initialValue = emptyList())
    val checks by repo.checksSince(today).collectAsStateWithLifecycle(initialValue = emptyList())
    val done = remember(checks) { checks.filter { it.date == today }.map { it.habitId }.toSet() }
    val scope = rememberCoroutineScope()
    Text("Habits", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    if (habits.isEmpty()) Text("No habits yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
    habits.forEach { h ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = h.id in done, onCheckedChange = { scope.launch { repo.toggle(h.id, today, it) } })
            Text(h.name)
        }
    }
    FilledTonalButton(onClick = onOpen) { Text(if (habits.isEmpty()) "+ Habit" else "All habits") }
}

/** Today card: spending so far this month. */
fun moneySection(repo: MoneyRepository, currency: String, onOpen: () -> Unit): TodaySection = {
    val month = remember { LocalDate.now().withDayOfMonth(1) }
    val expenses by remember(month) { repo.month(month) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val total = expenses.filter { it.currency == currency }.sumOf { it.amountMinor }
    Text("Money", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Text("${MoneyFormat.format(total, currency)} spent this month")
    FilledTonalButton(onClick = onOpen) { Text("Open") }
}

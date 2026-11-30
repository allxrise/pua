package app.pua.feature.money

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pua.ui.components.SimpleTopBar
import app.pua.ui.touch.SafeDialog
import app.pua.ui.touch.safeScaffoldInsets
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun MoneyScreen(repo: MoneyRepository, currency: String, onBack: () -> Unit) {
    var month by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1)) }
    val expenses by remember(month) { repo.month(month) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val subs by repo.subscriptions.collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<Expense?>(null) }
    var editingSub by remember { mutableStateOf<Subscription?>(null) }
    val inCurrency = expenses.filter { it.currency == currency }
    val total = inCurrency.sumOf { it.amountMinor }
    val byCat = remember(inCurrency) { inCurrency.groupBy { it.category }.mapValues { e -> e.value.sumOf { it.amountMinor } }.toList().sortedByDescending { it.second } }
    val bar = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHighest

    Scaffold(
        contentWindowInsets = safeScaffoldInsets(),
        topBar = { SimpleTopBar("Money", onBack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editing = Expense(amountMinor = 0, currency = currency, category = CATEGORIES.first(), date = LocalDate.now()) },
                icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Expense") },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp, padding.calculateTopPadding() + 8.dp, 16.dp, padding.calculateBottomPadding() + 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { month = month.minusMonths(1) }) { Text("‹") }
                    Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { month = month.plusMonths(1) }) { Text("›") }
                }
                Text(MoneyFormat.format(total, currency), style = MaterialTheme.typography.displaySmall)
            }
            items(byCat, key = { "c" + it.first }) { (cat, sum) ->
                Column {
                    Text("$cat · ${MoneyFormat.format(sum, currency)}", style = MaterialTheme.typography.bodyMedium)
                    Canvas(Modifier.fillMaxWidth().height(10.dp)) {
                        drawRoundRect(track, size = size, cornerRadius = CornerRadius(8f))
                        drawRoundRect(bar, size = Size(size.width * (sum.toFloat() / total.coerceAtLeast(1)), size.height), cornerRadius = CornerRadius(8f))
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
                    Text("Subscriptions", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    TextButton(onClick = { editingSub = Subscription(name = "", amountMinor = 0, currency = currency, nextRenewal = LocalDate.now().plusMonths(1)) }) { Text("+ Add") }
                }
                val monthly = subs.filter { it.currency == currency }.sumOf { it.monthlyMinor }
                if (subs.isNotEmpty()) Text("≈ ${MoneyFormat.format(monthly, currency)} / month", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(subs, key = { "s${it.id}" }) { s ->
                ElevatedCard(Modifier.fillMaxWidth().clickable { editingSub = s }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalButton(onClick = { scope.launch { repo.markPaid(s) } }) { Text("Paid") }
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.titleSmall)
                            Text("${MoneyFormat.format(s.amountMinor, s.currency)} · renews ${s.nextRenewal.format(DateTimeFormatter.ofPattern("d MMM"))}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item { Text("Expenses", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp)) }
            if (expenses.isEmpty()) item { Text("Nothing logged this month", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(expenses, key = { "e${it.id}" }) { e ->
                Column(Modifier.fillMaxWidth().clickable { editing = e }.padding(vertical = 8.dp)) {
                    Text("${MoneyFormat.format(e.amountMinor, e.currency)} · ${e.category}", style = MaterialTheme.typography.bodyLarge)
                    Text(listOf(e.date.format(DateTimeFormatter.ofPattern("EEE d MMM")), e.note).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider()
            }
        }
    }

    editing?.let { e ->
        ExpenseDialog(e, onDismiss = { editing = null }, onSave = { scope.launch { repo.save(it) }; editing = null },
            onDelete = { scope.launch { repo.delete(e) }; editing = null })
    }
    editingSub?.let { s ->
        SubscriptionDialog(s, onDismiss = { editingSub = null }, onSave = { scope.launch { repo.save(it) }; editingSub = null },
            onDelete = { scope.launch { repo.delete(s) }; editingSub = null })
    }
}

@Composable
private fun ExpenseDialog(e: Expense, onDismiss: () -> Unit, onSave: (Expense) -> Unit, onDelete: () -> Unit) {
    val amount = rememberTextFieldState(if (e.amountMinor == 0L) "" else java.math.BigDecimal.valueOf(e.amountMinor, 2).stripTrailingZeros().toPlainString())
    val note = rememberTextFieldState(e.note)
    var category by remember { mutableStateOf(e.category) }
    var date by remember { mutableStateOf(e.date) }
    val parsed = MoneyFormat.parse(amount.text.toString(), e.currency)
    SafeDialog(onDismiss) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (e.id == 0L) "New expense" else "Edit expense", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(state = amount, label = { Text("Amount (${e.currency})") }, lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CATEGORIES.forEach { c -> FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val today = LocalDate.now()
                FilterChip(selected = date == today, onClick = { date = today }, label = { Text("Today") })
                FilterChip(selected = date == today.minusDays(1), onClick = { date = today.minusDays(1) }, label = { Text("Yesterday") })
            }
            OutlinedTextField(state = note, label = { Text("Note") }, lineLimits = TextFieldLineLimits.SingleLine)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = parsed != null, onClick = { onSave(e.copy(amountMinor = parsed!!, category = category, date = date, note = note.text.toString().trim())) }) { Text("Save") }
                if (e.id != 0L) TextButton(onClick = onDelete) { Text("Delete") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    }
}

@Composable
private fun SubscriptionDialog(s: Subscription, onDismiss: () -> Unit, onSave: (Subscription) -> Unit, onDelete: () -> Unit) {
    val name = rememberTextFieldState(s.name)
    val amount = rememberTextFieldState(if (s.amountMinor == 0L) "" else java.math.BigDecimal.valueOf(s.amountMinor, 2).stripTrailingZeros().toPlainString())
    var period by remember { mutableStateOf(s.period) }
    var renewal by remember { mutableStateOf(s.nextRenewal) }
    val parsed = MoneyFormat.parse(amount.text.toString(), s.currency)
    SafeDialog(onDismiss) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (s.id == 0L) "New subscription" else "Edit subscription", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(state = name, label = { Text("Name") }, lineLimits = TextFieldLineLimits.SingleLine)
            OutlinedTextField(state = amount, label = { Text("Amount (${s.currency})") }, lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Period.entries.forEach { p -> FilterChip(selected = period == p, onClick = { period = p }, label = { Text(p.name.lowercase().replaceFirstChar { it.uppercase() }) }) }
            }
            Text("Next renewal: ${renewal.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy"))}")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { renewal = renewal.minusDays(1) }) { Text("−1d") }
                OutlinedButton(onClick = { renewal = renewal.plusDays(1) }) { Text("+1d") }
                OutlinedButton(onClick = { renewal = renewal.plusMonths(1) }) { Text("+1m") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = parsed != null && name.text.isNotBlank(), onClick = {
                    onSave(s.copy(name = name.text.toString().trim(), amountMinor = parsed!!, period = period, nextRenewal = renewal))
                }) { Text("Save") }
                if (s.id != 0L) TextButton(onClick = onDelete) { Text("Delete") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    }
}

package app.pua.feature.gym

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pua.ui.components.BottomActions
import app.pua.ui.components.SimpleTopBar
import app.pua.ui.touch.SafeAlertDialog
import app.pua.ui.touch.SafeDialog
import app.pua.ui.touch.safeScaffoldInsets
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val REST_SECONDS = 90

/** Live workout (or a finished one, read-only except for deleting). */
@Composable
fun SessionScreen(
    repo: GymRepository,
    timer: RestTimer,
    sessionId: Long,
    onAddExercise: () -> Unit,
    onExercise: (Long) -> Unit,
    onBack: () -> Unit,
    onFinished: (List<PersonalRecord>) -> Unit,
) {
    val session by repo.session(sessionId).collectAsStateWithLifecycle(initialValue = null)
    val sets by repo.sets(sessionId).collectAsStateWithLifecycle(initialValue = emptyList())
    val exercises by repo.exercises.collectAsStateWithLifecycle(initialValue = emptyList())
    val names = remember(exercises) { exercises.associate { it.id to it.name } }
    val restEnd by timer.endsAt.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val live = session?.endedAt == null
    var editing by remember { mutableStateOf<SetEntry?>(null) }
    var confirm by remember { mutableStateOf<String?>(null) }

    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(1000) } }
    val groups = remember(sets) { sets.groupBy { it.exerciseId to it.exerciseOrder }.toList().sortedBy { it.first.second } }
    val lastTime by produceState(emptyMap<Long, List<SetEntry>>(), groups.size) {
        value = groups.associate { (k, _) -> k.first to repo.lastSets(k.first, sessionId) }
    }

    Scaffold(
        contentWindowInsets = safeScaffoldInsets(),
        topBar = {
            val s = session
            val elapsed = if (s == null) "" else " · ${(((s.endedAt ?: now) - s.startedAt) / 60_000)} min"
            SimpleTopBar((s?.name ?: "Workout") + elapsed, onBack)
        },
        bottomBar = {
            BottomActions {
                if (live) {
                    Button(onClick = { confirm = "finish" }) { Text("Finish") }
                    FilledTonalButton(onClick = onAddExercise) { Text("+ Exercise") }
                    TextButton(onClick = { confirm = "discard" }) { Text("Discard") }
                } else {
                    OutlinedButton(onClick = { confirm = "delete" }) { Text("Delete workout") }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp, padding.calculateTopPadding() + 8.dp, 12.dp, padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            restEnd?.let { end ->
                item(key = "rest") {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val left = ((end - now) / 1000).coerceAtLeast(0)
                            Text("Rest %d:%02d".format(left / 60, left % 60), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onTertiaryContainer)
                            FilledTonalButton(onClick = { timer.add(30) }) { Text("+30s") }
                            TextButton(onClick = { timer.cancel() }) { Text("Skip", color = MaterialTheme.colorScheme.onTertiaryContainer) }
                        }
                    }
                }
            }
            if (groups.isEmpty()) item { Text("Add an exercise to begin.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(groups, key = { "${it.first.first}-${it.first.second}" }) { (key, list) ->
                val exId = key.first
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Text(
                            names[exId] ?: "?",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.clickable { onExercise(exId) }.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                        list.forEachIndexed { i, s ->
                            SetRow(
                                index = i + 1,
                                set = s,
                                previous = lastTime[exId]?.getOrNull(i),
                                live = live,
                                onToggle = {
                                    scope.launch { if (repo.toggleDone(s)) timer.start(REST_SECONDS) }
                                },
                                onChange = { scope.launch { repo.updateSet(it) } },
                                onEdit = { editing = s },
                            )
                        }
                        if (live) {
                            Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { scope.launch { repo.addSet(sessionId, exId) } }) { Text("+ Set") }
                                if (list.size > 1) TextButton(onClick = { scope.launch { repo.removeSet(list.last()) } }) { Text("− Set") }
                                TextButton(onClick = { scope.launch { repo.removeExercise(sessionId, exId) } }) { Text("Remove") }
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let { s -> WeightDialog(s, onDismiss = { editing = null }, onSave = { scope.launch { repo.updateSet(it) }; editing = null }) }

    when (confirm) {
        "finish" -> SafeAlertDialog(
            onDismissRequest = { confirm = null },
            title = "Finish workout?",
            text = "Unchecked sets are dropped.",
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    timer.cancel()
                    scope.launch { onFinished(repo.finish(sessionId)) }
                }) { Text("Finish") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
        "discard", "delete" -> SafeAlertDialog(
            onDismissRequest = { confirm = null },
            title = if (confirm == "discard") "Discard workout?" else "Delete workout?",
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    timer.cancel()
                    scope.launch { repo.discard(sessionId); onBack() }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

/**
 * Checkbox first (reachable), then compact −/+ steppers. Kept narrow (~260 dp) so every
 * button stays left of the dead strip; last time's numbers sit under the weight.
 */
@Composable
private fun SetRow(
    index: Int,
    set: SetEntry,
    previous: SetEntry?,
    live: Boolean,
    onToggle: () -> Unit,
    onChange: (SetEntry) -> Unit,
    onEdit: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = set.done, onCheckedChange = { if (live) onToggle() }, enabled = live)
        Stepper(
            text = GymMath.fmt(set.weight) + " kg",
            sub = previous?.let { "$index · last ${GymMath.fmt(it.weight)}×${it.reps}" } ?: "$index",
            width = 64,
            enabled = live,
            onMinus = { onChange(set.copy(weight = (set.weight - 2.5).coerceAtLeast(0.0))) },
            onPlus = { onChange(set.copy(weight = set.weight + 2.5)) },
            onTap = onEdit,
        )
        Stepper(
            text = "×${set.reps}",
            sub = null,
            width = 36,
            enabled = live,
            onMinus = { onChange(set.copy(reps = (set.reps - 1).coerceAtLeast(0))) },
            onPlus = { onChange(set.copy(reps = set.reps + 1)) },
            onTap = onEdit,
        )
    }
}

@Composable
private fun Stepper(text: String, sub: String?, width: Int, enabled: Boolean, onMinus: () -> Unit, onPlus: () -> Unit, onTap: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (enabled) TextButton(onClick = onMinus, contentPadding = PaddingValues(0.dp), modifier = Modifier.width(30.dp)) { Text("−") }
        Column(
            Modifier.width(width.dp).clickable(enabled = enabled, onClick = onTap).padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            if (sub != null) {
                Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
        if (enabled) TextButton(onClick = onPlus, contentPadding = PaddingValues(0.dp), modifier = Modifier.width(30.dp)) { Text("+") }
    }
}

/** Exact weight/reps entry, with the plates to load per side of a 20 kg bar. */
@Composable
private fun WeightDialog(set: SetEntry, onDismiss: () -> Unit, onSave: (SetEntry) -> Unit) {
    val weight = rememberTextFieldState(GymMath.fmt(set.weight))
    val reps = rememberTextFieldState(set.reps.toString())
    val w = weight.text.toString().replace(',', '.').toDoubleOrNull()
    SafeDialog(onDismiss) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Set", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(state = weight, label = { Text("Weight (kg)") }, lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            OutlinedTextField(state = reps, label = { Text("Reps") }, lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            val plates = w?.let { GymMath.plates(it) }
            Text(
                when {
                    w == null -> ""
                    plates == null -> "Can't load exactly on a 20 kg bar"
                    plates.isEmpty() -> "Empty bar"
                    else -> "Per side: " + plates.joinToString(" + ") { GymMath.fmt(it) }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = w != null && reps.text.toString().toIntOrNull() != null,
                    onClick = { onSave(set.copy(weight = w!!, reps = reps.text.toString().toInt())) },
                ) { Text("Save") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    }
}

/** Shown after finishing: celebrates new personal records. */
@Composable
fun PrDialog(prs: List<PersonalRecord>, onDismiss: () -> Unit) {
    SafeAlertDialog(
        onDismissRequest = onDismiss,
        title = if (prs.isEmpty()) "Workout saved" else "New personal records 🎉",
        text = prs.joinToString("\n") { "${it.exercise}: ${GymMath.fmt(it.weight)} kg × ${it.reps} (e1RM ${GymMath.fmt(Math.round(it.e1rm * 10) / 10.0)})" }.ifEmpty { null },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Nice") } },
    )
}

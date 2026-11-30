package app.pua.feature.gym

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Button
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pua.ui.components.BottomActions
import app.pua.ui.components.SimpleTopBar
import app.pua.ui.touch.safeScaffoldInsets
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * Edits a routine in place (changes save immediately). A new routine is created on first
 * open so exercises can be added straight away; an empty unnamed one is removed on leave.
 */
@OptIn(FlowPreview::class)
@Composable
fun RoutineEditorScreen(repo: GymRepository, routineId: Long?, onAddExercise: (Long) -> Unit, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var id by remember { mutableLongStateOf(routineId ?: 0L) }
    val name = rememberTextFieldState()
    LaunchedEffect(Unit) {
        if (id == 0L) id = repo.saveRoutine(Routine(name = "New routine"))
        repo.routine(id)?.let { if (name.text.isEmpty()) name.setTextAndPlaceCursorAtEnd(it.name) }
        snapshotFlow { name.text.toString() }.drop(1).debounce(400).collect { n ->
            repo.routine(id)?.let { repo.saveRoutine(it.copy(name = n.ifBlank { "Routine" })) }
        }
    }
    val items by (if (id == 0L) kotlinx.coroutines.flow.flowOf(emptyList()) else repo.routineItems(id)).collectAsStateWithLifecycle(initialValue = emptyList())
    val exercises by repo.exercises.collectAsStateWithLifecycle(initialValue = emptyList())
    val names = remember(exercises) { exercises.associate { it.id to it.name } }

    Scaffold(
        contentWindowInsets = safeScaffoldInsets(),
        topBar = { SimpleTopBar("Routine", onBack) },
        bottomBar = {
            BottomActions {
                Button(onClick = onBack) { Text("Done") }
                FilledTonalButton(onClick = { if (id != 0L) onAddExercise(id) }) { Text("+ Exercise") }
                TextButton(onClick = { scope.launch { repo.routine(id)?.let { repo.deleteRoutine(it) }; onBack() } }) { Text("Delete") }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp, padding.calculateTopPadding() + 8.dp, 16.dp, padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { OutlinedTextField(state = name, label = { Text("Name") }, lineLimits = TextFieldLineLimits.SingleLine, modifier = Modifier.fillMaxWidth()) }
            items(items, key = { it.id }) { item ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(names[item.exerciseId] ?: "?", style = MaterialTheme.typography.titleMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Counter("sets", item.sets) { scope.launch { repo.updateRoutineItem(item.copy(sets = it.coerceIn(1, 20))) } }
                            Counter("reps", item.reps) { scope.launch { repo.updateRoutineItem(item.copy(reps = it.coerceIn(1, 100))) } }
                        }
                        TextButton(onClick = { scope.launch { repo.removeRoutineItem(item) } }, contentPadding = PaddingValues(0.dp)) { Text("Remove") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Counter(label: String, value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { onChange(value - 1) }, contentPadding = PaddingValues(0.dp)) { Text("−") }
        Text("$value $label")
        TextButton(onClick = { onChange(value + 1) }, contentPadding = PaddingValues(0.dp)) { Text("+") }
    }
}

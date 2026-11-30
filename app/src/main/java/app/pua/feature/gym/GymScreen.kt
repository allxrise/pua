package app.pua.feature.gym

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pua.ui.touch.safeScaffoldInsets
import app.pua.ui.touch.safeTopBarInsets
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GymScreen(
    repo: GymRepository,
    onOpenSession: (Long) -> Unit,
    onEditRoutine: (Long?) -> Unit,
    onExercises: () -> Unit,
) {
    val active by repo.activeSession.collectAsStateWithLifecycle(initialValue = null)
    val routines by repo.routines.collectAsStateWithLifecycle(initialValue = emptyList())
    val items by repo.allRoutineItems.collectAsStateWithLifecycle(initialValue = emptyList())
    val exercises by repo.exercises.collectAsStateWithLifecycle(initialValue = emptyList())
    val history by repo.history.collectAsStateWithLifecycle(initialValue = emptyList())
    val names = remember(exercises) { exercises.associate { it.id to it.name } }
    val scope = rememberCoroutineScope()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    fun start(r: Routine?) = scope.launch { onOpenSession(repo.start(r)) }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = safeScaffoldInsets(),
        topBar = { LargeTopAppBar(title = { Text("Gym") }, scrollBehavior = scroll, windowInsets = safeTopBarInsets()) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp, padding.calculateTopPadding() + 12.dp, 16.dp, padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                val a = active
                if (a != null) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenSession(a.id) },
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${a.name} in progress", style = MaterialTheme.typography.titleMedium)
                            Text("Started ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(a.startedAt))}")
                            Button(onClick = { onOpenSession(a.id) }) { Text("Resume") }
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { start(null) }) { Text("Start empty workout") }
                        OutlinedButton(onClick = onExercises) { Text("Exercises") }
                    }
                }
            }
            item { Header("Routines") }
            items(routines, key = { "r${it.id}" }) { r ->
                val list = items.filter { it.routineId == r.id }
                ElevatedCard(Modifier.fillMaxWidth().clickable { onEditRoutine(r.id) }, shape = MaterialTheme.shapes.large) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(r.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            list.joinToString(" · ") { "${names[it.exerciseId] ?: "?"} ${it.sets}×${it.reps}" }.ifEmpty { "No exercises yet" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (active == null && list.isNotEmpty()) FilledTonalButton(onClick = { start(r) }) { Text("Start") }
                    }
                }
            }
            item { OutlinedButton(onClick = { onEditRoutine(null) }) { Text("+ New routine") } }
            item { Header("History") }
            if (history.isEmpty()) item { Text("No workouts yet", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(history, key = { "h${it.id}" }) { h ->
                ElevatedCard(Modifier.fillMaxWidth().clickable { onOpenSession(h.id) }) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(h.name, style = MaterialTheme.typography.titleMedium)
                            val mins = ((h.endedAt ?: h.startedAt) - h.startedAt) / 60_000
                            Text(
                                "${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(h.startedAt))} · $mins min · ${h.sets} sets · ${GymMath.fmt(h.volume)} kg",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Header(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
}

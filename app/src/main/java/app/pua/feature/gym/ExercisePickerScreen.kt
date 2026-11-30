package app.pua.feature.gym

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pua.ui.components.SimpleTopBar
import app.pua.ui.touch.safeScaffoldInsets
import kotlinx.coroutines.launch

/** Search the library; picking (or creating) calls [onPick]. With [onPick] = null it browses to stats. */
@Composable
fun ExercisePickerScreen(
    repo: GymRepository,
    title: String,
    onPick: (Long) -> Unit,
    onBack: () -> Unit,
) {
    val all by repo.exercises.collectAsStateWithLifecycle(initialValue = emptyList())
    val query = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { focus.requestFocus() }
    val q = query.text.toString().trim()
    val shown = remember(all, q) {
        if (q.isEmpty()) all else all.filter { it.name.contains(q, true) || it.muscle.contains(q, true) || it.equipment.contains(q, true) }
    }
    Scaffold(
        contentWindowInsets = safeScaffoldInsets(),
        topBar = { SimpleTopBar(title, onBack) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, padding.calculateTopPadding() + 8.dp, 16.dp, padding.calculateBottomPadding() + 16.dp)) {
            item {
                OutlinedTextField(state = query, placeholder = { Text("Search or type a new exercise") }, lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).padding(bottom = 8.dp))
            }
            if (q.isNotEmpty() && all.none { it.name.equals(q, true) }) {
                item {
                    Text("+ Create “$q”", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.fillMaxWidth().clickable { scope.launch { onPick(repo.exerciseNamed(q).id) } }.padding(vertical = 14.dp))
                    HorizontalDivider()
                }
            }
            items(shown, key = { it.id }) { e ->
                Column(Modifier.fillMaxWidth().clickable { onPick(e.id) }.padding(vertical = 12.dp)) {
                    Text(e.name, style = MaterialTheme.typography.bodyLarge)
                    Text(listOf(e.muscle, e.equipment).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider()
            }
        }
    }
}

package app.pua.feature.reminders

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.MaterialShapes
import app.pua.ui.components.EmptyState
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pua.ui.components.SimpleTopBar
import app.pua.ui.touch.safeScaffoldInsets

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlacesScreen(repo: RemindersRepository, onOpen: (Long?) -> Unit, onBack: () -> Unit) {
    val places by repo.places.collectAsStateWithLifecycle(initialValue = emptyList())
    Scaffold(
        contentWindowInsets = safeScaffoldInsets(),
        topBar = { SimpleTopBar("Places", onBack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { onOpen(null) }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("New place") })
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp, padding.calculateTopPadding() + 8.dp, 16.dp, padding.calculateBottomPadding() + 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (places.isEmpty()) item { EmptyState(Icons.Filled.Place, "No places yet", "Add Home, Work, Gym… for “remind me when I arrive”.", shape = MaterialShapes.Pentagon) }
            items(places, key = { it.id }) { p ->
                ElevatedCard(Modifier.fillMaxWidth().clickable { onOpen(p.id) }) {
                    Column(Modifier.padding(16.dp)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "%.5f, %.5f · %d m".format(p.lat, p.lng, p.radiusM.toInt()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

package app.pua.feature.settings

import app.pua.ui.touch.safeScaffoldInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pua.data.SettingsRepository
import app.pua.data.TouchZone
import app.pua.data.AppPrefs
import app.pua.data.prefs
import app.pua.data.setCurrency
import app.pua.data.setModuleVisible
import app.pua.data.setVaultUri
import app.pua.data.ThemeMode
import app.pua.data.setTheme
import app.pua.data.setSetupDone
import app.pua.PuaApp
import app.pua.feature.notes.FileStore
import app.pua.feature.notes.SafStore
import app.pua.ui.shell.Modules
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import app.pua.ui.touch.TouchMapDialog
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(settings: SettingsRepository, defaultCurrency: String, health: app.pua.feature.health.Health, app: PuaApp, onBack: () -> Unit) {
    val prefs by settings.prefs(defaultCurrency).collectAsStateWithLifecycle(initialValue = AppPrefs(defaultCurrency))
    val zone by settings.touchZone.collectAsStateWithLifecycle(initialValue = TouchZone())
    val scope = rememberCoroutineScope()
    var calibrating by remember { mutableStateOf(false) }
    fun update(f: (TouchZone) -> TouchZone) = scope.launch { settings.update(f) }

    Scaffold(
        contentWindowInsets = safeScaffoldInsets(),
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Touch area", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            SwitchRow("Keep controls out of the dead strip", zone.enabled) { v -> update { it.copy(enabled = v) } }
            val slider = remember { SliderState(zone.deadFraction, 0, 0f..TouchZone.MAX_DEAD_FRACTION) }
            // Follow stored value (e.g. after calibration); persist only when the drag ends.
            LaunchedEffect(zone.deadFraction) { slider.value = zone.deadFraction }
            Column {
                Text("Dead strip width: ${(slider.value * 100).roundToInt()}%")
                Slider(
                    slider,
                    onValueChange = { slider.value = it },
                    enabled = zone.enabled,
                    onValueChangeFinished = { update { it.copy(deadFraction = slider.value) } },
                )
            }
            Button(onClick = { calibrating = true }) { Text("Map touch area…") }
            SwitchRow("Shrink the app to the touchable area", zone.reserveStrip) { v -> update { it.copy(reserveStrip = v) } }
            if (zone.reserveStrip) {
                SwitchRow("Show clock in the dead strip", zone.showRail) { v -> update { it.copy(showRail = v) } }
            }
            SwitchRow("Tint the dead strip (debug)", zone.debugTint) { v -> update { it.copy(debugTint = v) } }

            Text("Theme", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { m ->
                    FilterChip(
                        selected = prefs.theme == m,
                        onClick = { scope.launch { settings.setTheme(m) } },
                        label = { Text(m.name.lowercase().replaceFirstChar { it.uppercase() }) },
                    )
                }
            }

            Text("Notes folder", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            NotesFolderRow(app)

            Text("Modules", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Modules.all.forEach { (key, label) ->
                SwitchRow(label, key !in prefs.hiddenModules) { v -> scope.launch { settings.setModuleVisible(key, v) } }
            }

            Text("Health Connect", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            HealthConnectRow(health)

            androidx.compose.material3.OutlinedButton(onClick = { scope.launch { settings.setSetupDone(false) } }) { Text("Run first-time setup again") }

            Text("Currency", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf(defaultCurrency) + listOf("TRY", "USD", "EUR", "GBP")).distinct().forEach { c ->
                    FilterChip(selected = prefs.currency == c, onClick = { scope.launch { settings.setCurrency(c) } }, label = { Text(c) })
                }
            }
        }
    }

    if (calibrating) {
        TouchMapDialog(
            onDismiss = { calibrating = false },
            onSave = { f ->
                update { it.copy(enabled = true, deadFraction = f) }
                calibrating = false
            },
        )
    }
}

/** Switch on the LEFT, label after it, so the control itself is always reachable. */
@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Switch(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
internal fun HealthConnectRow(health: app.pua.feature.health.Health) {
    var granted by remember { mutableStateOf<Set<String>>(emptySet()) }
    val scope = rememberCoroutineScope()
    androidx.compose.runtime.LaunchedEffect(Unit) { granted = health.granted() }
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(health.permissionContract()) { granted = it }
    when {
        !health.available -> Text("Health Connect isn't available on this device.", style = MaterialTheme.typography.bodySmall)
        granted.containsAll(health.permissions) -> Text("Connected: workouts are saved, steps show on Today.", style = MaterialTheme.typography.bodyMedium)
        else -> Button(onClick = { scope.launch { launcher.launch(health.permissions) } }) { Text("Connect Health Connect") }
    }
}

/**
 * Pick any folder (e.g. a Syncthing or Obsidian vault) for the .md files, or go back to app
 * storage. Existing notes are copied to the new place (never deleted from the old one).
 */
@Composable
internal fun NotesFolderRow(app: PuaApp) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val location by app.notes.location.collectAsStateWithLifecycle()
    val custom = app.notes.store is SafStore
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            status = runCatching {
                val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, flags)
                val store = SafStore(context, uri)
                app.notes.useStore(store, copyExisting = true)
                settingsOf(app).setVaultUri(uri.toString())
                app.reindexNotes()
                "Notes now live in “${store.label}”. Existing notes were copied there."
            }.getOrElse { "Couldn't use that folder: ${it.message}" }
            busy = false
        }
    }

    Text("Where your .md files are: $location", style = MaterialTheme.typography.bodyMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = !busy, onClick = { picker.launch(null) }) { Text(if (custom) "Change folder…" else "Choose folder…") }
        if (custom) {
            androidx.compose.material3.TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    app.notes.useStore(FileStore(app.filesDir.resolve("vault")), copyExisting = true)
                    settingsOf(app).setVaultUri(null)
                    app.reindexNotes()
                    status = "Back to app storage. Notes from the folder were copied."
                    busy = false
                }
            }) { Text("Use app storage") }
        }
    }
    status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
}

private fun settingsOf(app: PuaApp) = app.settings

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
import app.pua.ui.shell.Modules
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import app.pua.ui.touch.TouchMapDialog
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(settings: SettingsRepository, defaultCurrency: String, onBack: () -> Unit) {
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

            Text("Modules", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Modules.all.forEach { (key, label) ->
                SwitchRow(label, key !in prefs.hiddenModules) { v -> scope.launch { settings.setModuleVisible(key, v) } }
            }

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

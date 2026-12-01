package app.pua.feature.settings

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pua.PuaApp
import app.pua.data.TouchZone
import app.pua.data.setSetupDone
import app.pua.feature.reminders.LocationPermissionCard
import app.pua.ui.touch.TouchMapDialog
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * First-run setup: everything Pua needs, in order of importance, all optional. Shown once;
 * Settings can bring it back.
 */
@Composable
fun SetupScreen(app: PuaApp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val zone by app.settings.touchZone.collectAsStateWithLifecycle(initialValue = TouchZone())
    var mapping by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    @Suppress("UNUSED_EXPRESSION") tick
    val notifOk = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Welcome to Pua", style = MaterialTheme.typography.displaySmall)
        Text("A few things to set up. Everything here is optional and can be changed later in Settings.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Step("1. Touch area", "Map where your screen stops responding, so every control stays reachable. " +
            "Currently ${(zone.deadFraction * 100).roundToInt()}% of the width on the right is treated as untouchable.") {
            FilledTonalButton(onClick = { mapping = true }) { Text("Map touch area") }
        }
        Step("2. Notifications", "Reminders, rest timer and renewal alerts need notifications.") {
            if (notifOk) Text("Allowed ✓", color = MaterialTheme.colorScheme.primary)
            else FilledTonalButton(onClick = { askNotif.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Allow notifications") }
        }
        Step("3. Notes folder", "Keep notes in app storage, or pick a folder that Syncthing or Obsidian also uses.") {
            NotesFolderRow(app)
        }
        Step("4. Place reminders", "Optional. Needed for “remind me when I'm at…”.") {
            val locOk = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                .all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
            if (locOk) Text("Allowed ✓", color = MaterialTheme.colorScheme.primary) else LocationPermissionCard()
        }
        Step("5. Health Connect", "Optional. Saves workouts and shows today's steps.") {
            HealthConnectRow(app.health)
        }
        Button(onClick = { scope.launch { app.settings.setSetupDone(true) } }, modifier = Modifier.padding(top = 8.dp)) { Text("Start using Pua") }
        TextButton(onClick = { scope.launch { app.settings.setSetupDone(true) } }) { Text("Skip for now") }
    }

    if (mapping) {
        TouchMapDialog(
            onDismiss = { mapping = false },
            onSave = { f -> scope.launch { app.settings.update { it.copy(enabled = true, deadFraction = f) } }; mapping = false },
        )
    }
}

@Composable
private fun Step(title: String, body: String, content: @Composable ColumnScope.() -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(body, style = MaterialTheme.typography.bodyMedium)
            content()
        }
    }
}

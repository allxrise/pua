package app.pua.feature.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.pua.ui.components.SimpleTopBar
import app.pua.ui.touch.SafeAlertDialog
import app.pua.ui.touch.safeScaffoldInsets
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun BackupScreen(manager: BackupManager, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val password = rememberTextFieldState()
    val confirm = rememberTextFieldState()
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<android.net.Uri?>(null) }
    val pw = password.text.toString()
    val ok = pw.length >= 8 && pw == confirm.text.toString()

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            status = runCatching { "Saved backup (${manager.export(uri, pw.toCharArray())} files)" }.getOrElse { "Export failed: ${it.message}" }
            busy = false
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> pendingImport = uri }

    Scaffold(contentWindowInsets = safeScaffoldInsets(), topBar = { SimpleTopBar("Backup", onBack) }) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Everything — notes, reminders, places, workouts, habits, money and settings — in one encrypted file. " +
                "Keep it in a synced folder (Syncthing, Drive…). Without the password it can't be opened.",
                style = MaterialTheme.typography.bodyMedium)
            OutlinedSecureTextField(state = password, label = { Text("Password (8+ characters)") }, textObfuscationMode = TextObfuscationMode.RevealLastTyped, modifier = Modifier.fillMaxWidth())
            OutlinedSecureTextField(state = confirm, label = { Text("Repeat password") }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = ok && !busy, onClick = { exporter.launch("pua-backup-${LocalDate.now()}.puab") }) { Text("Export") }
                OutlinedButton(enabled = ok && !busy, onClick = { importer.launch(arrayOf("*/*")) }) { Text("Restore…") }
            }
            status?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }
    }

    pendingImport?.let { uri ->
        SafeAlertDialog(
            onDismissRequest = { pendingImport = null },
            title = "Replace everything?",
            text = "All current data is replaced by the backup and pua restarts.",
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    busy = true
                    scope.launch {
                        runCatching { manager.import(uri, pw.toCharArray()) }
                            .onSuccess { manager.restart(context) }
                            .onFailure { status = if (it is BackupCrypto.BadPassword) it.message else "Restore failed: ${it.message}"; busy = false }
                    }
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("Cancel") } },
        )
    }
}

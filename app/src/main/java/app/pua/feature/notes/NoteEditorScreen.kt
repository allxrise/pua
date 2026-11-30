package app.pua.feature.notes

import androidx.compose.foundation.layout.windowInsetsPadding
import app.pua.ui.touch.deadInsets
import app.pua.ui.touch.safeTopBarInsets
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop

@OptIn(ExperimentalMaterial3Api::class, FlowPreview::class)
@Composable
fun NoteEditorScreen(
    repo: NotesRepository,
    appScope: CoroutineScope,
    noteName: String,
    onBack: () -> Unit,
) {
    val isNew = noteName.startsWith("Untitled")
    val title = rememberTextFieldState(if (isNew) "" else noteName)
    val titleFocus = remember { FocusRequester() }
    val body = rememberTextFieldState()
    var session by remember { mutableStateOf<NoteSession?>(null) }

    LaunchedEffect(noteName) {
        val text = repo.read(noteName)
        body.setTextAndPlaceCursorAtEnd(text)
        body.undoState.clearHistory()
        session = NoteSession(repo, appScope, noteName, text)
        if (isNew) titleFocus.requestFocus()
    }

    val active = session
    if (active != null) {
        LaunchedEffect(active) {
            snapshotFlow { title.text.toString() to body.text.toString() }
                .drop(1)
                .debounce(500)
                .collect { (t, b) -> active.submit(t, b) }
        }
        DisposableEffect(active) {
            onDispose { active.finish(title.text.toString(), body.text.toString()) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                windowInsets = safeTopBarInsets(),
                title = {
                    TitleField(title, Modifier.focusRequester(titleFocus))
                },
            )
        },
        bottomBar = {
            EditorToolbar(body, Modifier.navigationBarsPadding().imePadding())
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            BasicTextField(
                state = body,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

@Composable
private fun TitleField(state: TextFieldState, modifier: Modifier = Modifier) {
    Box {
        if (state.text.isEmpty()) {
            Text(
                "Title",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        BasicTextField(
            state = state,
            lineLimits = TextFieldLineLimits.SingleLine,
            textStyle = MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = modifier.fillMaxWidth(),
        )
    }
}

/**
 * Formatting + key replacements above the keyboard. Enter and Backspace come first:
 * on a standard keyboard those keys are in the untouchable strip.
 */
@Composable
private fun EditorToolbar(state: TextFieldState, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.windowInsetsPadding(deadInsets())) {
            Row(
                Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(onClick = { MarkdownEditing.newline(state) }) { Text("↵ Enter") }
                FilledTonalButton(onClick = { MarkdownEditing.backspace(state) }) { Text("⌫") }
                FilledTonalButton(onClick = { state.undoState.undo() }, enabled = state.undoState.canUndo) { Text("↶") }
                FilledTonalButton(onClick = { state.undoState.redo() }, enabled = state.undoState.canRedo) { Text("↷") }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
            ) {
                ToolKey("H") { MarkdownEditing.cycleHeading(state) }
                ToolKey("B", mono = false) { MarkdownEditing.wrap(state, "**") }
                ToolKey("I", mono = false) { MarkdownEditing.wrap(state, "*") }
                ToolKey("☐") { MarkdownEditing.toggleTask(state) }
                ToolKey("•") { MarkdownEditing.toggleBullet(state) }
                ToolKey("⇥") { MarkdownEditing.indent(state) }
                ToolKey("⇤") { MarkdownEditing.outdent(state) }
                ToolKey("[ ]()") { MarkdownEditing.link(state) }
                ToolKey("`") { MarkdownEditing.wrap(state, "`") }
                ToolKey("~~") { MarkdownEditing.wrap(state, "~~") }
                ToolKey("==") { MarkdownEditing.wrap(state, "==") }
            }
        }
    }
}

@Composable
private fun ToolKey(label: String, mono: Boolean = true, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.size(width = 56.dp, height = 48.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium.let { if (mono) it.copy(fontFamily = FontFamily.Monospace) else it },
        )
    }
}

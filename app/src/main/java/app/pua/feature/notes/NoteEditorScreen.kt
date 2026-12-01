package app.pua.feature.notes

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.pua.feature.notes.live.LiveEditor
import app.pua.feature.notes.live.LiveEditorState
import app.pua.ui.touch.deadInsets
import app.pua.ui.touch.safeTopBarInsets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop

/**
 * Note editor with two modes over the same markdown: live preview (default, Obsidian-style)
 * and source (plain text). Both autosave through one [NoteSession].
 */
@OptIn(ExperimentalMaterial3Api::class, FlowPreview::class)
@Composable
fun NoteEditorScreen(
    repo: NotesRepository,
    appScope: CoroutineScope,
    noteName: String,
    onBack: () -> Unit,
    onOpenNote: (String) -> Unit = {},
) {
    val isNew = noteName.startsWith("Untitled")
    val title = rememberTextFieldState(if (isNew) "" else noteName)
    val titleFocus = remember { FocusRequester() }
    val source = rememberTextFieldState()
    var live by rememberSaveable { mutableStateOf(true) }
    var liveState by remember { mutableStateOf<LiveEditorState?>(null) }
    var session by remember { mutableStateOf<NoteSession?>(null) }

    fun currentBody(): String = if (live) liveState?.text ?: "" else source.text.toString()

    LaunchedEffect(noteName) {
        val text = repo.read(noteName)
        source.setTextAndPlaceCursorAtEnd(text)
        source.undoState.clearHistory()
        liveState = LiveEditorState(text)
        session = NoteSession(repo, appScope, noteName, text)
        if (isNew) titleFocus.requestFocus()
    }

    fun switchMode() {
        if (live) {
            source.setTextAndPlaceCursorAtEnd(liveState?.text ?: "")
        } else {
            liveState = LiveEditorState(source.text.toString())
        }
        live = !live
    }

    val active = session
    if (active != null) {
        LaunchedEffect(active) {
            snapshotFlow { title.text.toString() to currentBody() }
                .drop(1)
                .debounce(500)
                .collect { (t, b) -> active.submit(t, b) }
        }
        DisposableEffect(active) {
            onDispose { active.finish(title.text.toString(), currentBody()) }
        }
    }

    val target: ToolbarTarget? = if (live) liveState else remember(source) { SourceTarget(source) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                windowInsets = safeTopBarInsets(),
                title = { TitleField(title, Modifier.focusRequester(titleFocus)) },
                actions = { TextButton(onClick = ::switchMode) { Text(if (live) "Source" else "Preview") } },
            )
        },
        bottomBar = { target?.let { EditorToolbar(it, Modifier.navigationBarsPadding().imePadding()) } },
    ) { padding ->
        val ls = liveState
        if (live && ls != null) {
            LiveEditor(
                state = ls,
                imageModel = repo::imageModel,
                onOpenNote = onOpenNote,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding()),
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(Modifier.padding(padding).fillMaxSize()) {
                BasicTextField(
                    state = source,
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface, fontFamily = FontFamily.Monospace),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}

@Composable
private fun TitleField(state: TextFieldState, modifier: Modifier = Modifier) {
    Box {
        if (state.text.isEmpty()) {
            Text("Title", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun EditorToolbar(target: ToolbarTarget, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.windowInsetsPadding(deadInsets())) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = target::newline) { Text("↵ Enter") }
                FilledTonalButton(onClick = target::backspace) { Text("⌫") }
                FilledTonalButton(onClick = target::undo, enabled = target.canUndo) { Text("↶") }
                FilledTonalButton(onClick = target::redo, enabled = target.canRedo) { Text("↷") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp)) {
                ToolKey("H") { target.apply(MarkdownEditing::cycleHeading) }
                ToolKey("B", mono = false) { target.apply { MarkdownEditing.wrap(it, "**") } }
                ToolKey("I", mono = false) { target.apply { MarkdownEditing.wrap(it, "*") } }
                ToolKey("☐") { target.apply(MarkdownEditing::toggleTask) }
                ToolKey("•") { target.apply(MarkdownEditing::toggleBullet) }
                ToolKey("⇥") { target.apply(MarkdownEditing::indent) }
                ToolKey("⇤") { target.apply(MarkdownEditing::outdent) }
                ToolKey("[ ]()") { target.apply(MarkdownEditing::link) }
                ToolKey("[[ ]]") { target.apply { MarkdownEditing.wrapPair(it, "[[", "]]") } }
                ToolKey("`") { target.apply { MarkdownEditing.wrap(it, "`") } }
                ToolKey("~~") { target.apply { MarkdownEditing.wrap(it, "~~") } }
                ToolKey("==") { target.apply { MarkdownEditing.wrap(it, "==") } }
            }
        }
    }
}

@Composable
private fun ToolKey(label: String, mono: Boolean = true, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.size(width = 60.dp, height = 48.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium.let { if (mono) it.copy(fontFamily = FontFamily.Monospace) else it }, maxLines = 1)
    }
}

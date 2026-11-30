package app.pua.feature.notes

import androidx.compose.foundation.text.input.TextFieldState

/** What the keyboard toolbar edits: the whole note (source mode) or the focused block (live mode). */
interface ToolbarTarget {
    val canUndo: Boolean
    val canRedo: Boolean
    fun newline()
    fun backspace()
    fun undo()
    fun redo()
    /** Runs a [MarkdownEditing] command against the current text and cursor. */
    fun apply(op: (TextFieldState) -> Unit)
}

class SourceTarget(private val state: TextFieldState) : ToolbarTarget {
    override val canUndo get() = state.undoState.canUndo
    override val canRedo get() = state.undoState.canRedo
    override fun newline() = MarkdownEditing.newline(state)
    override fun backspace() = MarkdownEditing.backspace(state)
    override fun undo() = state.undoState.undo()
    override fun redo() = state.undoState.redo()
    override fun apply(op: (TextFieldState) -> Unit) = op(state)
}

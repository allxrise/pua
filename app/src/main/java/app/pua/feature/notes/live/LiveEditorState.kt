package app.pua.feature.notes.live

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import app.pua.feature.notes.MarkdownEditing
import app.pua.feature.notes.ToolbarTarget

/**
 * State of the live-preview editor: the note as blocks, which block is being edited, and a
 * note-wide undo history.
 *
 * The focused block's field holds a zero-width [SENTINEL] before the text. Soft keyboards don't
 * report Backspace at the start of an empty field, but they do delete the sentinel — that's how
 * "backspace at block start" (merge with the previous block) is detected.
 */
class LiveEditorState(initial: String) : ToolbarTarget {
    val blocks = mutableStateListOf<Block>().apply { addAll(Blocks.split(initial)) }
    var focus by mutableStateOf<Int?>(null)
        private set
    var value by mutableStateOf(TextFieldValue())
        private set
    /** Bumped whenever the focused field must (re)request keyboard focus. */
    var focusToken by mutableIntStateOf(0)
        private set

    private val undoStack = ArrayDeque<String>().apply { add(initial) }
    private val redoStack = ArrayDeque<String>()
    private var lastPush = 0L
    private var undoSize by mutableIntStateOf(1)
    private var redoSize by mutableIntStateOf(0)

    val text: String get() = Blocks.join(blocks)
    override val canUndo get() = undoSize > 1
    override val canRedo get() = redoSize > 0

    private fun field(text: String, cursor: Int) = TextFieldValue(SENTINEL + text, TextRange(cursor + 1))

    private fun snapshot(force: Boolean = false) {
        val t = text
        val now = System.currentTimeMillis()
        if (undoStack.lastOrNull() == t) return
        if (force || now - lastPush > 900 || undoStack.size <= 1) {
            undoStack.addLast(t)
            if (undoStack.size > 300) undoStack.removeFirst()
        } else {
            undoStack[undoStack.lastIndex] = t // coalesce fast typing into one step
        }
        lastPush = now
        redoStack.clear()
        undoSize = undoStack.size; redoSize = 0
    }

    /** Line index where block [i] starts; used to find "the same place" after regrouping. */
    private fun startLine(i: Int) = blocks.take(i).sumOf { it.text.count { c -> c == '\n' } + 1 }

    /** Re-splits the note (e.g. after typing ``` or a table) and returns the block at [line]. */
    private fun regroup(line: Int): Int {
        val again = Blocks.split(text)
        if (again.map { it.text } != blocks.map { it.text }) {
            blocks.clear(); blocks.addAll(again)
        }
        var acc = 0
        blocks.forEachIndexed { i, b ->
            val lines = b.text.count { it == '\n' } + 1
            if (line < acc + lines) return i
            acc += lines
        }
        return blocks.lastIndex
    }

    fun focusAt(index: Int, cursor: Int? = null) {
        val target = if (focus != null && focus != index) regroup(startLine(index)) else index
        if (blocks.isEmpty()) blocks.add(Block(Blocks.newId(), ""))
        val i = target.coerceIn(0, blocks.lastIndex)
        focus = i
        val t = blocks[i].text
        value = field(t, (cursor ?: t.length).coerceIn(0, t.length))
        focusToken++
    }

    fun blur() {
        if (focus != null) { focus = null; regroup(0) }
    }

    /** Tap below the last block: edit it if empty, otherwise start a new line. */
    fun focusEnd() {
        if (blocks.isEmpty() || blocks.last().text.isNotEmpty()) blocks.add(Block(Blocks.newId(), ""))
        focusAt(blocks.lastIndex)
    }

    fun toggleTask(i: Int) {
        blocks[i] = blocks[i].copy(text = Blocks.toggleTask(blocks[i].text))
        snapshot(force = true)
    }

    fun onValueChange(v: TextFieldValue) {
        val i = focus ?: return
        if (!v.text.startsWith(SENTINEL)) { backspaceAtStart(i); return }
        val raw = v.text.substring(1)
        val sel = TextRange((v.selection.start - 1).coerceAtLeast(0), (v.selection.end - 1).coerceAtLeast(0))
        val block = blocks[i]
        if (!block.multiline && raw.contains('\n')) {
            val nl = raw.indexOf('\n')
            if (raw.count { it == '\n' } == 1 && sel.collapsed && sel.start == nl + 1) {
                enter(i, raw.removeRange(nl, nl + 1), nl)
            } else {
                // Pasted several lines: let them become their own blocks.
                blocks[i] = block.copy(text = raw)
                val lastLine = startLine(i) + raw.substring(0, sel.end).count { it == '\n' }
                val j = regroup(lastLine)
                focus = j
                val t = blocks[j].text
                value = field(t, t.length)
                focusToken++
                snapshot(force = true)
            }
            return
        }
        blocks[i] = block.copy(text = raw)
        value = if (v.selection.start == 0 || v.selection.end == 0) v.copy(selection = TextRange(maxOf(1, v.selection.start), maxOf(1, v.selection.end))) else v
        snapshot()
    }

    private fun enter(i: Int, text: String, cursor: Int) {
        val s = Blocks.splitAt(text, cursor)
        blocks[i] = blocks[i].copy(text = s.current)
        if (s.next != null) {
            blocks.add(i + 1, Block(Blocks.newId(), s.next))
            focus = i + 1
            value = field(s.next, s.nextCursor)
            focusToken++
        } else {
            value = field(s.current, s.current.length)
        }
        snapshot(force = true)
    }

    private fun backspaceAtStart(i: Int) {
        val cur = blocks[i].text
        val stripped = Blocks.stripPrefix(cur)
        when {
            stripped != null -> { blocks[i] = blocks[i].copy(text = stripped); value = field(stripped, 0) }
            i > 0 -> {
                val prev = blocks[i - 1].text
                blocks[i - 1] = blocks[i - 1].copy(text = prev + cur)
                blocks.removeAt(i)
                focus = i - 1
                value = field(prev + cur, prev.length)
                focusToken++
            }
            else -> value = field(cur, 0)
        }
        snapshot(force = true)
    }

    // --- Toolbar ---

    private fun cursor() = (value.selection.start - 1).coerceAtLeast(0)

    override fun newline() {
        val i = focus ?: return focusEnd()
        val b = blocks[i]
        val c = cursor()
        if (b.multiline) onValueChange(field(b.text.substring(0, c) + "\n" + b.text.substring(c), c + 1))
        else enter(i, b.text, c)
    }

    override fun backspace() {
        val i = focus ?: return
        val sel = value.selection
        if (sel.collapsed && sel.start <= 1) backspaceAtStart(i)
        else apply { MarkdownEditing.backspace(it) }
    }

    override fun apply(op: (TextFieldState) -> Unit) {
        val i = focus ?: run { focusEnd(); focus!! }
        val s = TextFieldState(blocks[i].text, TextRange(cursor(), (value.selection.end - 1).coerceAtLeast(0)))
        op(s)
        val t = s.text.toString()
        // A command may have produced several lines (e.g. Enter in a list); regroup if so.
        blocks[i] = blocks[i].copy(text = t)
        value = TextFieldValue(SENTINEL + t, TextRange(s.selection.start + 1, s.selection.end + 1))
        snapshot(force = true)
    }

    private fun restore(t: String) {
        blocks.clear(); blocks.addAll(Blocks.split(t))
        focus = null
        undoSize = undoStack.size; redoSize = redoStack.size
    }

    override fun undo() {
        if (undoStack.size <= 1) return
        redoStack.addLast(undoStack.removeLast())
        restore(undoStack.last())
    }

    override fun redo() {
        val t = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(t)
        restore(t)
    }

    companion object { const val SENTINEL = "​" }
}

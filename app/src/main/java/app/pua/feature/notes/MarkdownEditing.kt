package app.pua.feature.notes

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.insert
import androidx.compose.ui.text.TextRange

/**
 * Plain-text markdown editing commands for the toolbar above the keyboard.
 * Enter and Backspace are included because those keys sit in the untouchable right side
 * of most keyboard layouts.
 */
object MarkdownEditing {
    private val LIST_PREFIX = Regex("""^(\s*)([-*+] \[[ xX]\] |[-*+] |(\d+)[.)] )""")

    private fun TextFieldBuffer.lineStart(pos: Int): Int =
        asCharSequence().lastIndexOf('\n', (pos - 1).coerceAtLeast(0)).let { if (pos == 0) 0 else it + 1 }

    private fun TextFieldBuffer.lineEnd(pos: Int): Int =
        asCharSequence().indexOf('\n', pos).let { if (it < 0) length else it }

    private fun TextFieldBuffer.currentLine(): Pair<Int, String> {
        val start = lineStart(selection.min)
        return start to asCharSequence().substring(start, lineEnd(selection.min))
    }

    /** Enter with list continuation; Enter on an empty list item ends the list. */
    fun newline(state: TextFieldState) = state.edit {
        val (start, line) = currentLine()
        val match = LIST_PREFIX.find(line)
        if (match == null) {
            replace(selection.min, selection.max, "\n")
            return@edit
        }
        if (line.length == match.value.length) {
            // Empty item: drop the marker instead of continuing.
            replace(start, start + line.length, "")
            selection = TextRange(start)
            return@edit
        }
        val indent = match.groupValues[1]
        val marker = match.groupValues[2]
        val next = when {
            marker.contains('[') -> marker.replace(Regex("""\[[xX]\]"""), "[ ]")
            match.groupValues[3].isNotEmpty() ->
                "${match.groupValues[3].toInt() + 1}${marker[match.groupValues[3].length]} "
            else -> marker
        }
        replace(selection.min, selection.max, "\n$indent$next")
    }

    fun backspace(state: TextFieldState) = state.edit {
        if (selection.collapsed) {
            if (selection.min > 0) {
                // Delete a whole surrogate pair / emoji half safely by stepping one code point.
                val text = asCharSequence()
                val prev = Character.offsetByCodePoints(text, selection.min, -1)
                delete(prev, selection.min)
            }
        } else {
            delete(selection.min, selection.max)
        }
    }

    fun indent(state: TextFieldState) = state.edit {
        val start = lineStart(selection.min)
        insert(start, "  ")
    }

    fun outdent(state: TextFieldState) = state.edit {
        val start = lineStart(selection.min)
        val text = asCharSequence()
        val n = when {
            text.startsWith("  ", start) -> 2
            text.startsWith("\t", start) || text.startsWith(" ", start) -> 1
            else -> 0
        }
        if (n > 0) delete(start, start + n)
    }

    /** Cycles a line through `# `, `## `, `### `, none. */
    fun cycleHeading(state: TextFieldState) = state.edit {
        val (start, line) = currentLine()
        val hashes = line.takeWhile { it == '#' }.length
        val hasSpace = line.getOrNull(hashes) == ' '
        val currentLen = if (hashes > 0 && hasSpace) hashes + 1 else 0
        val next = when (if (currentLen > 0) hashes else 0) {
            0 -> "# "
            1 -> "## "
            2 -> "### "
            else -> ""
        }
        replace(start, start + currentLen, next)
    }

    /** Toggles a task checkbox: plain → `- [ ] ` → `- [x] ` → plain. */
    fun toggleTask(state: TextFieldState) = state.edit {
        val (start, line) = currentLine()
        val indent = line.takeWhile { it == ' ' || it == '\t' }
        val rest = line.substring(indent.length)
        val p = start + indent.length
        when {
            rest.startsWith("- [ ] ") -> replace(p, p + 6, "- [x] ")
            rest.startsWith("- [x] ") || rest.startsWith("- [X] ") -> replace(p, p + 6, "")
            rest.startsWith("- ") -> replace(p, p + 2, "- [ ] ")
            else -> insert(p, "- [ ] ")
        }
    }

    fun toggleBullet(state: TextFieldState) = state.edit {
        val (start, line) = currentLine()
        val indent = line.takeWhile { it == ' ' || it == '\t' }
        val p = start + indent.length
        if (line.substring(indent.length).startsWith("- ")) delete(p, p + 2) else insert(p, "- ")
    }

    /** Wraps the selection (or inserts an empty pair) with [marker], e.g. `**`. */
    fun wrap(state: TextFieldState, marker: String) = state.edit {
        val min = selection.min
        val max = selection.max
        insert(max, marker)
        insert(min, marker)
        selection = if (min == max) TextRange(min + marker.length) else TextRange(min + marker.length, max + marker.length)
    }

    /** Wraps the selection with different open/close markers, e.g. `[[` `]]`. */
    fun wrapPair(state: TextFieldState, open: String, close: String) = state.edit {
        val min = selection.min
        val max = selection.max
        insert(max, close)
        insert(min, open)
        selection = if (min == max) TextRange(min + open.length) else TextRange(min + open.length, max + open.length)
    }

    fun link(state: TextFieldState) = state.edit {
        val min = selection.min
        val max = selection.max
        val label = asCharSequence().substring(min, max)
        replace(min, max, "[$label]()")
        selection = TextRange(min + label.length + 3)
    }
}

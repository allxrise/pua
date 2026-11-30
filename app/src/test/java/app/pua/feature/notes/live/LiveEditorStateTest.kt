package app.pua.feature.notes.live

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import app.pua.feature.notes.MarkdownEditing
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveEditorStateTest {
    private val S = LiveEditorState.SENTINEL

    /** Simulates the keyboard typing [s] at the cursor of the focused block. */
    private fun LiveEditorState.type(s: String) {
        val v = value
        val t = v.text.substring(0, v.selection.start) + s + v.text.substring(v.selection.end)
        onValueChange(TextFieldValue(t, TextRange(v.selection.start + s.length)))
    }

    /** Simulates one soft-keyboard backspace (may delete the sentinel). */
    private fun LiveEditorState.bksp() {
        val v = value
        val p = v.selection.start
        onValueChange(TextFieldValue(v.text.removeRange(p - 1, p), TextRange(p - 1)))
    }

    @Test fun typingAndEnterContinuesList() {
        val st = LiveEditorState("- milk")
        st.focusAt(0)
        st.type("\n")
        st.type("eggs")
        assertEquals("- milk\n- eggs", st.text)
        assertEquals(1, st.focus)
    }

    @Test fun backspaceAtStartStripsMarkerThenMerges() {
        val st = LiveEditorState("hello\n- world")
        st.focusAt(1, 0)
        st.bksp() // sentinel deleted → strip "- "
        assertEquals("hello\nworld", st.text)
        st.bksp() // again at start → merge
        assertEquals("helloworld", st.text)
        assertEquals(0, st.focus)
        assertEquals(TextRange(1 + 5), st.value.selection)
    }

    @Test fun emptyListItemEnterEndsList() {
        val st = LiveEditorState("- a\n- ")
        st.focusAt(1)
        st.type("\n")
        assertEquals("- a\n", st.text)
    }

    @Test fun typingFenceRegroupsOnLeave() {
        val st = LiveEditorState("```\ncode\n```\nafter")
        assertEquals(2, st.blocks.size)
        st.focusAt(1)
        st.type(" more")
        st.blur()
        assertEquals("```\ncode\n```\nafter more", st.text)
        assertEquals(2, st.blocks.size)
    }

    @Test fun codeBlockEnterInsertsNewline() {
        val st = LiveEditorState("```\nx\n```")
        st.focusAt(0, 5)
        st.type("\n")
        assertEquals(1, st.blocks.size)
        assertEquals("```\nx\n\n```", st.text)
    }

    @Test fun toolbarCommandsAndUndo() {
        val st = LiveEditorState("Title")
        st.focusAt(0)
        st.apply(MarkdownEditing::cycleHeading)
        assertEquals("# Title", st.text)
        st.undo()
        assertEquals("Title", st.text)
        st.redo()
        assertEquals("# Title", st.text)
    }

    @Test fun taskToggleFromPreview() {
        val st = LiveEditorState("- [ ] a")
        st.toggleTask(0)
        assertEquals("- [x] a", st.text)
    }

    @Test fun sentinelNeverLeaksIntoText() {
        val st = LiveEditorState("")
        st.focusAt(0)
        st.type("abc")
        assertEquals("abc", st.text)
        assertEquals(S + "abc", st.value.text)
    }
}

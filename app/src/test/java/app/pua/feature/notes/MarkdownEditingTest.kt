package app.pua.feature.notes

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.TextRange
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownEditingTest {
    private fun state(text: String, cursor: Int = text.length) = TextFieldState(text, TextRange(cursor))

    @Test fun newlineContinuesBullet() {
        val s = state("- milk")
        MarkdownEditing.newline(s)
        assertEquals("- milk\n- ", s.text.toString())
    }

    @Test fun newlineContinuesTaskUnchecked() {
        val s = state("  - [x] done")
        MarkdownEditing.newline(s)
        assertEquals("  - [x] done\n  - [ ] ", s.text.toString())
    }

    @Test fun newlineIncrementsNumbered() {
        val s = state("9. nine")
        MarkdownEditing.newline(s)
        assertEquals("9. nine\n10. ", s.text.toString())
    }

    @Test fun newlineOnEmptyItemEndsList() {
        val s = state("- a\n- ")
        MarkdownEditing.newline(s)
        assertEquals("- a\n", s.text.toString())
        assertEquals(TextRange(4), s.selection)
    }

    @Test fun newlinePlain() {
        val s = state("hello", 2)
        MarkdownEditing.newline(s)
        assertEquals("he\nllo", s.text.toString())
    }

    @Test fun backspaceRemovesWholeEmoji() {
        val s = state("hi 👍")
        MarkdownEditing.backspace(s)
        assertEquals("hi ", s.text.toString())
    }

    @Test fun headingCycles() {
        val s = state("Title")
        MarkdownEditing.cycleHeading(s); assertEquals("# Title", s.text.toString())
        MarkdownEditing.cycleHeading(s); assertEquals("## Title", s.text.toString())
        MarkdownEditing.cycleHeading(s); assertEquals("### Title", s.text.toString())
        MarkdownEditing.cycleHeading(s); assertEquals("Title", s.text.toString())
    }

    @Test fun taskToggleCycles() {
        val s = state("buy eggs")
        MarkdownEditing.toggleTask(s); assertEquals("- [ ] buy eggs", s.text.toString())
        MarkdownEditing.toggleTask(s); assertEquals("- [x] buy eggs", s.text.toString())
        MarkdownEditing.toggleTask(s); assertEquals("buy eggs", s.text.toString())
    }

    @Test fun commandsActOnCursorLineOnly() {
        val s = state("one\ntwo\nthree", 5)
        MarkdownEditing.toggleBullet(s)
        assertEquals("one\n- two\nthree", s.text.toString())
    }

    @Test fun wrapEmptySelectionPutsCursorInside() {
        val s = state("ab", 1)
        MarkdownEditing.wrap(s, "**")
        assertEquals("a****b", s.text.toString())
        assertEquals(TextRange(3), s.selection)
    }

    @Test fun sanitizeStripsIllegalChars() {
        assertEquals("a b c", NotesRepository.sanitize("  a/b:c  "))
    }
}

package app.pua.feature.notes.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlocksTest {
    private val doc = """
        # Title
        - [ ] task
        ```kotlin
        val x = 1

        println(x)
        ```
        | a | b |
        |---|---|
        | 1 | 2 |
        > [!note] Heads up
        ![cat](cat.png)
        ---
        plain **bold**
    """.trimIndent()

    @Test fun splitIsLossless() {
        assertEquals(doc, Blocks.join(Blocks.split(doc)))
        assertEquals("", Blocks.join(Blocks.split("")))
        assertEquals("a\n\nb\n", Blocks.join(Blocks.split("a\n\nb\n")))
    }

    @Test fun groupsFencesAndTables() {
        val kinds = Blocks.split(doc).map { it.kind }
        assertTrue(kinds[0] is Kind.Heading)
        assertEquals(Kind.Task(0, false, "task"), kinds[1])
        assertEquals(Kind.Code("kotlin", "val x = 1\n\nprintln(x)"), kinds[2])
        assertEquals(Kind.Table(listOf(listOf("a", "b"), listOf("1", "2"))), kinds[3])
        assertEquals(Kind.Quote("Heads up", "note"), kinds[4])
        assertEquals(Kind.Image("cat", "cat.png"), kinds[5])
        assertEquals(Kind.Rule, kinds[6])
        assertEquals(8, kinds.size)
    }

    @Test fun unclosedFenceRunsToEnd() {
        val b = Blocks.split("```\ncode\nmore")
        assertEquals(1, b.size)
    }

    @Test fun enterContinuesLists() {
        assertEquals(Blocks.Split("- a", "- b", 2), Blocks.splitAt("- ab", 3))
        assertEquals(Blocks.Split("2. x", "3. ", 3), Blocks.splitAt("2. x", 4))
        assertEquals(Blocks.Split("  - [x] done", "  - [ ] ", 8), Blocks.splitAt("  - [x] done", 12))
        assertEquals("empty item ends list", Blocks.Split("", null, 0), Blocks.splitAt("- ", 2))
        assertEquals(Blocks.Split("hel", "lo", 0), Blocks.splitAt("hello", 3))
    }

    @Test fun backspaceStripsThenMerges() {
        assertEquals("Title", Blocks.stripPrefix("# Title"))
        assertEquals("- x", Blocks.stripPrefix("  - x"))
        assertEquals("x", Blocks.stripPrefix("- x"))
        assertNull(Blocks.stripPrefix("plain"))
    }

    @Test fun toggleTask() {
        assertEquals("- [x] a", Blocks.toggleTask("- [ ] a"))
        assertEquals("- [ ] a", Blocks.toggleTask("- [X] a"))
    }

    @Test fun inlinePlain() {
        assertEquals("bold and italic and code", Inline.plain("**bold** and *italic* and `code`"))
        assertEquals("see Note and site", Inline.plain("see [[Note]] and [site](https://x.y)"))
        assertEquals("alias", Inline.plain("[[Target|alias]]"))
        assertEquals("a_b_c stays", Inline.plain("a_b_c stays"))
        assertEquals("nested bold italic", Inline.plain("**nested *bold italic***").replace("*", ""))
    }
}

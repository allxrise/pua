package app.pua.feature.notes.live

/** What a block renders as. Derived from its raw text, never stored. */
sealed interface Kind {
    data class Heading(val level: Int, val text: String) : Kind
    data class Bullet(val indent: Int, val text: String) : Kind
    data class Numbered(val indent: Int, val number: String, val text: String) : Kind
    data class Task(val indent: Int, val checked: Boolean, val text: String) : Kind
    data class Quote(val text: String, val callout: String?) : Kind
    data class Code(val lang: String, val body: String) : Kind
    data class Table(val rows: List<List<String>>) : Kind
    data class Image(val alt: String, val src: String) : Kind
    data object Rule : Kind
    data object Empty : Kind
    data class Paragraph(val text: String) : Kind
}

/** One editable unit: a line, or a whole fenced code block / table. [id] is only for UI keys. */
data class Block(val id: Long, val text: String) {
    val kind: Kind get() = Blocks.kind(text)
    /** Multi-line blocks keep Enter as a newline instead of splitting. */
    val multiline get() = kind is Kind.Code || kind is Kind.Table
}

object Blocks {
    private var nextId = 1L
    fun newId() = nextId++

    private val HEADING = Regex("""^(#{1,6}) (.*)$""")
    private val TASK = Regex("""^(\s*)[-*+] \[([ xX])\] ?(.*)$""")
    private val BULLET = Regex("""^(\s*)[-*+] (.*)$""")
    private val NUMBERED = Regex("""^(\s*)(\d+)[.)] (.*)$""")
    private val QUOTE = Regex("""^> ?(.*)$""", RegexOption.DOT_MATCHES_ALL)
    private val CALLOUT = Regex("""^\[!(\w+)][+-]? ?(.*)$""", RegexOption.DOT_MATCHES_ALL)
    private val IMAGE = Regex("""^!\[([^\]]*)]\(([^)\s]+)(?:\s+"[^"]*")?\)$""")
    private val RULE = Regex("""^(\*{3,}|-{3,}|_{3,})$""")
    private val TABLE_SEP = Regex("""^\|?\s*:?-{3,}:?\s*(\|\s*:?-{3,}:?\s*)*\|?$""")

    /** Splits a note into blocks. Lossless: [join] of the result equals [text]. */
    fun split(text: String): List<Block> {
        val lines = text.split('\n')
        val out = mutableListOf<Block>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            when {
                line.trimStart().startsWith("```") -> {
                    // Fence runs to the closing ``` (or end of note if unclosed).
                    var j = i + 1
                    while (j < lines.size && !lines[j].trimStart().startsWith("```")) j++
                    val end = minOf(j, lines.size - 1)
                    out += Block(newId(), lines.subList(i, end + 1).joinToString("\n"))
                    i = end + 1
                }
                line.trimStart().startsWith("|") && i + 1 < lines.size && TABLE_SEP.matches(lines[i + 1].trim()) -> {
                    var j = i + 2
                    while (j < lines.size && lines[j].trimStart().startsWith("|")) j++
                    out += Block(newId(), lines.subList(i, j).joinToString("\n"))
                    i = j
                }
                else -> { out += Block(newId(), line); i++ }
            }
        }
        return out
    }

    fun join(blocks: List<Block>): String = blocks.joinToString("\n") { it.text }

    fun kind(text: String): Kind {
        if (text.isBlank()) return Kind.Empty
        if (text.trimStart().startsWith("```")) {
            val lines = text.split('\n')
            val lang = lines.first().trim().removePrefix("```").trim()
            val body = lines.drop(1).let { if (it.lastOrNull()?.trimStart()?.startsWith("```") == true) it.dropLast(1) else it }
            return Kind.Code(lang, body.joinToString("\n"))
        }
        if (text.contains('\n') && text.trimStart().startsWith("|")) {
            val rows = text.split('\n').filterIndexed { i, _ -> i != 1 }.map { row ->
                row.trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }
            }
            return Kind.Table(rows)
        }
        HEADING.matchEntire(text)?.let { return Kind.Heading(it.groupValues[1].length, it.groupValues[2]) }
        TASK.matchEntire(text)?.let { return Kind.Task(indent(it.groupValues[1]), it.groupValues[2] != " ", it.groupValues[3]) }
        BULLET.matchEntire(text)?.let { return Kind.Bullet(indent(it.groupValues[1]), it.groupValues[2]) }
        NUMBERED.matchEntire(text)?.let { return Kind.Numbered(indent(it.groupValues[1]), it.groupValues[2], it.groupValues[3]) }
        QUOTE.matchEntire(text)?.let { m ->
            val inner = m.groupValues[1]
            val c = CALLOUT.matchEntire(inner)
            return Kind.Quote(c?.groupValues?.get(2) ?: inner, c?.groupValues?.get(1)?.lowercase())
        }
        IMAGE.matchEntire(text.trim())?.let { return Kind.Image(it.groupValues[1], it.groupValues[2]) }
        if (RULE.matches(text.trim())) return Kind.Rule
        return Kind.Paragraph(text)
    }

    private fun indent(ws: String) = ws.replace("\t", "  ").length / 2

    // --- Editing rules (pure, so they're testable) ---

    private val LIST_PREFIX = Regex("""^(\s*)([-*+] \[[ xX]\] |[-*+] |(\d+)([.)]) |> )""")

    /** Result of pressing Enter at [cursor]: new text for this block, and the next block's text + cursor. */
    data class Split(val current: String, val next: String?, val nextCursor: Int)

    fun splitAt(text: String, cursor: Int): Split {
        val before = text.substring(0, cursor)
        val after = text.substring(cursor)
        val m = LIST_PREFIX.find(text)
        if (m != null && cursor >= m.value.length) {
            if (text.length == m.value.length) return Split("", null, 0) // Enter on empty item ends the list
            val indent = m.groupValues[1]
            val marker = m.groupValues[2]
            val nextMarker = when {
                marker.contains('[') -> marker.replace(Regex("""\[[xX]]"""), "[ ]")
                m.groupValues[3].isNotEmpty() -> "${m.groupValues[3].toInt() + 1}${m.groupValues[4]} "
                else -> marker
            }
            val prefix = indent + nextMarker
            return Split(before, prefix + after, prefix.length)
        }
        return Split(before, after, 0)
    }

    /**
     * Backspace at the very start of a block. Returns the stripped text if the block had a
     * prefix to remove (heading/list/quote), or null meaning "merge into the previous block".
     */
    fun stripPrefix(text: String): String? {
        HEADING.matchEntire(text)?.let { return it.groupValues[2] }
        LIST_PREFIX.find(text)?.let { m ->
            // Outdent first, then drop the marker.
            return if (m.groupValues[1].isNotEmpty()) text.removePrefix(m.groupValues[1].take(2).let { if (it == "\t") it else it })
            else text.substring(m.value.length)
        }
        return null
    }

    fun toggleTask(text: String): String = TASK.matchEntire(text)?.let { m ->
        val idx = text.indexOf('[') + 1
        text.substring(0, idx) + (if (m.groupValues[2] == " ") "x" else " ") + text.substring(idx + 1)
    } ?: text
}

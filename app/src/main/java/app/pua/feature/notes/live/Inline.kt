package app.pua.feature.notes.live

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle

data class InlineColors(val link: Color, val codeBg: Color, val highlight: Color, val marker: Color, val onHighlight: Color = Color.Unspecified)

/**
 * Inline markdown. [render] hides the syntax (preview); [highlight] keeps every character and
 * only styles it, dimming the markers (for the block being edited, so offsets stay identical).
 */
object Inline {
    private data class Rule(val regex: Regex, val style: (InlineColors) -> SpanStyle, val kind: String = "")

    private val RULES = listOf(
        Rule(Regex("""`([^`]+)`"""), { SpanStyle(fontFamily = FontFamily.Monospace, background = it.codeBg) }),
        Rule(Regex("""\*\*(.+?)\*\*|__(.+?)__"""), { SpanStyle(fontWeight = FontWeight.Bold) }),
        Rule(Regex("""(?<![*\w])\*(?!\s)(.+?)(?<!\s)\*(?!\*)|(?<![_\w])_(?!\s)(.+?)(?<!\s)_(?!\w)"""), { SpanStyle(fontStyle = FontStyle.Italic) }),
        Rule(Regex("""~~(.+?)~~"""), { SpanStyle(textDecoration = TextDecoration.LineThrough) }),
        Rule(Regex("""==(.+?)=="""), { SpanStyle(background = it.highlight, color = it.onHighlight) }),
        Rule(Regex("""\[\[([^\]|]+)(?:\|([^\]]+))?]]"""), { SpanStyle(color = it.link) }, "wiki"),
        Rule(Regex("""(?<!!)\[([^\]]+)]\(([^)\s]+)\)"""), { SpanStyle(color = it.link, textDecoration = TextDecoration.Underline) }, "link"),
    )

    private data class Match(val range: IntRange, val inner: IntRange, val rule: Rule, val target: String?)

    /** First-come, non-overlapping matches across all rules, ordered by position. */
    private fun matches(text: String): List<Match> {
        val all = RULES.flatMap { rule ->
            rule.regex.findAll(text).map { m ->
                val g = m.groups.drop(1).firstOrNull { it != null }!!
                val inner = when (rule.kind) {
                    "wiki" -> (m.groups[2] ?: m.groups[1])!!.range
                    else -> g.range
                }
                val target = when (rule.kind) {
                    "wiki" -> m.groupValues[1]
                    "link" -> m.groupValues[2]
                    else -> null
                }
                Match(m.range, inner, rule, target)
            }.toList()
        }.sortedWith(compareBy({ it.range.first }, { -it.range.last }))
        val out = mutableListOf<Match>()
        var end = -1
        for (m in all) if (m.range.first > end) { out += m; end = m.range.last }
        return out
    }

    fun render(text: String, c: InlineColors, onWiki: (String) -> Unit): AnnotatedString = buildAnnotatedString {
        var pos = 0
        for (m in matches(text)) {
            append(text.substring(pos, m.range.first))
            val inner = text.substring(m.inner.first, m.inner.last + 1)
            when (m.rule.kind) {
                "link" -> withLink(LinkAnnotation.Url(m.target!!, TextLinkStyles(m.rule.style(c)))) { append(inner) }
                "wiki" -> withLink(LinkAnnotation.Clickable(m.target!!, TextLinkStyles(m.rule.style(c))) { onWiki(m.target) }) { append(inner) }
                else -> withStyle(m.rule.style(c)) {
                    // Nested emphasis inside bold/etc. is rendered recursively.
                    append(render(inner, c, onWiki))
                }
            }
            pos = m.range.last + 1
        }
        append(text.substring(pos))
    }

    /** Same characters as [text]; markers dimmed, content styled. */
    fun highlight(text: String, c: InlineColors): AnnotatedString = buildAnnotatedString {
        append(text)
        for (m in matches(text)) {
            addStyle(SpanStyle(color = c.marker), m.range.first, m.range.last + 1)
            addStyle(m.rule.style(c), m.inner.first, m.inner.last + 1)
        }
    }

    /** Plain text with syntax removed (for tests and previews). */
    fun plain(text: String): String = render(text, InlineColors(Color.Unspecified, Color.Unspecified, Color.Unspecified, Color.Unspecified)) {}.text
}

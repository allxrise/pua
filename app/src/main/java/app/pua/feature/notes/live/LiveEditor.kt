package app.pua.feature.notes.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

/**
 * Obsidian-style live preview: every block shows rendered markdown except the one being edited,
 * which shows its raw text with dimmed syntax. Tapping a block edits it.
 */
@Composable
fun LiveEditor(
    state: LiveEditorState,
    imageModel: (String) -> Any?,
    onOpenNote: (String) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val colors = InlineColors(link = cs.primary, codeBg = cs.surfaceContainerHighest, highlight = cs.tertiaryContainer, marker = cs.outline, onHighlight = cs.onTertiaryContainer)
    LazyColumn(modifier, contentPadding = contentPadding) {
        itemsIndexed(state.blocks, key = { _, b -> b.id }) { i, block ->
            if (state.focus == i) {
                EditingBlock(state, block, colors)
            } else {
                Box(
                    Modifier.fillMaxWidth()
                        .clickable(remember { MutableInteractionSource() }, indication = null) { state.focusAt(i) }
                        .padding(vertical = 2.dp),
                ) {
                    RenderedBlock(block.kind, colors, imageModel, onOpenNote, onToggleTask = { state.toggleTask(i) })
                }
            }
        }
        item(key = "tail") {
            Box(Modifier.fillMaxWidth().height(240.dp).clickable(remember { MutableInteractionSource() }, indication = null) { state.focusEnd() })
        }
    }
}

@Composable
private fun styleFor(kind: Kind): TextStyle {
    val t = MaterialTheme.typography
    return when (kind) {
        is Kind.Heading -> when (kind.level) {
            1 -> t.headlineMedium; 2 -> t.headlineSmall; 3 -> t.titleLarge; 4 -> t.titleMedium; else -> t.titleSmall
        }.copy(fontWeight = FontWeight.SemiBold)
        is Kind.Code, is Kind.Table -> t.bodyMedium.copy(fontFamily = FontFamily.Monospace)
        else -> t.bodyLarge
    }.copy(color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun EditingBlock(state: LiveEditorState, block: Block, colors: InlineColors) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(state.focusToken) { runCatching { focus.requestFocus() } }
    val kind = block.kind
    // Same characters, only styled: offsets map 1:1.
    val transform = remember(colors) {
        VisualTransformation { s -> TransformedText(Inline.highlight(s.text, colors), OffsetMapping.Identity) }
    }
    BasicTextField(
        value = state.value,
        onValueChange = state::onValueChange,
        textStyle = styleFor(kind),
        visualTransformation = transform,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth().focusRequester(focus).padding(vertical = 2.dp)
            .then(if (block.multiline) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.small).padding(8.dp) else Modifier),
    )
}

@Composable
private fun RenderedBlock(kind: Kind, colors: InlineColors, imageModel: (String) -> Any?, onOpenNote: (String) -> Unit, onToggleTask: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val body = styleFor(kind)
    @Composable fun inline(text: String, style: TextStyle = body) = Text(Inline.render(text, colors, onOpenNote), style = style)

    when (kind) {
        is Kind.Heading -> Box(Modifier.padding(top = if (kind.level <= 2) 8.dp else 4.dp)) { inline(kind.text) }
        is Kind.Paragraph -> inline(kind.text)
        Kind.Empty -> Box(Modifier.fillMaxWidth().height(22.dp))
        is Kind.Bullet -> Row(Modifier.padding(start = (kind.indent * 20).dp)) {
            Text(if (kind.indent % 2 == 0) "•" else "◦", style = body, modifier = Modifier.width(20.dp))
            inline(kind.text)
        }
        is Kind.Numbered -> Row(Modifier.padding(start = (kind.indent * 20).dp)) {
            Text("${kind.number}.", style = body, modifier = Modifier.width(28.dp))
            inline(kind.text)
        }
        is Kind.Task -> Row(Modifier.padding(start = (kind.indent * 20).dp), verticalAlignment = Alignment.CenterVertically) {
            // Checkbox on the left: tappable without entering edit mode.
            Checkbox(checked = kind.checked, onCheckedChange = { onToggleTask() })
            inline(kind.text, if (kind.checked) body.copy(color = cs.outline, textDecoration = TextDecoration.LineThrough) else body)
        }
        is Kind.Quote -> {
            val accent = when (kind.callout) {
                null -> cs.outlineVariant
                "warning", "caution", "danger", "bug" -> cs.error
                "tip", "success", "done" -> cs.tertiary
                else -> cs.primary
            }
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min)
                    .then(if (kind.callout != null) Modifier.background(accent.copy(alpha = 0.12f), MaterialTheme.shapes.small) else Modifier),
            ) {
                Box(Modifier.width(3.dp).fillMaxHeight().background(accent))
                Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                    kind.callout?.let { Text(it.replaceFirstChar(Char::uppercase), style = MaterialTheme.typography.labelLarge, color = accent) }
                    inline(kind.text, body.copy(color = cs.onSurfaceVariant))
                }
            }
        }
        is Kind.Code -> Surface(color = cs.surfaceContainerHigh, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Column(Modifier.padding(10.dp)) {
                if (kind.lang.isNotEmpty()) Text(kind.lang, style = MaterialTheme.typography.labelSmall, color = cs.outline)
                Text(kind.body, style = body, modifier = Modifier.horizontalScroll(rememberScrollState()))
            }
        }
        is Kind.Table -> Column(
            Modifier.padding(vertical = 4.dp).horizontalScroll(rememberScrollState()).border(1.dp, cs.outlineVariant, MaterialTheme.shapes.small),
        ) {
            kind.rows.forEachIndexed { r, row ->
                Row(Modifier.then(if (r == 0) Modifier.background(cs.surfaceContainerHigh) else Modifier)) {
                    row.forEach { cell ->
                        Box(Modifier.width(120.dp).border(0.5.dp, cs.outlineVariant).padding(6.dp)) {
                            inline(cell, MaterialTheme.typography.bodyMedium.copy(color = cs.onSurface, fontWeight = if (r == 0) FontWeight.SemiBold else null))
                        }
                    }
                }
            }
        }
        is Kind.Image -> {
            val model: Any? = if (kind.src.startsWith("http://") || kind.src.startsWith("https://")) kind.src else imageModel(kind.src)
            AsyncImage(
                model = model,
                contentDescription = kind.alt,
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp, max = 480.dp).padding(vertical = 4.dp).clip(MaterialTheme.shapes.medium)
                    .background(cs.surfaceContainerHigh),
            )
        }
        Kind.Rule -> HorizontalDivider(Modifier.padding(vertical = 10.dp), color = cs.outlineVariant)
    }
}


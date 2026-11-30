package app.pua.ui.touch

import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt

/**
 * Records every touch point over a grid of the whole screen, so you can see where touch
 * actually registers. Each row stores the rightmost point that registered; the dead strip
 * is derived from those, conservatively.
 */
class TouchMap(val cols: Int = COLS, val rows: Int = ROWS) {
    val hits = BooleanArray(cols * rows)
    /** Rightmost registered x per row as a fraction of width, or -1 if the row was never touched. */
    val rightmost = FloatArray(rows) { -1f }

    fun record(x: Float, y: Float, w: Float, h: Float) {
        if (w <= 0 || h <= 0) return
        val fx = (x / w).coerceIn(0f, 0.9999f)
        val fy = (y / h).coerceIn(0f, 0.9999f)
        val c = (fx * cols).toInt()
        val r = (fy * rows).toInt()
        hits[r * cols + c] = true
        if (fx > rightmost[r]) rightmost[r] = fx
    }

    /** Finger trails, paint-app style. Each stroke is a list of points in pixels. */
    val strokes = ArrayList<ArrayList<Offset>>()

    fun begin(p: Offset, w: Float, h: Float) {
        strokes.add(arrayListOf(p))
        record(p.x, p.y, w, h)
    }

    /** Adds a point and fills every cell along the segment from the previous one, so fast swipes leave no gaps. */
    fun extend(p: Offset, w: Float, h: Float) {
        val stroke = strokes.lastOrNull() ?: return begin(p, w, h)
        val prev = stroke.last()
        val steps = ((prev - p).getDistance() / (minOf(w / cols, h / rows) / 2f)).toInt().coerceAtLeast(1)
        for (i in 1..steps) {
            val t = i / steps.toFloat()
            record(prev.x + (p.x - prev.x) * t, prev.y + (p.y - prev.y) * t, w, h)
        }
        stroke.add(p)
    }

    fun clear() {
        hits.fill(false)
        rightmost.fill(-1f)
        strokes.clear()
    }

    private fun touchedRows() = rightmost.filter { it >= 0f }.sorted()

    val rowCount get() = touchedRows().size

    /** Low percentile of the per-row edge: robust to one row you didn't swipe all the way across. */
    fun edge(): Float? = touchedRows().takeIf { it.size >= MIN_ROWS }?.let { it[(it.size * 0.1f).toInt()] }
    fun edgeMin(): Float? = touchedRows().firstOrNull()
    fun edgeMax(): Float? = touchedRows().lastOrNull()

    fun deadFraction(): Float? = edge()?.let { (1f - it + SAFETY_MARGIN).coerceIn(0f, 0.5f) }

    fun log() {
        val rowsDesc = rightmost.mapIndexed { i, v -> "$i:${if (v < 0) "-" else (v * 100).roundToInt()}" }
        Log.i(TAG, "edge=${edge()} min=${edgeMin()} max=${edgeMax()} dead=${deadFraction()} rows=$rowsDesc")
    }

    companion object {
        const val COLS = 60
        const val ROWS = 135 // ~square cells on a 1080x2424 screen
        const val MIN_ROWS = 20
        const val SAFETY_MARGIN = 0.02f
        const val TAG = "PuaTouchMap"
    }
}

@Composable
fun TouchMapDialog(
    onDismiss: () -> Unit,
    onSave: (deadFraction: Float) -> Unit,
) {
    val map = remember { TouchMap() }
    var version by remember { mutableIntStateOf(0) } // bumps to redraw after recording

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            val hit = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            val edgeColor = MaterialTheme.colorScheme.error
            val trail = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
            Canvas(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitEachGesture {
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val down = awaitFirstDown()
                        map.begin(down.position, w, h)
                        version++
                        do {
                            val event = awaitPointerEvent()
                            event.changes.firstOrNull { it.id == down.id }?.let { ch ->
                                ch.historical.forEach { map.extend(it.position, w, h) }
                                map.extend(ch.position, w, h)
                            }
                            version++
                        } while (event.changes.any { it.pressed })
                        map.log()
                    }
                },
            ) {
                @Suppress("UNUSED_EXPRESSION") version // read to redraw on change
                val cw = size.width / map.cols
                val ch = size.height / map.rows
                for (r in 0 until map.rows) for (c in 0 until map.cols) {
                    if (map.hits[r * map.cols + c]) drawRect(hit, Offset(c * cw, r * ch), Size(cw + 0.5f, ch + 0.5f))
                }
                // Faint guide every 10% of width.
                for (i in 1 until 10) {
                    val x = size.width * i / 10f
                    drawLine(grid, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                }
                map.strokes.forEach { stroke ->
                    if (stroke.size == 1) drawCircle(trail, 6f, stroke[0])
                    for (i in 1 until stroke.size) {
                        drawLine(trail, stroke[i - 1], stroke[i], strokeWidth = 6f, cap = StrokeCap.Round)
                    }
                }
                // Per-row edge where touch stopped registering.
                for (r in 0 until map.rows) {
                    val v = map.rightmost[r]
                    if (v >= 0) {
                        val x = v * size.width
                        drawLine(edgeColor, Offset(x, r * ch), Offset(x, (r + 1) * ch), strokeWidth = 5f)
                    }
                }
                map.edge()?.let { e ->
                    val x = e * size.width
                    drawLine(edgeColor.copy(alpha = 0.6f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 3f)
                }
            }

            // Controls in the top-left: reachable before anything is calibrated.
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.systemBarsPadding().padding(12.dp).fillMaxWidth(0.62f),
            ) {
                @Suppress("UNUSED_EXPRESSION") version
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Touch map", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        TextButton(onClick = onDismiss) { Text("Close") }
                    }
                    Text(
                        "Swipe left → right all the way to the edge, row after row, top to bottom. " +
                            "The trail and colored area show what registered; red marks show where touch stopped in each row.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    val pct = { f: Float? -> f?.let { "${(it * 100).roundToInt()}%" } ?: "–" }
                    Text(
                        "Rows: ${map.rowCount}/${map.rows} · edge ${pct(map.edge())} " +
                            "(range ${pct(map.edgeMin())}–${pct(map.edgeMax())})",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(
                        "Dead strip: ${pct(map.deadFraction())}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { map.deadFraction()?.let(onSave) }, enabled = map.deadFraction() != null) {
                            Text("Save")
                        }
                        OutlinedButton(onClick = { map.clear(); version++ }) { Text("Clear") }
                    }
                }
            }
        }
    }
}

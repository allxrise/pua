package app.pua.ui.touch

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt

/**
 * Full-screen calibration: drag a finger slowly toward the right edge. The furthest point
 * that still registers marks where the dead strip begins. A small safety margin is added.
 */
@Composable
fun CalibrationDialog(
    onDismiss: () -> Unit,
    onSave: (deadFraction: Float) -> Unit,
) {
    var maxX by remember { mutableFloatStateOf(-1f) }
    var widthPx by remember { mutableFloatStateOf(1f) }
    val measured = if (maxX < 0) null else (1f - maxX / widthPx + SAFETY_MARGIN).coerceIn(0f, 0.5f)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            val primary = MaterialTheme.colorScheme.primary
            val error = MaterialTheme.colorScheme.error
            Canvas(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    widthPx = size.width.toFloat()
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        maxX = maxOf(maxX, down.position.x)
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { maxX = maxOf(maxX, it.position.x) }
                        } while (event.changes.any { it.pressed })
                    }
                },
            ) {
                if (maxX >= 0) {
                    drawLine(primary, Offset(maxX, 0f), Offset(maxX, size.height), strokeWidth = 6f)
                    drawRect(
                        error.copy(alpha = 0.2f),
                        topLeft = Offset(maxX, 0f),
                        size = androidx.compose.ui.geometry.Size(size.width - maxX, size.height),
                    )
                }
            }
            // Controls deliberately sit on the left half: they must be usable before calibration.
            Column(
                Modifier.systemBarsPadding().padding(24.dp).width(maxWidth * 0.6f),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("Calibrate touch area", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Drag a finger slowly from the left toward the right edge, as far as it still registers. " +
                        "Repeat a few times at different heights.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    measured?.let { "Dead strip: ${(it * 100).roundToInt()}% of width" } ?: "Waiting for touch…",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { measured?.let(onSave) }, enabled = measured != null) { Text("Save") }
                    OutlinedButton(onClick = { maxX = -1f }) { Text("Reset") }
                    OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                }
            }
        }
    }
}

private const val SAFETY_MARGIN = 0.02f

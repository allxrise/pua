package app.pua.feature.gym

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pua.ui.components.SimpleTopBar
import app.pua.ui.touch.safeScaffoldInsets
import java.text.DateFormat
import java.util.Date

/** Per-exercise progress: best estimated 1RM per workout as a line, plus records. */
@Composable
fun ExerciseDetailScreen(repo: GymRepository, exerciseId: Long, onBack: () -> Unit) {
    val name by produceState("") { value = repo.exercise(exerciseId)?.name ?: "" }
    val history by repo.exerciseHistory(exerciseId).collectAsStateWithLifecycle(initialValue = emptyList())
    val perSession = remember(history) {
        history.groupBy { it.sessionId }.map { (_, sets) ->
            val best = sets.maxBy { GymMath.e1rm(it.weight, it.reps) }
            Triple(best.startedAt, GymMath.e1rm(best.weight, best.reps), sets)
        }.sortedBy { it.first }
    }
    val heaviest = history.maxByOrNull { it.weight }
    val bestE = perSession.maxOfOrNull { it.second }
    val line = MaterialTheme.colorScheme.primary
    val dot = MaterialTheme.colorScheme.tertiary

    Scaffold(contentWindowInsets = safeScaffoldInsets(), topBar = { SimpleTopBar(name, onBack) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp, padding.calculateTopPadding() + 8.dp, 16.dp, padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Best e1RM: ${bestE?.let { GymMath.fmt(Math.round(it * 10) / 10.0) + " kg" } ?: "—"}", style = MaterialTheme.typography.titleMedium)
                    Text("Heaviest: ${heaviest?.let { "${GymMath.fmt(it.weight)} kg × ${it.reps}" } ?: "—"}")
                    Text("${perSession.size} workouts", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (perSession.size >= 2) {
                item {
                    Canvas(Modifier.fillMaxWidth().height(180.dp)) {
                        val ys = perSession.map { it.second }
                        val min = ys.min(); val max = ys.max()
                        val span = (max - min).takeIf { it > 0 } ?: 1.0
                        val pts = perSession.mapIndexed { i, p ->
                            Offset(size.width * i / (perSession.size - 1), (size.height * (1 - (p.second - min) / span)).toFloat() * 0.85f + size.height * 0.075f)
                        }
                        val path = Path().apply { pts.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
                        drawPath(path, line, style = Stroke(width = 5f))
                        pts.forEach { drawCircle(dot, 7f, it) }
                    }
                }
            }
            items(perSession.reversed(), key = { it.first }) { (at, e, sets) ->
                Column {
                    Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at)), style = MaterialTheme.typography.titleSmall)
                    Text(sets.joinToString("  ") { "${GymMath.fmt(it.weight)}×${it.reps}" } + "  · e1RM ${GymMath.fmt(Math.round(e * 10) / 10.0)}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

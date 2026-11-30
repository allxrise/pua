package app.pua.ui.shell

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

private enum class Mode { Idle, Push, Pop, Gesture, Commit }

/**
 * Back stack host with Android-system-style motion (like Settings):
 *
 * - Predictive back: the top screen shrinks to a rounded card (to 90%) that drifts with the
 *   finger, the previous screen shows underneath behind a fading scrim. Release to throw the card
 *   off; cancel to spring back.
 * - Open/close: Material shared-axis X (slide + fade, previous screen parallaxes).
 *
 * Every entry in the stack stays composed (only the top two are drawn), so screens underneath
 * keep their state and effects while you peek at them.
 */
@Composable
fun <T : Any> StackHost(
    stack: List<T>,
    onPop: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val holder = rememberSaveableStateHolder()
    val scope = rememberCoroutineScope()
    val anim = remember { Animatable(0f) }
    var mode by remember { mutableStateOf(Mode.Idle) }
    var fromLeft by remember { mutableStateOf(true) }
    var touchY by remember { mutableStateOf(0.5f) }
    // A screen that was popped programmatically keeps rendering until its exit animation ends.
    var leaving by remember { mutableStateOf<Pair<String, T>?>(null) }
    var skipPopAnimation by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf(stack.toList()) }

    fun keyOf(i: Int, s: T) = "$i:$s"

    LaunchedEffect(stack.size, stack.lastOrNull()) {
        val prev = last
        last = stack.toList()
        // Forget saved state of entries that are gone.
        prev.forEachIndexed { i, s -> if (stack.getOrNull(i) != s) holder.removeState(keyOf(i, s)) }
        when {
            stack.size == prev.size + 1 && stack.dropLast(1) == prev -> {
                mode = Mode.Push
                anim.snapTo(0f)
                anim.animateTo(1f, tween(380, easing = Emphasized))
                mode = Mode.Idle
            }
            stack.size == prev.size - 1 && prev.dropLast(1) == stack -> {
                if (skipPopAnimation) { skipPopAnimation = false; mode = Mode.Idle; anim.snapTo(0f); return@LaunchedEffect }
                leaving = keyOf(prev.lastIndex, prev.last()) to prev.last()
                mode = Mode.Pop
                anim.snapTo(0f)
                anim.animateTo(1f, tween(300, easing = Emphasized))
                leaving = null
                mode = Mode.Idle
            }
            else -> { mode = Mode.Idle; leaving = null } // tab switch etc.: no animation
        }
    }

    PredictiveBackHandler(enabled = stack.size > 1 && (mode == Mode.Idle || mode == Mode.Gesture)) { events ->
        mode = Mode.Gesture
        anim.snapTo(0f)
        try {
            events.collect { e ->
                fromLeft = e.swipeEdge == BackEventCompat.EDGE_LEFT
                touchY = e.touchY
                anim.snapTo(e.progress)
            }
            // Back key / button-nav back sends no progress: use the normal close animation.
            if (anim.value == 0f) {
                mode = Mode.Idle
                onPop()
                return@PredictiveBackHandler
            }
            // Released past the threshold: throw the card off, then pop.
            val start = anim.value
            mode = Mode.Commit
            anim.snapTo(start)
            anim.animateTo(1f + start, tween(220, easing = EmphasizedAccelerate))
            skipPopAnimation = true
            mode = Mode.Idle
            anim.snapTo(0f)
            onPop()
        } catch (e: CancellationException) {
            scope.launch {
                anim.animateTo(0f, tween(250, easing = Emphasized))
                if (mode == Mode.Gesture) mode = Mode.Idle
            }
            throw e
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
        val heightPx = with(LocalDensity.current) { maxHeight.toPx() }
        val parallax = with(LocalDensity.current) { 64.dp.toPx() }
        val corner = 28.dp
        val scrimColor = Color.Black
        val bg = MaterialTheme.colorScheme.surface
        val top = stack.lastIndex

        stack.forEachIndexed { i, s ->
            val k = keyOf(i, s)
            key(k) {
                val isTop = i == top
                val isPrev = i == top - 1
                Box(
                    Modifier.fillMaxSize().zIndex(i.toFloat()).graphicsLayer {
                        val p = anim.value
                        when {
                            isTop -> when (mode) {
                                Mode.Gesture, Mode.Commit -> {
                                    val g = p.coerceAtMost(1f)
                                    val dir = if (fromLeft) 1f else -1f
                                    val scale = lerp(1f, 0.9f, g)
                                    scaleX = scale; scaleY = scale
                                    transformOrigin = TransformOrigin(if (fromLeft) 1f else 0f, 0.5f)
                                    // Drift toward the inner side, and a little toward the finger vertically.
                                    translationX = dir * lerp(0f, widthPx * 0.04f, g)
                                    translationY = (touchY - heightPx / 2f) * 0.05f * g
                                    shape = RoundedCornerShape(corner * minOf(1f, g * 4f))
                                    clip = true
                                    shadowElevation = 12f * g
                                    if (mode == Mode.Commit) {
                                        val c = (p - 1f).coerceIn(0f, 1f) // 0→1 during the throw
                                        translationX += dir * widthPx * c
                                        alpha = 1f - c
                                    }
                                }
                                Mode.Push -> {
                                    translationX = lerp(widthPx * 0.12f, 0f, p)
                                    alpha = lerp(0f, 1f, (p * 1.6f).coerceAtMost(1f))
                                }
                                else -> {}
                            }
                            isPrev -> when (mode) {
                                Mode.Gesture, Mode.Commit -> {
                                    val g = p.coerceAtMost(1f)
                                    val dir = if (fromLeft) 1f else -1f
                                    translationX = -dir * lerp(parallax, 0f, g)
                                }
                                Mode.Push -> {
                                    translationX = lerp(0f, -parallax, p)
                                    alpha = lerp(1f, 0f, (p * 1.4f).coerceAtMost(1f))
                                }
                                else -> alpha = 0f
                            }
                            // Previous screen during a programmatic pop is the new top (handled above as isTop + Pop).
                            else -> alpha = 0f
                        }
                        if (isTop && mode == Mode.Pop) translationX = lerp(-parallax, 0f, p)
                    }.background(bg),
                ) {
                    holder.SaveableStateProvider(k) { content(s) }
                    // Scrim over the screen underneath while peeking.
                    if (isPrev && (mode == Mode.Gesture || mode == Mode.Commit)) {
                        Box(Modifier.fillMaxSize().graphicsLayer {
                            val g = anim.value.coerceAtMost(1f)
                            val c = if (mode == Mode.Commit) (anim.value - 1f).coerceIn(0f, 1f) else 0f
                            alpha = lerp(0.32f, 0.12f, g) * (1f - c)
                        }.background(scrimColor))
                    }
                }
            }
        }

        // Programmatic pop: the old top fades/slides out above the new top.
        leaving?.let { (k, s) ->
            key(k) {
                Box(
                    Modifier.fillMaxSize().zIndex(stack.size.toFloat()).graphicsLayer {
                        val p = anim.value
                        translationX = lerp(0f, widthPx * 0.12f, p)
                        alpha = lerp(1f, 0f, (p * 1.6f).coerceAtMost(1f))
                    }.background(bg),
                ) {
                    holder.SaveableStateProvider(k) { content(s) }
                }
            }
        }
    }
}

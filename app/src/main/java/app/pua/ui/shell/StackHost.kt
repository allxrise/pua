package app.pua.ui.shell

import android.view.RoundedCorner
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.PathEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/*
 * Motion values from AOSP's system cross-activity back animation
 * (WindowManager Shell: CrossActivityBackAnimation / DefaultCrossActivityBackAnimation),
 * i.e. what Settings shows when you swipe back.
 */
private const val MAX_SCALE = 0.9f
private const val SCRIM_DARK = 0.8f
private const val SCRIM_LIGHT = 0.2f
private const val POST_COMMIT_MS = 450
private val ENTERING_OFFSET = 96.dp
private val SCREEN_MARGIN = 8.dp

/** Interpolators.BACK_GESTURE */
private val BackGesture = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)

/** Interpolators.EMPHASIZED (the two-segment Material emphasized curve). */
private val Emphasized = PathEasing(
    Path().apply {
        moveTo(0f, 0f)
        cubicTo(0.05f, 0f, 0.133333f, 0.06f, 0.166666f, 0.4f)
        cubicTo(0.208333f, 0.82f, 0.25f, 1f, 1f, 1f)
    },
)

private fun decelerate(x: Float) = 1f - (1f - x) * (1f - x)

/** A surface placement: top-left corner and uniform scale (origin at top-left). */
private data class Place(val left: Float, val top: Float, val scale: Float) {
    fun lerpTo(o: Place, t: Float) = Place(lerp(left, o.left, t), lerp(top, o.top, t), lerp(scale, o.scale, t))
}

private val Full = Place(0f, 0f, 1f)

private enum class Mode { Idle, Push, Pop, Gesture, Commit, Cancel }

/**
 * Back stack host with the system's motion:
 *
 * - **Predictive back** (gesture): both pages become cards with the device's corner radius. The
 *   top card shrinks to 90% (8dp from the far edge), following the finger vertically; the previous
 *   page sits 96dp to the left at 90% under a scrim. Release: the top card grows back while sliding
 *   96dp away and fading out fast, the previous page expands to full screen (450ms, emphasized).
 * - **Open / programmatic close**: the same vocabulary without cards — 96dp slide, fast fade,
 *   scrim on the page underneath, emphasized 450ms.
 *
 * Every entry stays composed (only the top two are drawn) so peeked screens keep their state.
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
    val density = LocalDensity.current
    val view = LocalView.current
    val dark = isSystemInDarkTheme()
    val maxScrim = if (dark) SCRIM_DARK else SCRIM_LIGHT

    // The device's own screen corner radius (what the system uses), with a sane fallback.
    val cornerPx = remember(view) {
        view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat()
            ?: with(density) { 28.dp.toPx() }
    }

    var mode by remember { mutableStateOf(Mode.Idle) }
    val progress = remember { Animatable(0f) }      // raw gesture progress 0..1
    val t = remember { Animatable(0f) }             // post-commit / push / pop fraction (linear)
    var fromLeft by remember { mutableStateOf(true) }
    var touchStartY by remember { mutableFloatStateOf(0f) }
    var touchY by remember { mutableFloatStateOf(0f) }
    var commitFromClosing by remember { mutableStateOf(Full) }
    var commitFromEntering by remember { mutableStateOf(Full) }
    var leaving by remember { mutableStateOf<Pair<String, T>?>(null) }
    var skipPopAnimation by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf(stack.toList()) }

    fun keyOf(i: Int, s: T) = "$i:$s"

    LaunchedEffect(stack.size, stack.lastOrNull()) {
        val prev = last
        last = stack.toList()
        prev.forEachIndexed { i, s -> if (stack.getOrNull(i) != s) holder.removeState(keyOf(i, s)) }
        when {
            stack.size == prev.size + 1 && stack.dropLast(1) == prev -> {
                mode = Mode.Push
                try {
                    t.snapTo(0f)
                    t.animateTo(1f, tween(POST_COMMIT_MS, easing = LinearEasing))
                } finally {
                    if (mode == Mode.Push) mode = Mode.Idle // never leave a stale mode behind if interrupted
                }
            }
            stack.size == prev.size - 1 && prev.dropLast(1) == stack -> {
                if (skipPopAnimation) { skipPopAnimation = false; return@LaunchedEffect }
                leaving = keyOf(prev.lastIndex, prev.last()) to prev.last()
                mode = Mode.Pop
                try {
                    t.snapTo(0f)
                    t.animateTo(1f, tween(POST_COMMIT_MS, easing = LinearEasing))
                } finally {
                    leaving = null
                    if (mode == Mode.Pop) mode = Mode.Idle
                }
            }
            else -> { mode = Mode.Idle; leaving = null }
        }
    }

    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black)) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val offsetPx = with(density) { ENTERING_OFFSET.toPx() }
        val marginPx = with(density) { SCREEN_MARGIN.toPx() }

        /** Vertical follow: decelerated, limited so the card stays 8dp inside the screen. */
        fun yShift(scale: Float): Float {
            val raw = touchY - touchStartY
            val ratio = min(h / 2f, abs(raw)) / (h / 2f)
            val room = max(0f, (h - h * scale) / 2f - marginPx)
            return room * decelerate(ratio) * (if (raw < 0) -1f else 1f)
        }

        fun closingAt(p: Float): Place {
            val targetLeft = if (fromLeft) w - marginPx - w * MAX_SCALE else w * (1f - MAX_SCALE) / 2f
            val target = Place(targetLeft, h * (1f - MAX_SCALE) / 2f, MAX_SCALE)
            val r = Full.lerpTo(target, p)
            return r.copy(top = r.top + yShift(r.scale))
        }

        fun enteringAt(p: Float): Place {
            val start = Place(-offsetPx, 0f, 1f)
            val target = Place(-offsetPx + w * (1f - MAX_SCALE) / 2f, h * (1f - MAX_SCALE) / 2f, MAX_SCALE)
            val r = start.lerpTo(target, p)
            return r.copy(top = r.top + yShift(r.scale))
        }

        fun GraphicsLayerScope.place(p: Place, card: Boolean) {
            transformOrigin = TransformOrigin(0f, 0f)
            translationX = p.left
            translationY = p.top
            scaleX = p.scale
            scaleY = p.scale
            // Corner radius is constant (device radius) once the page is a card, as in the system.
            // The shape is drawn before scaling, so divide to keep the on-screen radius exactly the device's.
            shape = if (card) RoundedCornerShape(cornerPx / p.scale.coerceAtLeast(0.01f)) else RectangleShape
            clip = card
        }

        // Must stay enabled for the whole gesture: disabling it mid-gesture makes the system drop the back.
        PredictiveBackHandler(enabled = stack.size > 1) { events ->
            mode = Mode.Gesture
            progress.snapTo(0f)
            var started = false
            try {
                events.collect { e ->
                    if (!started) { started = true; touchStartY = e.touchY }
                    fromLeft = e.swipeEdge != BackEventCompat.EDGE_RIGHT
                    touchY = e.touchY
                    progress.snapTo(e.progress)
                }
                if (!started || progress.value == 0f) {
                    // Back key / 3-button nav: no gesture, use the regular close animation.
                    mode = Mode.Idle
                    onPop()
                    return@PredictiveBackHandler
                }
                val p = BackGesture.transform(progress.value)
                commitFromClosing = closingAt(p)
                commitFromEntering = enteringAt(p)
                mode = Mode.Commit
                t.snapTo(0f)
                t.animateTo(1f, tween(POST_COMMIT_MS, easing = LinearEasing))
                skipPopAnimation = true
                mode = Mode.Idle
                onPop()
            } catch (e: CancellationException) {
                scope.launch {
                    mode = Mode.Cancel
                    progress.animateTo(0f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow))
                    if (mode == Mode.Cancel) mode = Mode.Idle
                }
                throw e
            }
        }

        val bg = MaterialTheme.colorScheme.surface
        val top = stack.lastIndex

        stack.forEachIndexed { i, s ->
            val k = keyOf(i, s)
            key(k) {
                val isTop = i == top
                val isPrev = i == top - 1
                Box(
                    Modifier.fillMaxSize().zIndex(i.toFloat()).graphicsLayer {
                        val m = mode
                        when {
                            isTop && (m == Mode.Gesture || m == Mode.Cancel) -> place(closingAt(BackGesture.transform(progress.value)), card = true)
                            isTop && m == Mode.Commit -> {
                                val e = Emphasized.transform(t.value)
                                val target = Place(commitFromClosing.left + offsetPx, 0f, 1f)
                                place(commitFromClosing.lerpTo(target, e), card = true)
                                alpha = max(1f - t.value * 5f, 0f)
                            }
                            isTop && m == Mode.Push -> {
                                val e = Emphasized.transform(t.value)
                                translationX = lerp(offsetPx, 0f, e)
                                alpha = min(1f, t.value * 5f)
                            }
                            isTop && m == Mode.Pop -> translationX = lerp(-offsetPx, 0f, Emphasized.transform(t.value))
                            isPrev && (m == Mode.Gesture || m == Mode.Cancel) -> place(enteringAt(BackGesture.transform(progress.value)), card = true)
                            isPrev && m == Mode.Commit -> place(commitFromEntering.lerpTo(Full, Emphasized.transform(t.value)), card = true)
                            isPrev && m == Mode.Push -> translationX = lerp(0f, -offsetPx, Emphasized.transform(t.value))
                            isTop -> {}
                            else -> alpha = 0f
                        }
                    }.background(bg),
                ) {
                    holder.SaveableStateProvider(k) { content(s) }
                    // Scrim over the page underneath: constant during the gesture, fades after commit.
                    if (isPrev && mode != Mode.Idle) {
                        Box(Modifier.fillMaxSize().graphicsLayer {
                            alpha = when (mode) {
                                Mode.Gesture, Mode.Cancel -> if (progress.value > 0f) maxScrim else 0f
                                Mode.Commit -> maxScrim * (1f - t.value)
                                Mode.Push -> maxScrim * t.value
                                else -> 0f
                            }
                        }.background(Color.Black))
                    }
                    if (isTop && mode == Mode.Pop) {
                        Box(Modifier.fillMaxSize().graphicsLayer { alpha = maxScrim * (1f - t.value) }.background(Color.Black))
                    }
                }
            }
        }

        // Programmatic pop: the old top slides 96dp away and fades out fast above the new top.
        leaving?.let { (k, s) ->
            key(k) {
                Box(
                    Modifier.fillMaxSize().zIndex(stack.size.toFloat()).graphicsLayer {
                        translationX = lerp(0f, offsetPx, Emphasized.transform(t.value))
                        alpha = max(1f - t.value * 5f, 0f)
                    }.background(bg),
                ) {
                    holder.SaveableStateProvider(k) { content(s) }
                }
            }
        }
    }
}

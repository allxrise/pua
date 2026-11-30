package app.pua.ui.touch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pua.data.TouchZone

/**
 * Current touch zone. [deadWidth] is the physical width of the dead strip; [controlInset] is how
 * far controls still need to stay from the app's right edge (0 when the app is already shrunk).
 */
data class TouchSafeArea(val zone: TouchZone, val deadWidth: Dp, val controlInset: Dp)

val LocalTouchSafeArea = staticCompositionLocalOf { TouchSafeArea(TouchZone(), 0.dp, 0.dp) }

/** Width of the dead strip for a container of [fullWidth]. */
fun TouchZone.deadWidth(fullWidth: Dp): Dp = if (enabled) fullWidth * deadFraction else 0.dp

/**
 * Extra right-side inset for controls. Add it to the window insets of top bars, navigation bars and
 * Scaffolds (which moves the FAB): their backgrounds stay full width, their buttons move left.
 */
@Composable
fun deadInsets(): WindowInsets = WindowInsets(right = LocalTouchSafeArea.current.controlInset)

/**
 * Root for the touch-safe layout. By default the app draws full width and controls avoid the
 * strip via [deadInsets]. With [TouchZone.reserveStrip], the whole app is laid out left of the
 * strip and the strip shows passive information ([SideRail]).
 *
 * Anything that opens its own window (dialogs, popups) must use [SafeDialog].
 */
@Composable
fun TouchSafeRoot(zone: TouchZone, content: @Composable () -> Unit) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        val dead = zone.deadWidth(maxWidth)
        val reserved = zone.reserveStrip && dead > 0.dp
        val area = TouchSafeArea(zone, dead, controlInset = if (reserved) 0.dp else dead)
        val tint = Color.Red.copy(alpha = 0.25f)
        CompositionLocalProvider(LocalTouchSafeArea provides area) {
            if (reserved) {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxHeight()) { content() }
                    Box(
                        Modifier
                            .width(dead)
                            .fillMaxHeight()
                            .then(if (zone.debugTint) Modifier.background(tint) else Modifier),
                    ) {
                        if (zone.showRail) SideRail()
                    }
                }
            } else {
                content()
                if (zone.debugTint && dead > 0.dp) {
                    // Drawing-only overlay; it has no pointer input, so touches pass through.
                    Box(Modifier.align(Alignment.CenterEnd).width(dead).fillMaxHeight().background(tint))
                }
            }
        }
    }
}

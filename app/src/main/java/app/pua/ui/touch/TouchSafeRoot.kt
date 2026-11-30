package app.pua.ui.touch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pua.data.TouchZone

/** Current touch zone, plus the measured width of the dead strip. */
data class TouchSafeArea(val zone: TouchZone, val deadWidth: Dp)

val LocalTouchSafeArea = staticCompositionLocalOf { TouchSafeArea(TouchZone(), 0.dp) }

/** Width of the dead strip for a container of [fullWidth]. */
fun TouchZone.deadWidth(fullWidth: Dp): Dp = if (enabled) fullWidth * deadFraction else 0.dp

/**
 * "Strict" layout: the entire interactive app lives in the touchable area on the left.
 * The dead strip on the right only shows passive information ([SideRail]), never controls.
 *
 * Anything that opens its own window (dialogs, popups) must use [SafeDialog], since
 * windows are laid out against the full screen, not this root.
 */
@Composable
fun TouchSafeRoot(zone: TouchZone, content: @Composable () -> Unit) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        val dead = zone.deadWidth(maxWidth)
        CompositionLocalProvider(LocalTouchSafeArea provides TouchSafeArea(zone, dead)) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) { content() }
                if (dead > 0.dp) {
                    Box(
                        Modifier
                            .width(dead)
                            .fillMaxHeight()
                            .then(
                                if (zone.debugTint) Modifier.background(Color.Red.copy(alpha = 0.25f))
                                else Modifier,
                            ),
                    ) {
                        if (zone.showRail) SideRail()
                    }
                }
            }
        }
    }
}

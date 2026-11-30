package app.pua.ui.touch

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable

/** Top app bar insets that keep action buttons out of the dead strip. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun safeTopBarInsets(): WindowInsets = TopAppBarDefaults.windowInsets.add(deadInsets())

/** Navigation bar insets: items are spread over the touchable width only. */
@Composable
fun safeNavBarInsets(): WindowInsets = NavigationBarDefaults.windowInsets.add(deadInsets())

/**
 * Scaffold content insets that also move the FAB left of the dead strip. Screens that want
 * full-width content should only apply the top/bottom of the resulting padding.
 */
@Composable
fun safeScaffoldInsets(): WindowInsets = ScaffoldDefaults.contentWindowInsets.add(deadInsets())

package app.pua

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pua.data.TouchZone
import app.pua.data.AppPrefs
import app.pua.data.ThemeMode
import app.pua.data.prefs
import androidx.compose.foundation.isSystemInDarkTheme
import app.pua.ui.shell.AppShell
import app.pua.feature.settings.SetupScreen
import app.pua.ui.theme.PuaTheme
import app.pua.ui.touch.TouchSafeRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as PuaApp
        if (savedInstanceState == null) intent?.action?.let { app.launchActions.tryEmit(it) }
        setContent {
            val zone by app.settings.touchZone.collectAsStateWithLifecycle(initialValue = TouchZone())
            val prefs by app.settings.prefs(app.defaultCurrency).collectAsStateWithLifecycle(initialValue = AppPrefs(app.defaultCurrency))
            val dark = when (prefs.theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            androidx.compose.runtime.LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    else androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                    navigationBarStyle = if (dark) androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    else androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                )
            }
            PuaTheme(darkTheme = dark) {
                TouchSafeRoot(zone) {
                    when (prefs.setupDone) {
                        null -> {} // prefs still loading: draw nothing for a frame rather than flash setup
                        false -> androidx.compose.material3.Surface { SetupScreen(app) }
                        true -> AppShell(app)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.action?.let { (application as PuaApp).launchActions.tryEmit(it) }
    }
}

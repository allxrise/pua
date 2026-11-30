package app.pua

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pua.data.TouchZone
import app.pua.ui.shell.AppShell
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
            PuaTheme {
                TouchSafeRoot(zone) {
                    AppShell(app)
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.action?.let { (application as PuaApp).launchActions.tryEmit(it) }
    }
}

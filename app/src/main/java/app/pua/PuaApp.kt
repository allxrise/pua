package app.pua

import android.app.Application
import app.pua.data.SettingsRepository
import app.pua.feature.notes.NotesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers

/** Manual DI: app-wide singletons live here. Swap for Hilt/Koin if it ever grows enough to need it. */
class PuaApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var settings: SettingsRepository
        private set
    lateinit var notes: NotesRepository
        private set

    override fun onCreate() {
        super.onCreate()
        settings = SettingsRepository(this)
        notes = NotesRepository(filesDir.resolve("vault"), appScope)
    }
}

package app.pua

import android.app.Application
import app.pua.data.PuaDatabase
import app.pua.data.SettingsRepository
import app.pua.feature.gym.GymRepository
import app.pua.feature.notes.InlineReminderSync
import app.pua.feature.gym.RestTimer
import app.pua.feature.reminders.ReminderAlarms
import app.pua.feature.reminders.RemindersRepository
import app.pua.feature.notes.NotesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers

/** Manual DI: app-wide singletons live here. Swap for Hilt/Koin if it ever grows enough to need it. */
class PuaApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var settings: SettingsRepository
        private set
    lateinit var notes: NotesRepository
        private set
    lateinit var db: PuaDatabase
        private set
    lateinit var reminders: RemindersRepository
        private set
    lateinit var gym: GymRepository
        private set
    lateinit var restTimer: RestTimer
        private set

    override fun onCreate() {
        super.onCreate()
        settings = SettingsRepository(this)
        notes = NotesRepository(filesDir.resolve("vault"), appScope)
        db = PuaDatabase.create(this)
        val alarms = ReminderAlarms(this).also { it.ensureChannel() }
        reminders = RemindersRepository(db.reminders(), db.places(), alarms)
        gym = GymRepository(db.gym())
        restTimer = RestTimer(this)
        appScope.launch { gym.seedIfEmpty() }
        val inline = InlineReminderSync(db.inlineLinks(), reminders)
        notes.onSaved = { name, body -> inline.sync(name, body) }
    }
}

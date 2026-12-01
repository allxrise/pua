package app.pua

import android.app.Application
import app.pua.data.PuaDatabase
import app.pua.data.SettingsRepository
import app.pua.feature.backup.BackupManager
import app.pua.feature.health.Health
import app.pua.feature.health.WearBridge
import app.pua.feature.gym.GymRepository
import app.pua.feature.notes.FileStore
import app.pua.feature.notes.SafStore
import app.pua.data.vaultUri
import kotlinx.coroutines.flow.first
import app.pua.feature.habits.HabitsRepository
import app.pua.feature.money.MoneyFormat
import app.pua.feature.money.MoneyRepository
import app.pua.feature.widget.TodayWidget
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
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
@OptIn(kotlinx.coroutines.FlowPreview::class)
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
    lateinit var habits: HabitsRepository
        private set
    lateinit var money: MoneyRepository
        private set
    lateinit var backup: BackupManager
        private set
    lateinit var health: Health
        private set
    val defaultCurrency: String by lazy { MoneyFormat.defaultCurrency() }

    /** Actions requested from outside the UI (Quick Settings tile, widget, shortcuts). */
    val launchActions = MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 4)

    override fun onCreate() {
        super.onCreate()
        settings = SettingsRepository(this)
        notes = NotesRepository(FileStore(filesDir.resolve("vault")), appScope)
        db = PuaDatabase.create(this)
        val alarms = ReminderAlarms(this).also { it.ensureChannel() }
        reminders = RemindersRepository(db.reminders(), db.places(), alarms)
        gym = GymRepository(db.gym())
        restTimer = RestTimer(this)
        appScope.launch { gym.seedIfEmpty() }
        val inline = InlineReminderSync(db.inlineLinks(), reminders)
        val index = db.noteIndex()
        notes.onSaved = { name, body ->
            index.delete(name); index.insert(name, body)
            inline.sync(name, body)
        }
        notes.onDeleted = { name -> index.delete(name) }
        appScope.launch {
            // Reopen the user's notes folder if one was picked and access is still granted.
            settings.vaultUri().first()?.let { uri ->
                runCatching { openVault(android.net.Uri.parse(uri)) }.getOrNull()?.let { notes.useStore(it, copyExisting = false) }
            }
            // Rebuild the search index from the files (cheap; also picks up files changed elsewhere).
            index.clear()
            notes.readAll().forEach { (n, b) -> index.insert(n, b) }
            // Alarms/geofences don't survive force-stops or restores: re-arm on every start.
            reminders.rescheduleAll()
        }
        backup = BackupManager(this)
        health = Health(this)
        WearBridge.start(this)
        habits = HabitsRepository(db.habits(), reminders)
        money = MoneyRepository(db.money(), reminders)
        // Keep the home-screen widget fresh while the process is alive.
        appScope.launch {
            combine(reminders.all, habits.habits, habits.checksSince(java.time.LocalDate.now())) { _, _, _ -> }
                .debounce(1000)
                .collect { TodayWidget.refresh(this@PuaApp) }
        }
    }

    /** Opens a picked folder if the persisted permission is still there; null otherwise. */
    fun openVault(uri: android.net.Uri): SafStore? {
        val granted = contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission && it.isWritePermission }
        return if (granted) SafStore(this, uri) else null
    }

    /** Re-indexes notes for search after the folder changes. */
    suspend fun reindexNotes() {
        val index = db.noteIndex()
        index.clear()
        notes.readAll().forEach { (n, b) -> index.insert(n, b) }
    }
}

package app.pua.ui.shell

import app.pua.ui.touch.safeNavBarInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.toMutableStateList
import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.entryProvider
import app.pua.PuaApp
import app.pua.feature.gym.ExerciseDetailScreen
import app.pua.feature.gym.ExercisePickerScreen
import app.pua.feature.gym.GymScreen
import app.pua.feature.gym.PersonalRecord
import app.pua.feature.gym.PrDialog
import app.pua.feature.gym.RoutineEditorScreen
import app.pua.feature.gym.SessionScreen
import app.pua.feature.notes.NoteEditorScreen
import app.pua.feature.notes.NotesRepository
import app.pua.feature.notes.NotesListScreen
import app.pua.feature.reminders.PlaceEditorScreen
import app.pua.feature.reminders.PlacesScreen
import app.pua.feature.reminders.ReminderEditorScreen
import app.pua.feature.reminders.RemindersScreen
import app.pua.feature.settings.SettingsScreen
import app.pua.feature.today.TodayScreen
import app.pua.feature.search.Hit
import app.pua.feature.search.SearchScreen
import app.pua.feature.backup.BackupScreen
import app.pua.feature.today.habitsSection
import app.pua.feature.today.moneySection
import app.pua.feature.habits.HabitsScreen
import app.pua.feature.money.MoneyScreen
import app.pua.feature.widget.TodayWidget
import app.pua.data.AppPrefs
import app.pua.data.prefs
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Routes. Parcelable so the back stack survives process death. */
sealed interface Screen : Parcelable {
    @Parcelize data object Today : Screen
    @Parcelize data object Notes : Screen
    @Parcelize data object Reminders : Screen
    @Parcelize data object Gym : Screen
    @Parcelize data class NoteEditor(val name: String) : Screen
    @Parcelize data class ReminderEditor(val id: Long?) : Screen
    @Parcelize data object Settings : Screen
    @Parcelize data object More : Screen
    @Parcelize data object Places : Screen
    @Parcelize data class PlaceEditor(val id: Long?) : Screen
    @Parcelize data class GymSession(val id: Long) : Screen
    @Parcelize data class ExercisePicker(val sessionId: Long? = null, val routineId: Long? = null) : Screen
    @Parcelize data class RoutineEditor(val id: Long?) : Screen
    @Parcelize data class ExerciseDetail(val id: Long) : Screen
    @Parcelize data object Habits : Screen
    @Parcelize data object Money : Screen
    @Parcelize data object Search : Screen
    @Parcelize data object Backup : Screen
}

/** Modules that can be switched off in Settings (hidden from tabs, Today and More). */
object Modules {
    const val GYM = "gym"
    const val HABITS = "habits"
    const val MONEY = "money"
    val all = listOf(GYM to "Gym", HABITS to "Habits", MONEY to "Money")
}

private enum class Tab(val root: Screen, val label: String, val icon: ImageVector) {
    Today(Screen.Today, "Today", Icons.Filled.Home),
    Notes(Screen.Notes, "Notes", Icons.Filled.Edit),
    Reminders(Screen.Reminders, "Remind", Icons.Filled.Notifications),
    Gym(Screen.Gym, "Gym", Icons.Filled.Favorite),
    More(Screen.More, "More", Icons.Filled.Menu),
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppShell(app: PuaApp) {
    val backStack = rememberSaveable(saver = listSaver({ it.toList() }, { it.toMutableStateList() })) {
        mutableStateListOf<Screen>(Screen.Today)
    }
    var prs by remember { mutableStateOf<List<PersonalRecord>?>(null) }
    val scope = rememberCoroutineScope()
    val current = backStack.last()
    val prefs by app.settings.prefs(app.defaultCurrency).collectAsStateWithLifecycle(initialValue = AppPrefs(app.defaultCurrency))
    fun on(module: String) = module !in prefs.hiddenModules
    val tabs = Tab.entries.filter { it != Tab.Gym || on(Modules.GYM) }
    val currentTab = tabs.firstOrNull { it.root == backStack.first() }

    fun open(screen: Screen) { backStack.add(screen) }
    fun back() { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }

    // Quick Settings tile / widget actions.
    LaunchedEffect(Unit) {
        app.launchActions.collect { action ->
            when (action) {
                TodayWidget.ACTION_NEW_NOTE -> open(Screen.NoteEditor(app.notes.create()))
                TodayWidget.ACTION_NEW_REMINDER -> open(Screen.ReminderEditor(null))
            }
            @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
            app.launchActions.resetReplayCache()
        }
    }

    // The bar lives inside each tab root (see below), so opened screens slide over it instead of
    // the bar vanishing and the page underneath jumping mid-animation.
    @Composable
    fun TabBar() {
        ShortNavigationBar(windowInsets = safeNavBarInsets()) {
            tabs.forEach { tab ->
                ShortNavigationBarItem(
                    selected = tab == currentTab,
                    onClick = {
                        if (tab.root != backStack.firstOrNull() || backStack.size > 1) {
                            backStack.clear()
                            backStack.add(tab.root)
                        }
                    },
                    icon = { androidx.compose.material3.Icon(tab.icon, contentDescription = null) },
                    label = { Text(tab.label, maxLines = 1) },
                )
            }
        }
    }

    run {
        val provider = entryProvider<Screen> {
                entry<Screen.Notes> {
                    NotesListScreen(
                        repo = app.notes,
                        onOpen = { open(Screen.NoteEditor(it)) },
                    )
                }
                entry<Screen.NoteEditor> { key ->
                    NoteEditorScreen(app.notes, app.appScope, key.name, onBack = { back() }, onOpenNote = { target ->
                        scope.launch {
                            val name = NotesRepository.sanitize(target)
                            if (name.isNotEmpty()) { app.notes.ensure(name, ""); open(Screen.NoteEditor(name)) }
                        }
                    })
                }
                entry<Screen.Settings> { SettingsScreen(app.settings, app.defaultCurrency, app.health, app, onBack = { back() }) }
                entry<Screen.Today> {
                    TodayScreen(
                        app,
                        onOpenNote = { open(Screen.NoteEditor(it)) },
                        onOpenReminder = { open(Screen.ReminderEditor(it)) },
                        onOpenSession = { open(Screen.GymSession(it)) },
                        onSearch = { open(Screen.Search) },
                        onNewNote = { scope.launch { open(Screen.NoteEditor(app.notes.create())) } },
                        onExpense = if (on(Modules.MONEY)) ({ open(Screen.Money) }) else null,
                        onStartWorkout = if (on(Modules.GYM)) ({ scope.launch { open(Screen.GymSession(app.gym.activeSession.first()?.id ?: app.gym.start(null))) } }) else null,
                        showGym = on(Modules.GYM),
                        extraSections = listOfNotNull(
                            if (on(Modules.HABITS)) habitsSection(app.habits) { open(Screen.Habits) } else null,
                            if (on(Modules.MONEY)) moneySection(app.money, prefs.currency) { open(Screen.Money) } else null,
                        ),
                    )
                }
                entry<Screen.Habits> { HabitsScreen(app.habits, onBack = { back() }) }
                entry<Screen.Money> { MoneyScreen(app.money, prefs.currency, onBack = { back() }) }
                entry<Screen.Backup> { BackupScreen(app.backup, onBack = { back() }) }
                entry<Screen.Search> {
                    SearchScreen(
                        app, prefs.currency,
                        onOpen = { hit ->
                            when (hit) {
                                is Hit.Note -> open(Screen.NoteEditor(hit.title))
                                is Hit.Reminder -> open(Screen.ReminderEditor(hit.id))
                                is Hit.Exercise -> open(Screen.ExerciseDetail(hit.id))
                                is Hit.Place -> open(Screen.PlaceEditor(hit.id))
                                is Hit.Habit -> open(Screen.Habits)
                                is Hit.Money -> open(Screen.Money)
                            }
                        },
                        onNoteCreated = { open(Screen.NoteEditor(it)) },
                        onSessionStarted = { open(Screen.GymSession(it)) },
                        onBack = { back() },
                    )
                }
                entry<Screen.Reminders> { RemindersScreen(app.reminders, onOpen = { open(Screen.ReminderEditor(it)) }) }
                entry<Screen.ReminderEditor> { key ->
                    ReminderEditorScreen(app.reminders, key.id, onBack = { back() }, onNewPlace = { open(Screen.PlaceEditor(null)) })
                }
                entry<Screen.Places> { PlacesScreen(app.reminders, onOpen = { open(Screen.PlaceEditor(it)) }, onBack = { back() }) }
                entry<Screen.PlaceEditor> { key -> PlaceEditorScreen(app.reminders, key.id, onBack = { back() }) }
                entry<Screen.More> {
                    MoreScreen(
                        listOfNotNull(
                            MoreEntry("Search & commands", "Find anything, or type remind… / spent… / habit…") { open(Screen.Search) },
                            if (on(Modules.HABITS)) MoreEntry("Habits", "Daily and weekly habits with streaks") { open(Screen.Habits) } else null,
                            if (on(Modules.MONEY)) MoreEntry("Money", "Expenses and subscriptions") { open(Screen.Money) } else null,
                            if (!on(Modules.GYM)) null else MoreEntry("Exercises", "Library and progress per exercise") { open(Screen.ExercisePicker()) },
                            MoreEntry("Places", "Saved places for location reminders") { open(Screen.Places) },
                            MoreEntry("Backup", "Encrypted export and restore") { open(Screen.Backup) },
                            MoreEntry("Settings", "Touch area, modules, currency") { open(Screen.Settings) },
                        ),
                    )
                }
                entry<Screen.Gym> {
                    GymScreen(
                        app.gym,
                        onOpenSession = { open(Screen.GymSession(it)) },
                        onEditRoutine = { open(Screen.RoutineEditor(it)) },
                        onExercises = { open(Screen.ExercisePicker()) },
                    )
                }
                entry<Screen.GymSession> { key ->
                    SessionScreen(
                        app.gym, app.restTimer, key.id,
                        onAddExercise = { open(Screen.ExercisePicker(sessionId = key.id)) },
                        onExercise = { open(Screen.ExerciseDetail(it)) },
                        onBack = { back() },
                        onFinished = {
                            prs = it
                            back()
                            scope.launch {
                                app.gym.history.first().firstOrNull { h -> h.id == key.id }?.let { h ->
                                    app.health.recordWorkout(h.name, h.startedAt, h.endedAt ?: System.currentTimeMillis())
                                }
                            }
                        },
                    )
                }
                entry<Screen.ExercisePicker> { key ->
                    ExercisePickerScreen(
                        app.gym,
                        title = if (key.sessionId == null && key.routineId == null) "Exercises" else "Add exercise",
                        onPick = { exId ->
                            when {
                                key.sessionId != null -> scope.launch { app.gym.addExercise(key.sessionId, exId); back() }
                                key.routineId != null -> scope.launch { app.gym.addToRoutine(key.routineId, exId); back() }
                                else -> open(Screen.ExerciseDetail(exId))
                            }
                        },
                        onBack = { back() },
                    )
                }
                entry<Screen.RoutineEditor> { key ->
                    RoutineEditorScreen(app.gym, key.id, onAddExercise = { open(Screen.ExercisePicker(routineId = it)) }, onBack = { back() })
                }
                entry<Screen.ExerciseDetail> { key -> ExerciseDetailScreen(app.gym, key.id, onBack = { back() }) }
        }
        StackHost(stack = backStack, onPop = { back() }) { screen ->
            if (tabs.any { it.root == screen }) {
                Column(Modifier.fillMaxSize()) {
                    val fade = LocalFadeThrough.current
                    Box(
                        Modifier.weight(1f).consumeWindowInsets(WindowInsets.navigationBars).graphicsLayer {
                            val f = fade()
                            alpha = f
                            val sc = 0.96f + 0.04f * f
                            scaleX = sc; scaleY = sc
                        },
                    ) { provider(screen).Content() }
                    TabBar()
                }
            } else {
                provider(screen).Content()
            }
        }
    }
    prs?.let { PrDialog(it, onDismiss = { prs = null }) }
}

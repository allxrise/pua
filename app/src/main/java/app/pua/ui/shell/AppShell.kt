package app.pua.ui.shell

import app.pua.ui.touch.safeNavBarInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import app.pua.PuaApp
import app.pua.feature.gym.ExerciseDetailScreen
import app.pua.feature.gym.ExercisePickerScreen
import app.pua.feature.gym.GymScreen
import app.pua.feature.gym.PersonalRecord
import app.pua.feature.gym.PrDialog
import app.pua.feature.gym.RoutineEditorScreen
import app.pua.feature.gym.SessionScreen
import app.pua.feature.notes.NoteEditorScreen
import app.pua.feature.notes.NotesListScreen
import app.pua.feature.reminders.PlaceEditorScreen
import app.pua.feature.reminders.PlacesScreen
import app.pua.feature.reminders.ReminderEditorScreen
import app.pua.feature.reminders.RemindersScreen
import app.pua.feature.settings.SettingsScreen

sealed interface Screen {
    data object Today : Screen
    data object Notes : Screen
    data object Reminders : Screen
    data object Gym : Screen
    data class NoteEditor(val name: String) : Screen
    data class ReminderEditor(val id: Long?) : Screen
    data object Settings : Screen
    data object More : Screen
    data object Places : Screen
    data class PlaceEditor(val id: Long?) : Screen
    data class GymSession(val id: Long) : Screen
    data class ExercisePicker(val sessionId: Long? = null, val routineId: Long? = null) : Screen
    data class RoutineEditor(val id: Long?) : Screen
    data class ExerciseDetail(val id: Long) : Screen
}

private enum class Tab(val root: Screen, val label: String, val icon: ImageVector) {
    Today(Screen.Today, "Today", Icons.Filled.Home),
    Notes(Screen.Notes, "Notes", Icons.Filled.Edit),
    Reminders(Screen.Reminders, "Remind", Icons.Filled.Notifications),
    Gym(Screen.Gym, "Gym", Icons.Filled.Favorite),
    More(Screen.More, "More", Icons.Filled.Menu),
}

@Composable
fun AppShell(app: PuaApp) {
    val backStack = remember { mutableStateListOf<Screen>(Screen.Notes) }
    var prs by remember { mutableStateOf<List<PersonalRecord>?>(null) }
    val scope = rememberCoroutineScope()
    val current = backStack.last()
    val currentTab = Tab.entries.firstOrNull { it.root == backStack.first() }
    val showBar = Tab.entries.any { it.root == current }

    fun open(screen: Screen) { backStack.add(screen) }
    fun back() { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }

    Scaffold(
        bottomBar = {
            if (showBar) {
                NavigationBar(windowInsets = safeNavBarInsets()) {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = tab == currentTab,
                            onClick = {
                                backStack.clear()
                                backStack.add(tab.root)
                            },
                            icon = { androidx.compose.material3.Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label, maxLines = 1) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavDisplay(
            backStack = backStack,
            onBack = { back() },
            // Only the bottom bar's space is taken here; each screen handles the status bar itself.
            modifier = Modifier
                .padding(bottom = padding.calculateBottomPadding())
                .consumeWindowInsets(PaddingValues(bottom = padding.calculateBottomPadding())),
            entryProvider = entryProvider {
                entry<Screen.Notes> {
                    NotesListScreen(
                        repo = app.notes,
                        onOpen = { open(Screen.NoteEditor(it)) },
                        onSettings = { open(Screen.Settings) },
                    )
                }
                entry<Screen.NoteEditor> { key ->
                    NoteEditorScreen(app.notes, app.appScope, key.name, onBack = { back() })
                }
                entry<Screen.Settings> { SettingsScreen(app.settings, onBack = { back() }) }
                entry<Screen.Today> { ComingSoon("Today", "Daily overview — after reminders and gym land.") }
                entry<Screen.Reminders> { RemindersScreen(app.reminders, onOpen = { open(Screen.ReminderEditor(it)) }) }
                entry<Screen.ReminderEditor> { key ->
                    ReminderEditorScreen(app.reminders, key.id, onBack = { back() }, onNewPlace = { open(Screen.PlaceEditor(null)) })
                }
                entry<Screen.Places> { PlacesScreen(app.reminders, onOpen = { open(Screen.PlaceEditor(it)) }, onBack = { back() }) }
                entry<Screen.PlaceEditor> { key -> PlaceEditorScreen(app.reminders, key.id, onBack = { back() }) }
                entry<Screen.More> {
                    MoreScreen(
                        listOf(
                            MoreEntry("Places", "Saved places for location reminders") { open(Screen.Places) },
                            MoreEntry("Settings", "Touch area and app options") { open(Screen.Settings) },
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
                        onFinished = { prs = it; back() },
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
            },
        )
    }
    prs?.let { PrDialog(it, onDismiss = { prs = null }) }
}

@Composable
private fun ComingSoon(title: String, body: String) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Text(title, style = MaterialTheme.typography.displaySmall)
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

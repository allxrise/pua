package app.pua.feature.reminders

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.pua.ui.touch.LocalTouchSafeArea
import app.pua.ui.touch.SafeAlertDialog
import app.pua.ui.touch.deadInsets
import app.pua.ui.touch.safeScaffoldInsets
import app.pua.ui.touch.safeTopBarInsets
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

private enum class RepeatChoice(val label: String) {
    Once("Once"), Daily("Daily"), Weekdays("Weekdays"), Weekly("Weekly"), Monthly("Monthly"), Yearly("Yearly"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderEditorScreen(
    repo: RemindersRepository,
    reminderId: Long?,
    onBack: () -> Unit,
    onNewPlace: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val title = rememberTextFieldState()
    val details = rememberTextFieldState()
    val defaultStart = remember { LocalDateTime.now().plusHours(1).truncatedTo(ChronoUnit.HOURS) }
    var date by remember { mutableStateOf(defaultStart.toLocalDate()) }
    var time by remember { mutableStateOf(defaultStart.toLocalTime()) }
    var repeat by remember { mutableStateOf(RepeatChoice.Once) }
    var interval by remember { mutableIntStateOf(1) }
    var weekdays by remember { mutableIntStateOf(0) }
    var existing by remember { mutableStateOf<Reminder?>(null) }
    var atPlace by remember { mutableStateOf(false) }
    var placeId by remember { mutableStateOf<Long?>(null) }
    var placeEvent by remember { mutableStateOf(PlaceEvent.ENTER) }
    var placeRepeat by remember { mutableStateOf(false) }
    val places by repo.places.collectAsStateWithLifecycle(initialValue = emptyList())
    // Coming back from "New place": select the place that was just created.
    var knownPlaceIds by remember { mutableStateOf<Set<Long>?>(null) }
    LaunchedEffect(places) {
        val ids = places.map { it.id }.toSet()
        val known = knownPlaceIds
        if (known != null) (ids - known).maxOrNull()?.let { placeId = it; atPlace = true }
        knownPlaceIds = ids
        if (placeId != null && placeId !in ids) placeId = null
    }
    var confirmDelete by remember { mutableStateOf(false) }

    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (reminderId == null) titleFocus.requestFocus() }

    LaunchedEffect(reminderId) {
        val r = reminderId?.let { repo.get(it) } ?: return@LaunchedEffect
        existing = r
        title.setTextAndPlaceCursorAtEnd(r.title)
        details.setTextAndPlaceCursorAtEnd(r.details)
        val t = Recurrence.toLocal(r.dueAt)
        date = t.toLocalDate()
        time = t.toLocalTime()
        interval = r.repeatInterval
        weekdays = r.weekdays
        repeat = when (r.repeat) {
            Repeat.NONE -> RepeatChoice.Once
            Repeat.DAILY -> RepeatChoice.Daily
            Repeat.WEEKLY -> if (r.weekdays == ReminderFormat.WEEKDAYS) RepeatChoice.Weekdays else RepeatChoice.Weekly
            Repeat.MONTHLY -> RepeatChoice.Monthly
            Repeat.YEARLY -> RepeatChoice.Yearly
        }
        atPlace = r.isPlace
        placeId = r.placeId
        placeEvent = r.placeEvent ?: PlaceEvent.ENTER
        placeRepeat = r.placeRepeat
    }

    fun setWhen(t: LocalDateTime) {
        date = t.toLocalDate()
        time = t.toLocalTime().withSecond(0).withNano(0)
    }

    val dueAt = LocalDateTime.of(date, time)
    val inPast = repeat == RepeatChoice.Once && dueAt.isBefore(LocalDateTime.now())

    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun save() {
        if (title.text.isBlank()) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val (rep, mask) = when (repeat) {
            RepeatChoice.Once -> Repeat.NONE to 0
            RepeatChoice.Daily -> Repeat.DAILY to 0
            RepeatChoice.Weekdays -> Repeat.WEEKLY to ReminderFormat.WEEKDAYS
            RepeatChoice.Weekly -> Repeat.WEEKLY to weekdays
            RepeatChoice.Monthly -> Repeat.MONTHLY to 0
            RepeatChoice.Yearly -> Repeat.YEARLY to 0
        }
        val base = existing ?: Reminder(title = "", dueAt = 0)
        if (atPlace) {
            val pid = placeId ?: return
            val r = base.copy(
                title = title.text.toString().trim(),
                details = details.text.toString().trim(),
                dueAt = System.currentTimeMillis(),
                repeat = Repeat.NONE, repeatInterval = 1, weekdays = 0,
                placeId = pid, placeEvent = placeEvent, placeRepeat = placeRepeat,
                done = false, completedAt = null,
            )
            scope.launch { repo.save(r); onBack() }
            return
        }
        val r = base.copy(
            placeId = null, placeEvent = null, placeRepeat = false,
            title = title.text.toString().trim(),
            details = details.text.toString().trim(),
            dueAt = Recurrence.toEpoch(dueAt),
            repeat = rep,
            repeatInterval = if (rep == Repeat.NONE || repeat == RepeatChoice.Weekdays) 1 else interval,
            weekdays = mask,
            done = false,
            completedAt = null,
        )
        scope.launch {
            repo.save(r)
            onBack()
        }
    }

    Scaffold(
        contentWindowInsets = safeScaffoldInsets(),
        topBar = {
            TopAppBar(
                title = { Text(if (reminderId == null) "New reminder" else "Edit reminder") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                windowInsets = safeTopBarInsets(),
            )
        },
        bottomBar = {
            // Primary actions on the left, above the keyboard.
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().imePadding().windowInsetsPadding(deadInsets())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(onClick = ::save, enabled = title.text.isNotBlank() && (!atPlace || placeId != null)) { Text("Save") }
                    if (existing != null) {
                        OutlinedButton(onClick = { confirmDelete = true }) { Text("Delete") }
                    }
                }
            }
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            OutlinedTextField(
                state = title,
                label = { Text("Remind me to…") },
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier.fillMaxWidth().focusRequester(titleFocus),
            )
            OutlinedTextField(
                state = details,
                label = { Text("Details (optional)") },
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !atPlace, onClick = { atPlace = false }, label = { Text("At a time") })
                FilterChip(selected = atPlace, onClick = { atPlace = true }, label = { Text("At a place") })
            }

            if (atPlace) {
                PlaceSection(
                    places = places,
                    selected = placeId,
                    onSelect = { placeId = it },
                    event = placeEvent,
                    onEvent = { placeEvent = it },
                    everyTime = placeRepeat,
                    onEveryTime = { placeRepeat = it },
                    onNewPlace = onNewPlace,
                )
                return@Column
            }

            SectionLabel("Quick pick")
            QuickPicks(onPick = ::setWhen)

            SectionLabel("Day")
            DayStrip(selected = date, onSelect = { date = it })

            SectionLabel("Time")
            TimePicker(time, onChange = { time = it })
            if (inPast) {
                Text("That time has passed — it will go off right away.", color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }

            SectionLabel("Repeat")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RepeatChoice.entries.forEach { c ->
                    FilterChip(selected = repeat == c, onClick = { repeat = c }, label = { Text(c.label) })
                }
            }
            if (repeat == RepeatChoice.Weekly) {
                WeekdayPicker(mask = weekdays, fallback = date.dayOfWeek, onChange = { weekdays = it })
            }
            if (repeat in listOf(RepeatChoice.Daily, RepeatChoice.Weekly, RepeatChoice.Monthly, RepeatChoice.Yearly)) {
                IntervalStepper(interval, unit = when (repeat) {
                    RepeatChoice.Daily -> "day"
                    RepeatChoice.Weekly -> "week"
                    RepeatChoice.Monthly -> "month"
                    else -> "year"
                }, onChange = { interval = it })
            }
        }
    }

    if (confirmDelete) {
        SafeAlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = "Delete reminder?",
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    existing?.let { r -> scope.launch { repo.delete(r); onBack() } }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun QuickPicks(onPick: (LocalDateTime) -> Unit) {
    val now = LocalDateTime.now()
    val today = now.toLocalDate()
    val evening = today.atTime(20, 0).let { if (it.isAfter(now)) it else it.plusDays(1) }
    val picks = listOf(
        "In 1 hour" to now.plusHours(1).withSecond(0).withNano(0),
        (if (evening.toLocalDate() == today) "This evening" else "Tomorrow evening") to evening,
        "Tomorrow 9:00" to today.plusDays(1).atTime(9, 0),
        "Next Monday" to today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).atTime(9, 0),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        picks.forEach { (label, t) -> SuggestionChip(onClick = { onPick(t) }, label = { Text(label) }) }
    }
}

/** Horizontal day chips. End padding lets the last chips scroll out of the dead strip. */
@Composable
private fun DayStrip(selected: LocalDate, onSelect: (LocalDate) -> Unit) {
    val today = remember { LocalDate.now() }
    val days = remember(today) { (0L until 120L).map { today.plusDays(it) } }
    val state = rememberLazyListState()
    LaunchedEffect(selected) {
        val i = days.indexOf(selected)
        if (i >= 0) state.animateScrollToItem((i - 1).coerceAtLeast(0))
    }
    val endPad = LocalTouchSafeArea.current.controlInset
    LazyRow(
        state = state,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(end = endPad + 16.dp),
    ) {
        items(days.size) { i ->
            val d = days[i]
            FilterChip(selected = d == selected, onClick = { onSelect(d) }, label = { Text(ReminderFormat.dayChip(d, today)) })
        }
    }
    if (selected !in days) {
        Text(ReminderFormat.dayChip(selected, today), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun WeekdayPicker(mask: Int, fallback: DayOfWeek, onChange: (Int) -> Unit) {
    val effective = if (mask == 0) Recurrence.bit(fallback) else mask
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DayOfWeek.entries.forEach { d ->
            val bit = Recurrence.bit(d)
            val on = effective and bit != 0
            FilterChip(
                selected = on,
                onClick = {
                    val next = effective xor bit
                    if (next != 0) onChange(next) // keep at least one day
                },
                label = { Text(d.name.take(2).lowercase().replaceFirstChar { it.uppercase() }) },
            )
        }
    }
}

@Composable
private fun IntervalStepper(value: Int, unit: String, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FilledTonalIconButton(onClick = { if (value > 1) onChange(value - 1) }) { Text("−") }
        FilledTonalIconButton(onClick = { if (value < 99) onChange(value + 1) }) { Text("+") }
        Text(if (value == 1) "Every $unit" else "Every $value ${unit}s", style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * Keyboard-free time picker: big readout, ±1 h / ±5 min steppers, and common-time chips.
 * Everything is on the left and needs no typing (the keyboard would cover it anyway).
 */
@Composable
private fun TimePicker(value: LocalTime, onChange: (LocalTime) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "%02d:%02d".format(value.hour, value.minute),
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StepButton("−1h") { onChange(value.minusHours(1)) }
            StepButton("+1h") { onChange(value.plusHours(1)) }
            StepButton("−5m") { onChange(roundTo5(value).minusMinutes(5)) }
            StepButton("+5m") { onChange(roundTo5(value).plusMinutes(5)) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(7 to 0, 9 to 0, 12 to 0, 15 to 0, 18 to 0, 20 to 0, 22 to 0).forEach { (h, m) ->
                val t = LocalTime.of(h, m)
                FilterChip(selected = value == t, onClick = { onChange(t) }, label = { Text("%02d:%02d".format(h, m)) })
            }
        }
    }
}

private fun roundTo5(t: LocalTime): LocalTime = t.withMinute(t.minute / 5 * 5).withSecond(0).withNano(0)

@Composable
private fun StepButton(label: String, onClick: () -> Unit) {
    androidx.compose.material3.FilledTonalButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp),
    ) { Text(label) }
}

@Composable
private fun PlaceSection(
    places: List<Place>,
    selected: Long?,
    onSelect: (Long) -> Unit,
    event: PlaceEvent,
    onEvent: (PlaceEvent) -> Unit,
    everyTime: Boolean,
    onEveryTime: (Boolean) -> Unit,
    onNewPlace: () -> Unit,
) {
    LocationPermissionCard()
    SectionLabel("Place")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        places.forEach { p -> FilterChip(selected = p.id == selected, onClick = { onSelect(p.id) }, label = { Text(p.name) }) }
        SuggestionChip(onClick = onNewPlace, label = { Text("+ New place") })
    }
    SectionLabel("When")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = event == PlaceEvent.ENTER, onClick = { onEvent(PlaceEvent.ENTER) }, label = { Text("I arrive") })
        FilterChip(selected = event == PlaceEvent.EXIT, onClick = { onEvent(PlaceEvent.EXIT) }, label = { Text("I leave") })
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        androidx.compose.material3.Switch(checked = everyTime, onCheckedChange = onEveryTime)
        Text("Every time (otherwise just once)", style = MaterialTheme.typography.bodyLarge)
    }
}

package app.pua.feature.reminders

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.MaterialShapes
import app.pua.ui.components.EmptyState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pua.ui.touch.safeScaffoldInsets
import app.pua.ui.touch.safeTopBarInsets
import kotlinx.coroutines.launch
import java.time.LocalDate

private enum class Section(val title: String) { Overdue("Overdue"), Today("Today"), Upcoming("Upcoming"), Places("At a place"), Done("Done") }

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RemindersScreen(
    repo: RemindersRepository,
    onOpen: (Long?) -> Unit,
) {
    val reminders by repo.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val places by repo.places.collectAsStateWithLifecycle(initialValue = emptyList())
    val placeNames = remember(places) { places.associate { it.id to it.name } }
    val scope = rememberCoroutineScope()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val sections = remember(reminders) {
        val now = System.currentTimeMillis()
        val endOfToday = Recurrence.toEpoch(LocalDate.now().plusDays(1).atStartOfDay())
        reminders.groupBy { r ->
            when {
                r.done -> Section.Done
                r.isPlace && r.snoozedUntil == null -> Section.Places
                r.dueAt < now -> Section.Overdue
                r.dueAt < endOfToday -> Section.Today
                else -> Section.Upcoming
            }
        }.toSortedMap()
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = safeScaffoldInsets(),
        topBar = {
            LargeTopAppBar(title = { Text("Reminders") }, scrollBehavior = scroll, windowInsets = safeTopBarInsets())
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onOpen(null) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("New reminder") },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 12.dp,
                bottom = padding.calculateBottomPadding() + 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (reminders.isEmpty()) {
                item {
                    EmptyState(Icons.Filled.Notifications, "Nothing to remember yet",
                        "Add one here, or write “- [ ] task @tomorrow 9:00” in a note.", shape = MaterialShapes.Sunny)
                }
            }
            sections.forEach { (section, items) ->
                item(key = "h-$section") {
                    Text(
                        section.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (section == Section.Overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp).animateItem(),
                    )
                }
                items(items, key = { it.id }) { r ->
                    ReminderRow(
                        r,
                        overdue = section == Section.Overdue,
                        placeName = r.placeId?.let { placeNames[it] },
                        onToggle = { scope.launch { repo.toggleDone(r) } },
                        onClick = { onOpen(r.id) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

/** Checkbox first: it's the most-used control and must be on the reachable side. */
@Composable
private fun ReminderRow(r: Reminder, overdue: Boolean, placeName: String?, onToggle: () -> Unit, onClick: () -> Unit, modifier: Modifier) {
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = r.done, onCheckedChange = { onToggle() })
            Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    r.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (r.done) TextDecoration.LineThrough else null,
                )
                val due = ReminderFormat.due(Recurrence.toLocal(r.snoozedUntil ?: r.dueAt))
                val meta = when {
                    r.snoozedUntil != null -> "Snoozed → $due"
                    r.isPlace -> listOfNotNull(
                        (if (r.placeEvent == PlaceEvent.EXIT) "Leaving " else "Arriving at ") + (placeName ?: "?"),
                        if (r.placeRepeat) "every time" else null,
                    ).joinToString(" · ")
                    else -> listOfNotNull(due, ReminderFormat.repeat(r)).joinToString(" · ")
                }
                Text(
                    meta,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (r.details.isNotBlank()) {
                    Text(
                        r.details,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

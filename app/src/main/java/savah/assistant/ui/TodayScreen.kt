package savah.assistant.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.calendar.AndroidCalendarAccess
import savah.assistant.calendar.CalResult
import savah.assistant.calendar.CalendarMessages
import savah.assistant.calendar.DayPlan
import savah.assistant.calendar.DayPlanner
import savah.assistant.calendar.PlanItem
import savah.assistant.calendar.PlanKind
import savah.assistant.data.Databases
import savah.assistant.permissions.Permissions
import savah.assistant.reminders.Reminders
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private class TodayData(val plan: DayPlan, val calendarNote: String?)

/**
 * Roadmap Step 2.5: one page for a day, merging the phone's calendar events, tasks and reminders (rules in calendar/DayPlanner.kt).
 * The whole page scrolls as one list. Without the calendar permission the page still shows tasks and reminders and offers a button.
 */
@Composable
fun TodayScreen(requestPerm: (Array<String>, (Boolean) -> Unit) -> Unit, go: (Dest) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val zone = remember { ZoneId.systemDefault() }
    var dayText by rememberSaveable { mutableStateOf(LocalDate.now(zone).toString()) }
    var bump by remember { mutableIntStateOf(0) }
    val day = remember(dayText) { LocalDate.parse(dayText) }

    val loaded by produceState<TodayData?>(null, dayText, bump) {
        value = withContext(Dispatchers.IO) {
            try {
                val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
                val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val events = AndroidCalendarAccess(ctx).between(from, to)
                val note = if (events is CalResult.Ok) null else CalendarMessages.problem(events)
                val found = when (events) { is CalResult.Ok -> events.value; else -> emptyList() }
                val plan = DayPlanner.build(day, zone, System.currentTimeMillis(), Databases.tasks(ctx).list(), Reminders.dao(ctx).all(), found)
                TodayData(plan, note)
            } catch (e: Exception) {
                TodayData(DayPlanner.build(day, zone, System.currentTimeMillis(), emptyList(), emptyList(), emptyList()), "Could not load: ${e.javaClass.simpleName}")
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Today", onBack)
        val data = loaded
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Text(day.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy")), Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Previous", Modifier.weight(1f)) { dayText = day.minusDays(1).toString() }
                    SecondaryButton("Today", Modifier.weight(1f), enabled = day != LocalDate.now(zone)) { dayText = LocalDate.now(zone).toString() }
                    SecondaryButton("Next", Modifier.weight(1f)) { dayText = day.plusDays(1).toString() }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Tasks", Modifier.weight(1f), Dest.TASKS.icon) { go(Dest.TASKS) }
                    SecondaryButton("Reminders", Modifier.weight(1f), Dest.REMINDERS.icon) { go(Dest.REMINDERS) }
                }
            }
            if (data == null) {
                item { Text("Loading...", Modifier.padding(16.dp)) }
            } else {
                val p = data.plan
                if (p.overdue.isEmpty() && p.allDay.isEmpty() && p.timed.isEmpty() && p.dueToday.isEmpty()) item {
                    EmptyState(Icons.Outlined.TaskAlt, "A free day", "Events, tasks and reminders for this day show here.")
                } else item { Text(data.plan.summary(), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyLarge) }
                if (data.calendarNote != null) item {
                    Column(Modifier.padding(16.dp)) {
                        Text(data.calendarNote, style = MaterialTheme.typography.bodySmall)
                        if (!Permissions.calendar(ctx)) OutlinedButton(onClick = {
                            requestPerm(Permissions.calendarPermissions()) { ok -> if (!ok) Permissions.appDetails(ctx); bump++ }
                        }) { Text("Allow calendar") }
                    }
                }
                section("Overdue", data.plan.overdue, zone, true)
                section("All day", data.plan.allDay, zone)
                section("Schedule", data.plan.timed, zone)
                section("Due today", data.plan.dueToday, zone)
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(title: String, list: List<PlanItem>, zone: ZoneId, late: Boolean = false) {
    if (list.isEmpty()) return
    item(key = "h-$title") {
        SectionHeader(title)
    }
    items(list, key = { "$title-${it.kind}-${it.id}-${it.startMs}" }) { PlanRow(it, zone, late) }
}

private val HOURS = DateTimeFormatter.ofPattern("HH:mm")
private val DAYS = DateTimeFormatter.ofPattern("d MMM")

@Composable
private fun PlanRow(item: PlanItem, zone: ZoneId, late: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.width(64.dp)) {
            if (item.startMs != null) Text((if (late) DAYS else HOURS).format(Instant.ofEpochMilli(item.startMs).atZone(zone)), style = MaterialTheme.typography.bodyMedium)
            if (item.endMs != null && item.kind == PlanKind.EVENT) Text("to " + HOURS.format(Instant.ofEpochMilli(item.endMs).atZone(zone)), style = MaterialTheme.typography.bodySmall)
        }
        Column(Modifier.weight(1f)) {
            Text(
                item.title, style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (item.done) TextDecoration.LineThrough else null
            )
            val kind = when (item.kind) { PlanKind.EVENT -> "Event"; PlanKind.TASK -> if (late) "Task, overdue" else "Task"; PlanKind.REMINDER -> if (item.done) "Reminder (shown)" else "Reminder" }
            Text(kind, style = MaterialTheme.typography.bodySmall)
            if (item.clashesWith.isNotEmpty()) Text(
                "Overlaps: " + item.clashesWith.joinToString(", "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error
            )
        }
    }
}

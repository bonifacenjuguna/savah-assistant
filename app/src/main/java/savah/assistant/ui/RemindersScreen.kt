package savah.assistant.ui

import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import savah.assistant.data.DueDate
import savah.assistant.data.ReminderEntity
import savah.assistant.reminders.Reminders
import java.time.ZoneId

/** Roadmap Step 2.3: the saved reminders, soonest first. Deleting one also cancels its alarm. */
@Composable
fun RemindersScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var bump by remember { mutableIntStateOf(0) }
    val all by produceState(emptyList<ReminderEntity>(), bump) {
        value = withContext(Dispatchers.IO) { Reminders.dao(ctx).all() }
    }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Reminders", onBack)
        if (all.isEmpty()) EmptyState(Icons.Outlined.NotificationsActive, "No reminders", "Add one with the set_reminder tool, in Developer > Tools or a Run tool flow step.")
        else Group(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            val (shown, waiting) = all.partition { it.done }
            LazyColumn {
                listOf("Upcoming" to waiting, "Already shown" to shown.reversed()).forEach { (head, list) ->
                    if (list.isNotEmpty()) item(key = head) { SectionHeader(head, Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp)) }
                    items(list, key = { it.id }) { r ->
                    ListRow(
                        "#${r.id}  ${r.title}", DueDate.show(r.remindAt, ZoneId.systemDefault()) + if (r.done) " (shown)" else " (waiting)",
                        trailing = {
                            IconButton(onClick = {
                                scope.launch { withContext(Dispatchers.IO) { Reminders.delete(ctx, r.id) }; bump++ }
                            }) { Icon(Icons.Outlined.Delete, contentDescription = "Delete reminder") }
                        }
                    )
                    RowDivider()
                    }
                }
                if (shown.isNotEmpty()) item(key = "clear") {
                    TextButton(onClick = {
                        scope.launch { withContext(Dispatchers.IO) { shown.forEach { Reminders.delete(ctx, it.id) } }; bump++ }
                    }) { Text("Clear shown") }
                }
            }
        }
    }
}

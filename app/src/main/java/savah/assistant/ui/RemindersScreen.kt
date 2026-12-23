package savah.assistant.ui

import savah.assistant.tools.Tools
import savah.assistant.tools.ToolRunner
import savah.assistant.tools.ToolCall
import savah.assistant.tools.ActionLogs
import savah.assistant.data.FriendlyDate
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.outlined.Add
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
import savah.assistant.data.ReminderEntity
import savah.assistant.reminders.Reminders
import java.time.ZoneId

/** Roadmap Step 2.3: the saved reminders, soonest first. New ones go through `set_reminder`, so they show in History. Deleting one also cancels its alarm. */
@Composable
fun RemindersScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val registry = remember { Tools.get(ctx) }
    var bump by remember { mutableIntStateOf(0) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf("") }
    var time by rememberSaveable { mutableStateOf("") }
    var problem by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<ReminderEntity?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val all by produceState(emptyList<ReminderEntity>(), bump) {
        value = withContext(Dispatchers.IO) { Reminders.dao(ctx).all() }
    }
    val (shown, waiting) = all.partition { it.done }

    fun save() {
        val call = ToolCall("set_reminder", mapOf("title" to title, "at" to time))
        scope.launch {
            val report = withContext(Dispatchers.Default) { ToolRunner.run(registry, call, recorder = ActionLogs.get(ctx)) }
            val text = report.text().replace(Regex(" \\(\\d+ ms\\)"), "")
            if (report.ok) { adding = false; title = ""; time = ""; note = text } else problem = text
            bump++
        }
    }

    if (adding) AlertDialog(
        onDismissRequest = { adding = false },
        title = { Text("New reminder") },
        text = {
            Column {
                OutlinedTextField(title, { title = it.take(200); problem = "" }, label = { Text("Remind me to") }, singleLine = true)
                OutlinedTextField(time, { time = it.take(30); problem = "" }, label = { Text("When") }, placeholder = { Text("tomorrow at 5pm") }, singleLine = true)
                Text("For example: in 20 minutes, friday at 9am, 5 january", style = MaterialTheme.typography.bodySmall)
                if (problem.isNotEmpty()) Text(problem, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = { save() }, enabled = title.isNotBlank() && time.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } }
    )

    deleting?.let { r ->
        ConfirmDelete(r.title, { deleting = null }) {
            deleting = null
            scope.launch { withContext(Dispatchers.IO) { Reminders.delete(ctx, r.id) }; note = ""; bump++ }
        }
    }
    if (confirmClear) ConfirmDelete("All ${shown.size} shown reminder(s)", { confirmClear = false }) {
        confirmClear = false
        scope.launch { withContext(Dispatchers.IO) { shown.forEach { Reminders.delete(ctx, it.id) } }; bump++ }
    }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Reminders", onBack)
        PrimaryButton("New reminder", Modifier.fillMaxWidth().padding(horizontal = 16.dp), Icons.Outlined.Add) { problem = ""; note = ""; adding = true }
        if (note.isNotEmpty()) Text(note, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        if (all.isEmpty()) Box(Modifier.weight(1f)) {
            EmptyState(Icons.Outlined.NotificationsActive, "No reminders", "Tap New reminder, or say \"remind me to call mum tomorrow at 5pm\".")
        } else Group(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            LazyColumn {
                listOf("Upcoming" to waiting, "Already shown" to shown.reversed()).forEach { (head, list) ->
                    if (list.isNotEmpty()) item(key = head) { SectionHeader(head, Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp)) }
                    items(list, key = { it.id }) { r ->
                        val at = FriendlyDate.show(r.remindAt, System.currentTimeMillis(), ZoneId.systemDefault())
                        ListRow(
                            r.title, at.replaceFirstChar { it.uppercase() } + ", #${r.id}",
                            trailing = { IconButton(onClick = { deleting = r }) { Icon(Icons.Outlined.Delete, contentDescription = "Delete reminder") } }
                        )
                        RowDivider()
                    }
                }
                if (shown.isNotEmpty()) item(key = "clear") {
                    TextButton(onClick = { confirmClear = true }) { Text("Clear shown") }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

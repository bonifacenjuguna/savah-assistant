package savah.assistant.ui

import savah.assistant.tools.Tools
import savah.assistant.tools.ToolRunner
import savah.assistant.tools.ToolCall
import savah.assistant.tools.ActionLogs
import java.time.ZoneId
import savah.assistant.data.FriendlyDate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import savah.assistant.core.AppLog
import savah.assistant.data.AddResult
import savah.assistant.data.Databases
import savah.assistant.data.TaskEntity
import savah.assistant.data.TaskRules

/**
 * Roadmap Step 2.1: a simple screen to add and list tasks, saved in the database (so they survive closing Savah, a reboot and an update).
 * Open tasks first, finished ones after them. The list scrolls inside its own box; the add box stays where it is.
 * Step 2.2 adds the tools (create_task, update_task) that fill the same table.
 */
@Composable
fun TasksScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val repo = remember { Databases.tasks(ctx) }
    val scope = rememberCoroutineScope()
    var bump by remember { mutableIntStateOf(0) }
    var title by rememberSaveable { mutableStateOf("") }
    var due by rememberSaveable { mutableStateOf("") }
    val registry = remember { Tools.get(ctx) }
    var problem by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<TaskEntity?>(null) }

    // The database is read off the main thread. The list is at most a few thousand short rows.
    val tasks by produceState(emptyList<TaskEntity>(), bump) { value = withContext(Dispatchers.IO) { repo.list() } }

    fun add() {
        val text = title
        val whenText = due.trim()
        scope.launch {
            // With a time it goes through the create_task tool, which reads "tomorrow at 5pm" and records it in History.
            if (whenText.isNotEmpty()) {
                val call = ToolCall("create_task", mapOf("title" to text, "due" to whenText, "allow_duplicate" to true))
                val report = withContext(Dispatchers.Default) { ToolRunner.run(registry, call, recorder = ActionLogs.get(ctx)) }
                if (report.ok) { title = ""; due = ""; problem = null }
                else problem = report.text().replace(Regex(" \\(\\d+ ms\\)"), "")
                bump++
                return@launch
            }
            when (val r = withContext(Dispatchers.IO) { repo.add(text) }) {
                is AddResult.Added -> { title = ""; problem = null; AppLog.i("Tasks", "Added task #${r.task.id}") }
                is AddResult.Invalid -> problem = r.reason
                is AddResult.Failed -> problem = r.reason
            }
            bump++
        }
    }

    fun toggle(t: TaskEntity) {
        scope.launch { withContext(Dispatchers.IO) { repo.setDone(t.id, !t.done) }; bump++ }
    }

    fun remove(t: TaskEntity) {
        scope.launch { withContext(Dispatchers.IO) { repo.delete(t.id) }; bump++ }
    }

    val doneCount = tasks.count { it.done }

    deleting?.let { t -> ConfirmDelete(t.title, { deleting = null }) { deleting = null; remove(t) } }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Delete finished tasks?") },
            text = { Text("This deletes $doneCount finished ${if (doneCount == 1) "task" else "tasks"} from this phone. It cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch { val n = withContext(Dispatchers.IO) { repo.clearDone() }; AppLog.i("Tasks", "Deleted $n finished task(s)"); bump++ }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
        )
    }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Tasks", onBack)
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            OutlinedTextField(
                title, { title = it.take(TaskRules.MAX_TITLE); problem = null }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true,
                label = { Text("New task") }, placeholder = { Text("Call the dentist") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (title.isNotBlank()) add() }),
                isError = problem != null,
                supportingText = problem?.let { { Text(it) } }
            )
            OutlinedTextField(
                due, { due = it.take(30); problem = null }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("When (optional)") }, placeholder = { Text("tomorrow at 5pm") }
            )
            Spacer(Modifier.height(8.dp))
            PrimaryButton("Add task", Modifier.fillMaxWidth(), Icons.Outlined.Add, enabled = title.isNotBlank()) { add() }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (tasks.isEmpty()) "No tasks yet" else "${tasks.size - doneCount} open, $doneCount done",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { confirmClear = true }, enabled = doneCount > 0) { Text("Delete finished") }
            }
        }

        if (tasks.isNotEmpty()) OutlinedTextField(
            query, { query = it.take(100) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), singleLine = true,
            label = { Text("Search tasks") }
        )
        // The list takes the height that is left and scrolls inside its own box.
        if (tasks.isEmpty()) Box(Modifier.weight(1f)) {
            EmptyState(Icons.Outlined.TaskAlt, "Nothing here yet", "Type a task above and tap Add task.")
        } else Group(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            LazyColumn {
                val (done, open) = tasks.filter { it.title.contains(query.trim(), true) }.partition { it.done }
                listOf("To do" to open, "Done" to done).forEach { (head, list) ->
                    if (list.isNotEmpty()) item(key = head) { SectionHeader(head, Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp)) }
                    items(list, key = { it.id }) { t -> TaskRow(t, { toggle(t) }, { deleting = t }); RowDivider() }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun TaskRow(t: TaskEntity, onToggle: () -> Unit, onDelete: () -> Unit) {
    val due = t.dueAt?.let { "Due " + FriendlyDate.show(it, System.currentTimeMillis(), ZoneId.systemDefault()) }
    ListRow(
        t.title, listOfNotNull(if (t.done) "Done" else if (t.dueAt != null && t.dueAt < System.currentTimeMillis()) "Overdue" else null, due).joinToString(", ").ifEmpty { null },
        leading = { Checkbox(checked = t.done, onCheckedChange = { onToggle() }) },
        trailing = { IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, contentDescription = "Delete task") } }
    )
}

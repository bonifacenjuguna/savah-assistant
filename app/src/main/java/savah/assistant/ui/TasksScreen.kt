package savah.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    var problem by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    // The database is read off the main thread. The list is at most a few thousand short rows.
    val tasks by produceState(emptyList<TaskEntity>(), bump) { value = withContext(Dispatchers.IO) { repo.list() } }
    val footer by produceState("", bump) { value = withContext(Dispatchers.IO) { try { Databases.counts(ctx) } catch (e: Exception) { "" } } }

    fun add() {
        val text = title
        scope.launch {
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

        // The list takes the height that is left and scrolls inside its own box.
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
        ) {
            if (tasks.isEmpty()) {
                Text(
                    "Nothing here yet. Type a task above and tap Add task. It is saved on this phone and is still here after you close Savah.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 4.dp)) {
                    items(tasks, key = { it.id }) { t -> TaskRow(t, { toggle(t) }, { remove(t) }) }
                }
            }
        }
        if (footer.isNotBlank()) {
            Text(
                "Database: schema ${savah.assistant.data.SavahDatabase.VERSION}. $footer",
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TaskRow(t: TaskEntity, onToggle: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = t.done, onCheckedChange = { onToggle() })
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(
                t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis,
                textDecoration = if (t.done) TextDecoration.LineThrough else null,
                color = if (t.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
            )
            t.dueAt?.let {
                Text(
                    "Due " + SimpleDateFormat("EEE d MMM, HH:mm", Locale.getDefault()).format(Date(it)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, contentDescription = "Delete task") }
    }
}

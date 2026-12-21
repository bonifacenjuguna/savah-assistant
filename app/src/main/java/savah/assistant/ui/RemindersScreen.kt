package savah.assistant.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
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
        if (all.isEmpty()) Text("No reminders. Add one with the set_reminder tool in Developer > Tools.", Modifier.padding(16.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(all, key = { it.id }) { r ->
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                        Text("#${r.id}  ${r.title}", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            DueDate.show(r.remindAt, ZoneId.systemDefault()) + if (r.done) " (shown)" else " (waiting)",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    IconButton(onClick = {
                        scope.launch { withContext(Dispatchers.IO) { Reminders.delete(ctx, r.id) }; bump++ }
                    }) { Icon(Icons.Outlined.Delete, contentDescription = "Delete reminder") }
                }
            }
        }
    }
}

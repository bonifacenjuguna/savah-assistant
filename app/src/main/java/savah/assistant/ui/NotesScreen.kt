package savah.assistant.ui

import java.time.ZoneId
import savah.assistant.data.FriendlyDate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import savah.assistant.data.NoteAddResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import savah.assistant.data.Databases
import savah.assistant.data.NoteEntity
import savah.assistant.data.NoteSearch

/**
 * Roadmap Step 2.2: the saved notes, newest first, with a search box that uses the same rules as the `search_notes` tool.
 * Tap a note to read all of it. Notes are added with the `create_note` tool (Developer > Tools) for now. The list scrolls inside its own box.
 */
@Composable
fun NotesScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val repo = remember { Databases.notes(ctx) }
    val scope = rememberCoroutineScope()
    var bump by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by remember { mutableStateOf<NoteEntity?>(null) }

    val searching = NoteSearch.words(query).isNotEmpty()
    val all by produceState(emptyList<NoteEntity>(), bump) { value = withContext(Dispatchers.IO) { repo.list() } }
    val shown = if (searching) NoteSearch.search(all, query, 200) else all

    var adding by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    if (adding) AlertDialog(
        onDismissRequest = { adding = false },
        title = { Text("New note") },
        text = {
            Column {
                OutlinedTextField(title, { title = it; problem = null }, label = { Text("Title") }, singleLine = true)
                OutlinedTextField(body, { body = it; problem = null }, label = { Text("Note") }, minLines = 3, maxLines = 8)
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    when (val r = withContext(Dispatchers.IO) { repo.add(title, body) }) {
                        is NoteAddResult.Added -> { adding = false; title = ""; body = ""; bump++ }
                        is NoteAddResult.Invalid -> problem = r.reason
                        is NoteAddResult.Failed -> problem = r.reason
                    }
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } }
    )

    deleting?.let { n ->
        ConfirmDelete(n.title, { deleting = null }) {
            deleting = null
            scope.launch { withContext(Dispatchers.IO) { repo.delete(n.id) }; if (openId == n.id) openId = null; bump++ }
        }
    }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Notes", onBack)
        PrimaryButton("New note", Modifier.fillMaxWidth().padding(horizontal = 16.dp), Icons.Outlined.Add) { adding = true }
        OutlinedTextField(
            query, { query = it.take(100) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), singleLine = true,
            label = { Text("Search notes") }, placeholder = { Text("milk eggs") }
        )
        Text(
            if (all.isEmpty()) "No notes yet" else if (searching) "${shown.size} of ${all.size} notes match" else "${all.size} notes, newest first",
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (shown.isEmpty()) Box(Modifier.weight(1f)) {
            EmptyState(Icons.Outlined.Description, if (all.isEmpty()) "No notes yet" else "No match",
                if (all.isEmpty()) "Tap New note to write your first one." else "No note has all of those words.")
        } else Group(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            LazyColumn {
                items(shown, key = { it.id }) { n ->
                    NoteRow(n, open = openId == n.id, onToggle = { openId = if (openId == n.id) null else n.id }, onDelete = { deleting = n})
                    RowDivider()
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun NoteRow(n: NoteEntity, open: Boolean, onToggle: () -> Unit, onDelete: () -> Unit) {
    val saved = "Saved " + FriendlyDate.show(n.createdAt, System.currentTimeMillis(), ZoneId.systemDefault()) + ", #${n.id}"
    val body = if (open) n.body else n.body.replace(Regex("\\s+"), " ").take(60)
    ListRow(
        n.title, if (open) listOf(body, saved).filter { it.isNotEmpty() }.joinToString("\n") else body.ifEmpty { null },
        onClick = onToggle,
        trailing = { IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, contentDescription = "Delete note") } }
    )
}

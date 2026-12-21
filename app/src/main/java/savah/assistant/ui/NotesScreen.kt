package savah.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

    val searching = NoteSearch.words(query).isNotEmpty()
    val all by produceState(emptyList<NoteEntity>(), bump) { value = withContext(Dispatchers.IO) { repo.list() } }
    val shown = if (searching) NoteSearch.search(all, query, 200) else all

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Notes", onBack)
        OutlinedTextField(
            query, { query = it.take(100) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), singleLine = true,
            label = { Text("Search notes") }, placeholder = { Text("milk eggs") }
        )
        Text(
            if (all.isEmpty()) "No notes yet" else if (searching) "${shown.size} of ${all.size} notes match" else "${all.size} notes, newest first",
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
        ) {
            if (shown.isEmpty()) {
                Text(
                    if (all.isEmpty()) "Nothing here yet. Save a note with the create_note tool: Developer > Tools > Check a call, for example {\"tool\": \"create_note\", \"args\": {\"title\": \"Shopping\", \"body\": \"milk, eggs\"}}, then Run."
                    else "No note has all of those words.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 4.dp)) {
                    items(shown, key = { it.id }) { n ->
                        NoteRow(n, open = openId == n.id, onToggle = { openId = if (openId == n.id) null else n.id }, onDelete = {
                            scope.launch { withContext(Dispatchers.IO) { repo.delete(n.id) }; if (openId == n.id) openId = null; bump++ }
                        })
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun NoteRow(n: NoteEntity, open: Boolean, onToggle: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text("#${n.id}  ${n.title}", style = MaterialTheme.typography.bodyLarge, maxLines = if (open) 5 else 1, overflow = TextOverflow.Ellipsis)
            if (open) {
                if (n.body.isNotEmpty()) Text(n.body, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Saved " + SimpleDateFormat("EEE d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(n.createdAt)),
                    Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (n.body.isNotEmpty()) {
                Text(n.body.replace(Regex("\\s+"), " "), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, contentDescription = "Delete note") }
    }
}

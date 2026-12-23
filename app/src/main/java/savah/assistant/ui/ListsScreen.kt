package savah.assistant.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import savah.assistant.lists.ListBook
import savah.assistant.speech.AndroidWords
import savah.assistant.tools.ActionLogs
import savah.assistant.tools.ToolCall
import savah.assistant.tools.ToolRunner
import savah.assistant.tools.Tools

/** Shopping and other lists. Every change goes through a tool, so it shows in Activity and History. */
@Composable
fun ListsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val registry = remember { Tools.get(ctx) }
    var bump by remember { mutableIntStateOf(0) }
    var current by rememberSaveable { mutableStateOf(ListBook.DEFAULT) }
    var text by rememberSaveable { mutableStateOf("") }
    var newList by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    val all by produceState(emptyList<ListBook.Item>(), bump) {
        value = withContext(Dispatchers.IO) { AndroidWords.get(ctx).lists.items() }
    }
    val names = (listOf(ListBook.DEFAULT, current) + all.map { it.list }).distinct()
    val shown = all.filter { it.list == current }.sortedBy { it.done }

    fun run(tool: String, vararg args: Pair<String, Any?>) {
        scope.launch {
            withContext(Dispatchers.Default) { ToolRunner.run(registry, ToolCall(tool, args.toMap() + ("list" to current)), recorder = ActionLogs.get(ctx)) }
            bump++
        }
    }
    fun addTyped() {
        if (text.isBlank()) return
        run("add_to_list", "items" to text)
        text = ""
    }

    newList?.let { typed ->
        AlertDialog(
            onDismissRequest = { newList = null },
            title = { Text("New list") },
            text = { OutlinedTextField(typed, { newList = it.take(30) }, label = { Text("Name, for example packing") }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = { if (typed.isNotBlank()) current = ListBook.listName(typed); newList = null }) { Text("Open") }
            },
            dismissButton = { TextButton(onClick = { newList = null }) { Text("Cancel") } }
        )
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Empty the $current list?") },
        text = { Text("All ${shown.size} item(s) are removed.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; run("clear_list") }) { Text("Empty it") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
    )

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Lists", onBack)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            names.forEach { n -> FilterChip(selected = n == current, onClick = { current = n }, label = { Text(n) }) }
            AssistChip(onClick = { newList = "" }, label = { Text("New list") })
        }
        OutlinedTextField(
            text, { text = it.take(300) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), singleLine = true,
            label = { Text("Add items") }, placeholder = { Text("milk, eggs and bread") }
        )
        PrimaryButton("Add", Modifier.fillMaxWidth().padding(horizontal = 16.dp), Icons.Outlined.Add, enabled = text.isNotBlank()) { addTyped() }
        Text(
            "${shown.count { !it.done }} to get, ${shown.count { it.done }} done",
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (shown.isEmpty()) Box(Modifier.weight(1f)) {
            EmptyState(Icons.Outlined.Checklist, "Nothing on this list", "Type above, or say \"add milk to my $current list\".")
        } else Group(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            LazyColumn {
                items(shown, key = { it.name.lowercase() }) { item ->
                    ListRow(
                        item.name, if (item.done) "Done" else null,
                        leading = { Checkbox(item.done, { run("tick_item", "item" to item.name, "done" to !item.done) }) },
                        onClick = { run("tick_item", "item" to item.name, "done" to !item.done) },
                        trailing = { IconButton(onClick = { run("remove_list_item", "item" to item.name) }) { Icon(Icons.Outlined.Delete, contentDescription = "Remove ${item.name}") } }
                    )
                    RowDivider()
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ run("clear_list", "done_only" to true) }, Modifier.weight(1f), enabled = shown.any { it.done }) { Text("Clear done") }
            OutlinedButton({ confirmClear = true }, Modifier.weight(1f), enabled = shown.isNotEmpty()) { Text("Empty list") }
        }
    }
}

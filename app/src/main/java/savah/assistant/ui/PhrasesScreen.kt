package savah.assistant.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import savah.assistant.brain.Brains
import savah.assistant.speech.AndroidWords
import savah.assistant.tools.ActionLogs
import savah.assistant.tools.ToolCall
import savah.assistant.tools.ToolRunner
import savah.assistant.tools.Tools
import savah.assistant.tools.Understand
import savah.assistant.understand.PhraseBook

/** The phrases Savah was taught, and a box that shows what a sentence would do without doing it. */
@Composable
fun PhrasesScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val registry = remember { Tools.get(ctx) }
    var bump by remember { mutableIntStateOf(0) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var said by rememberSaveable { mutableStateOf("") }
    var meant by rememberSaveable { mutableStateOf("") }
    var trial by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<String?>(null) }

    val all by produceState(emptyList<PhraseBook.Entry>(), bump) {
        value = withContext(Dispatchers.IO) { AndroidWords.get(ctx).phrases.entries() }
    }
    val understood = remember(trial, all) {
        if (trial.isBlank()) "" else {
            val read = Understand.read(trial, Brains.active(), context = Understand.Context(all))
            read.question ?: read.calls.joinToString("\n") { c -> c.tool.replace('_', ' ') + ": " + c.args.values.joinToString(", ") }
        }
    }

    fun run(call: ToolCall, after: () -> Unit = {}) {
        scope.launch {
            val report = withContext(Dispatchers.Default) { ToolRunner.run(registry, call, recorder = ActionLogs.get(ctx)) }
            status = report.text().replace(Regex(" \\(\\d+ ms\\)"), "")
            if (report.ok) after()
            bump++
        }
    }

    deleting?.let { said0 -> ConfirmDelete(said0, { deleting = null }) { deleting = null; run(ToolCall("forget_phrase", mapOf("phrase" to said0))) } }

    if (adding) AlertDialog(
        onDismissRequest = { adding = false },
        title = { Text("Teach a phrase") },
        text = {
            Column {
                OutlinedTextField(said, { said = it.take(80) }, label = { Text("When I say") }, placeholder = { Text("movie time") }, singleLine = true)
                OutlinedTextField(meant, { meant = it.take(200) }, label = { Text("I mean") }, placeholder = { Text("volume 80") }, singleLine = true)
                if (status.isNotEmpty()) Text(status)
            }
        },
        confirmButton = {
            TextButton(onClick = { run(ToolCall("teach_phrase", mapOf("phrase" to said, "means" to meant))) { adding = false; said = ""; meant = "" } }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } }
    )

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Phrases", onBack)
        PrimaryButton("Teach a phrase", Modifier.fillMaxWidth().padding(horizontal = 16.dp), Icons.Outlined.Add) { status = ""; adding = true }
        OutlinedTextField(
            trial, { trial = it.take(200) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), singleLine = true,
            label = { Text("Try a sentence (nothing runs)") }, placeholder = { Text("got the milk") }
        )
        if (understood.isNotEmpty()) Text(understood, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
        Text(
            "${all.size} taught phrase(s)", Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (all.isEmpty()) Box(Modifier.weight(1f)) {
            EmptyState(Icons.Outlined.Forum, "No phrases yet", "Teach one, or say \"when I say movie time I mean volume 80\".")
        } else Group(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            LazyColumn {
                items(all, key = { it.said }) { p ->
                    ListRow(
                        p.said, p.meant,
                        onClick = { said = p.said; meant = p.meant; status = ""; adding = true },
                        trailing = { IconButton(onClick = { deleting = p.said }) { Icon(Icons.Outlined.Delete, contentDescription = "Forget ${p.said}") } }
                    )
                    RowDivider()
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

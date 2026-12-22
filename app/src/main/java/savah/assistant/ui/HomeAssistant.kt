package savah.assistant.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import savah.assistant.tools.*

/** The assistant on Home: today at a glance, one box for anything, and saved routines. */
@Composable
fun HomeAssistant() {
    val ctx = LocalContext.current
    val registry = remember { Tools.get(ctx) }
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var today by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf(emptyList<ToolCall>()) }
    var routines by remember { mutableStateOf(emptyMap<String, String>()) }
    var changes by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }

    suspend fun call(c: ToolCall, record: Boolean = true): String = withContext(Dispatchers.Default) {
        val report = if (record) ToolRunner.run(registry, c, recorder = ActionLogs.get(ctx)) else ToolRunner.run(registry, c)
        report.text().replace(Regex(" \\(\\d+ ms\\)"), "")
    }

    LaunchedEffect(changes) {
        today = call(ToolCall("daily_briefing", emptyMap()), record = false)
        routines = withContext(Dispatchers.IO) {
            runCatching {
                AndroidDataAccess(ctx.applicationContext).notes.list().filter { it.title.startsWith(ActionCommands.PREFIX) }.sortedBy { it.id }
                    .associate { it.title.removePrefix(ActionCommands.PREFIX).lowercase() to it.body }
            }.getOrDefault(emptyMap())
        }
    }

    fun preview(calls: List<ToolCall>) {
        pending = calls
        answer = "Check this, then tap Do it:\n" + calls.joinToString("\n") { c -> c.tool.replace('_', ' ') + ": " + c.args.values.joinToString(", ") }
    }

    fun execute(calls: List<ToolCall>) {
        if (busy) return
        busy = true
        pending = emptyList()
        answer = "Working..."
        scope.launch {
            try {
                answer = calls.map { call(it) }.joinToString("\n")
                changes++
            } finally {
                busy = false
            }
        }
    }

    fun submit(input: String) {
        if (input.isBlank()) return
        pending = emptyList()
        val plan = ActionCommands.plan(input, routines = routines)
        if (plan != null) preview(plan) else execute(listOf(ToolCall("quick_command", mapOf("text" to input.trim()))))
    }

    SectionHeader("Assistant")
    Group {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            if (today.isNotEmpty()) Text(today, style = MaterialTheme.typography.bodyMedium, maxLines = 6)
            OutlinedTextField(
                text, { text = it.take(200); pending = emptyList() }, Modifier.fillMaxWidth().padding(top = 8.dp),
                label = { Text("Ask or tell me something") }, maxLines = 3
            )
            PrimaryButton("Go", Modifier.fillMaxWidth().padding(top = 8.dp)) { submit(text) }
            if (pending.isNotEmpty()) PrimaryButton("Do it", Modifier.fillMaxWidth().padding(top = 8.dp)) { execute(pending) }
            if (answer.isNotEmpty()) Text(answer, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
            listOf("what next", "overdue", "my week", "battery").forEach { s -> TextButton(onClick = { submit(s) }) { Text(s.replaceFirstChar { it.uppercase() }) } }
            routines.forEach { (name, body) ->
                TextButton(onClick = { ActionCommands.steps(body)?.let { preview(it) } }) { Text("Routine: $name") }
            }
        }
    }
}

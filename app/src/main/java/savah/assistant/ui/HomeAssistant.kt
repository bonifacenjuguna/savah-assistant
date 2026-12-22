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
fun HomeAssistant(go: (Dest) -> Unit) {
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
    var asked by remember { mutableStateOf("") }
    var live by remember { mutableStateOf(emptyList<ToolCall>()) }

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
        live = emptyList()
        pending = calls
        answer = "Check this, then tap Do it:\n" + calls.joinToString("\n") { c -> c.tool.replace('_', ' ') + ": " + c.args.values.joinToString(", ") }
    }

    fun execute(calls: List<ToolCall>) {
        if (busy) return
        busy = true
        pending = emptyList()
        live = emptyList()
        answer = "Working..."
        scope.launch {
            try {
                answer = calls.map { call(it) }.joinToString("\n")
                if (calls.all { it.tool in LIVE_TOOLS }) live = calls
                changes++
            } finally {
                busy = false
            }
        }
    }

    fun submit(input: String) {
        if (input.isBlank()) return
        pending = emptyList()
        live = emptyList()
        val brain = savah.assistant.brain.Brains.active()
        val chained = brain.think(input).steps.size > 1
        val plan = ActionCommands.plan(input, routines = routines)?.takeUnless { it.size < 2 && chained }
        if (plan != null) { asked = ""; preview(plan); return }
        // A reply such as "at 5pm" completes the question asked just before.
        var thought = brain.think(input)
        if (thought.question != null && asked.isNotEmpty()) brain.think("$asked $input").let { if (it.question == null) thought = it }
        thought.question?.let { asked = input; answer = it; return }
        asked = ""
        val calls = thought.steps.map { ToolCall(it.tool, it.args) }
        if (calls.all { c -> registry.get(c.tool)?.spec?.risk == RiskLevel.LOW }) execute(calls) else preview(calls)
    }

    // Speaking only fills the box. Nothing runs until Go is tapped and, for changes, Do it.
    val speech = remember { savah.assistant.speech.AndroidSpeech.get(ctx) }
    val listening by speech.live.collectAsState()
    var last by remember { mutableStateOf<Spoken?>(null) }
    fun speak() {
        pending = emptyList(); live = emptyList(); answer = ""
        scope.launch {
            val spoken = listenOnce(ctx)
            last = spoken.takeIf { it.ok }
            if (spoken.ok) { text = spoken.text.take(200); answer = "Check the words, then tap Go." } else answer = spoken.text
        }
    }

    LiveRefresh(live, 3000) {
        if (live.isNotEmpty() && !busy) {
            val calls = live
            val fresh = calls.map { call(it, record = false) }.joinToString("\n")
            if (live === calls) answer = fresh
        }
    }
    LiveRefresh(Unit, 30_000) { today = call(ToolCall("daily_briefing", emptyMap()), record = false) }

    SectionHeader("Assistant")
    Group {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            if (today.isNotEmpty()) Text(today, style = MaterialTheme.typography.bodyMedium, maxLines = 6)
            OutlinedTextField(
                text, { text = it.take(200); last = null; pending = emptyList(); live = emptyList(); answer = "" }, Modifier.fillMaxWidth().padding(top = 8.dp),
                label = { Text("Ask or tell me something") }, maxLines = 3
            )
            last?.let { s -> HeardFixes(text, s) { text = it.take(200); pending = emptyList(); answer = "Check the words, then tap Go." } }
            if (!listening.active && pending.isEmpty() && last == null) Predictions(text) { text = it }
            if (listening.active) {
                VoicePanel(speech) { text = it; last = null }
            } else SecondaryButton("Speak", Modifier.fillMaxWidth().padding(top = 8.dp)) {
                scope.launch {
                    val state = withContext(Dispatchers.IO) { speech.status() }
                    if (state.model == null || !state.microphone) go(Dest.VOICE) else speak()
                }
            }
            PrimaryButton("Go", Modifier.fillMaxWidth().padding(top = 8.dp)) {
                val sent = text
                val heard = last?.text
                scope.launch(Dispatchers.IO) { savah.assistant.speech.AndroidWords.get(ctx).learning.sent(sent, heard, java.time.LocalTime.now().hour) }
                submit(sent)
            }
            if (pending.isNotEmpty()) PrimaryButton("Do it", Modifier.fillMaxWidth().padding(top = 8.dp)) { execute(pending) }
            if (answer.isNotEmpty()) Text(answer, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
            listOf("what next", "overdue", "my week", "battery").forEach { s -> TextButton(onClick = { submit(s) }) { Text(s.replaceFirstChar { it.uppercase() }) } }
            routines.forEach { (name, body) ->
                TextButton(onClick = { ActionCommands.steps(body)?.let { preview(it) } }) { Text("Routine: $name") }
            }
        }
    }
}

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
    var taught by remember { mutableStateOf(emptyList<savah.assistant.understand.PhraseBook.Entry>()) }
    var done by remember { mutableStateOf(emptyList<ToolCall>()) }
    var listed by remember { mutableStateOf(emptyList<savah.assistant.lists.ListBook.Item>()) }
    var missed by remember { mutableStateOf("") }
    var offer by remember { mutableStateOf<ToolCall?>(null) }
    var live by remember { mutableStateOf(emptyList<ToolCall>()) }

    suspend fun call(c: ToolCall, record: Boolean = true): String = withContext(Dispatchers.Default) {
        val report = if (record) ToolRunner.run(registry, c, recorder = ActionLogs.get(ctx)) else ToolRunner.run(registry, c)
        report.text().replace(Regex(" \\(\\d+ ms\\)"), "")
    }

    LaunchedEffect(changes) {
        today = call(ToolCall("daily_briefing", emptyMap()), record = false)
        taught = withContext(Dispatchers.IO) { runCatching { savah.assistant.speech.AndroidWords.get(ctx).phrases.entries() }.getOrDefault(emptyList()) }
        listed = withContext(Dispatchers.IO) { runCatching { savah.assistant.speech.AndroidWords.get(ctx).lists.items() }.getOrDefault(emptyList()) }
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
                if (calls.none { it.tool.endsWith("_phrase") }) done = calls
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
        offer = null
        val read = Understand.read(input, savah.assistant.brain.Brains.active(), routines, asked, context = Understand.Context(taught, done, listed))
        asked = read.asked
        if (read.unknown) missed = input
        else if (read.calls.isNotEmpty() && read.calls.none { it.tool.endsWith("_phrase") }) {
            if (missed.isNotEmpty() && missed != input) offer = ToolCall("teach_phrase", mapOf("phrase" to missed, "means" to input))
            missed = ""
        }
        read.question?.let { answer = it; return }
        val calls = read.calls
        if (!read.command && !read.repaired && calls.all { c -> registry.get(c.tool)?.spec?.risk == RiskLevel.LOW }) execute(calls) else preview(calls)
    }

    // Speaking only fills the box. Nothing runs until Go is tapped and, for changes, Do it.
    val speech = remember { savah.assistant.speech.AndroidSpeech.get(ctx) }
    val listening by speech.live.collectAsState()
    var last by remember { mutableStateOf<Spoken?>(null) }
    // What was heard, kept while the person edits the box, so Go can learn from the edit.
    var original by remember { mutableStateOf<Spoken?>(null) }
    fun speak() {
        pending = emptyList(); live = emptyList(); answer = ""
        scope.launch {
            val spoken = listenOnce(ctx)
            last = spoken.takeIf { it.ok }
            if (spoken.ok) original = spoken
            if (spoken.ok) { text = spoken.text.take(200); answer = "Check the words, then tap Go." } else if (spoken.text != "Cancelled.") answer = spoken.text else answer = ""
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
                text, { text = it.take(200); last = null; if (it.isBlank()) original = null; pending = emptyList(); live = emptyList(); answer = "" }, Modifier.fillMaxWidth().padding(top = 8.dp),
                label = { Text("Ask or tell me something") }, maxLines = 3
            )
            last?.let { s -> HeardFixes(text, s) { text = it.take(200); pending = emptyList(); answer = "Check the words, then tap Go." } }
            if (!listening.active && pending.isEmpty() && last == null) Predictions(text) { text = it; original = null }
            if (listening.active) {
                VoicePanel(speech) { text = it; last = null; original = null }
            } else SecondaryButton("Speak", Modifier.fillMaxWidth().padding(top = 8.dp)) {
                scope.launch {
                    val state = withContext(Dispatchers.IO) { speech.status() }
                    if (state.model == null || !state.microphone) go(Dest.VOICE) else speak()
                }
            }
            PrimaryButton("Go", Modifier.fillMaxWidth().padding(top = 8.dp)) {
                val sent = text
                // Going back to the unfixed words is an undo, not a lesson.
                val heard = original?.takeIf { sent != it.raw }?.text
                original = null
                scope.launch(Dispatchers.IO) { savah.assistant.speech.AndroidWords.get(ctx).learning.sent(sent, heard, java.time.LocalTime.now().hour) }
                submit(sent)
            }
            if (pending.isNotEmpty()) PrimaryButton("Do it", Modifier.fillMaxWidth().padding(top = 8.dp)) { execute(pending) }
            if (answer.isNotEmpty()) Text(answer, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
            offer?.let { c -> TextButton(onClick = { offer = null; execute(listOf(c)) }) { Text("Remember: \"${c.args["phrase"]}\" means this") } }
            listOf("what next", "overdue", "my week", "battery").forEach { s -> TextButton(onClick = { submit(s) }) { Text(s.replaceFirstChar { it.uppercase() }) } }
            routines.forEach { (name, body) ->
                TextButton(onClick = { ActionCommands.steps(body)?.let { preview(it) } }) { Text("Routine: $name") }
            }
        }
    }
}

package savah.assistant.ui

import android.Manifest
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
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
import savah.assistant.permissions.Permissions
import savah.assistant.speech.AndroidSpeech
import savah.assistant.speech.AndroidWords
import savah.assistant.speech.Corrector
import savah.assistant.speech.WordAccuracy
import savah.assistant.speech.WordBook
import savah.assistant.speech.SpeechModel
import savah.assistant.speech.SpeechStatus
import savah.assistant.tools.ActionLogs
import savah.assistant.tools.RunReport
import savah.assistant.tools.ToolCall
import savah.assistant.tools.ToolResult
import savah.assistant.tools.ToolRunner
import savah.assistant.tools.Tools

class Spoken(
    val ok: Boolean, val text: String, val lagMs: Long? = null, val confidence: Int? = null, val raw: String = text,
    val fixes: List<Pair<String, String>> = emptyList(), val suggestions: List<Pair<String, String>> = emptyList(), val unsure: List<String> = emptyList()
)

private fun pairs(value: Any?) = (value as? List<*>).orEmpty().mapNotNull { p -> (p as? Pair<*, *>)?.let { it.first.toString() to it.second.toString() } }

internal suspend fun runTool(ctx: Context, name: String, args: Map<String, Any?>): RunReport = withContext(Dispatchers.Default) {
    ToolRunner.run(Tools.get(ctx), ToolCall(name, args), recorder = ActionLogs.get(ctx))
}

/** One spoken sentence through the `listen` tool, so it shows in the history like any other action. */
suspend fun listenOnce(ctx: Context, tidy: Boolean = true): Spoken {
    val manual = withContext(Dispatchers.IO) { AndroidWords.get(ctx).learning.options().manual }
    val report = runTool(ctx, "listen", mapOf("tidy" to tidy, "manual" to manual))
    return when (val result = (report as? RunReport.Done)?.result) {
        is ToolResult.Success -> Spoken(true, result.message, result.data["lag_ms"] as? Long, result.data["confidence"] as? Int,
            result.data["raw"] as? String ?: result.message, pairs(result.data["fixes"]), pairs(result.data["suggestions"]),
            (result.data["unsure"] as? List<*>).orEmpty().map { it.toString() })
        is ToolResult.Failure -> Spoken(false, result.reason)
        null -> Spoken(false, report.text())
    }
}

/** An import goes on even when the page is left. */
private object ModelImport {
    val status = mutableStateOf("")
    val busy = mutableStateOf(false)

    fun start(speech: AndroidSpeech, uri: Uri) {
        if (busy.value) return
        busy.value = true
        status.value = "Unpacking..."
        ToolRuns.scope.launch {
            var shown = 0L
            try {
                val result = speech.install(uri) { bytes ->
                    if (bytes - shown > 4_000_000) { shown = bytes; status.value = "Unpacking... ${bytes / 1_000_000} MB" }
                }
                status.value = when (result) {
                    is SpeechModel.Install.Ok -> "Model ready: ${result.name}"
                    is SpeechModel.Install.Bad -> result.reason
                }
            } finally {
                busy.value = false
            }
        }
    }
}

private val SENTENCES = listOf(
    "open chrome", "set a timer for ten minutes", "remind me at five pm to call mom",
    "split twelve hundred between four", "turn the torch on", "add task buy milk and eggs"
)

/** Step 5.2: the speech model, a place to try the microphone, and the accuracy test. */
@Composable
fun VoiceScreen(requestPerm: (Array<String>, (Boolean) -> Unit) -> Unit, onDictionary: () -> Unit, onLearning: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val speech = remember { AndroidSpeech.get(ctx) }
    val listening by speech.live.collectAsState()
    val scope = rememberCoroutineScope()
    var bump by remember { mutableIntStateOf(0) }
    var heard by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var sentence by rememberSaveable { mutableIntStateOf(0) }
    var condition by rememberSaveable { mutableStateOf("quiet") }
    var score by rememberSaveable { mutableStateOf("") }
    var report by remember { mutableStateOf("") }
    var last by remember { mutableStateOf<Spoken?>(null) }
    var lessons by remember { mutableStateOf(emptyList<WordBook.Entry>()) }
    var own by rememberSaveable { mutableStateOf("") }
    val words = remember { AndroidWords.get(ctx) }
    var confirmRemove by remember { mutableStateOf(false) }
    val tick = rememberTick(1000)
    // Reads a file, so off the main thread.
    val state by produceState(SpeechStatus(null, false, false), tick, bump, ModelImport.busy.value) { value = withContext(Dispatchers.IO) { speech.status() } }
    val ready = state.model != null && state.microphone && !ModelImport.busy.value

    val pickModel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) ModelImport.start(speech, uri) }

    LaunchedEffect(bump) { report = (runTool(ctx, "speech_report", emptyMap()) as? RunReport.Done)?.let { (it.result as? ToolResult.Success)?.message }.orEmpty() }

    fun tryIt() {
        scope.launch {
            note = ""
            val spoken = listenOnce(ctx)
            // A tapped suggestion cancels the recording; keep it.
            if (spoken.text != "Cancelled.") heard = if (spoken.ok) spoken.text else ""
            last = spoken.takeIf { it.ok }
            note = if (!spoken.ok) spoken.text else listOfNotNull(speech.hint, spoken.confidence?.let { "$it% sure" }, spoken.lagMs?.let { "$it ms after you stopped" }).joinToString(", ")
        }
    }

    fun test() {
        scope.launch {
            score = ""
            lessons = emptyList()
            val expected = own.ifBlank { SENTENCES[sentence] }
            val spoken = listenOnce(ctx, tidy = false)
            if (!spoken.ok) { score = spoken.text; return@launch }
            val args = mutableMapOf<String, Any?>("expected" to expected, "heard" to spoken.text, "condition" to condition)
            state.model?.let { args["model"] = it.take(80) }
            spoken.lagMs?.let { args["lag_ms"] = it.coerceIn(0L, 60_000L) }
            val result = (runTool(ctx, "speech_accuracy", args) as? RunReport.Done)?.result
            score = "Heard: ${spoken.text}\n" + ((result as? ToolResult.Success)?.message ?: (result as? ToolResult.Failure)?.reason.orEmpty())
            val fixed = withContext(Dispatchers.IO) { words.correct(spoken.text).text }
            score += "\nWith your dictionary: ${WordAccuracy.score(expected, fixed).percent}%"
            lessons = withContext(Dispatchers.IO) { Corrector.teach(expected, spoken.text) }
            bump++
        }
    }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Voice", onBack)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            SectionHeader("Ready?")
            Group {
                ListRow("Microphone", if (state.microphone) "Allowed" else "Tap to allow", Icons.Outlined.Mic, onClick = if (state.microphone) null else ({
                    requestPerm(arrayOf(Manifest.permission.RECORD_AUDIO)) { ok -> if (!ok) Permissions.appDetails(ctx); bump++ }
                }))
                RowDivider()
                ListRow("Speech model", state.model ?: "None yet. Download a small Vosk model zip, then import it.", Icons.Outlined.Memory)
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    PrimaryButton(if (state.model == null) "Import model zip" else "Replace model", Modifier.fillMaxWidth(), Icons.Outlined.FileOpen, enabled = !ModelImport.busy.value && !listening.active) {
                        pickModel.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                    }
                    if (state.model != null) SecondaryButton("Remove model", Modifier.fillMaxWidth().padding(top = 8.dp), enabled = !listening.active) { confirmRemove = true }
                    if (ModelImport.status.value.isNotEmpty()) Text(ModelImport.status.value, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
                    if (state.model == null) Text("On any browser: alphacephei.com/vosk/models, file vosk-model-small-en-us-0.15.zip (about 40 MB). Do not unzip it.",
                        Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (listening.active) {
                SectionHeader("Listening")
                Group { Column(Modifier.padding(horizontal = 16.dp)) { VoicePanel(speech) { heard = it; last = null } } }
            }

            SectionHeader("Try it")
            Group {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    PrimaryButton("Speak", Modifier.fillMaxWidth(), Icons.Outlined.Mic, enabled = ready && !listening.active) { tryIt() }
                    if (heard.isNotEmpty()) {
                        Text(heard, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleLarge)
                        last?.let { s -> HeardFixes(heard, s) { heard = it } }
                        val plan = remember(heard) { Brains.active().think(heard) }
                        Text(plan.question ?: ("Would do: " + plan.steps.joinToString(", then ") { p -> p.tool.replace('_', ' ') + " " + p.args.values.joinToString(" ") }),
                            Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (note.isNotEmpty()) Text(note, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
                }
            }

            SectionHeader("Make it understand you")
            Group {
                ListRow("Dictionary", "Your words, names and slang", Icons.Outlined.MenuBook, onClick = onDictionary)
                RowDivider()
                ListRow("Learning and recording", "Send button, pause length, what was learned", Icons.Outlined.Insights, onClick = onLearning)
            }

            SectionHeader("Accuracy test")
            Group {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Say: \"${own.ifBlank { SENTENCES[sentence] }}\"", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(own, { own = it.take(120); score = ""; lessons = emptyList() }, Modifier.fillMaxWidth(), label = { Text("Or your own sentence") })
                    Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("quiet", "noisy").forEach { c ->
                            FilterChip(selected = condition == c, onClick = { condition = c }, label = { Text(c.replaceFirstChar { it.uppercase() } + " room") })
                        }
                    }
                    PrimaryButton("Record test", Modifier.fillMaxWidth(), enabled = ready && !listening.active) { test() }
                    SecondaryButton("Next sentence", Modifier.fillMaxWidth().padding(top = 8.dp)) { sentence = (sentence + 1) % SENTENCES.size; score = "" }
                    if (score.isNotEmpty()) Text(score, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
                    lessons.forEach { e ->
                        TextButton(onClick = {
                            scope.launch {
                                runTool(ctx, "dictionary_add", mapOf("heard" to e.heard, "meant" to e.meant))
                                lessons = lessons - e
                            }
                        }) { Text("Teach: \"${e.heard}\" means \"${e.meant}\"") }
                    }
                    if (report.isNotEmpty()) Text(report, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { Text("Remove the speech model?") },
        text = { Text("Voice stops working until you import a model again.") },
        confirmButton = { TextButton(onClick = { confirmRemove = false; if (speech.removeModel()) ModelImport.status.value = "Model removed."; bump++ }) { Text("Remove") } },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } }
    )
}

package savah.assistant.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import savah.assistant.speech.AndroidWords
import savah.assistant.speech.LearnStore
import savah.assistant.speech.VoiceOptions

/** Step 5.2c: how voice behaves, what has been learned, and taking it with you. */
@Composable
fun LearningScreen(onBack: () -> Unit) {
    val ask = rememberConfirm()
    val ctx = LocalContext.current
    val store = remember { AndroidWords.get(ctx).learning }
    val scope = rememberCoroutineScope()
    var bump by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val state by produceState(LearnStore.State(), bump) { value = withContext(Dispatchers.IO) { store.state() } }
    val summary by produceState("", bump) { value = withContext(Dispatchers.IO) { store.summary() } }

    fun io(work: () -> String) = scope.launch {
        message = withContext(Dispatchers.IO) { runCatching(work).getOrElse { "That did not work." } }
        bump++
    }
    fun change(o: VoiceOptions) { io { store.setOptions(o); "" } }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) io { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(store.export().toByteArray()) }; "Exported." }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) io {
            val text = ctx.contentResolver.openInputStream(uri)!!.use { input ->
                val buffer = ByteArray(2_000_000)
                var size = 0
                while (size < buffer.size) { val n = input.read(buffer, size, buffer.size - size); if (n < 0) break; size += n }
                String(buffer, 0, size)
            }
            "Added ${store.merge(text)} new things."
        }
    }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Learning", onBack)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            val o = state.options
            var pause by remember(o.pauseMs) { mutableFloatStateOf(o.pauseMs.toFloat()) }
            SectionHeader("Recording")
            Group {
                SwitchRow("I tap Send", "A pause does not end the recording (up to 90 seconds)", o.manual) { change(o.copy(manual = it)) }
                SwitchRow("Show words while I speak", null, o.showWords) { change(o.copy(showWords = it)) }
                SliderRow("Pause that ends it", pause, 800f..4000f, "${pause.toInt() / 100 / 10.0} s", onFinished = { change(o.copy(pauseMs = pause.toInt())) }) { pause = it }
            }
            SectionHeader("Accuracy")
            Group {
                SwitchRow("Boost a quiet voice", null, o.boost) { change(o.copy(boost = it)) }
                SwitchRow("Weigh other guesses", "Picks the one that makes sense. Hides the unsure marks.", o.secondGuess) { change(o.copy(secondGuess = it)) }
                SwitchRow("Learn from what I send", "Stays on this phone", o.learn) { change(o.copy(learn = it)) }
            }
            SectionHeader("Learned")
            Group {
                ListRow("Progress", summary, Icons.Outlined.Insights)
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    state.changes.forEach { c ->
                        ListRow("${c.heard} means ${c.meant}", "seen ${c.count} time(s)" + if (c.count >= LearnStore.READY) ", in use" else "", trailing = {
                            IconButton(onClick = { ask("Forget this?", "\"${c.heard}\" is removed from what Savah learned.", "Forget") { io { store.forget(c.heard); "Forgotten." } } }) { Icon(Icons.Outlined.Delete, "Forget") }
                        })
                    }
                    state.phrases.take(50).forEach { p ->
                        ListRow(p.text, "said ${p.count} time(s)", trailing = {
                            IconButton(onClick = { ask("Forget this?", "\"${p.text}\" is removed from what Savah learned.", "Forget") { io { store.forget(p.text); "Forgotten." } } }) { Icon(Icons.Outlined.Delete, "Forget") }
                        })
                    }
                }
            }
            SectionHeader("Take it with you")
            Group {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    PrimaryButton("Export learning", Modifier.fillMaxWidth()) { export.launch("savah-learning.txt") }
                    SecondaryButton("Import", Modifier.fillMaxWidth().padding(top = 8.dp)) { load.launch(arrayOf("*/*")) }
                    SecondaryButton("Forget everything", Modifier.fillMaxWidth().padding(top = 8.dp)) { confirm = true }
                    if (message.isNotEmpty()) Text(message, Modifier.padding(top = 8.dp))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Forget everything learned?") },
        text = { Text("Your dictionary and settings stay.") },
        confirmButton = { TextButton(onClick = { confirm = false; io { store.clear(); "Forgotten." } }) { Text("Forget") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
    )
}

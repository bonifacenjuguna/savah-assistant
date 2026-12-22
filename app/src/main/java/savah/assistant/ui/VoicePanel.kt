package savah.assistant.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.speech.AndroidSpeech
import savah.assistant.speech.AndroidWords

/** Suggested sentences for [prefix], from what you have said before. */
@Composable
fun Predictions(prefix: String, onPick: (String) -> Unit) {
    val ctx = LocalContext.current
    val store = remember { AndroidWords.get(ctx).learning }
    val found by produceState(emptyList<String>(), prefix) {
        value = withContext(Dispatchers.IO) { store.predict(prefix, java.time.LocalTime.now().hour) }
    }
    found.forEach { s -> SuggestionChip(onClick = { onPick(s) }, label = { Text(s) }) }
}

/** The recording panel: level, live words, a finished sentence to tap, and Pause, Send and Cancel. */
@Composable
fun VoicePanel(speech: AndroidSpeech, onPick: (String) -> Unit) {
    val now by speech.live.collectAsState()
    if (!now.active) return
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(
            if (now.paused) "Paused" else if (now.manual) "Recording. Tap Send when done." else "Listening. A pause ends it.",
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary
        )
        LinearProgressIndicator(progress = { now.level }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).height(10.dp))
        if (now.showWords) {
            Text(now.partial.ifEmpty { "Speak now" }, style = MaterialTheme.typography.titleLarge)
            if (now.partial.isNotEmpty()) Predictions(now.partial) { picked -> speech.cancel(); onPick(picked) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton(if (now.paused) "Resume" else "Pause", Modifier.weight(1f)) { speech.togglePause() }
            PrimaryButton("Send", Modifier.weight(1f), Icons.Outlined.Send) { speech.stop() }
        }
        TextButton(onClick = { speech.cancel() }, modifier = Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally)) { Text("Cancel") }
    }
}

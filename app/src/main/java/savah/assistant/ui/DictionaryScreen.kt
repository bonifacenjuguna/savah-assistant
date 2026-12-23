package savah.assistant.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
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
import savah.assistant.speech.WordBook
import savah.assistant.tools.RunReport
import savah.assistant.tools.ToolResult

private suspend fun say(ctx: android.content.Context, tool: String, args: Map<String, Any?>): String {
    val report = runTool(ctx, tool, args)
    return when (val r = (report as? RunReport.Done)?.result) {
        is ToolResult.Success -> r.message
        is ToolResult.Failure -> r.reason
        null -> report.text()
    }
}

/** "When I hear X, I mean Y". [onSaved] gets the meant words after the entry is really saved. */
@Composable
private fun TeachDialog(heard: String, onDismiss: () -> Unit, onSaved: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var meant by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("When I hear \"$heard\"") },
        text = {
            Column {
                OutlinedTextField(meant, { meant = it.take(100) }, label = { Text("I mean") })
                if (problem.isNotEmpty()) Text(problem, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    val message = say(ctx, "dictionary_add", mapOf("heard" to heard, "meant" to meant))
                    if (message.startsWith("Saved")) onSaved(meant.trim()) else problem = message
                }
            }) { Text("Remember") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** What was fixed (with undo), "did you mean", and the words themselves: tap one to teach Savah. */
@Composable
fun HeardFixes(text: String, spoken: Spoken, onText: (String) -> Unit) {
    var teach by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth()) {
        if (spoken.fixes.isNotEmpty() && text != spoken.raw) {
            Text("Fixed: " + spoken.fixes.joinToString { "${it.first} to ${it.second}" }, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { onText(spoken.raw) }) { Text("Undo fixes") }
        }
        spoken.suggestions.filter { it.first in text }.forEach { (from, to) ->
            TextButton(onClick = { onText(text.replaceFirst(from, to)) }) { Text("Did you mean \"$to\" for \"$from\"?") }
        }
        if (text.isNotBlank()) {
            Text("Wrong word? Tap it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                text.split(' ').filter { it.isNotEmpty() }.forEach { word ->
                    AssistChip(onClick = { teach = word }, label = { Text(if (word in spoken.unsure) "$word ?" else word) })
                }
            }
        }
    }
    teach?.let { word -> TeachDialog(word, { teach = null }) { meant -> teach = null; onText(text.replaceFirst(word, meant)) } }
}

/** Step 5.2b: your dictionary, a word checker and extra word lists. */
@Composable
fun DictionaryScreen(onBack: () -> Unit) {
    val ask = rememberConfirm()
    val ctx = LocalContext.current
    val words = remember { AndroidWords.get(ctx) }
    val scope = rememberCoroutineScope()
    var bump by remember { mutableIntStateOf(0) }
    var heard by remember { mutableStateOf("") }
    var meant by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var check by remember { mutableStateOf("") }
    var checked by remember { mutableStateOf("") }
    val entries by produceState(emptyList<WordBook.Entry>(), bump) { value = withContext(Dispatchers.IO) { words.book.entries() } }
    val count by produceState(0, bump) { value = withContext(Dispatchers.IO) { words.lexicon.size } }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            message = "Reading..."
            message = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openInputStream(uri)!!.use { "Added ${words.importWords(it)} new words." } }
                    .getOrElse { "That file could not be read." }
            }
            bump++
        }
    }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Dictionary", onBack)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            SectionHeader("Add a word or phrase")
            Group {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    OutlinedTextField(heard, { heard = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("When Savah hears") })
                    OutlinedTextField(meant, { meant = it.take(100) }, Modifier.fillMaxWidth(), label = { Text("I mean") })
                    PrimaryButton("Remember", Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        scope.launch {
                            message = say(ctx, "dictionary_add", mapOf("heard" to heard, "meant" to meant))
                            if (message.startsWith("Saved")) { heard = ""; meant = ""; bump++ }
                        }
                    }
                    if (message.isNotEmpty()) Text(message, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }

            SectionHeader("Yours (${entries.size})")
            if (entries.isEmpty()) EmptyState(Icons.Outlined.MenuBook, "Nothing taught yet", "Add names, slang or words that come out wrong.")
            else Group {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    entries.forEach { e ->
                        ListRow(e.meant, "heard: ${e.heard}", trailing = {
                            IconButton(onClick = { ask("Remove this word?", "\"${e.heard}\" is no longer corrected to \"${e.meant}\".", "Remove") { scope.launch { message = say(ctx, "dictionary_remove", mapOf("heard" to e.heard)); bump++ } } }) {
                                Icon(Icons.Outlined.Delete, "Remove ${e.heard}")
                            }
                        }, onClick = { heard = e.heard; meant = e.meant })
                        RowDivider()
                    }
                }
            }

            SectionHeader("Check a word")
            Group {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    OutlinedTextField(check, { check = it.take(30) }, Modifier.fillMaxWidth(), label = { Text("Word") }, singleLine = true)
                    SecondaryButton("Check", Modifier.fillMaxWidth().padding(top = 8.dp), enabled = check.isNotBlank()) {
                        scope.launch { checked = say(ctx, "spell_check", mapOf("word" to check)) }
                    }
                    if (checked.isNotEmpty()) Text(checked, Modifier.padding(top = 8.dp))
                }
            }

            SectionHeader("Word lists")
            Group {
                ListRow("Words known", if (count == 0) "Loading..." else "$count (English, a Swahili and Sheng starter, and your imports)", Icons.Outlined.MenuBook)
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    SecondaryButton("Import a word list", Modifier.fillMaxWidth(), Icons.Outlined.FileOpen) { pick.launch(arrayOf("*/*")) }
                    Text("A .txt (one word per line), .dic or .oxt. Full Swahili: extensions.libreoffice.org/extensions/swahili-dictionary",
                        Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

package savah.assistant.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import savah.assistant.debug.Scenario
import savah.assistant.script.ApiEntry
import savah.assistant.script.FlowScript
import savah.assistant.script.GeneratedScript
import savah.assistant.script.ScriptApi
import savah.assistant.script.ScriptExample
import savah.assistant.script.ScriptExamples
import savah.assistant.script.ScriptItem
import savah.assistant.script.ScriptLanguage
import savah.assistant.script.ScriptLimits
import savah.assistant.script.ScriptPermission
import savah.assistant.script.ScriptRepo
import savah.assistant.script.ScriptScan
import savah.assistant.script.ScriptShare
import java.io.ByteArrayOutputStream

// ------------------------------------------------------------------------------------------------------ shared pieces

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AvSheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 28.dp), content = content)
    }
}

/** Small tags for the permissions a piece of code needs. */
@Composable
internal fun NeedChips(needs: Set<ScriptPermission>) {
    val cs = MaterialTheme.colorScheme
    val mode = themeMode()
    if (needs.isEmpty()) {
        Text("Needs no permissions", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        return
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (p in needs) StatusChip(p.label, if (p.risk >= 2) Semantic.warn(mode) else cs.primary)
    }
}

internal fun readScriptFile(ctx: android.content.Context, uri: Uri): String? = runCatching {
    ctx.contentResolver.openInputStream(uri)?.use { input ->
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(chunk)
            if (n < 0) break
            total += n
            if (total > ScriptShare.MAX_FILE) return@use null
            out.write(chunk, 0, n)
        }
        String(out.toByteArray(), Charsets.UTF_8)
    }
}.getOrNull()

private fun writeText(ctx: android.content.Context, uri: Uri, text: String): Boolean = runCatching {
    ctx.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
}.getOrDefault(false)

private fun shareText(ctx: android.content.Context, title: String, text: String) {
    runCatching {
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, text), "Share script"))
    }
}

// ------------------------------------------------------------------------------------------------------ find and replace

@Composable
fun ScriptFindBar(state: ScriptEditorState, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var q by remember { mutableStateOf("") }
    var r by remember { mutableStateOf("") }
    var withReplace by remember { mutableStateOf(false) }
    val text = state.text
    val count = remember(q, text) {
        if (q.isEmpty()) 0 else { var n = 0; var i = text.indexOf(q, 0, true); while (i >= 0 && n < 9999) { n++; i = text.indexOf(q, i + q.length, true) }; n }
    }
    fun go(forward: Boolean) {
        if (q.isEmpty()) return
        val t = state.text
        val sel = state.value.selection
        var i = if (forward) t.indexOf(q, maxOf(sel.start, sel.end), true) else (if (minOf(sel.start, sel.end) > 0) t.lastIndexOf(q, minOf(sel.start, sel.end) - 1, true) else -1)
        if (i < 0) i = if (forward) t.indexOf(q, 0, true) else t.lastIndexOf(q, t.length, true)
        if (i >= 0) state.select(i, i + q.length)
    }
    fun replaceOne() {
        val t = state.text
        val sel = state.value.selection
        val a = minOf(sel.start, sel.end); val b = maxOf(sel.start, sel.end)
        if (q.isNotEmpty() && b - a == q.length && t.substring(a, b).equals(q, true)) {
            state.setText(t.substring(0, a) + r + t.substring(b), a + r.length)
        }
        go(true)
    }
    Column(Modifier.fillMaxWidth().background(cs.surfaceContainerLow).padding(horizontal = 8.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(q, { q = it }, Modifier.weight(1f), singleLine = true, label = { Text("Find") }, textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp))
            Text(if (q.isEmpty()) "" else "$count", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp))
            IconButton(onClick = { go(false) }) { Icon(Icons.Outlined.KeyboardArrowUp, "Previous") }
            IconButton(onClick = { go(true) }) { Icon(Icons.Outlined.KeyboardArrowDown, "Next") }
            IconButton(onClick = { withReplace = !withReplace }) { Icon(Icons.Outlined.FindReplace, "Replace") }
            IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "Close") }
        }
        if (withReplace) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(r, { r = it }, Modifier.weight(1f), singleLine = true, label = { Text("Replace with") }, textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp))
                TextButton(onClick = { replaceOne() }, enabled = q.isNotEmpty()) { Text("Replace") }
                TextButton(onClick = {
                    if (q.isNotEmpty()) state.setText(state.text.replace(q, r, ignoreCase = true), 0)
                }, enabled = q.isNotEmpty() && count > 0) { Text("All") }
            }
        }
    }
}

@Composable
fun GoToLineDialog(max: Int, onGo: (Int) -> Unit, onClose: () -> Unit) {
    var t by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Go to line") },
        text = { OutlinedTextField(t, { t = it.filter { c -> c.isDigit() }.take(5) }, singleLine = true, label = { Text("Line 1 to $max") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) },
        confirmButton = { TextButton(enabled = t.toIntOrNull() != null, onClick = { onGo((t.toIntOrNull() ?: 1).coerceIn(1, max)) }) { Text("Go") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}

// ------------------------------------------------------------------------------------------------------ permissions

@Composable
fun ScriptPermissionsSheet(script: FlowScript, currentText: String, onChange: (FlowScript) -> Unit, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val mode = themeMode()
    val used = remember(currentText) { ScriptScan.analyze(currentText).needs }
    val unmet = used - script.granted
    AvSheet("Permissions", onClose) {
        Text(
            "A script can only do what you allow here, and only this script. Each call is checked at the moment it runs, so a script cannot get around it.",
            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )
        Group(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            val all = ScriptPermission.entries
            all.forEachIndexed { i, p ->
                val on = p in script.granted
                ListRow(
                    title = p.label,
                    subtitle = p.hint + (if (p in used) (if (on) "  ·  used by this script" else "  ·  used by this script, not allowed yet") else ""),
                    trailing = { AvSwitch(on, { v -> onChange(script.copy(granted = if (v) script.granted + p else script.granted - p)) }) }
                )
                if (i < all.lastIndex) RowDivider()
            }
        }
        if (unmet.isNotEmpty()) PrimaryButton("Allow what this script uses", Modifier.padding(horizontal = 20.dp).fillMaxWidth(), icon = Icons.Outlined.Check) { onChange(script.copy(granted = script.granted + unmet)) }
        if (script.granted.isNotEmpty()) SecondaryButton("Turn everything off", Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth()) { onChange(script.copy(granted = emptySet())) }
        Text(
            "Taps and scrolls only reach the apps you chose in Supported Apps, and passwords are never read. A script that arrives in a backup, a template or a shared file comes with everything switched off.",
            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
        )
    }
}

// ------------------------------------------------------------------------------------------------------ limits

private val OPS = listOf(100_000L, 500_000L, 2_000_000L, 5_000_000L, 10_000_000L, 20_000_000L, 50_000_000L, 100_000_000L, 200_000_000L)
private val ACTIONS = listOf(10, 30, 60, 100, 300, 600, 1000, 2000)
private val SECONDS = listOf(0, 10, 30, 60, 120, 300, 600)

private fun <T> nearest(values: List<T>, f: Float): T = values[f.toInt().coerceIn(0, values.lastIndex)]

private fun opsText(n: Long) = if (n >= 1_000_000L) "${n / 1_000_000L} million" else "${n / 1000L} thousand"

@Composable
fun ScriptLimitsSheet(limits: ScriptLimits, onChange: (ScriptLimits) -> Unit, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val cur = limits.clamped()
    AvSheet("Limits", onClose) {
        Text(
            "Limits keep a script from running away. When one is reached the run stops and says which. They apply to every way of running it.",
            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((name, p) in ScriptLimits.PRESETS) FilterChip(selected = cur == p, onClick = { onChange(p) }, label = { Text(name) })
        }
        Group(Modifier.padding(horizontal = 16.dp)) {
            val oi = OPS.indexOfFirst { it >= cur.maxOps }.let { if (it < 0) OPS.lastIndex else it }
            SliderRow("Operations", oi.toFloat(), 0f..OPS.lastIndex.toFloat(), opsText(OPS[oi]), null) { onChange(cur.copy(maxOps = nearest(OPS, it))) }
            RowDivider()
            val ai = ACTIONS.indexOfFirst { it >= cur.maxActions }.let { if (it < 0) ACTIONS.lastIndex else it }
            SliderRow("Actions (taps, scrolls, launches)", ai.toFloat(), 0f..ACTIONS.lastIndex.toFloat(), "${ACTIONS[ai]}", null) { onChange(cur.copy(maxActions = nearest(ACTIONS, it))) }
            RowDivider()
            val si = SECONDS.indexOfFirst { it >= cur.maxSeconds }.let { if (it < 0) SECONDS.lastIndex else it }
            SliderRow("Time", si.toFloat(), 0f..SECONDS.lastIndex.toFloat(), if (SECONDS[si] == 0) "The flow's timeout" else "${SECONDS[si]} seconds", null) { onChange(cur.copy(maxSeconds = nearest(SECONDS, it))) }
        }
        Text(
            "Fixed for every script: 40,000 characters of code, 150 nested calls, 1,000 lines of output, 60 seconds for one sleep, and a cap on memory. These cannot be raised.",
            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
        )
    }
}

// ------------------------------------------------------------------------------------------------------ run options

@Composable
fun RunOptionsSheet(runMode: Int, scenario: Scenario, onMode: (Int) -> Unit, onScenario: (Scenario) -> Unit, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val modes = listOf(
        Triple("Simulate", "A pretend screen. Nothing on your phone is touched, and waiting costs no time. Start here.", Icons.Outlined.Science),
        Triple("Observe", "Looks at the real screen but never taps or presses anything. Good for checking that your labels are found.", Icons.Outlined.Visibility),
        Triple("On this phone", "Runs for real, through the Automation Engine, like a test run. It can tap and open apps.", Icons.Outlined.PhoneAndroid)
    )
    AvSheet("Where to run", onClose) {
        Group(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            modes.forEachIndexed { i, m ->
                ListRow(m.first, m.second, m.third, onClick = { onMode(i) }, trailing = { RadioButton(selected = runMode == i, onClick = { onMode(i) }) })
                if (i < modes.lastIndex) RowDivider()
            }
        }
        if (runMode == 0) {
            SectionHeader("Pretend screen", Modifier.padding(horizontal = 20.dp))
            Group(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Scenario.ALL.forEachIndexed { i, s ->
                    ListRow(s.name, onClick = { onScenario(s) }, trailing = { RadioButton(selected = scenario.name == s.name, onClick = { onScenario(s) }) })
                    if (i < Scenario.ALL.lastIndex) RowDivider()
                }
            }
            Text("Try your script against a screen where everything is there, nothing is, it is slow, flaky, or another app is in front.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp))
        }
    }
}

// ------------------------------------------------------------------------------------------------------ examples

@Composable
fun ScriptExamplesSheet(hasCode: Boolean, onUse: (code: String, replace: Boolean) -> Unit, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var open by remember { mutableStateOf<String?>(null) }
    AvSheet("Examples", onClose) {
        Text("Small, working scripts to start from. Each one runs in Simulate as it is.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        for (cat in ScriptExamples.categories) {
            SectionHeader(cat, Modifier.padding(horizontal = 20.dp))
            Group(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                val list = ScriptExamples.inCategory(cat)
                list.forEachIndexed { i, e ->
                    ExampleRow(e, open == e.id, { open = if (open == e.id) null else e.id }, hasCode, onUse)
                    if (i < list.lastIndex) RowDivider()
                }
            }
        }
    }
}

@Composable
private fun ExampleRow(e: ScriptExample, expanded: Boolean, onToggle: () -> Unit, hasCode: Boolean, onUse: (String, Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().clickable { onToggle() }.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(e.title, style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
                Text(e.blurb, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            Text(listOf("", "Starter", "Everyday", "Advanced").getOrElse(e.level) { "" }, style = MaterialTheme.typography.labelSmall, color = cs.primary, modifier = Modifier.padding(start = 8.dp))
        }
        Spacer(Modifier.height(6.dp))
        NeedChips(e.needs())
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(cs.surfaceContainerHighest).padding(10.dp)) {
                Text(e.source.trimEnd(), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = cs.onSurface, maxLines = 18, overflow = TextOverflow.Ellipsis)
            }
            if (e.setup.isNotBlank()) Text("Needs a number variable called ${e.setup}. See the first lines of the script.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(if (hasCode) "Replace my script" else "Use this", icon = Icons.Outlined.Check) { onUse(e.source, true) }
                if (hasCode) SecondaryButton("Insert at cursor") { onUse(e.source, false) }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------------ API reference

@Composable
fun ScriptApiSheet(onInsert: (snippet: String, back: Int) -> Unit, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var q by remember { mutableStateOf("") }
    val all = ScriptApi.all
    val shown = remember(q) { if (q.isBlank()) all else all.filter { it.name.contains(q.trim(), true) || it.summary.contains(q.trim(), true) } }
    AvSheet("API reference", onClose) {
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), singleLine = true, label = { Text("Search") }, leadingIcon = { Icon(Icons.Outlined.Search, null) })
        Text("Everything a script can call. Calls wait for their result, so there is no await. Standard JavaScript (Math, JSON, Date, RegExp, arrays and strings) is available too.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        for (g in ScriptApi.groups) {
            val items = shown.filter { it.group == g }
            if (items.isEmpty()) continue
            SectionHeader(g, Modifier.padding(horizontal = 20.dp))
            Group(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                items.forEachIndexed { i, e ->
                    ApiRow(e, onInsert)
                    if (i < items.lastIndex) RowDivider()
                }
            }
        }
        if (shown.isEmpty()) Text("Nothing matches.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(20.dp))
    }
}

@Composable
private fun ApiRow(e: ApiEntry, onInsert: (String, Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(e.signature, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = cs.primary, modifier = Modifier.weight(1f))
            TextButton(onClick = { onInsert(e.snippet, e.back) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Insert") }
        }
        Text(e.summary, style = MaterialTheme.typography.bodySmall, color = cs.onSurface)
        Text("Gives: ${e.returns}", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        e.needs?.let { Text("Needs: ${it.label}", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant) }
        Box(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(cs.surfaceContainerHighest).padding(8.dp)) {
            Text(e.example, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = cs.onSurface)
        }
    }
}

// ------------------------------------------------------------------------------------------------------ write from steps

@Composable
fun ScriptGenerateDialog(hasCode: Boolean, generate: () -> GeneratedScript, onApply: (String) -> Unit, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val result = remember { runCatching { generate() }.getOrNull() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Write from my steps") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (result == null) Text("The steps could not be turned into a script.")
                else {
                    Text(
                        (if (hasCode) "This replaces the script you have now (you can undo it). " else "") +
                            "Your Steps and Canvas stay exactly as they are. You can switch back to them whenever you like.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    for (n in result.notes) Text("• $n", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(cs.surfaceContainerHighest).padding(8.dp)) {
                        Text(result.source.trimEnd(), fontFamily = FontFamily.Monospace, fontSize = 10.sp, maxLines = 14, overflow = TextOverflow.Ellipsis, color = cs.onSurface)
                    }
                    Text("Going the other way, from a script back to steps, is not possible in general: a script can do things a diagram cannot show.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = { TextButton(enabled = result != null, onClick = { result?.let { onApply(it.source) } }) { Text("Write script") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}

// ------------------------------------------------------------------------------------------------------ library

@Composable
fun ScriptLibrarySheet(currentText: String, language: ScriptLanguage, onLoad: (code: String, replace: Boolean) -> Unit, onClose: () -> Unit) {
    val ask = rememberConfirm()
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val items by ScriptRepo.items.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    var open by remember { mutableStateOf<String?>(null) }
    var pendingExport by remember { mutableStateOf("") }
    fun toast(m: String) = Toast.makeText(ctx, m, Toast.LENGTH_LONG).show()

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val text = readScriptFile(ctx, uri)
            if (text == null) toast("That file could not be read, or it is too large to be a script.")
            else {
                val r = ScriptShare.parse(text, uri.lastPathSegment?.substringAfterLast('/') ?: "Imported script", language)
                val p = r.parsed
                if (p == null) toast(r.error ?: "That is not a script.")
                else if (ScriptRepo.add(p.name, p.description, p.source, p.language) == null) toast("The library is full.")
                else toast("Imported \"${p.name}\". Its permissions are off until you allow them.")
            }
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/javascript")) { uri: Uri? ->
        if (uri != null) toast(if (writeText(ctx, uri, pendingExport)) "Saved." else "Could not save the file.")
    }

    AvSheet("Script library", onClose) {
        SectionHeader("Save this script", Modifier.padding(horizontal = 20.dp))
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(name, { name = it.take(60) }, Modifier.weight(1f), singleLine = true, label = { Text("Name") })
            Spacer(Modifier.width(8.dp))
            Button(enabled = currentText.isNotBlank() && name.isNotBlank(), onClick = {
                val it = ScriptRepo.add(name, "", currentText, language)
                if (it == null) toast("The library is full.") else { toast("Saved as \"${it.name}\"."); name = "" }
            }) { Text("Save") }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Import a file", icon = Icons.Outlined.FileUpload) { importer.launch(arrayOf("*/*")) }
            SecondaryButton("Export this", icon = Icons.Outlined.FileDownload, enabled = currentText.isNotBlank()) {
                pendingExport = ScriptShare.export(ScriptItem("x", name.ifBlank { "My script" }, "", language, currentText))
                exporter.launch((name.ifBlank { "my-script" }.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().replace(' ', '-').ifBlank { "my-script" }) + ".js")
            }
            SecondaryButton("Share", icon = Icons.Outlined.Share, enabled = currentText.isNotBlank()) {
                shareText(ctx, name.ifBlank { "Savah script" }, ScriptShare.export(ScriptItem("x", name.ifBlank { "My script" }, "", language, currentText)))
            }
        }
        SectionHeader("Saved scripts (${items.size})", Modifier.padding(horizontal = 20.dp))
        if (items.isEmpty()) Text("Nothing saved yet.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        else Group(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            items.forEachIndexed { i, it ->
                Column(Modifier.fillMaxWidth().clickable { open = if (open == it.id) null else it.id }.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(it.name, style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
                    Text("${it.lines} lines" + (if (it.description.isNotBlank()) " · " + it.description else ""), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    NeedChips(it.needs())
                    if (open == it.id) {
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton("Use here") { onLoad(it.source, true) }
                            SecondaryButton("Insert") { onLoad(it.source, false) }
                            IconButton(onClick = { ask("Delete this script?", "\"${it.name}\" will be deleted. This cannot be undone.", "Delete") { ScriptRepo.remove(it.id) } }) { Icon(Icons.Outlined.DeleteOutline, "Delete") }
                        }
                    }
                }
                if (i < items.lastIndex) RowDivider()
            }
        }
        Text("Saved scripts hold only code. Permissions belong to the flow that uses a script and are never saved, shared or exported.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
    }
}

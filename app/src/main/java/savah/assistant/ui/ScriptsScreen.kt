package savah.assistant.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import savah.assistant.core.Core
import savah.assistant.core.Workflow
import savah.assistant.debug.DebugMode
import savah.assistant.debug.Scenario
import savah.assistant.debug.SimulatedDevice
import savah.assistant.debug.VirtualTiming
import savah.assistant.script.FlowScript
import savah.assistant.script.LogLevel
import savah.assistant.script.ProblemLevel
import savah.assistant.script.ScriptCaps
import savah.assistant.script.ScriptChecks
import savah.assistant.script.ScriptExamples
import savah.assistant.script.ScriptItem
import savah.assistant.script.ScriptPermission
import savah.assistant.script.ScriptPhase
import savah.assistant.script.ScriptRepo
import savah.assistant.script.ScriptRunner
import savah.assistant.script.ScriptSession
import savah.assistant.script.ScriptShare
import savah.assistant.vars.VarRepo
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * The script library: scripts kept for reuse, and the built-in examples. A saved script holds only code. Using one in a flow, or
 * turning it into a flow, never carries permissions along: the flow's owner allows them.
 */
@Composable
fun ScriptsScreen(onBack: () -> Unit, go: (Dest) -> Unit) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val saved by ScriptRepo.items.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<ScriptItem?>(null) }
    var trying by remember { mutableStateOf<Pair<String, String>?>(null) }
    var deleting by remember { mutableStateOf<ScriptItem?>(null) }
    var pendingExport by remember { mutableStateOf("") }
    fun toast(m: String) = Toast.makeText(ctx, m, Toast.LENGTH_LONG).show()

    BackHandler(enabled = editing != null) { editing = null }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val text = readScriptFile(ctx, uri)
            if (text == null) toast("That file could not be read, or it is too large to be a script.")
            else {
                val r = ScriptShare.parse(text, uri.lastPathSegment?.substringAfterLast('/') ?: "Imported script")
                val p = r.parsed
                if (p == null) toast(r.error ?: "That is not a script.")
                else if (ScriptRepo.add(p.name, p.description, p.source, p.language) == null) toast("The library is full.")
                else toast("Imported \"${p.name}\". Allow its permissions in the flow that uses it.")
            }
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/javascript")) { uri: Uri? ->
        if (uri != null) {
            val ok = runCatching { ctx.contentResolver.openOutputStream(uri)?.use { it.write(pendingExport.toByteArray(Charsets.UTF_8)) } != null }.getOrDefault(false)
            toast(if (ok) "Saved." else "Could not save the file.")
        }
    }

    fun makeFlow(name: String, source: String) {
        val w = Workflow(
            UUID.randomUUID().toString(), uniqueScriptFlowName(name), description = "Runs a script.",
            script = FlowScript(source = source.take(ScriptCaps.MAX_SOURCE), enabled = true)
        )
        Core.saveWorkflow(w)
        toast("Created \"${w.name}\". Open it in Automate to choose its app and allow what its script needs. It is switched off until then.")
        go(Dest.AUTOMATION)
    }

    val edit = editing
    if (edit != null) {
        ScriptItemEditor(
            item = edit, onBack = { editing = null },
            onTry = { src -> trying = edit.name to src }
        )
    } else {
        Column(Modifier.fillMaxSize()) {
            AvTopBar("Scripts", onBack, actions = {
                IconButton(onClick = { importer.launch(arrayOf("*/*")) }) { Icon(Icons.Outlined.FileUpload, "Import a script file") }
            })
            PillTabs(listOf("My scripts", "Examples"), tab, { tab = it }, Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            if (tab == 0) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(query, { query = it }, Modifier.weight(1f), singleLine = true, label = { Text("Search") }, leadingIcon = { Icon(Icons.Outlined.Search, null) })
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(onClick = {
                        val it = ScriptRepo.add("New script", "", ScriptExamples.starter)
                        if (it == null) toast("The library is full.") else editing = it
                    }) { Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("New") }
                }
                val shown = saved.filter { query.isBlank() || it.name.contains(query.trim(), true) || it.description.contains(query.trim(), true) }
                    .sortedWith(compareByDescending<ScriptItem> { it.favorite }.thenByDescending { it.modified })
                if (saved.isEmpty()) EmptyState(
                    Icons.Outlined.Code, "No saved scripts yet",
                    "Write one in a flow's Script tab and save it to the library, import a .js file, or start from an example.",
                    "Browse examples", { tab = 1 }, Modifier.weight(1f)
                ) else LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(shown, key = { it.id }) { s ->
                        ScriptCard(
                            s, onOpen = { editing = s }, onFavorite = { ScriptRepo.toggleFavorite(s.id) },
                            onTry = { trying = s.name to s.source }, onFlow = { makeFlow(s.name, s.source) },
                            onDuplicate = { ScriptRepo.duplicate(s.id)?.let { toast("Copied.") } },
                            onExport = { pendingExport = ScriptShare.export(s); exporter.launch(s.name.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().replace(' ', '-').ifBlank { "script" } + ".js") },
                            onDelete = { deleting = s }
                        )
                    }
                }
            } else {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(ScriptExamples.all, key = { it.id }) { e ->
                        Card(colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerLow)) {
                            Column(Modifier.padding(16.dp)) {
                                Text(e.title, style = MaterialTheme.typography.titleSmall)
                                Text(e.blurb, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                Spacer(Modifier.height(6.dp))
                                NeedChips(e.needs())
                                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SecondaryButton("Try", icon = Icons.Outlined.PlayArrow) { trying = e.title to e.source }
                                    SecondaryButton("Save") { ScriptRepo.add(e.title, e.blurb, e.source)?.let { toast("Saved to My scripts.") } ?: toast("The library is full.") }
                                    SecondaryButton("Make a flow") { makeFlow(e.title, e.source) }
                                }
                            }
                        }
                    }
                    item { HelpLink("scripting", "How scripts work", Modifier.padding(top = 4.dp)) }
                }
            }
        }
    }

    deleting?.let { d ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete \"${d.name}\"?") },
            text = { Text("It is removed from the library. Flows that already use a copy of it are not changed.") },
            confirmButton = { TextButton(onClick = { ScriptRepo.remove(d.id); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }
        )
    }
    trying?.let { (name, src) -> QuickSimSheet(name, src, onClose = { trying = null }) }
}

@Composable
private fun ScriptCard(
    s: ScriptItem, onOpen: () -> Unit, onFavorite: () -> Unit, onTry: () -> Unit, onFlow: () -> Unit,
    onDuplicate: () -> Unit, onExport: () -> Unit, onDelete: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().clickable { onOpen() }, colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerLow)) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.name, style = MaterialTheme.typography.titleSmall)
                    Text("${s.lines} lines" + (if (s.description.isNotBlank()) " · " + s.description else "") + " · " + fmtDate(s.modified), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 2)
                }
                IconButton(onClick = onFavorite) { Icon(if (s.favorite) Icons.Filled.Star else Icons.Outlined.StarBorder, if (s.favorite) "Unstar" else "Star", tint = if (s.favorite) cs.primary else cs.onSurfaceVariant) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Try in a simulation") }, leadingIcon = { Icon(Icons.Outlined.PlayArrow, null) }, onClick = { menu = false; onTry() })
                        DropdownMenuItem(text = { Text("Make a flow from it") }, leadingIcon = { Icon(Icons.Outlined.AccountTree, null) }, onClick = { menu = false; onFlow() })
                        DropdownMenuItem(text = { Text("Duplicate") }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) }, onClick = { menu = false; onDuplicate() })
                        DropdownMenuItem(text = { Text("Export as a file") }, leadingIcon = { Icon(Icons.Outlined.FileDownload, null) }, onClick = { menu = false; onExport() })
                        DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null) }, onClick = { menu = false; onDelete() })
                    }
                }
            }
            NeedChips(s.needs())
        }
    }
}

/** A full-screen editor for one saved script. Saving writes it back to the library. */
@Composable
private fun ScriptItemEditor(item: ScriptItem, onBack: () -> Unit, onTry: (String) -> Unit) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val state = remember(item.id) { ScriptEditorState(item.source) }
    var name by remember(item.id) { mutableStateOf(item.name) }
    var desc by remember(item.id) { mutableStateOf(item.description) }
    val focus = remember { FocusRequester() }
    var problems by remember { mutableStateOf(emptyList<savah.assistant.script.ScriptProblem>()) }
    var confirmLeave by remember { mutableStateOf(false) }
    val dirty = state.text != item.source || name != item.name || desc != item.description
    LaunchedEffect(state.text) { kotlinx.coroutines.delay(250); problems = ScriptChecks.all(state.text) }
    fun save() {
        ScriptRepo.update(item.copy(name = name.trim().ifBlank { "Untitled script" }, description = desc.trim(), source = state.text))
        Toast.makeText(ctx, "Saved.", Toast.LENGTH_SHORT).show()
    }
    BackHandler { if (dirty) confirmLeave = true else onBack() }
    val errors = problems.count { it.level == ProblemLevel.ERROR }
    val imeUp = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0

    Column(Modifier.fillMaxSize().imePadding()) {
        AvTopBar("Edit script", { if (dirty) confirmLeave = true else onBack() }, actions = {
            IconButton(onClick = { state.undo() }, enabled = state.canUndo) { Icon(Icons.AutoMirrored.Outlined.Undo, "Undo") }
            IconButton(onClick = { state.redo() }, enabled = state.canRedo) { Icon(Icons.AutoMirrored.Outlined.Redo, "Redo") }
            IconButton(onClick = { onTry(state.text) }, enabled = errors == 0) { Icon(Icons.Outlined.PlayArrow, "Try in a simulation") }
            TextButton(onClick = { save() }, enabled = dirty) { Text("Save") }
        })
        if (!imeUp) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                OutlinedTextField(name, { name = it.take(ScriptCaps.MAX_NAME) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Name") })
                OutlinedTextField(desc, { desc = it.take(200) }, Modifier.fillMaxWidth().padding(top = 4.dp), singleLine = true, label = { Text("What it does (optional)") })
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            when {
                errors > 0 -> StatusChip("$errors error${if (errors == 1) "" else "s"}", Semantic.danger(themeMode()))
                else -> StatusChip("No errors", Semantic.ok(themeMode()))
            }
            Spacer(Modifier.width(8.dp))
            NeedChips(savah.assistant.script.ScriptScan.analyze(state.text).needs)
        }
        ScriptCodeEditor(state, Core.store.scriptFontSp, problems, 0, focus, onGutterTap = { state.toggleBreakpoint(it) }, modifier = Modifier.weight(1f).fillMaxWidth())
        ScriptKeyBar(state)
    }
    if (confirmLeave) AlertDialog(
        onDismissRequest = { confirmLeave = false },
        title = { Text("Save your changes?") },
        confirmButton = { TextButton(onClick = { save(); confirmLeave = false; onBack() }) { Text("Save") } },
        dismissButton = { Row { TextButton(onClick = { confirmLeave = false }) { Text("Keep editing") }; TextButton(onClick = { confirmLeave = false; onBack() }) { Text("Discard") } } }
    )
}

/** Runs a script against a pretend screen with every permission it asks for, and shows what it wrote. Touches nothing real. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickSimSheet(name: String, source: String, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val mode = themeMode()
    val scope = rememberCoroutineScope()
    val session = remember(source) {
        val needs = savah.assistant.script.ScriptScan.analyze(source).needs
        val flow = Workflow("try-" + UUID.randomUUID().toString().take(8), name, targetPackage = "com.example.app", script = FlowScript(source = source, granted = needs + ScriptPermission.VARIABLES, enabled = true))
        ScriptSession(flow, flow.script!!, DebugMode.SIMULATE, Scenario.HAPPY)
    }
    LaunchedEffect(session) {
        val timing = VirtualTiming()
        val flow = session.flow
        runCatching { ScriptRunner.run(session, SimulatedDevice(Scenario.HAPPY, timing, flow.targetPackage), timing, VarRepo.sandbox(flow), Core.store.selectedApps + flow.targetPackage) }
    }
    DisposableEffect(session) { onDispose { if (!session.finished) session.abort() } }
    val st = session.state.collectAsStateWithLifecycle().value
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = cs.surfaceContainerLow) {
        Text("Simulation: $name", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        Text("A pretend screen where everything is there. Nothing on your phone is touched.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp))
        val o = st.outcome
        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            when {
                o == null -> StatusChip("Running", cs.primary)
                o.ok -> StatusChip(o.kind.label, Semantic.ok(mode))
                else -> StatusChip(o.kind.label, Semantic.danger(mode))
            }
            if (o != null) Text("  " + o.detail, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        Column(Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp).padding(bottom = 24.dp)) {
            if (st.logs.isEmpty()) Text("The script wrote nothing.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            for (e in st.logs) Text(
                e.shown, fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                color = when (e.level) { LogLevel.WARN -> Semantic.warn(mode); LogLevel.ERROR -> Semantic.danger(mode); LogLevel.INFO -> cs.primary; else -> cs.onSurface }
            )
        }
    }
}

private fun uniqueScriptFlowName(base: String): String {
    val taken = Core.workflows.value.map { it.name.trim().lowercase() }.toSet()
    val b = base.trim().ifBlank { "Script flow" }.take(56)
    if (b.lowercase() !in taken) return b
    var n = 2
    while ("$b $n".lowercase() in taken) n++
    return "$b $n"
}

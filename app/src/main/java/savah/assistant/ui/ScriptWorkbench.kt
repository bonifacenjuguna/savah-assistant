package savah.assistant.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import savah.assistant.automation.AndroidDeviceIO
import savah.assistant.automation.AutomationEngine
import savah.assistant.core.Core
import savah.assistant.core.Workflow
import savah.assistant.debug.DebugMode
import savah.assistant.debug.ObserveDevice
import savah.assistant.debug.RealTiming
import savah.assistant.debug.Scenario
import savah.assistant.debug.SimulatedDevice
import savah.assistant.debug.VarOrigin
import savah.assistant.debug.VirtualTiming
import savah.assistant.script.DebugCommand
import savah.assistant.script.FlowScript
import savah.assistant.script.LogLevel
import savah.assistant.script.OutcomeKind
import savah.assistant.script.ProblemLevel
import savah.assistant.script.ScriptChecks
import savah.assistant.script.ScriptHub
import savah.assistant.script.ScriptLanguage
import savah.assistant.script.ScriptPermission
import savah.assistant.script.ScriptPhase
import savah.assistant.script.ScriptProblem
import savah.assistant.script.ScriptRunner
import savah.assistant.script.ScriptSession
import savah.assistant.vars.VarRepo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class OutTab(val label: String) { CONSOLE("Console"), PROBLEMS("Problems"), VARIABLES("Variables"), TRACE("Trace"), STATS("Stats") }

private val RUN_MODES = listOf(
    Triple("Simulate", "A pretend screen. Nothing on your phone is touched.", Icons.Outlined.Science),
    Triple("Observe", "Looks at the real screen, but never taps or presses anything.", Icons.Outlined.Visibility),
    Triple("On this phone", "Runs for real, through the Automation Engine.", Icons.Outlined.PhoneAndroid)
)

/**
 * The Script tab of the flow editor. Everything the person needs to write, check, run and debug a script is here: the editor, a
 * status strip, the output panel, and the toolbar. It keeps the script's settings (permissions, limits, on or off) in the flow,
 * and the text in [state], which the flow editor reads when it saves.
 */
@Composable
fun ScriptWorkbench(
    meta: Workflow,
    state: ScriptEditorState,
    hasSteps: Boolean,
    onScript: (FlowScript) -> Unit,
    compileForGenerate: () -> Workflow,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val mode = themeMode()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val density = LocalDensity.current
    val imeUp = WindowInsets.ime.getBottom(density) > 0
    val focus = remember { FocusRequester() }

    val script = meta.script ?: FlowScript()
    val latestScript by rememberUpdatedState(script)
    val latestMeta by rememberUpdatedState(meta)

    // the text goes into the flow a moment after typing stops (the flow editor also reads it directly when it saves)
    LaunchedEffect(state.text) {
        delay(350)
        if (state.text != (latestMeta.script?.source ?: "")) onScript(latestScript.copy(source = state.text))
    }

    // ---- checking: the problems list, kept current a moment after typing stops
    var problems by remember { mutableStateOf<List<ScriptProblem>>(emptyList()) }
    LaunchedEffect(state.text, script.granted, script.language) {
        delay(250)
        problems = if (script.language.available) ScriptChecks.all(state.text, script.granted, Core.store.selectedApps) else
            listOf(ScriptProblem(0, 0, ProblemLevel.ERROR, "${script.language.label} scripts are not available yet."))
    }
    val errors = problems.count { it.level == ProblemLevel.ERROR }
    val warnings = problems.count { it.level == ProblemLevel.WARNING }

    // ---- running
    var own by remember { mutableStateOf<ScriptSession?>(null) }
    val hub by ScriptHub.current.collectAsStateWithLifecycle()
    val session = own ?: hub?.takeIf { it.flow.id == meta.id }
    val rs = session?.state?.collectAsStateWithLifecycle()?.value
    val running = rs != null && (rs.phase == ScriptPhase.RUNNING || rs.phase == ScriptPhase.PAUSED)
    val paused = rs?.phase == ScriptPhase.PAUSED
    val pausedLine = if (paused) rs?.pause?.line ?: 0 else 0
    var runMode by remember { mutableIntStateOf(Core.store.scriptRunMode) }
    var scenario by remember { mutableStateOf(Scenario.HAPPY) }
    var consoleFrom by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        onDispose { own?.takeIf { it.mode != DebugMode.DEVICE && !it.finished }?.abort() }
    }

    // keep breakpoints known to a running debug session
    LaunchedEffect(state.breakpoints, own) { own?.setBreakpoints(state.breakpoints) }

    fun toast(m: String) = Toast.makeText(ctx, m, Toast.LENGTH_LONG).show()

    var panelOpen by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(OutTab.CONSOLE) }
    var reveal by remember { mutableStateOf(false) }

    fun start(debug: Boolean) {
        if (running) return
        val blocking = ScriptChecks.all(state.text, script.granted, Core.store.selectedApps).filter { it.isError }
        if (!script.language.available) { toast("${script.language.label} scripts are not available yet."); return }
        if (blocking.isNotEmpty()) {
            val p = blocking.first()
            toast("Fix the error first: " + (if (p.line > 0) "line ${p.line}, " else "") + p.message)
            tab = OutTab.PROBLEMS; panelOpen = true
            if (p.line > 0) state.goToLine(p.line)
            return
        }
        val sc = script.copy(source = state.text, enabled = true)
        val w = meta.copy(script = sc)
        val dm = when (runMode) { 0 -> DebugMode.SIMULATE; 1 -> DebugMode.OBSERVE; else -> DebugMode.DEVICE }
        val s = ScriptSession(w, sc, dm, scenario, debug, state.breakpoints, startPaused = debug && state.breakpoints.isEmpty())
        consoleFrom = 0
        panelOpen = true
        tab = if (debug) OutTab.VARIABLES else OutTab.CONSOLE
        when (dm) {
            DebugMode.SIMULATE -> {
                val timing = VirtualTiming()
                s.job = scope.launch { runCatching { ScriptRunner.run(s, SimulatedDevice(scenario, timing, w.targetPackage), timing, VarRepo.sandbox(w), Core.store.selectedApps) } }
                own = s
            }
            DebugMode.OBSERVE -> {
                s.job = scope.launch { runCatching { ScriptRunner.run(s, ObserveDevice(AndroidDeviceIO(ctx)), RealTiming, VarRepo.sandbox(w), Core.store.selectedApps) } }
                own = s
            }
            DebugMode.DEVICE -> {
                val why = AutomationEngine.runScriptTest(w, s)
                if (why != null) toast(why) else own = s
            }
        }
    }

    fun stop() { session?.abort() }

    // ---- dialogs and sheets
    var sheet by remember { mutableStateOf<String?>(null) }   // permissions, limits, examples, api, library, run, generate
    var showFind by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var goTo by remember { mutableStateOf(false) }
    var fontSp by remember { mutableIntStateOf(Core.store.scriptFontSp) }

    val missing = remember(state.text, script.granted) { script.copy(source = state.text).missing() }

    Column(modifier.fillMaxSize().background(cs.surface).imePadding()) {
        // ---- status strip
        Row(
            Modifier.fillMaxWidth().background(cs.surfaceContainerLow).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusChip(script.language.label, cs.primary)
            Spacer(Modifier.width(8.dp))
            when {
                errors > 0 -> StatusChip("$errors error${if (errors == 1) "" else "s"}", Semantic.danger(mode))
                missing.isNotEmpty() -> StatusChip("Needs permission", Semantic.warn(mode))
                warnings > 0 -> StatusChip("$warnings warning${if (warnings == 1) "" else "s"}", Semantic.warn(mode))
                else -> StatusChip("No problems", Semantic.ok(mode))
            }
            Spacer(Modifier.weight(1f))
            Text(if (script.enabled) "Runs this flow" else "Not running this flow", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            AvSwitch(script.enabled, { on ->
                onScript(script.copy(source = state.text, enabled = on))
                toast(if (on) "This flow now runs its script. Its steps are kept." else "This flow runs its steps again.")
            })
        }

        // ---- find and replace
        if (showFind) ScriptFindBar(state, onClose = { showFind = false })

        // ---- the editor
        Box(Modifier.weight(1f)) {
            ScriptCodeEditor(state, fontSp, problems, pausedLine, focus, onGutterTap = { state.toggleBreakpoint(it) }, modifier = Modifier.fillMaxSize())
            if (state.text.isBlank()) {
                Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.Code, null, tint = cs.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(40.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Start from a good place", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton("Examples", icon = Icons.Outlined.Lightbulb) { sheet = "examples" }
                        if (hasSteps) SecondaryButton("From my steps", icon = Icons.Outlined.AccountTree) { sheet = "generate" }
                    }
                }
            }
        }

        if (paused) DebugBar(rs?.pause?.line ?: 0, onCommand = { session?.command(it) }, onStop = { stop() })

        if (imeUp) {
            ScriptKeyBar(state)
        } else {
            // ---- output panel
            ScriptOutputPanel(
                open = panelOpen, onToggle = { panelOpen = !panelOpen },
                tab = tab, onTab = { tab = it; panelOpen = true },
                rs = rs, problems = problems, missing = missing, reveal = reveal, onReveal = { reveal = !reveal },
                consoleFrom = consoleFrom, onClear = { consoleFrom = rs?.logs?.size ?: 0 },
                onJump = { line -> if (line > 0) state.goToLine(line) },
                onAllow = { onScript(script.copy(source = state.text, granted = script.granted + missing)) },
                onLimits = { sheet = "limits" },
                onCopy = {
                    val text = (rs?.logs ?: emptyList()).drop(consoleFrom).joinToString("\n") { if (reveal) it.text else it.shown }
                    clipboard.setText(AnnotatedString(text))
                    toast(if (reveal) "Console copied, including text read from the screen." else "Console copied. Text read from the screen stays hidden.")
                },
                limits = script.limits
            )

            // ---- toolbar
            Row(
                Modifier.fillMaxWidth().background(cs.surfaceContainerLow).padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (running) {
                    Button(onClick = { stop() }, colors = ButtonDefaults.buttonColors(containerColor = Semantic.danger(mode), contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                        Icon(Icons.Outlined.Stop, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Stop")
                    }
                } else {
                    Button(onClick = { start(false) }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Run")
                    }
                    Spacer(Modifier.width(6.dp))
                    IconButton(onClick = { start(true) }) { Icon(Icons.Outlined.BugReport, "Debug") }
                }
                Spacer(Modifier.width(4.dp))
                Row(
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable { sheet = "run" }.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(RUN_MODES[runMode].third, null, Modifier.size(16.dp), tint = cs.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                    Text(RUN_MODES[runMode].first, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    Icon(Icons.Outlined.ExpandMore, null, Modifier.size(16.dp), tint = cs.onSurfaceVariant)
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { sheet = "examples" }) { Icon(Icons.Outlined.Lightbulb, "Examples") }
                IconButton(onClick = { sheet = "api" }) { Icon(Icons.Outlined.MenuBook, "API reference") }
                BadgedBox(badge = { if (missing.isNotEmpty()) Badge { Text(missing.size.toString()) } }) {
                    IconButton(onClick = { sheet = "permissions" }) { Icon(Icons.Outlined.Shield, "Permissions") }
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        @Suppress("LocalVariableName") val item: @Composable (String, ImageVector, Boolean, () -> Unit) -> Unit = { label, icon, enabled, onClick ->
                            DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon, null) }, enabled = enabled, onClick = { menu = false; onClick() })
                        }
                        item("Find and replace", Icons.Outlined.Search, true) { showFind = true }
                        item("Go to line", Icons.Outlined.FormatListNumbered, true) { goTo = true }
                        item("Tidy indentation", Icons.Outlined.FormatIndentIncrease, true) { state.tidy() }
                        item("Comment or uncomment", Icons.Outlined.Comment, true) { state.toggleComment() }
                        item("Limits", Icons.Outlined.Speed, true) { sheet = "limits" }
                        item("Save, open, import, export", Icons.Outlined.Folder, true) { sheet = "library" }
                        if (hasSteps) item("Write from my steps", Icons.Outlined.AccountTree, true) { sheet = "generate" }
                        item("Copy script", Icons.Outlined.ContentCopy, true) { clipboard.setText(AnnotatedString(state.text)); toast("Script copied.") }
                        item("Smaller text", Icons.Outlined.TextDecrease, fontSp > 10) { fontSp -= 1; Core.store.scriptFontSp = fontSp }
                        item("Larger text", Icons.Outlined.TextIncrease, fontSp < 20) { fontSp += 1; Core.store.scriptFontSp = fontSp }
                        item("Clear breakpoints", Icons.Outlined.Block, state.breakpoints.isNotEmpty()) { state.clearBreakpoints() }
                    }
                }
            }
        }
    }

    // ---- sheets
    when (sheet) {
        "permissions" -> ScriptPermissionsSheet(script, state.text, onChange = { onScript(it.copy(source = state.text)) }, onClose = { sheet = null })
        "limits" -> ScriptLimitsSheet(script.limits, onChange = { onScript(script.copy(source = state.text, limits = it)) }, onClose = { sheet = null })
        "examples" -> ScriptExamplesSheet(
            hasCode = state.text.isNotBlank(),
            onUse = { code, replace -> if (replace) state.replaceAll(code) else state.insert("\n" + code); sheet = null; panelOpen = false },
            onClose = { sheet = null }
        )
        "api" -> ScriptApiSheet(onInsert = { snippet, back -> state.insert(snippet, back); sheet = null }, onClose = { sheet = null })
        "library" -> ScriptLibrarySheet(
            currentText = state.text, language = script.language,
            onLoad = { code, replace -> if (replace) state.replaceAll(code) else state.insert("\n" + code); sheet = null },
            onClose = { sheet = null }
        )
        "generate" -> ScriptGenerateDialog(
            hasCode = state.text.isNotBlank(),
            generate = { savah.assistant.script.FlowToScript.generate(compileForGenerate()) },
            onApply = { code ->
                state.replaceAll(code)
                val need = savah.assistant.script.ScriptScan.analyze(code).needs - script.granted
                onScript(script.copy(source = code, granted = script.granted))
                sheet = if (need.isNotEmpty()) "permissions" else null
            },
            onClose = { sheet = null }
        )
        "run" -> RunOptionsSheet(runMode, scenario, onMode = { runMode = it; Core.store.scriptRunMode = it }, onScenario = { scenario = it }, onClose = { sheet = null })
    }
    if (goTo) GoToLineDialog(max = savah.assistant.script.ScriptText.lineCount(state.text), onGo = { state.goToLine(it); goTo = false }, onClose = { goTo = false })
}

@Composable
private fun DebugBar(line: Int, onCommand: (DebugCommand) -> Unit, onStop: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().background(cs.primaryContainer).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Pause, null, tint = cs.onPrimaryContainer, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Paused at line $line", style = MaterialTheme.typography.labelLarge, color = cs.onPrimaryContainer, modifier = Modifier.weight(1f))
        IconButton(onClick = { onCommand(DebugCommand.CONTINUE) }) { Icon(Icons.Outlined.PlayArrow, "Continue", tint = cs.onPrimaryContainer) }
        IconButton(onClick = { onCommand(DebugCommand.STEP_OVER) }) { Icon(Icons.Outlined.SkipNext, "Step over", tint = cs.onPrimaryContainer) }
        IconButton(onClick = { onCommand(DebugCommand.STEP_INTO) }) { Icon(Icons.Outlined.SubdirectoryArrowRight, "Step into", tint = cs.onPrimaryContainer) }
        IconButton(onClick = { onCommand(DebugCommand.STEP_OUT) }) { Icon(Icons.Outlined.ArrowUpward, "Step out", tint = cs.onPrimaryContainer) }
        IconButton(onClick = onStop) { Icon(Icons.Outlined.Stop, "Stop", tint = cs.onPrimaryContainer) }
    }
}

// ------------------------------------------------------------------------------------------------------ output panel

@Composable
private fun ScriptOutputPanel(
    open: Boolean, onToggle: () -> Unit, tab: OutTab, onTab: (OutTab) -> Unit,
    rs: savah.assistant.script.ScriptRunState?, problems: List<ScriptProblem>, missing: Set<ScriptPermission>,
    reveal: Boolean, onReveal: () -> Unit, consoleFrom: Int, onClear: () -> Unit, onJump: (Int) -> Unit,
    onAllow: () -> Unit, onLimits: () -> Unit, onCopy: () -> Unit, limits: savah.assistant.script.ScriptLimits
) {
    val cs = MaterialTheme.colorScheme
    val mode = themeMode()
    val outcome = rs?.outcome
    val phase = rs?.phase ?: ScriptPhase.IDLE
    val statusText = when {
        phase == ScriptPhase.RUNNING -> "Running"
        phase == ScriptPhase.PAUSED -> "Paused"
        outcome != null -> outcome.kind.label + (outcome.problem?.line?.takeIf { it > 0 }?.let { " · line $it" } ?: "")
        else -> "Ready"
    }
    val statusColor = when {
        phase == ScriptPhase.RUNNING -> cs.primary
        phase == ScriptPhase.PAUSED -> Semantic.warn(mode)
        outcome == null -> cs.onSurfaceVariant
        outcome.ok -> Semantic.ok(mode)
        else -> Semantic.danger(mode)
    }
    Column(Modifier.fillMaxWidth().background(cs.surfaceContainerLow)) {
        HorizontalDivider(color = cs.outlineVariant)
        Row(Modifier.fillMaxWidth().clickable { onToggle() }.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Terminal, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            StatusChip(statusText, statusColor)
            if (rs != null && phase == ScriptPhase.RUNNING) {
                Spacer(Modifier.width(8.dp))
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            }
            Spacer(Modifier.weight(1f))
            if (rs != null) Text(fmtDuration(rs.elapsedMs), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, fontFamily = FontFamily.Monospace)
            IconButton(onClick = onToggle) { Icon(if (open) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess, if (open) "Hide output" else "Show output") }
        }
        if (open) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
                for (t in OutTab.entries) {
                    val label = when (t) {
                        OutTab.PROBLEMS -> if (problems.any { it.level != ProblemLevel.INFO }) "Problems ${problems.count { it.level != ProblemLevel.INFO }}" else "Problems"
                        else -> t.label
                    }
                    Box(
                        Modifier.clip(RoundedCornerShape(8.dp)).clickable { onTab(t) }
                            .background(if (t == tab) cs.secondaryContainer else Color.Transparent).padding(horizontal = 12.dp, vertical = 6.dp)
                    ) { Text(label, style = MaterialTheme.typography.labelLarge, color = if (t == tab) cs.onSecondaryContainer else cs.onSurfaceVariant) }
                }
            }
            if (outcome != null && !outcome.ok && missing.isNotEmpty() && outcome.kind == OutcomeKind.PERMISSION) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("This script needs ${missing.joinToString(", ") { "“" + it.label + "”" }}.", style = MaterialTheme.typography.bodySmall, color = cs.onSurface, modifier = Modifier.weight(1f))
                    TextButton(onClick = onAllow) { Text("Allow") }
                }
            }
            Box(Modifier.fillMaxWidth().height(240.dp)) {
                when (tab) {
                    OutTab.CONSOLE -> ConsoleTab(rs, consoleFrom, reveal, onReveal, onClear, onCopy, onJump)
                    OutTab.PROBLEMS -> ProblemsTab(problems, outcome?.problem, outcome?.kind, outcome?.detail, onJump)
                    OutTab.VARIABLES -> VariablesTab(rs, reveal, onReveal)
                    OutTab.TRACE -> TraceTab(rs, onJump)
                    OutTab.STATS -> StatsTab(rs, limits, onLimits)
                }
            }
        }
    }
}

@Composable
private fun levelColor(l: LogLevel): Color {
    val cs = MaterialTheme.colorScheme
    val mode = themeMode()
    return when (l) {
        LogLevel.LOG -> cs.onSurface
        LogLevel.INFO -> cs.primary
        LogLevel.WARN -> Semantic.warn(mode)
        LogLevel.ERROR -> Semantic.danger(mode)
        LogLevel.DEBUG, LogLevel.SYSTEM -> cs.onSurfaceVariant
    }
}

@Composable
private fun PanelEmpty(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ConsoleTab(
    rs: savah.assistant.script.ScriptRunState?, from: Int, reveal: Boolean, onReveal: () -> Unit,
    onClear: () -> Unit, onCopy: () -> Unit, onJump: (Int) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val entries = remember(rs?.logs, from) { (rs?.logs ?: emptyList()).drop(from) }
    val hasHidden = entries.any { it.hidden }
    val listState = rememberLazyListState()
    LaunchedEffect(entries.size) { if (entries.isNotEmpty()) listState.scrollToItem(entries.lastIndex) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${entries.size} line${if (entries.size == 1) "" else "s"}", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f).padding(start = 4.dp))
            if (hasHidden || reveal) IconButton(onClick = onReveal) { Icon(if (reveal) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (reveal) "Hide text from the screen" else "Show text from the screen") }
            IconButton(onClick = onCopy, enabled = entries.isNotEmpty()) { Icon(Icons.Outlined.ContentCopy, "Copy") }
            IconButton(onClick = onClear, enabled = entries.isNotEmpty()) { Icon(Icons.Outlined.DeleteSweep, "Clear") }
        }
        if (entries.isEmpty()) PanelEmpty(if (rs == null) "Run the script to see what it writes here." else "The script wrote nothing. Use console.log(...) to show values.")
        else LazyColumn(Modifier.fillMaxSize(), state = listState) {
            items(entries) { e ->
                val color = levelColor(e.level)
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).clickable(enabled = e.line > 0) { onJump(e.line) }) {
                    Text("+%.1fs".format(e.atMs / 1000.0), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = cs.onSurfaceVariant.copy(alpha = 0.7f), modifier = Modifier.width(46.dp))
                    Box(Modifier.padding(end = 8.dp).width(3.dp).height(16.dp).background(color, RoundedCornerShape(2.dp)))
                    Text(
                        if (reveal) e.text else e.shown, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = color,
                        fontStyle = if (e.level == LogLevel.SYSTEM) FontStyle.Italic else FontStyle.Normal, modifier = Modifier.weight(1f)
                    )
                    if (e.line > 0) Text("L${e.line}", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = cs.primary, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun ProblemsTab(problems: List<ScriptProblem>, runtime: ScriptProblem?, kind: OutcomeKind?, detail: String?, onJump: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val mode = themeMode()
    val shown = problems.filter { it.level != ProblemLevel.INFO }
    if (shown.isEmpty() && runtime == null) { PanelEmpty("No problems found. Checked as you type."); return }
    LazyColumn(Modifier.fillMaxSize()) {
        if (runtime != null || (kind != null && kind != OutcomeKind.FINISHED && kind != OutcomeKind.STOPPED && kind != OutcomeKind.CANCELLED && detail != null)) {
            item {
                ProblemRow(Icons.Outlined.ErrorOutline, Semantic.danger(mode), "Last run: " + (detail ?: runtime?.message ?: ""), "", runtime?.line ?: 0, onJump)
            }
        }
        items(shown) { p ->
            ProblemRow(
                if (p.isError) Icons.Outlined.ErrorOutline else Icons.Outlined.Warning,
                if (p.isError) Semantic.danger(mode) else Semantic.warn(mode), p.message, p.hint, p.line, onJump
            )
        }
    }
}

@Composable
private fun ProblemRow(icon: ImageVector, color: Color, message: String, hint: String, line: Int, onJump: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(enabled = line > 0) { onJump(line) }.padding(horizontal = 12.dp, vertical = 6.dp)) {
        Icon(icon, null, tint = color, modifier = Modifier.size(18.dp).padding(top = 2.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(message, style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
            if (hint.isNotBlank()) Text(hint, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        if (line > 0) Text("Line $line", style = MaterialTheme.typography.labelMedium, color = cs.primary, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun VariablesTab(rs: savah.assistant.script.ScriptRunState?, reveal: Boolean, onReveal: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val mode = themeMode()
    val pause = rs?.pause
    val vars = (rs?.vars ?: emptyList()).filter { it.origin != VarOrigin.SYSTEM }
    if (pause == null && vars.isEmpty()) { PanelEmpty(if (rs == null) "Run the script to see its variables here. In a debug run you also see the script's own values when it pauses." else "The script did not set any variables."); return }
    LazyColumn(Modifier.fillMaxSize()) {
        if (pause != null) {
            item { Text("Where the script is (line ${pause.line})", style = MaterialTheme.typography.labelLarge, color = cs.primary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) }
            if (pause.locals.isEmpty()) item { Text("Nothing declared yet at this point.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp)) }
            items(pause.locals) { l ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)) {
                    Text(l.name, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = cs.tertiary, modifier = Modifier.width(110.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(l.value, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = cs.onSurface, modifier = Modifier.weight(1f))
                }
            }
        }
        if (vars.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Variables", style = MaterialTheme.typography.labelLarge, color = cs.primary, modifier = Modifier.weight(1f))
                    if (vars.any { it.tainted || it.masked }) IconButton(onClick = onReveal) { Icon(if (reveal) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, "Show or hide hidden values") }
                }
            }
            items(vars) { v ->
                val hidden = (v.tainted || v.masked) && !reveal
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(v.name, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = cs.tertiary, modifier = Modifier.width(110.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (hidden) "•••••" else v.value, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = cs.onSurface, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val tag = when {
                        v.origin == VarOrigin.SCREEN || v.tainted -> "from screen" to Semantic.warn(mode)
                        v.scope != null -> (if (v.scope == savah.assistant.core.VarScope.GLOBAL) "shared" else "saved") to cs.primary
                        else -> "this run" to cs.onSurfaceVariant
                    }
                    Text(tag.first, style = MaterialTheme.typography.labelSmall, color = tag.second, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun TraceTab(rs: savah.assistant.script.ScriptRunState?, onJump: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val mode = themeMode()
    val trace = rs?.trace ?: emptyList()
    if (trace.isEmpty()) { PanelEmpty(if (rs == null) "Run the script to see every call it made to the phone, with how long each took." else "The script did not call the phone."); return }
    LazyColumn(Modifier.fillMaxSize()) {
        items(trace) { t ->
            val (icon, color) = when (t.result) {
                1 -> Icons.Outlined.CheckCircle to Semantic.ok(mode)
                2 -> Icons.Outlined.ErrorOutline to Semantic.danger(mode)
                else -> Icons.Outlined.SkipNext to cs.onSurfaceVariant
            }
            Row(Modifier.fillMaxWidth().clickable(enabled = t.line > 0) { onJump(t.line) }.padding(horizontal = 12.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = color, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(t.call, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = cs.onSurface, modifier = Modifier.weight(1f))
                Text("L${t.line}", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = cs.primary)
                Text("%d ms".format(t.ms), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = cs.onSurfaceVariant, modifier = Modifier.width(64.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
        }
    }
}

@Composable
private fun StatsTab(rs: savah.assistant.script.ScriptRunState?, limits: savah.assistant.script.ScriptLimits, onLimits: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val lim = limits.clamped()
    val outcome = rs?.outcome
    val ops = outcome?.ops ?: rs?.ops ?: 0L
    val acts = outcome?.actions ?: rs?.actions ?: 0
    @Composable fun meter(label: String, used: Float, text: String) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            Row { Text(label, style = MaterialTheme.typography.labelLarge, color = cs.onSurface, modifier = Modifier.weight(1f)); Text(text, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, fontFamily = FontFamily.Monospace) }
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(progress = { used.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        meter("Operations", ops.toFloat() / lim.maxOps.toFloat(), "%,d of %,d".format(ops, lim.maxOps))
        meter("Actions (taps, scrolls, launches)", acts.toFloat() / lim.maxActions.toFloat(), "$acts of ${lim.maxActions}")
        if (outcome != null) Text(outcome.detail, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        Text(
            "Limits stop a script that loops forever or does too much. Change them in Limits.",
            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )
        TextButton(onClick = onLimits, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Open limits") }
    }
}

/** Shown above Steps and Canvas while the flow runs its script, so nobody edits steps that are not the ones that run. */
@Composable
fun ScriptActiveNotice(onOpen: () -> Unit, onSwitchBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(cs.tertiaryContainer).padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Code, null, tint = cs.onTertiaryContainer, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("This flow runs its script. These steps are kept but do not run.", style = MaterialTheme.typography.bodySmall, color = cs.onTertiaryContainer, modifier = Modifier.weight(1f))
        TextButton(onClick = onOpen) { Text("Script") }
        TextButton(onClick = onSwitchBack) { Text("Use steps") }
    }
}

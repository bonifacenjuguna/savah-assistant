package savah.assistant.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import savah.assistant.automation.DebugController
import savah.assistant.core.*
import savah.assistant.debug.*

/**
 * The Flow Debugger screens (v0.0.4). All the logic lives in the debug package and is unit-tested; this file only shows it.
 * Text read from the screen is shown masked until the person taps the eye, and is never copied into an export.
 */

private fun fmtMs(ms: Long) = if (ms < 1000) "$ms ms" else "%.1f s".format(ms / 1000.0)

// ---------------------------------------------------------------- launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DebugLaunchSheet(w: Workflow, graph: FlowGraph, canUseDevice: Boolean, onStart: (DebugMode, Scenario, ReplayContext?, List<String>, Boolean) -> Unit, onClose: () -> Unit) {
    var mode by remember { mutableStateOf(DebugMode.SIMULATE) }
    var realVars by remember { mutableStateOf(false) }
    var scenario by remember { mutableStateOf(Scenario.HAPPY) }
    var replay by remember { mutableStateOf<ReplayContext?>(null) }
    var watchText by remember { mutableStateOf("") }
    var explore by remember { mutableStateOf<PathReport?>(null) }
    val choices = remember(w.id) { DebugController.replayChoices(w) }
    val scenarios = listOf(Scenario.HAPPY, Scenario.EMPTY, Scenario.SLOW, Scenario.OFFLINE, Scenario.WRONG_APP, Scenario(name = "Flaky screen", preset = SimPreset.FLAKY))

    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Debug this flow", style = MaterialTheme.typography.titleLarge)
            Text("It starts stopped before the first step. You decide when each step runs.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            DebugMode.values().forEach { m ->
                val enabled = m == DebugMode.SIMULATE || canUseDevice
                Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { mode = m }.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                    RadioButton(selected = mode == m, onClick = { mode = m }, enabled = enabled)
                    Column(Modifier.padding(start = 4.dp)) {
                        Text(m.label, style = MaterialTheme.typography.titleSmall)
                        Text(m.blurb + if (!enabled) " Needs the Automation and Accessibility engines." else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (mode == DebugMode.SIMULATE) {
                Text("Pretend screen", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    scenarios.forEach { s -> FilterChip(selected = scenario.name == s.name, onClick = { scenario = s }, label = { Text(s.name) }) }
                }
                Text(scenario.preset.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (choices.isNotEmpty()) {
                Text("Replay a past run", style = MaterialTheme.typography.titleSmall)
                Text("Forces the same answers the past run got, in the pretend screen. Nothing is repeated on the phone.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = replay == null, onClick = { replay = null }, label = { Text("None") })
                    choices.forEach { c ->
                        val label = java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.getDefault()).format(java.util.Date(c.startedAt)) + if (c.ok) "" else " (failed)"
                        FilterChip(selected = replay === c, onClick = { replay = c; mode = DebugMode.SIMULATE }, label = { Text(label) })
                    }
                }
                replay?.let { if (!it.matches(graph)) Text("The flow has changed since this run. The replay stops following it where they differ.", style = MaterialTheme.typography.bodySmall, color = Semantic.warn(themeMode())) }
            }

            OutlinedTextField(
                value = watchText, onValueChange = { watchText = it.take(120) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text("Watch expression (optional)") }, placeholder = { Text("count > 3") }
            )

            var startPaused by remember { mutableStateOf(Core.store.debugStartPaused) }
            var keepReplay by remember { mutableStateOf(Core.store.debugKeepReplay) }
            var idle by remember { mutableFloatStateOf(Core.store.debugIdleMinutes.toFloat()) }
            SwitchRow("Start stopped before the first step", startPaused) { startPaused = it; Core.store.debugStartPaused = it }
            if (w.vars.isNotEmpty() || savah.assistant.vars.VarRepo.snapshot.globals.isNotEmpty()) {
                if (mode == DebugMode.DEVICE) SwitchRow("Change my real variables", realVars) { realVars = it }
                Text(
                    if (mode == DebugMode.DEVICE && realVars) "This run changes your saved variables for real, like a normal run."
                    else "Your saved variables are copied for this session, so debugging never changes a counter you rely on.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (mode != DebugMode.SIMULATE) SwitchRow("Keep a recording so I can replay this run", keepReplay) { keepReplay = it; Core.store.debugKeepReplay = it }
            Text("Stop a forgotten session after ${idle.toInt()} min", style = MaterialTheme.typography.bodySmall)
            Slider(value = idle, onValueChange = { idle = it }, onValueChangeFinished = { Core.store.debugIdleMinutes = idle.toInt() }, valueRange = 1f..30f, steps = 28)

            OutlinedButton(onClick = { explore = DebugController.explore(w, graph) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.AccountTree, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Explore all paths")
            }
            explore?.let { ExploreSummary(it, graph) }

            Button(
                onClick = { onStart(mode, scenario, replay, listOf(watchText).filter { it.isNotBlank() }, mode == DebugMode.DEVICE && realVars) },
                modifier = Modifier.fillMaxWidth()
            ) { Icon(Icons.Outlined.BugReport, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Start debugging") }
        }
    }
}

@Composable
private fun ExploreSummary(r: PathReport, g: FlowGraph) {
    val mode = themeMode()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("${r.totalPaths} path(s)${if (r.truncated) ", showing ${r.paths.size}" else ""}", style = MaterialTheme.typography.titleSmall)
        r.paths.forEachIndexed { i, p ->
            Text("${i + 1}. ${p.nodeIds.size} nodes · ${fmtMs(p.bestMs)}–${fmtMs(p.worstMs)} · ${p.ending}${p.simulated?.let { " · simulated: $it" } ?: ""}", style = MaterialTheme.typography.bodySmall)
        }
        if (r.unreachable.isNotEmpty()) Text("Never reached: ${r.unreachable.size} node(s)", style = MaterialTheme.typography.bodySmall, color = Semantic.warn(mode))
        if (r.timeoutRisk) Text("The slowest path can take longer than the ${fmtMs(r.timeoutMs)} timeout.", style = MaterialTheme.typography.bodySmall, color = Semantic.danger(mode))
        r.notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        val fatal = r.failureEffects.count { it.fatal }
        if (r.failureEffects.isNotEmpty()) Text("If a step fails: $fatal of ${r.failureEffects.size} stop the flow, the rest carry on.", style = MaterialTheme.typography.bodySmall)
    }
}

// ---------------------------------------------------------------- control bar

/** The strip shown under the editor while a session is open. */
@Composable
fun DebugBar(session: DebugSession, onInspect: () -> Unit, onClose: () -> Unit) {
    val st by session.state.collectAsStateWithLifecycle()
    val mode = themeMode()
    val paused = st.phase == Phase.PAUSED
    val ended = st.phase == Phase.ENDED
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(when { ended -> if (st.end?.ok == true) Semantic.ok(mode) else Semantic.danger(mode); paused -> Semantic.warn(mode); else -> Semantic.ok(mode) }, CircleShape))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("${st.mode.label}${if (st.replaying) " · replay" else ""}", style = MaterialTheme.typography.labelMedium)
                    Text(
                        when {
                            ended -> st.end?.let { if (it.stoppedByYou) "Stopped" else it.detail } ?: "Finished"
                            paused -> st.pause?.let { "${it.reason.label}: ${it.title}" } ?: "Stopped"
                            st.pausePending -> "Will stop before the next step"
                            else -> "Running"
                        }, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }
                Text(fmtMs(st.elapsedMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            st.pause?.warning?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Semantic.warn(mode)) }
            st.pause?.preview?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (ended) {
                    Button(onClick = onInspect) { Text("Review") }
                    OutlinedButton(onClick = { DebugHub.clear(); onClose() }) { Text("Close") }
                } else {
                    val failure = st.pause?.reason == PauseReason.FAILURE
                    if (paused && failure) {
                        Button(onClick = { session.retry() }) { Text("Retry") }
                        OutlinedButton(onClick = { session.skipFailedStep() }) { Text("Skip") }
                    } else if (paused) {
                        FilledIconButton(onClick = { session.resume() }) { Icon(Icons.Outlined.PlayArrow, "Continue") }
                        FilledTonalIconButton(onClick = { session.stepOver() }) { Icon(Icons.Outlined.SkipNext, "Step over") }
                        if (st.pause?.canSkip == true) OutlinedButton(onClick = { session.skipNode() }) { Text("Skip step") }
                        if (st.pause?.canForce == true) {
                            OutlinedButton(onClick = { session.forceBranch(true) }) { Text("Go Yes") }
                            OutlinedButton(onClick = { session.forceBranch(false) }) { Text("Go No") }
                        }
                    } else {
                        FilledTonalIconButton(onClick = { session.requestPause() }, enabled = !st.pausePending) { Icon(Icons.Outlined.Pause, "Pause") }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onInspect) { Icon(Icons.Outlined.BugReport, "Inspect") }
                    IconButton(onClick = { session.abort() }) { Icon(Icons.Outlined.Stop, "Stop", tint = Semantic.danger(mode)) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- inspector

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebugInspectorSheet(session: DebugSession, onPatch: (String, NodePatch) -> Unit, onClose: () -> Unit) {
    val st by session.state.collectAsStateWithLifecycle()
    val trace by session.trace.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Variables", "Watch", "Trace", "Failure", "Breakpoints")
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().heightIn(min = 320.dp, max = 640.dp)) {
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                tabs.forEachIndexed { i, t -> AvTab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }) }
            }
            Box(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 8.dp)) {
                when (tab) {
                    0 -> VariablesTab(session, st)
                    1 -> WatchTab(session, st)
                    2 -> TraceTab(session, st, trace)
                    3 -> FailureTab(st, onPatch)
                    else -> BreakpointsTab(session)
                }
            }
        }
    }
}

@Composable
private fun VariablesTab(session: DebugSession, st: DebugState) {
    var reveal by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<VarInfo?>(null) }
    val paused = st.phase == Phase.PAUSED
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${st.variables.size} variable(s)", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
            TextButton(onClick = { reveal = !reveal }) { Icon(if (reveal) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(if (reveal) "Hide screen text" else "Show screen text") }
        }
        if (st.variables.isEmpty()) Text("Nothing is set yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(st.variables, key = { it.name }) { v ->
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.fillMaxWidth().clickable(enabled = paused && v.origin != VarOrigin.SYSTEM) { edit = v }) {
                    Column(Modifier.padding(10.dp)) {
                        Row {
                            Text("{${v.name}}", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text((v.scope?.let { it.label + (v.type?.let { t -> " · " + t.label } ?: "") + (if (v.readOnly) " · read-only" else "") + " · " } ?: "") + v.origin.name.lowercase().replace('_', ' ') + if (v.tainted) (if (v.masked) " · hidden" else " · from screen") else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(v.shown(reveal), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                        if (v.history.isNotEmpty()) Text("${v.history.size} change(s)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    edit?.let { v ->
        var text by remember(v.name) { mutableStateOf(if (v.tainted) "" else v.value) }
        var declare by remember(v.name) { mutableStateOf(false) }
        val ctxToast = androidx.compose.ui.platform.LocalContext.current
        if (declare) savah.assistant.ui.VarEditorSheet(
            VarDecl(v.name, savah.assistant.vars.VarRules.guessType(if (v.tainted) "" else v.value), if (v.tainted) "" else v.value), VarScope.GLOBAL, "", true, emptyList(),
            savah.assistant.vars.VarRepo.snapshot.globals.map { it.decl.name },
            { d, _, _ -> val err = savah.assistant.vars.VarRepo.createGlobal(d); if (err != null) android.widget.Toast.makeText(ctxToast, err, android.widget.Toast.LENGTH_LONG).show() else { declare = false; edit = null } },
            { declare = false }
        )
        AlertDialog(
            onDismissRequest = { edit = null }, title = { Text("Change {${v.name}}") },
            text = { OutlinedTextField(text, { text = it.take(FlowVars.MAX_VALUE) }, label = { Text("New value") }, supportingText = { Text(if (v.type != null) "Must be ${savah.assistant.vars.VarRules.needs(v.type)}. Only for this session." else "Only for this session. The flow itself is not changed. Save as global applies from the next run.") }) },
            confirmButton = { TextButton(onClick = { session.setVariable(v.name, text); edit = null }) { Text("Set") } },
            dismissButton = {
                Row {
                    if (v.scope == null) TextButton(onClick = { declare = true }) { Text("Save as global") }
                    TextButton(onClick = { edit = null }) { Text("Cancel") }
                }
            }
        )
    }
}

@Composable
private fun WatchTab(session: DebugSession, st: DebugState) {
    var text by remember { mutableStateOf("") }
    var list by remember { mutableStateOf(session.watches()) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(text, { text = it.take(120) }, Modifier.weight(1f), singleLine = true, label = { Text("Expression") }, placeholder = { Text("n + 1, price contains USD, len(name)") })
            IconButton(onClick = {
                if (WatchExpr.isValid(text)) { list = (list + text.trim()).distinct(); session.setWatches(list); text = "" }
            }, enabled = WatchExpr.isValid(text)) { Icon(Icons.Outlined.Add, "Add watch") }
        }
        if (st.watches.isEmpty()) Text("Watches update at every stop and show a mark when the value changed.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        st.watches.forEach { w ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(w.expr, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    val shown = when { w.value.isError -> w.value.error!!; w.value.tainted -> VarInfo.MASK; else -> w.value.text }
                    Text(shown + if (w.changed) "  ●" else "", style = MaterialTheme.typography.titleSmall)
                }
                IconButton(onClick = { list = list - w.expr; session.setWatches(list) }) { Icon(Icons.Outlined.Close, "Remove") }
            }
        }
    }
}

@Composable
private fun TraceTab(session: DebugSession, st: DebugState, trace: List<TraceEvent>) {
    val ctx = LocalContext.current
    Column {
        Row {
            Text("${trace.size} event(s)", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
            TextButton(onClick = {
                val text = DebugExport.trace(st, trace, anonymise = true)
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share trace"))
            }) { Icon(Icons.Outlined.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Share") }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp), reverseLayout = true) {
            items(trace.asReversed(), key = { it.seq }) { e ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text("+%.2fs".format(e.atMs / 1000.0), Modifier.width(60.dp), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column {
                        Text("${e.kind.label} · ${e.title}", style = MaterialTheme.typography.bodySmall, fontWeight = if (e.kind == TraceKind.FAILURE) FontWeight.Bold else FontWeight.Normal)
                        if (e.detail.isNotBlank()) Text(e.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun FailureTab(st: DebugState, onPatch: (String, NodePatch) -> Unit) {
    val report = st.pause?.failure ?: st.end?.failure
    if (report == null) { Text("Nothing has failed.", color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(report.title, style = MaterialTheme.typography.titleMedium)
        Text(report.what, style = MaterialTheme.typography.bodyMedium)
        Text("Likely causes", style = MaterialTheme.typography.titleSmall)
        report.causes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        if (report.observed.isNotEmpty()) {
            Text("What Savah saw", style = MaterialTheme.typography.titleSmall)
            report.observed.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        }
        if (report.fixes.isNotEmpty()) {
            Text("Things to try", style = MaterialTheme.typography.titleSmall)
            report.fixes.forEach { f ->
                val id = report.nodeId
                if (f.patch != null && id != null) OutlinedButton(onClick = { onPatch(id, f.patch) }, modifier = Modifier.fillMaxWidth()) { Text(f.label) }
                else Text("• ${f.label}", style = MaterialTheme.typography.bodySmall)
            }
            Text("A button above changes the flow itself. This session keeps running on the copy it started with.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun BreakpointsTab(session: DebugSession) {
    var set by remember { mutableStateOf(session.breakpoints()) }
    fun update(s: BreakpointSet) { set = s; session.setBreakpoints(s); DebugController.saveBreakpoints(session.flow.id, s) }
    val nodes = session.graph.nodes.filter { it.kind != NodeKind.TRIGGER }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            SwitchRow("Stop when a step fails", set.onFailure) { update(set.copy(onFailure = it)) }
            SwitchRow("Stop before risky taps (pay, delete, send…)", set.beforeRisky) { update(set.copy(beforeRisky = it)) }
            SwitchRow("Stop at every condition", set.onEveryCondition) { update(set.copy(onEveryCondition = it)) }
            Text("Step breakpoints", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        }
        items(nodes, key = { it.id }) { n ->
            Row(Modifier.fillMaxWidth().clickable { update(set.toggle(n.id)) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = set.has(n.id), onCheckedChange = { update(set.toggle(n.id)) })
                Text(NodeNaming.title(n), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = value, onCheckedChange = onChange)
    }
}

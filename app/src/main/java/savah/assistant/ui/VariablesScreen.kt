package savah.assistant.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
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
import savah.assistant.backup.BackupCategory
import savah.assistant.backup.BackupManager
import savah.assistant.core.*
import savah.assistant.security.AppLock
import savah.assistant.security.Biometrics
import savah.assistant.security.StepUp
import savah.assistant.vars.*

/** Lets any screen open the Variable Manager: VariablesNav.open() or VariablesNav.open("count"). MainActivity sets [go]. */
object VariablesNav {
    var go: (() -> Unit)? = null
    var focusName by mutableStateOf<String?>(null)
    fun open(name: String? = null) { focusName = name; go?.invoke() }
}

/** One variable in the list: a global, or a local of one flow. */
private class VRow(val scope: VarScope, val flow: Workflow?, val decl: VarDecl, val state: VarState) {
    val key: String get() = (flow?.id ?: "") + "/" + decl.name
    val masked: Boolean get() = decl.masked || state.screen
}

private fun valueText(r: VRow, reveal: Boolean): String =
    if (r.masked && !reveal) (if (r.state.value.isEmpty()) "(empty)" else "•••••") else VarRules.show(r.decl.type, r.state.value)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VariablesScreen(onBack: () -> Unit, onGo: (Dest) -> Unit) {
    val ctx = LocalContext.current
    val mode = themeMode()
    val snap by VarRepo.state.collectAsStateWithLifecycle()
    val flows by Core.workflows.collectAsStateWithLifecycle()
    val live by Core.liveRunVars.collectAsStateWithLifecycle()
    val activeId by Core.activeWorkflowId.collectAsStateWithLifecycle()
    val activity = remember(ctx) { Biometrics.activityOf(ctx) }
    fun toast(m: String) = Toast.makeText(ctx, m, Toast.LENGTH_LONG).show()
    fun gated(reason: String, block: () -> Unit) { if (activity != null) AppLock.stepUp(activity, StepUp.VARIABLES, reason, block) else block() }
    fun gateFlow(f: Workflow?, reason: String, block: () -> Unit) { if (f != null && f.guarded && activity != null) AppLock.guardFlow(activity, reason, block) else block() }

    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var scopeFilter by remember { mutableStateOf<VarScope?>(null) }
    var openKey by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<VRow?>(null) }
    var deleting by remember { mutableStateOf<VRow?>(null) }
    var menu by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }

    val rows = remember(snap, flows) {
        val g = snap.globals.map { VRow(VarScope.GLOBAL, null, it.decl, it.state) }
        val l = flows.flatMap { f -> f.vars.map { d ->
            VRow(VarScope.LOCAL, f, d, snap.locals[f.id]?.get(d.name)?.takeIf { d.persist } ?: VarState(VarRules.safeInitial(d)))
        } }
        g + l
    }
    val uses = remember(flows) { flows.associate { it.id to VarUsage.uses(it) } }
    fun usedIn(r: VRow): List<Pair<Workflow, VarUse>> =
        if (r.scope == VarScope.LOCAL) listOfNotNull(r.flow?.let { f -> uses[f.id]?.get(r.decl.name)?.let { f to it } })
        else flows.filter { f -> f.vars.none { it.name == r.decl.name } }.mapNotNull { f -> uses[f.id]?.get(r.decl.name)?.let { f to it } }

    // another screen asked to open one variable
    val focus = VariablesNav.focusName
    LaunchedEffect(focus, rows) {
        if (focus != null) { rows.firstOrNull { it.decl.name == focus }?.let { openKey = it.key }; VariablesNav.focusName = null }
    }

    val q = query.trim()
    val shown = rows.filter { r ->
        (scopeFilter == null || r.scope == scopeFilter) &&
            (q.isEmpty() || r.decl.name.contains(q, true) || r.decl.description.contains(q, true) || r.decl.type.label.contains(q, true) || r.flow?.name?.contains(q, true) == true)
    }
    val open = rows.firstOrNull { it.key == openKey }

    // ---- actions
    fun create(d: VarDecl, sc: VarScope, flowId: String) {
        if (sc == VarScope.GLOBAL) { VarRepo.createGlobal(d)?.let { toast(it) } ?: run { creating = false } }
        else {
            val f = flows.firstOrNull { it.id == flowId } ?: return
            gateFlow(f, "Add a variable to \"${f.name}\"") { Core.saveWorkflow(f.copy(vars = f.vars + d)); creating = false }
        }
    }
    fun update(r: VRow, d: VarDecl) {
        val renamed = d.name != r.decl.name
        if (r.scope == VarScope.GLOBAL) {
            val affected = if (renamed) VarUsage.flowsUsingGlobal(r.decl.name, flows) else emptyList()
            val go = {
                val err = if (renamed) VarRepo.renameGlobal(r.decl.name, d.name, updateFlows = true) else null
                val err2 = err ?: VarRepo.updateGlobal(d.name, d)
                if (err2 != null) toast(err2) else editing = null
            }
            val guarded = affected.firstOrNull { it.guarded }
            if (guarded != null && activity != null) AppLock.guardFlow(activity, "Update protected flows with the new name", go) else go()
        } else {
            val f = r.flow ?: return
            gateFlow(f, "Change a variable of \"${f.name}\"") {
                var nf = if (renamed) VarUsage.rename(f, r.decl.name, d.name) else f
                nf = nf.copy(vars = nf.vars.map { if (it.name == d.name) d else it })
                Core.saveWorkflow(nf); editing = null
            }
        }
    }
    fun delete(r: VRow) {
        if (r.scope == VarScope.GLOBAL) { VarRepo.deleteGlobal(r.decl.name); deleting = null; openKey = null }
        else {
            val f = r.flow ?: return
            gateFlow(f, "Remove a variable from \"${f.name}\"") { Core.saveWorkflow(f.copy(vars = f.vars.filterNot { it.name == r.decl.name })); deleting = null; openKey = null }
        }
    }
    fun applyValue(r: VRow, raw: String): String? {
        var result: String? = null
        val go = { result = VarRepo.setValue(r.scope, r.flow?.id.orEmpty(), r.decl.name, raw) }
        if (r.masked) gated("Change the hidden variable {${r.decl.name}}", go) else go()
        return result
    }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Variables", onBack) {
            IconButton(onClick = { creating = true }) { Icon(Icons.Outlined.Add, "New variable") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Export variables") }, leadingIcon = { Icon(Icons.Outlined.IosShare, null) }, onClick = {
                        menu = false
                        val go = {
                            try { ctx.startActivity(BackupManager.share(ctx, BackupManager.create(ctx, setOf(BackupCategory.VARIABLES), null, null))) }
                            catch (e: Exception) { toast(e.message ?: "Could not export.") }
                        }
                        if (activity != null) AppLock.stepUp(activity, StepUp.EXPORT, "Export your variables", go) else go()
                    })
                    DropdownMenuItem(text = { Text("Import from a backup") }, leadingIcon = { Icon(Icons.Outlined.FileOpen, null) }, onClick = { menu = false; onGo(Dest.BACKUP) })
                    DropdownMenuItem(text = { Text("Reset all to starting values") }, leadingIcon = { Icon(Icons.Outlined.Refresh, null) }, onClick = { menu = false; confirmReset = true })
                    DropdownMenuItem(text = { Text("Clear change history") }, leadingIcon = { Icon(Icons.Outlined.History, null) }, onClick = { menu = false; VarRepo.clearHistory() })
                }
            }
        }
        val issues = remember(snap, flows) { VarHealth.check(snap.globals, flows) }
        val serious = issues.count { it.severity != VarSeverity.INFO }
        ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
            AvTab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Variables") })
            AvTab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(if (activeId != null) "Live ●" else "Live") })
            AvTab(selected = tab == 2, onClick = { tab = 2 }, text = { Text(if (serious > 0) "Check ($serious)" else "Check") })
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            when (tab) {
                0 -> {
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        query, { query = it }, singleLine = true, placeholder = { Text("Search variables") }, modifier = Modifier.fillMaxWidth(),
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "Clear search") } }
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(scopeFilter == null, { scopeFilter = null }, { Text("All ${rows.size}") })
                        FilterChip(scopeFilter == VarScope.GLOBAL, { scopeFilter = if (scopeFilter == VarScope.GLOBAL) null else VarScope.GLOBAL }, { Text("Global ${rows.count { it.scope == VarScope.GLOBAL }}") },
                            leadingIcon = { Icon(Icons.Outlined.Public, null, Modifier.size(16.dp)) })
                        FilterChip(scopeFilter == VarScope.LOCAL, { scopeFilter = if (scopeFilter == VarScope.LOCAL) null else VarScope.LOCAL }, { Text("Local ${rows.count { it.scope == VarScope.LOCAL }}") },
                            leadingIcon = { Icon(Icons.Outlined.AccountTree, null, Modifier.size(16.dp)) })
                    }
                    if (rows.isEmpty()) {
                        EmptyState(VariablesIcon, "No variables yet",
                            "A variable remembers a value: a count, a price read from the screen, a yes or no. Global ones are shared by every flow. Local ones belong to one flow.",
                            "New variable", onAction = { creating = true })
                        Box(Modifier.fillMaxWidth().offset(y = (-18).dp), Alignment.Center) {
                            TextButton(onClick = { toast("Added ${VarExamples.add()} example variables") }) { Text("Add examples") }
                        }
                    }
                    else if (shown.isEmpty()) EmptyState(Icons.Outlined.SearchOff, "No matching variables", "Nothing matches your search or filter.", "Clear", onAction = { query = ""; scopeFilter = null })

                    val groups = shown.groupBy { it.flow?.id.orEmpty() }
                    groups[""]?.let { list ->
                        SectionHeader("Global")
                        Group { list.sortedBy { it.decl.name.lowercase() }.forEachIndexed { i, r -> if (i > 0) RowDivider(); VarListRow(r, usedIn(r).size, mode) { openKey = r.key } } }
                    }
                    groups.filterKeys { it.isNotEmpty() }.entries.sortedBy { e -> e.value.first().flow?.name?.lowercase() }.forEach { (_, list) ->
                        SectionHeader("Local · ${list.first().flow?.name.orEmpty().ifBlank { "Untitled" }}")
                        Group { list.sortedBy { it.decl.name.lowercase() }.forEachIndexed { i, r -> if (i > 0) RowDivider(); VarListRow(r, usedIn(r).size, mode) { openKey = r.key } } }
                    }
                    if (rows.isNotEmpty()) Caption("Temporary variables, made by a Set variable or Read text step, are not listed here. They exist only while a flow runs; see the Live tab.", Modifier.padding(top = 8.dp))
                }
                1 -> LiveTab(rows, live, flows.firstOrNull { it.id == activeId }?.name, mode) { openKey = it.key }
                else -> CheckTab(issues, mode) { i -> rows.firstOrNull { it.decl.name == i.name && (i.flowId.isEmpty() || it.flow?.id == i.flowId) }?.let { openKey = it.key; tab = 0 } }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    // ---- sheets and dialogs
    open?.let { r ->
        VarDetailSheet(
            r, usedIn(r), activeId != null, ::gated,
            onSetValue = { applyValue(r, it) },
            onEdit = { editing = r }, onReset = { VarRepo.reset(r.scope, r.flow?.id.orEmpty(), r.decl)?.let { toast(it) } },
            onDelete = { deleting = r },
            onMakeGlobal = { f -> gateFlow(f, "Make a variable of \"${f.name}\" global") { VarRepo.promoteLocal(f, r.decl.name)?.let { toast(it) } ?: run { openKey = null } } },
            onClose = { openKey = null }
        )
    }
    if (creating) VarEditorSheet(null, scopeFilter ?: VarScope.GLOBAL, "", false, flows, snap.globals.map { it.decl.name }, { d, sc, fid -> create(d, sc, fid) }, { creating = false })
    editing?.let { r -> VarEditorSheet(r.decl, r.scope, r.flow?.id.orEmpty(), true, flows, snap.globals.map { it.decl.name }, { d, _, _ -> update(r, d) }, { editing = null }) }
    deleting?.let { r ->
        val users = usedIn(r)
        AlertDialog(
            onDismissRequest = { deleting = null }, title = { Text("Delete {${r.decl.name}}?") },
            text = {
                Text(
                    if (users.isEmpty()) "Its value is lost. No flow uses it."
                    else "Its value is lost. ${users.joinToString(", ") { "\"${it.first.name}\"" }} ${if (users.size == 1) "uses" else "use"} it and will then treat {${r.decl.name}} as an ordinary temporary variable that starts empty.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = { TextButton(onClick = { delete(r) }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }
        )
    }
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false }, title = { Text("Reset every variable?") },
        text = { Text("Each saved variable goes back to its starting value. Read-only and hidden ones too.") },
        confirmButton = {
            TextButton(onClick = {
                confirmReset = false
                gated("Reset all variables") { rows.filter { it.scope == VarScope.GLOBAL || it.decl.persist }.forEach { VarRepo.reset(it.scope, it.flow?.id.orEmpty(), it.decl) } }
            }) { Text("Reset") }
        },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } }
    )
}

@Composable
private fun VarListRow(r: VRow, usedBy: Int, mode: ThemeMode, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(cs.secondaryContainer), Alignment.Center) {
            Icon(r.decl.type.icon(), null, Modifier.size(20.dp), tint = cs.primary)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text("{${r.decl.name}}", style = MaterialTheme.typography.bodyLarge, color = cs.onSurface, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val bits = buildList {
                add(r.decl.type.label)
                if (r.decl.readOnly) add("read-only")
                if (r.masked) add("hidden")
                if (r.decl.allowScreen) add("screen text")
                if (r.scope == VarScope.LOCAL && !r.decl.persist) add("resets each run")
                add(if (usedBy == 0) "not used" else "used by $usedBy flow${if (usedBy == 1) "" else "s"}")
            }
            Text(bits.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (r.decl.description.isNotBlank()) Text(r.decl.description, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        Text(valueText(r, false), style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 110.dp))
    }
}

// ------------------------------------------------------------------ Live tab

@Composable
private fun LiveTab(rows: List<VRow>, live: List<Core.LiveVar>, running: String?, mode: ThemeMode, onOpen: (VRow) -> Unit) {
    var reveal by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    SectionHeader(if (running != null) "Running now: $running" else "Nothing is running")
    if (running == null) Caption("Temporary variables exist only while a flow runs. Start a flow to watch its variables change here. Saved variables below show the last change.")
    else {
        val temp = live.filter { !it.saved }
        Group {
            if (temp.isEmpty()) ListRow("No temporary variables yet", "A Set variable or Read text step makes one")
            temp.forEachIndexed { i, v ->
                if (i > 0) RowDivider()
                ListRow("{${v.name}}", if (v.masked && !reveal) "•••••" else v.value.ifEmpty { "(empty)" }.take(80))
            }
        }
        if (live.any { it.masked }) TextButton(onClick = { reveal = !reveal }) {
            Icon(if (reveal) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(if (reveal) "Hide screen text" else "Show screen text")
        }
        Caption("Shown only on this screen while the flow runs. Nothing here is saved or exported.")
    }
    SectionHeader("Recently changed")
    val changed = rows.filter { it.state.at > 0L }.sortedByDescending { it.state.at }.take(12)
    if (changed.isEmpty()) Caption("No saved variable has changed yet.")
    else Group {
        changed.forEachIndexed { i, r ->
            if (i > 0) RowDivider()
            ListRow("{${r.decl.name}}", "${valueText(r, false)} · ${agoText(r.state.at)}${r.state.by.takeIf { it.isNotBlank() }?.let { " · by $it" }.orEmpty()}", onClick = { onOpen(r) })
        }
    }
}

// ------------------------------------------------------------------ Check tab

@Composable
private fun CheckTab(issues: List<VarIssue>, mode: ThemeMode, onOpen: (VarIssue) -> Unit) {
    if (issues.isEmpty()) {
        EmptyState(Icons.Outlined.CheckCircle, "No problems found", "Every flow uses variables that exist, with values they accept.")
        return
    }
    val cs = MaterialTheme.colorScheme
    Caption("Mistakes like these only show up when a flow runs. Tap one to open the variable.", Modifier.padding(top = 12.dp))
    Group(Modifier.padding(top = 8.dp)) {
        issues.forEachIndexed { i, it ->
            if (i > 0) RowDivider()
            val color = when (it.severity) { VarSeverity.PROBLEM -> Semantic.danger(mode); VarSeverity.WARNING -> Semantic.warn(mode); VarSeverity.INFO -> cs.onSurfaceVariant }
            Row(Modifier.fillMaxWidth().clickable(enabled = it.name.isNotEmpty()) { onOpen(it) }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.Top) {
                Icon(if (it.severity == VarSeverity.INFO) Icons.Outlined.Info else Icons.Outlined.Warning, null, Modifier.size(20.dp), tint = color)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(it.title, style = MaterialTheme.typography.titleSmall)
                    Text(it.detail, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ detail

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VarDetailSheet(
    r: VRow, usedIn: List<Pair<Workflow, VarUse>>, someFlowRunning: Boolean, gated: (String, () -> Unit) -> Unit,
    onSetValue: (String) -> String?, onEdit: () -> Unit, onReset: () -> Unit, onDelete: () -> Unit, onMakeGlobal: (Workflow) -> Unit, onClose: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val d = r.decl
    var reveal by remember(r.key) { mutableStateOf(false) }
    var draft by remember(r.key, r.state.value) { mutableStateOf(if (r.masked) "" else r.state.value) }
    var error by remember(r.key) { mutableStateOf<String?>(null) }
    val editable = r.scope == VarScope.GLOBAL || d.persist

    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("{${d.name}}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Monospace)
                StatusChip(if (r.scope == VarScope.GLOBAL) "Global" else "Local · ${r.flow?.name.orEmpty().take(18)}", cs.primary)
            }
            if (d.description.isNotBlank()) Text(d.description, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)

            SectionHeader("Value")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(valueText(r, reveal), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace)
                if (r.masked && !reveal) TextButton(onClick = { gated("Show the hidden variable {${d.name}}") { reveal = true } }) {
                    Icon(Icons.Outlined.Visibility, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Show")
                }
            }
            Text(
                if (r.state.at > 0L) "Changed ${agoText(r.state.at)}${r.state.by.takeIf { it.isNotBlank() }?.let { " by $it" }.orEmpty()}" else "Never changed since it was made",
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant
            )
            if (someFlowRunning) Text("A flow is running and may change this value while you edit it.", style = MaterialTheme.typography.bodySmall, color = Semantic.warn(themeMode()))
            if (!editable) Text("This one goes back to its starting value at the start of every run, so a value set by hand would not last.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            else {
                VarValueField(d.type, draft, { draft = it; error = null }, "New value", error)
                if (d.readOnly) Text("Read-only for flows. You can still change it here.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Set value", Modifier.weight(1f), enabled = !(r.masked && draft.isEmpty())) { error = onSetValue(draft) }
                    SecondaryButton("Reset", Modifier.weight(1f), Icons.Outlined.Refresh) { onReset() }
                }
            }

            SectionHeader("Rules")
            Group {
                ListRow("Type", d.type.label)
                RowDivider(); ListRow("Starting value", if (d.masked && d.initial.isNotEmpty()) "•••••" else VarRules.show(d.type, d.initial))
                if (d.type == VarType.NUMBER && (d.min != null || d.max != null)) { RowDivider(); ListRow("Allowed range", "${d.min?.let { VarRules.fmt(it) } ?: "any"} to ${d.max?.let { VarRules.fmt(it) } ?: "any"}") }
                if (r.scope == VarScope.LOCAL) { RowDivider(); ListRow("Between runs", if (d.persist) "Keeps its value" else "Resets at the start of every run") }
                RowDivider(); ListRow("Flows may change it", if (d.readOnly) "No, read-only" else "Yes")
                RowDivider(); ListRow("Hidden", if (d.masked) "Yes, never exported" else "No")
                RowDivider(); ListRow("Screen text", if (d.allowScreen) "May hold text read from the screen" else "Refused")
            }

            SectionHeader("Used in")
            if (usedIn.isEmpty()) Caption("No flow uses it yet. Type {${d.name}} in a step, or pick it in a Set variable step.")
            else Group {
                usedIn.forEachIndexed { i, (f, u) ->
                    if (i > 0) RowDivider()
                    ListRow(f.name.ifBlank { "Untitled" }, listOfNotNull(if (u.reads) "reads" else null, if (u.writes) "changes" else null).joinToString(" and "))
                }
            }

            if (r.state.history.isNotEmpty()) {
                SectionHeader("Recent changes")
                Group {
                    r.state.history.forEachIndexed { i, e ->
                        if (i > 0) RowDivider()
                        ListRow(
                            if (e.old != null && e.new != null) "${VarRules.show(d.type, e.old)} → ${VarRules.show(d.type, e.new)}" else "Changed",
                            "${agoText(e.at)}${if (e.by.isNotBlank()) " · ${e.by}" else ""}",
                            trailing = if (e.old != null && editable) ({ TextButton(onClick = { error = onSetValue(e.old) }) { Text("Restore") } }) else null
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Edit rules", Modifier.weight(1f), Icons.Outlined.Edit) { onEdit() }
                if (r.scope == VarScope.LOCAL && r.flow != null) SecondaryButton("Make global", Modifier.weight(1f), Icons.Outlined.Public) { onMakeGlobal(r.flow) }
            }
            DangerButton("Delete", Modifier.fillMaxWidth(), Icons.Outlined.Delete) { onDelete() }
        }
    }
}

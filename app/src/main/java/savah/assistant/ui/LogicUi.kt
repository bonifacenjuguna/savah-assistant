package savah.assistant.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import savah.assistant.core.*
import savah.assistant.logic.*
import savah.assistant.vars.VarRepo
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// The screens for advanced logic (v0.0.5): expressions, condition groups and reusable blocks.
// They reuse the sentence words, rows, groups and sheets of the rest of the editor, so they look like the rest of the app.

private fun declOf(flow: Workflow, name: String): VarDecl? =
    flow.vars.firstOrNull { it.name == name } ?: VarRepo.snapshot.globals.firstOrNull { it.decl.name == name }?.decl

/** Values "Try it" works with: each variable's starting value (never a secret one) and the built-in names. */
private fun sampleVars(flow: Workflow): Map<String, String> {
    val m = LinkedHashMap<String, String>()
    VarRepo.snapshot.globals.forEach { g -> m[g.decl.name] = if (g.decl.masked) "" else g.decl.initial }
    flow.vars.forEach { d -> m[d.name] = if (d.masked) "" else d.initial }
    val today = LocalDate.now()
    m["time"] = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
    m["date"] = today.toString()
    m["weekday"] = today.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.US)
    m["app"] = flow.targetPackage
    m["flow"] = flow.name
    return m
}

private fun tryIt(flow: Workflow, c: Condition): String {
    val env = MapEnv(sampleVars(flow), { n -> declOf(flow, n)?.type }, flow.logic)
    val r = Logic.evaluate(c, env)
    return (if (r.value) "Would be Yes" else "Would be No") + (r.note?.let { " · $it" } ?: "")
}

@Composable
private fun Problems(list: List<LogicIssue>) {
    list.take(4).forEach { i ->
        Text(i.message, style = MaterialTheme.typography.bodySmall, color = if (i.blocking) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}

// ------------------------------------------------------------------------------------ expressions

private val exprSnippets = listOf(" and ", " or ", "not ", " == ", " != ", " >= ", "contains(", "startsWith(", "between(", "isEmpty(", "oneOf(", "matches(", "onScreen(\"", "appActive()", "hour()", "dow()")

/**
 * A word for an expression. It opens a sheet with the text, a live check, quick inserts for variables, functions and blocks, and "Try it".
 * [yesNo] is true for a condition (the answer must be yes or no) and false for a formula that works out a value.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExprWord(flow: Workflow, value: String, placeholder: String, title: String, yesNo: Boolean, onValue: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Word(if (value.isBlank()) placeholder else value.take(60), warn = value.isBlank()) { open = true }
    if (!open) return
    var t by remember { mutableStateOf(value) }
    var result by remember { mutableStateOf<String?>(null) }
    val cs = MaterialTheme.colorScheme
    val problems = remember(t, flow.logic) {
        if (yesNo) Logic.issues(Condition(ConditionType.EXPR, t), flow.targetPackage, flow.logic)
        else Expr.parse(t).let { p -> if (p.ok) emptyList() else listOf(LogicIssue((p.error ?: "Not written correctly.") + if (p.pos >= 0) " (at character ${p.pos + 1})" else "")) }
    }
    ModalBottomSheet(onDismissRequest = { open = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(
                if (yesNo) "Write something that is true or false, like {count} > 3 and contains({title}, \"ok\"). Put text in quotes. Dates in quotes too: \"2026-12-31\"."
                else "Write a formula, like ({price|num} * {qty}) * 1.2 or upper({name}) or if({n} > 3, \"big\", \"small\").",
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
            )
            OutlinedTextField(
                t, { t = it.take(Expr.MAX_LEN); result = null }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 6,
                isError = problems.any { it.blocking }, label = { Text(if (yesNo) "Expression" else "Formula") },
                supportingText = { Text("${t.length}/${Expr.MAX_LEN}") }
            )
            Problems(problems)
            Text("Insert", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                varChoices(flow).forEach { n -> AssistChip(onClick = { t = (t + "{" + n + "}").take(Expr.MAX_LEN) }, label = { Text(n) }) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                exprSnippets.forEach { s -> AssistChip(onClick = { t = (t + s).take(Expr.MAX_LEN) }, label = { Text(s.trim()) }) }
            }
            if (flow.logic.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                flow.logic.forEach { b -> AssistChip(onClick = { t = (t + "@" + b.name + if (b.params.isEmpty()) "" else "(").take(Expr.MAX_LEN) }, label = { Text("@" + b.name) }) }
            }
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                SecondaryButton("Try it", Modifier.weight(1f), Icons.Outlined.PlayArrow, enabled = t.isNotBlank()) {
                    result = if (yesNo) tryIt(flow, Condition(ConditionType.EXPR, t))
                    else Logic.value(t, MapEnv(sampleVars(flow), { n -> declOf(flow, n)?.type }, flow.logic)).let { (v, note) -> if (v != null) "Gives: ${v.ifEmpty { "(empty)" }}" else "Problem: ${note.orEmpty()}" }
                }
                Spacer(Modifier.width(10.dp))
                PrimaryButton("Done", Modifier.weight(1f)) { open = false; onValue(t.trim()) }
            }
            result?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp)) }
            Text("Try it uses each variable's starting value, and treats the screen as not available.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

// ------------------------------------------------------------------------------------ condition groups

private fun startingGroup(value: String): GroupNode = when (val n = ConditionTree.parse(value)) {
    is GroupNode -> n
    null -> ConditionTree.empty()
    else -> GroupNode(GroupOp.ALL, listOf(n))
}

/** A word for a condition group. It reads like "all of 3" and opens the group builder. */
@Composable
internal fun GroupWord(flow: Workflow, value: String, onValue: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val g = remember(value) { ConditionTree.parse(value) as? GroupNode }
    Word(if (g == null || g.items.isEmpty()) "set up the checks" else ConditionTree.phrase(g) + " checks", warn = g == null || g.items.isEmpty()) { open = true }
    if (open) GroupSheet(flow, value, onDismiss = { open = false }) { open = false; onValue(it) }
}

/** The builder for a group of checks: join them with all / any / exactly one / at least N, negate, and nest groups inside groups. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupSheet(flow: Workflow, value: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var root by remember { mutableStateOf(startingGroup(value)) }
    var result by remember { mutableStateOf<String?>(null) }
    val cs = MaterialTheme.colorScheme
    val json = ConditionTree.toJson(root)
    val problems = remember(json, flow.logic) { Logic.issues(Condition(ConditionType.LOGIC, json), flow.targetPackage, flow.logic) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            Text("Condition group", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 4.dp))
            Text(
                "Join several checks into one Yes or No. Groups can hold other groups. A check that needs the screen counts the whole group as No when the screen is not available.",
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 12.dp)
            )
            GroupEditor(root, 0, flow, { root = it; result = null }, null)
            Problems(problems)
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                SecondaryButton("Try it", Modifier.weight(1f), Icons.Outlined.PlayArrow) { result = tryIt(flow, Condition(ConditionType.LOGIC, json)) }
                Spacer(Modifier.width(10.dp))
                PrimaryButton("Done", Modifier.weight(1f)) { onSave(json) }
            }
            result?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp, start = 4.dp)) }
        }
    }
}

@Composable
private fun NotChip(on: Boolean, onToggle: () -> Unit) {
    AssistChip(onClick = onToggle, label = { Text(if (on) "Not ✓" else "Not") })
}

@Composable
private fun GroupEditor(node: GroupNode, depth: Int, flow: Workflow, onChange: (GroupNode) -> Unit, onRemove: (() -> Unit)?) {
    val cs = MaterialTheme.colorScheme
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Int?>(null) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (depth % 2 == 0) cs.surfaceContainer else cs.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(top = if (depth == 0) 0.dp else 8.dp)
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PickWord(
                    if (node.op == GroupOp.MIN) "At least ${node.min} of these" else node.op.label, GroupOp.entries,
                    { if (it == GroupOp.MIN) "At least N of these" else it.label }
                ) { onChange(node.copy(op = it, min = if (it == GroupOp.MIN) node.min.coerceIn(1, maxOf(1, node.items.size)) else node.min)) }
                if (node.op == GroupOp.MIN) {
                    Spacer(Modifier.width(8.dp))
                    TextWord(node.min.toString(), "1", "How many must be true", true, shown = "N = ${node.min}", numeric = true) { onChange(node.copy(min = (it.toIntOrNull() ?: 1).coerceIn(1, 40))) }
                }
                Spacer(Modifier.weight(1f))
                NotChip(node.negate) { onChange(node.copy(negate = !node.negate)) }
                if (onRemove != null) IconButton(onClick = onRemove) { Icon(Icons.Outlined.Delete, "Remove this group") }
            }
            if (node.items.isEmpty()) Text("Nothing here yet.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
            node.items.forEachIndexed { i, child ->
                fun replace(n: LogicNode) = onChange(node.copy(items = node.items.toMutableList().also { it[i] = n }))
                fun remove() = onChange(node.copy(items = node.items.filterIndexed { k, _ -> k != i }))
                when (child) {
                    is GroupNode -> GroupEditor(child, depth + 1, flow, { replace(it) }) { remove() }
                    is LeafNode -> Row(Modifier.fillMaxWidth().clickable { editing = i }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text((if (child.negate) "not · " else "") + Logic.title(child.cond), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        NotChip(child.negate) { replace(child.copy(negate = !child.negate)) }
                        IconButton(onClick = { remove() }) { Icon(Icons.Outlined.Close, "Remove this check") }
                        if (editing == i) LeafDialog(child.cond, flow, { editing = null }) { replace(child.copy(cond = it)); editing = null }
                    }
                    is RefNode -> Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        val usable = flow.logic.filter { it.params.isEmpty() }.map { it.name }
                        PickWord("@" + child.name, usable, { "@$it" }) { replace(child.copy(name = it)) }
                        Text("  saved group", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        Spacer(Modifier.weight(1f))
                        NotChip(child.negate) { replace(child.copy(negate = !child.negate)) }
                        IconButton(onClick = { remove() }) { Icon(Icons.Outlined.Close, "Remove this reference") }
                    }
                }
            }
            val full = ConditionTree.size(node) >= ConditionTree.MAX_NODES
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = { adding = true }, enabled = !full, label = { Text("Add check") }, leadingIcon = { Icon(Icons.Outlined.Add, null) })
                AssistChip(onClick = { onChange(node.copy(items = node.items + ConditionTree.empty())) }, enabled = !full && depth < ConditionTree.MAX_DEPTH - 1, label = { Text("Add group") })
                val reusable = flow.logic.filter { it.params.isEmpty() }
                if (reusable.isNotEmpty()) AssistChip(onClick = { onChange(node.copy(items = node.items + RefNode(reusable.first().name))) }, enabled = !full, label = { Text("Use saved group") })
            }
        }
    }
    if (adding) LeafDialog(Condition(ConditionType.VAR_EQUALS, ""), flow, { adding = false }) { onChange(node.copy(items = node.items + LeafNode(it))); adding = false }
}

/** Edits one check inside a group: any condition kind, with its value. */
@Composable
private fun LeafDialog(initial: Condition, flow: Workflow, onDismiss: () -> Unit, onSave: (Condition) -> Unit) {
    var c by remember { mutableStateOf(initial) }
    val problems = remember(c, flow.logic) { Logic.issues(c, flow.targetPackage, flow.logic) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Check") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PickWord(c.type.phrase(), ConditionType.entries.filter { it != ConditionType.LOGIC }, { it.phrase() }) { nt ->
                    c = c.copy(type = nt, value = if (nt.isVariableCheck == c.type.isVariableCheck && nt != ConditionType.EXPR && c.type != ConditionType.EXPR && nt != ConditionType.APP_ACTIVE && c.type != ConditionType.APP_ACTIVE) c.value else "")
                }
                Spacer(Modifier.height(10.dp))
                if (c.type.isVariableCheck) {
                    val nm = c.value.substringBefore('=', ""); val ex = c.value.substringAfter('=', "")
                    VarWord(flow, nm, "variable") { c = c.copy(value = it.filter { ch -> ch.isLetterOrDigit() || ch == '_' }.take(24) + "=" + ex) }
                    if (c.type != ConditionType.VAR_EMPTY && c.type != ConditionType.VAR_NOT_EMPTY) {
                        OutlinedTextField(ex, { c = c.copy(value = nm + "=" + it.take(120)) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            label = { Text(expectedLabel(c.type)) })
                    }
                } else if (c.type == ConditionType.EXPR) {
                    OutlinedTextField(c.value, { c = c.copy(value = it.take(Expr.MAX_LEN)) }, minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth(), label = { Text("Expression") })
                } else {
                    OutlinedTextField(c.value, { c = c.copy(value = it.take(120)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        label = { Text(if (c.type == ConditionType.APP_ACTIVE) "App package (empty = this flow's app)" else "Label or text") })
                }
                Problems(problems)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(c) }) { Text("Done") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun expectedLabel(t: ConditionType) = when (t) {
    ConditionType.VAR_BETWEEN -> "Range, like 10..20"
    ConditionType.VAR_IN_LIST -> "Values, like a, b, c"
    ConditionType.VAR_MATCHES -> "Pattern for the whole value"
    else -> "Value to compare with"
}

// ------------------------------------------------------------------------------------ reusable blocks

/** The flow's reusable condition groups and expressions: list, add, edit, remove. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LogicBlocksSheet(full: Workflow, onChange: (List<LogicBlock>) -> Unit, onClose: () -> Unit) {
    var editing by remember { mutableStateOf<LogicBlock?>(null) }
    var adding by remember { mutableStateOf(false) }
    val nodes = full.graph?.nodes.orEmpty()
    val used = remember(full) {
        val formulas = nodes.mapNotNull { it.step }.filter { it.action == ActionType.SET_VAR }
            .mapNotNull { FlowVars.split(it.target)?.second?.trimStart()?.takeIf { v -> v.startsWith("=") }?.substring(1) }
        Logic.usedBlocks(nodes.mapNotNull { it.condition }, formulas, full.logic)
    }
    val blockProblems = remember(full.logic, used) { Logic.blockIssues(full.logic, used).filter { it.blocking } }
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            Text("Logic blocks", style = MaterialTheme.typography.titleLarge)
            Caption("Write a check or a formula once and use it in many places. A condition group is used from any group as \"Use saved group\". An expression can take values, and is used in expressions as @name or @name(a, b). Blocks are saved with the flow, so they come along when you copy, back up or share it.")
            SectionHeader("Blocks")
            if (full.logic.isEmpty()) Caption("None yet.")
            else Group {
                full.logic.forEachIndexed { i, b ->
                    if (i > 0) RowDivider()
                    ListRow(
                        "@" + b.name + if (b.params.isEmpty()) "" else "(" + b.params.joinToString(", ") + ")",
                        b.kind.label + (if (b.description.isNotBlank()) " · " + b.description else "") + if (b.name in used) "" else " · not used yet",
                        icon = Icons.Outlined.AccountTree, onClick = { editing = b },
                        trailing = { IconButton(onClick = { onChange(full.logic.filterNot { it.name == b.name }) }) { Icon(Icons.Outlined.Delete, "Remove @${b.name}") } }
                    )
                }
            }
            Problems(blockProblems)
            Spacer(Modifier.height(10.dp))
            PrimaryButton("New logic block", Modifier.fillMaxWidth(), Icons.Outlined.Add, enabled = full.logic.size < LogicLimits.MAX_BLOCKS) { adding = true }
        }
    }
    if (adding) BlockEditor(full, null, { adding = false }) { onChange(full.logic + it); adding = false }
    editing?.let { cur -> BlockEditor(full, cur, { editing = null }) { nb -> onChange(full.logic.map { if (it.name == cur.name) nb else it }); editing = null } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BlockEditor(full: Workflow, existing: LogicBlock?, onDismiss: () -> Unit, onSave: (LogicBlock) -> Unit) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var desc by remember { mutableStateOf(existing?.description ?: "") }
    var kind by remember { mutableStateOf(existing?.kind ?: BlockKind.EXPRESSION) }
    var params by remember { mutableStateOf(existing?.params?.joinToString(", ") ?: "") }
    var body by remember { mutableStateOf(existing?.body ?: "") }
    var showGroup by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val paramList = params.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    val others = full.logic.filter { it.name != existing?.name }
    val candidate = LogicBlock(name, kind, body, if (kind == BlockKind.EXPRESSION) paramList else emptyList(), desc.trim())
    val problems = remember(candidate) { Logic.blockIssues(others + candidate, setOf(name)).filter { it.blocking && it.message.startsWith("@$name:") } }
    val nameError = when {
        name.isBlank() -> "Give it a name."
        existing == null && others.any { it.name.equals(name, true) } -> "Another block has this name."
        !FlowVars.isValidName(name) -> "Start with a letter; letters, digits and _ only."
        else -> null
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            Text(if (existing == null) "New logic block" else "@${existing.name}", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(name, { if (existing == null) name = it.filter { c -> c.isLetterOrDigit() || c == '_' }.take(24) }, enabled = existing == null, singleLine = true,
                label = { Text("Name") }, isError = nameError != null && name.isNotBlank(), modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                supportingText = { Text(if (existing != null) "A name cannot change, so everything that uses it keeps working." else nameError ?: "") })
            OutlinedTextField(desc, { desc = it.take(LogicLimits.MAX_DESC) }, singleLine = true, label = { Text("What it is for (optional)") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BlockKind.entries.forEach { k ->
                    AssistChip(onClick = { if (kind != k) { kind = k; body = "" } }, label = { Text((if (kind == k) "✓ " else "") + k.label) })
                }
            }
            if (kind == BlockKind.EXPRESSION) {
                OutlinedTextField(params, { params = it.take(60) }, singleLine = true, label = { Text("Values it takes (optional), like x, lo, hi") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                OutlinedTextField(body, { body = it.take(LogicLimits.MAX_BODY) }, minLines = 2, maxLines = 6, label = { Text("Expression") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    supportingText = { Text(if (paramList.isEmpty()) "Example: {count} > 3 and not isEmpty({title})" else "Example: between(" + paramList.first() + ", 1, 5). Use the values by name.") })
            } else {
                val g = remember(body) { ConditionTree.parse(body) as? GroupNode }
                SecondaryButton(if (g == null || g.items.isEmpty()) "Set up the checks" else ConditionTree.phrase(g) + " checks", Modifier.fillMaxWidth().padding(top = 10.dp), Icons.Outlined.AccountTree) { showGroup = true }
            }
            Problems(problems)
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                SecondaryButton("Cancel", Modifier.weight(1f)) { onDismiss() }
                Spacer(Modifier.width(10.dp))
                PrimaryButton("Save", Modifier.weight(1f), enabled = nameError == null && body.isNotBlank()) { onSave(candidate) }
            }
            if (body.isBlank()) Text("Write or set up the logic first.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    }
    if (showGroup) GroupSheet(full.copy(logic = others), body, { showGroup = false }) { body = it; showGroup = false }
}

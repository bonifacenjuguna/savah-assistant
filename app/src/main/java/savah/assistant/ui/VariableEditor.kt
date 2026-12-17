package savah.assistant.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import savah.assistant.core.*
import androidx.compose.foundation.clickable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import savah.assistant.vars.VarRepo
import savah.assistant.vars.VarRules
import savah.assistant.vars.VarUsage

/** The sum sign (Σ): the sign for variables, drawn like the other custom icon (DevIcon.kt). */
val VariablesIcon: ImageVector by lazy {
    ImageVector.Builder("Variables", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(18f, 5f); horizontalLineTo(6f); lineTo(12.5f, 12f); lineTo(6f, 19f); horizontalLineTo(18f)
        }
    }.build()
}

internal fun VarType.icon(): ImageVector = when (this) {
    VarType.TEXT -> Icons.Outlined.TextFields
    VarType.NUMBER -> Icons.Outlined.Calculate
    VarType.BOOLEAN -> Icons.Outlined.CheckCircle
    VarType.DATE -> Icons.Outlined.CalendarMonth
    VarType.TIME -> Icons.Outlined.AccessTime
}

/** The text a type's input field should open the keyboard for. */
internal fun VarType.keyboard(): KeyboardOptions = KeyboardOptions(keyboardType = if (this == VarType.NUMBER) KeyboardType.Decimal else KeyboardType.Text)

internal fun agoText(t: Long): String {
    if (t <= 0L) return "never"
    val d = System.currentTimeMillis() - t
    return when {
        d < 60_000L -> "just now"
        d < 3_600_000L -> "${d / 60_000L} min ago"
        d < 86_400_000L -> "${d / 3_600_000L} h ago"
        else -> "${d / 86_400_000L} d ago"
    }
}

/**
 * The value box for one variable, shaped by its type: Yes/No is three buttons, everything else is a text field with a hint
 * and, for a date or a time, a button that fills in today or now. [error] is shown under it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VarValueField(type: VarType, value: String, onChange: (String) -> Unit, label: String, error: String?, modifier: Modifier = Modifier) {
    Column(modifier) {
        if (type == VarType.BOOLEAN) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("" to "Not set", "true" to "Yes", "false" to "No").forEachIndexed { i, (v, l) ->
                    SegmentedButton(selected = value == v || (v != "" && VarRules.parseBool(value)?.toString() == v), onClick = { onChange(v) }, shape = SegmentedButtonDefaults.itemShape(i, 3)) { Text(l) }
                }
            }
        } else {
            OutlinedTextField(
                value, { onChange(it.take(FlowVars.MAX_VALUE)) }, modifier = Modifier.fillMaxWidth(), label = { Text(label) },
                singleLine = type != VarType.TEXT, keyboardOptions = type.keyboard(), isError = error != null,
                placeholder = { Text(when (type) { VarType.DATE -> "2026-12-31"; VarType.TIME -> "07:30"; VarType.NUMBER -> "0"; else -> "" }) },
                trailingIcon = {
                    when (type) {
                        VarType.DATE -> TextButton(onClick = { onChange(java.time.LocalDate.now().toString()) }) { Text("Today") }
                        VarType.TIME -> TextButton(onClick = { onChange(java.time.LocalTime.now().let { "%02d:%02d".format(it.hour, it.minute) }) }) { Text("Now") }
                        else -> {}
                    }
                }
            )
        }
        if (error != null) Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp, start = 4.dp))
    }
}

/**
 * Create or change a variable's definition. For a new one the person picks Global or Local (and the flow); for an existing one the
 * scope is fixed. Nothing is saved until Save, and Save is off while anything is wrong, so a definition that reaches [onSave] is valid.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun VarEditorSheet(
    initial: VarDecl?,
    startScope: VarScope,
    startFlowId: String,
    lockScope: Boolean,
    flows: List<Workflow>,
    takenGlobal: List<String>,
    onSave: (VarDecl, VarScope, String) -> Unit,
    onClose: () -> Unit,
    lockName: Boolean = false
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var scope by remember { mutableStateOf(startScope) }
    var flowId by remember { mutableStateOf(startFlowId.ifBlank { flows.firstOrNull()?.id.orEmpty() }) }
    var type by remember { mutableStateOf(initial?.type ?: VarType.TEXT) }
    var start by remember { mutableStateOf(initial?.initial ?: "") }
    var minText by remember { mutableStateOf(initial?.min?.let { VarRules.fmt(it) } ?: "") }
    var maxText by remember { mutableStateOf(initial?.max?.let { VarRules.fmt(it) } ?: "") }
    var persist by remember { mutableStateOf(initial?.persist ?: true) }
    var readOnly by remember { mutableStateOf(initial?.readOnly ?: false) }
    var sensitive by remember { mutableStateOf(initial?.sensitive ?: false) }
    var allowScreen by remember { mutableStateOf(initial?.allowScreen ?: false) }
    var desc by remember { mutableStateOf(initial?.description ?: "") }

    val owner = flows.firstOrNull { it.id == flowId }
    val taken = (if (scope == VarScope.GLOBAL) takenGlobal else owner?.vars?.map { it.name }.orEmpty()).filter { initial == null || !it.equals(initial.name, true) }
    val nameErr = if (name.isBlank()) null else VarRules.checkName(name.trim(), taken)
    val minD = VarRules.parseNumber(minText); val maxD = VarRules.parseNumber(maxText)
    val rangeErr = when {
        type != VarType.NUMBER -> null
        minText.isNotBlank() && minD == null -> "The lowest value is not a number."
        maxText.isNotBlank() && maxD == null -> "The highest value is not a number."
        minD != null && maxD != null && minD > maxD -> "The lowest value is above the highest."
        else -> null
    }
    val decl = VarDecl(
        name.trim(), type, start, if (scope == VarScope.GLOBAL) true else persist, readOnly, sensitive || allowScreen, allowScreen && !readOnly,
        if (type == VarType.NUMBER) minD else null, if (type == VarType.NUMBER) maxD else null, desc.trim().take(VarLimits.MAX_DESC)
    )
    val check = VarRules.validate(decl.copy(min = if (rangeErr == null) decl.min else null, max = if (rangeErr == null) decl.max else null), start)
    val initErr = if (start.isBlank()) null else check.error?.let { "Starting value: $it." }
    val localsFull = scope == VarScope.LOCAL && initial == null && (owner?.vars?.size ?: 0) >= VarLimits.MAX_LOCALS_PER_FLOW
    val canSave = name.isNotBlank() && nameErr == null && initErr == null && rangeErr == null && !localsFull && (scope == VarScope.GLOBAL || owner != null)

    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (initial == null) "New variable" else "Change {${initial.name}}", style = MaterialTheme.typography.titleLarge)

            OutlinedTextField(name, { name = it.filter { c -> c.isLetterOrDigit() || c == '_' }.take(24) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text("Name") }, isError = nameErr != null, enabled = !lockName,
                supportingText = { Text(nameErr ?: if (lockName) "To rename it, use the Variables page" else "Flows use it as {${name.ifBlank { "name" }}}") })

            if (initial != null && scope == VarScope.LOCAL && !lockName && name.trim() != initial.name && persist)
                Text("Renaming starts this variable again from its starting value.", style = MaterialTheme.typography.bodySmall, color = Semantic.warn(themeMode()))
            if (!lockScope) {
                Text("Where it lives", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    VarScope.entries.forEachIndexed { i, sc ->
                        SegmentedButton(selected = scope == sc, onClick = { scope = sc }, shape = SegmentedButtonDefaults.itemShape(i, 2),
                            icon = { Icon(if (sc == VarScope.GLOBAL) Icons.Outlined.Public else Icons.Outlined.AccountTree, null, Modifier.size(18.dp)) }) { Text(sc.label) }
                    }
                }
                Text(if (scope == VarScope.GLOBAL) "Every flow can read and change it. It keeps its value between runs." else "Only one flow can see it. It is saved with that flow when you copy, back up or share it.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (scope == VarScope.LOCAL) {
                    if (flows.isEmpty()) Text("Make a flow first: a local variable belongs to one.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    else DropdownField("Flow", flows, owner ?: flows.first(), { it.name.ifBlank { "Untitled" } }) { flowId = it.id }
                    if (localsFull) Text("This flow already has ${VarLimits.MAX_LOCALS_PER_FLOW} local variables.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }

            Text("Type", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VarType.entries.forEach { t ->
                    FilterChip(selected = type == t, onClick = { type = t; if (!VarRules.normalise(t, start).ok) start = "" },
                        label = { Text(t.label) }, leadingIcon = { Icon(t.icon(), null, Modifier.size(16.dp)) })
                }
            }
            Text(type.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            VarValueField(type, start, { start = it }, "Starting value", initErr)

            if (type == VarType.NUMBER) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(minText, { minText = it.take(16) }, Modifier.weight(1f), singleLine = true, label = { Text("Lowest (optional)") }, keyboardOptions = VarType.NUMBER.keyboard())
                    OutlinedTextField(maxText, { maxText = it.take(16) }, Modifier.weight(1f), singleLine = true, label = { Text("Highest (optional)") }, keyboardOptions = VarType.NUMBER.keyboard())
                }
                if (rangeErr != null) Text(rangeErr, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            OutlinedTextField(desc, { desc = it.take(VarLimits.MAX_DESC) }, Modifier.fillMaxWidth(), label = { Text("Note (optional)") }, singleLine = true)

            Group {
                if (scope == VarScope.LOCAL) {
                    SwitchRow("Keep its value between runs", if (persist) "Like a counter that carries on" else "Goes back to the starting value at the start of every run", persist) { persist = it }
                    RowDivider()
                }
                SwitchRow("Read-only for flows", "Flows can read it, only you can change it", readOnly) { readOnly = it }
                RowDivider()
                SwitchRow("Hide the value", "Shown as dots, never exported, asks before showing", sensitive || allowScreen, enabled = !allowScreen) { sensitive = it }
                RowDivider()
                SwitchRow("Can hold text read from the screen", "Off by default so screen text is never saved by accident. Such values are always hidden.", allowScreen && !readOnly,
                    enabled = !readOnly && (scope == VarScope.GLOBAL || persist)) { allowScreen = it; if (it) sensitive = true }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Cancel", Modifier.weight(1f)) { onClose() }
                PrimaryButton("Save", Modifier.weight(1f), enabled = canSave) { onSave(decl.copy(initial = check.value), scope, owner?.id.orEmpty()) }
            }
        }
    }
}

/**
 * The variables of one flow, opened from the flow editor's settings. Local variables are edited here and saved with the flow (when
 * the editor is saved). Global variables the flow uses are listed for reference, and names a step creates on its own are offered
 * for keeping as proper variables. [full] is the flow as it is being edited, so what a step uses is up to date.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FlowVariablesSheet(full: Workflow, onChangeLocals: (List<VarDecl>) -> Unit, onClose: () -> Unit) {
    val snap by VarRepo.state.collectAsStateWithLifecycle()
    val uses = remember(full) { VarUsage.uses(full) }
    val cs = MaterialTheme.colorScheme
    var editing by remember { mutableStateOf<VarDecl?>(null) }
    var adding by remember { mutableStateOf(false) }
    val globalNames = snap.globals.map { it.decl.name }
    val globalsUsed = snap.globals.filter { g -> full.vars.none { it.name == g.decl.name } && uses.containsKey(g.decl.name) }
    val temps = uses.keys.filter { n -> n !in FlowVars.SYSTEM && full.vars.none { it.name == n } && n !in globalNames }

    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("Variables of this flow", style = MaterialTheme.typography.titleLarge)
            Caption("Local variables belong to this flow and are saved with it, so they come along when you copy, back up or share it. Global ones are shared by every flow; manage them on the Variables page.")

            SectionHeader("Local")
            if (full.vars.isEmpty()) Caption("None yet.")
            else Group {
                full.vars.forEachIndexed { i, d ->
                    if (i > 0) RowDivider()
                    ListRow(
                        "{${d.name}}",
                        "${d.type.label} · starts ${if (d.masked && d.initial.isNotEmpty()) "•••••" else VarRules.show(d.type, d.initial)}${if (!d.persist) " · resets each run" else ""}",
                        icon = d.type.icon(), onClick = { editing = d },
                        trailing = { IconButton(onClick = { onChangeLocals(full.vars.filterNot { it.name == d.name }) }) { Icon(Icons.Outlined.Delete, "Remove {${d.name}}") } }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            PrimaryButton("New local variable", Modifier.fillMaxWidth(), Icons.Outlined.Add) { adding = true }

            SectionHeader("Global variables this flow uses")
            if (globalsUsed.isEmpty()) Caption("None. Type {name} of a global variable in a step, or pick it in a Set variable step.")
            else Group {
                globalsUsed.forEachIndexed { i, g ->
                    if (i > 0) RowDivider()
                    val u = uses.getValue(g.decl.name)
                    ListRow("{${g.decl.name}}", "${g.decl.type.label} · now ${if (g.decl.masked && g.state.value.isNotEmpty()) "•••••" else VarRules.show(g.decl.type, g.state.value)}",
                        icon = g.decl.type.icon(), trailing = { Text(if (u.writes) "changes" else "reads", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant) })
                }
            }

            if (temps.isNotEmpty()) {
                SectionHeader("Temporary variables")
                Group {
                    temps.forEachIndexed { i, n ->
                        if (i > 0) RowDivider()
                        ListRow("{$n}", if (uses.getValue(n).writes) "Made by a step. Gone when the run ends." else "Used but never set. Check the spelling.",
                            trailing = if (full.vars.size < VarLimits.MAX_LOCALS_PER_FLOW) ({ TextButton(onClick = { onChangeLocals(full.vars + VarDecl(n)) }) { Text("Keep") } }) else null)
                    }
                }
                Caption("Keep makes it a local variable of this flow, so its type and rules are checked and it can last between runs.")
            }
        }
    }
    if (adding) VarEditorSheet(null, VarScope.LOCAL, full.id, true, listOf(full), globalNames, { d, _, _ -> onChangeLocals(full.vars + d); adding = false }, { adding = false })
    editing?.let { d ->
        VarEditorSheet(d, VarScope.LOCAL, full.id, true, listOf(full), globalNames, { nd, _, _ -> onChangeLocals(full.vars.map { if (it.name == d.name) nd.copy(name = d.name) else it }); editing = null }, { editing = null }, lockName = true)
    }
}

package savah.assistant.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import savah.assistant.core.AppLog
import savah.assistant.tools.ActionLogs
import savah.assistant.tools.RiskLevel
import savah.assistant.tools.ToolCall
import savah.assistant.tools.ToolCallParser
import savah.assistant.tools.ToolRunner
import savah.assistant.tools.ToolSchema
import savah.assistant.tools.ToolSpec
import savah.assistant.tools.Tools
import savah.assistant.tools.Validation

private const val EXAMPLE_CALL = "{\"tool\": \"echo\", \"args\": {\"text\": \"hello\", \"times\": 2}}"

/**
 * Roadmap Steps 1.1 to 1.5 (every run is also saved in the action log, see Developer > History): every registered tool with its risk and schema, a box to check a call against the contract, and a
 * debug box that runs it. A high-risk tool first shows a confirmation dialog; Cancel, closing the dialog, turning the screen or
 * waiting too long all mean "no" and nothing runs.
 */
@Composable
fun ToolsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val mode = themeMode()
    val registry = remember { Tools.get(ctx) }
    val specs = remember { registry.specs() }
    val scope = rememberCoroutineScope()
    var busy by ToolRuns.busy
    var appName by rememberSaveable { mutableStateOf("") }
    var runText by ToolRuns.runText
    var runOk by ToolRuns.runOk

    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var callText by rememberSaveable { mutableStateOf(EXAMPLE_CALL) }
    var showTools by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("") }
    var verdict by ToolRuns.verdict
    var verdictOk by ToolRuns.verdictOk
    val approval = rememberApprovalState()

    // Runs a call off the main thread, shows the result with its time, and writes one line to the Dev Console log.
    fun run(call: ToolCall, fromBox: Boolean) {
        if (busy) return
        busy = true
        // Ordinary runs outlive the screen. A high-risk one needs this screen's confirmation box, so it ends with the screen.
        val high = registry.get(call.tool)?.spec?.risk?.needsConfirmation == true
        (if (high) scope else ToolRuns.scope).launch {
            var finished = false
            try {
                val report = withContext(Dispatchers.Default) { ToolRunner.run(registry, call, approval.approver, recorder = ActionLogs.get(ctx)) }
                val shown = report.text() + "\n" + report.traceText()
                if (fromBox) { runOk = report.ok; runText = shown } else { verdictOk = report.ok; verdict = shown }
                if (report.ok) AppLog.i("Tools", report.logLine()) else AppLog.w("Tools", report.logLine())
                AppLog.i("Tools", "  " + report.traceText())
                finished = true
            } finally {
                if (!finished) {
                    val note = "This call was interrupted. It may or may not have happened: check the phone before running it again."
                    if (fromBox) { runOk = false; runText = note } else { verdictOk = false; verdict = note }
                }
                busy = false
            }
        }
    }

    ApprovalDialog(approval)

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Tools", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            val counts = RiskLevel.entries.joinToString(", ") { r -> "${specs.count { it.risk == r }} ${r.label}" }
            Text(
                "${specs.size} registered tools ($counts). The AI will only ever be able to call tools on this list.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )

            SectionHeader("Check a call")
            Text(
                "Paste a call as JSON. Check only validates it. Run also runs it. A high-risk tool first asks you to confirm in a box; Cancel runs nothing.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            OutlinedTextField(
                callText, { callText = it.take(2000) }, Modifier.fillMaxWidth(), label = { Text("Call (JSON)") },
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), minLines = 3
            )
            Spacer(Modifier.height(8.dp))
            // Stacked, one per line: three buttons in one row cut their labels to "Ch..." on a phone.
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Check", Modifier.fillMaxWidth(), Icons.Outlined.CheckCircle) {
                    val (call, problem) = ToolCallParser.parse(callText)
                    val result = if (call != null) registry.validate(call) else null
                    verdictOk = result is Validation.Valid
                    verdict = problem ?: ToolCallParser.describe(result!!)
                    AppLog.i("Tools", "Checked a call: " + (if (verdictOk) "valid" else "rejected"))
                }
                SecondaryButton("Run", Modifier.fillMaxWidth(), Icons.Outlined.PlayArrow, enabled = !busy) {
                    val (call, problem) = ToolCallParser.parse(callText)
                    if (call != null) { verdict = "Running..."; verdictOk = true; run(call, false) } else { verdictOk = false; verdict = problem }
                }
                SecondaryButton("Example", Modifier.fillMaxWidth(), Icons.Outlined.Refresh) { callText = EXAMPLE_CALL; verdict = null }
            }
            verdict?.let {
                Spacer(Modifier.height(12.dp))
                Text(
                    it, style = MaterialTheme.typography.bodyMedium,
                    color = if (verdictOk) Semantic.ok(mode) else Semantic.danger(mode)
                )
            }

            SectionHeader("Scenarios")
            Text("Runs 10 fixed checks. Settings opens for some of them. Turn Accessibility on first.", style = MaterialTheme.typography.bodySmall)
            PrimaryButton(if (busy) "Running..." else "Run all scenarios", Modifier.fillMaxWidth().padding(vertical = 8.dp), enabled = !busy) {
                busy = true
                ToolRuns.scope.launch {
                    try {
                        ToolRuns.scenarios.value = withContext(Dispatchers.Default) { savah.assistant.tools.Scenarios.run(registry, recorder = ActionLogs.get(ctx)) }
                        // Come back to Savah so the table is in front.
                        withContext(Dispatchers.Default) { savah.assistant.tools.ToolCallParser.parse("{\"tool\": \"open_app\", \"args\": {\"name\": \"Savah\"}}").first?.let { ToolRunner.run(registry, it) } }
                    } finally { busy = false }
                }
            }
            val results = ToolRuns.scenarios.value
            if (results.isNotEmpty()) {
                Text(savah.assistant.tools.Scenarios.summary(results), style = MaterialTheme.typography.titleMedium)
                Group {
                    results.forEach {
                        ListRow("${if (it.passed) "PASS" else "FAIL"}  ${it.name}", "${it.millis} ms. ${it.detail}")
                        RowDivider()
                    }
                }
            }

            SectionHeader("Open an app (open_app)")
            OutlinedTextField(
                appName, { appName = it.take(100) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("App name or package") }, placeholder = { Text("Chrome") }
            )
            Spacer(Modifier.height(8.dp))
            PrimaryButton("Run open_app", Modifier.fillMaxWidth(), Icons.Outlined.PlayArrow, enabled = appName.isNotBlank() && !busy) {
                run(ToolCall("open_app", mapOf("name" to appName)), true)
            }
            runText?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = if (runOk) Semantic.ok(mode) else Semantic.danger(mode))
            }

            // The long list stays closed until asked for, and then scrolls inside its own box.
            SectionHeader("Registered tools")
            Group {
                ListRow(
                    if (showTools) "Hide the tools" else "Show all ${specs.size} tools", "Search, read a schema or copy it", Icons.Outlined.Build,
                    trailing = { Icon(if (showTools) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null) },
                    onClick = { showTools = !showTools }
                )
            }
            if (showTools) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    filter, { filter = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("Search tools") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }
                )
                Spacer(Modifier.height(8.dp))
                val found = specs.filter { it.name.contains(filter.trim(), true) || it.description.contains(filter.trim(), true) }
                if (found.isEmpty()) EmptyState(Icons.Outlined.Search, "No tool found", "Try another word.")
                else Group {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                        found.forEachIndexed { i, spec ->
                            if (i > 0) RowDivider()
                            ListRow(
                                spec.name, spec.description, null,
                                trailing = { StatusChip(spec.risk.label, riskColor(spec.risk, mode)) },
                                onClick = { open = if (open == spec.name) null else spec.name }
                            )
                            if (open == spec.name) SchemaBlock(spec)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                SecondaryButton("Copy all schemas", Modifier.fillMaxWidth(), Icons.Outlined.ContentCopy) {
                    copyToClipboard(ctx, "Savah tool schemas", pretty(ToolSchema.allToJson(specs)), "Schemas copied")
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SchemaBlock(spec: ToolSpec) {
    val ctx = LocalContext.current
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        SelectionContainer {
            Text(
                pretty(ToolSchema.toJson(spec)),
                style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace
            )
        }
        Spacer(Modifier.height(8.dp))
        SecondaryButton("Copy this schema", Modifier.fillMaxWidth(), Icons.Outlined.ContentCopy) {
            copyToClipboard(ctx, "Savah tool schema", pretty(ToolSchema.toJson(spec)), "Schema copied")
        }
    }
}

private fun riskColor(risk: RiskLevel, mode: savah.assistant.core.ThemeMode) = when (risk) {
    RiskLevel.LOW -> Semantic.ok(mode)
    RiskLevel.MEDIUM -> Semantic.warn(mode)
    RiskLevel.HIGH -> Semantic.danger(mode)
}

/** Indented JSON for reading. Falls back to the compact text if Android's parser ever refuses it. */
private fun pretty(json: String): String = runCatching {
    if (json.startsWith("[")) org.json.JSONArray(json).toString(2) else JSONObject(json).toString(2)
}.getOrDefault(json)

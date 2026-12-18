package savah.assistant.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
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
 * Roadmap Steps 1.1 and 1.2: every registered tool with its risk and schema, a box to check a call against the contract, and a
 * debug box that runs it. High-risk tools are never run from here (the confirmation dialog is Step 1.3).
 */
@Composable
fun ToolsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val mode = themeMode()
    val registry = remember { Tools.get(ctx) }
    val specs = remember { registry.specs() }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var appName by rememberSaveable { mutableStateOf("") }
    var runText by rememberSaveable { mutableStateOf<String?>(null) }
    var runOk by rememberSaveable { mutableStateOf(true) }

    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var callText by rememberSaveable { mutableStateOf(EXAMPLE_CALL) }
    var verdict by rememberSaveable { mutableStateOf<String?>(null) }
    var verdictOk by rememberSaveable { mutableStateOf(true) }

    // Runs a call off the main thread, shows the result with its time, and writes one line to the Dev Console log.
    fun run(call: ToolCall, fromBox: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            val report = withContext(Dispatchers.Default) { ToolRunner.run(registry, call) }
            if (fromBox) { runOk = report.ok; runText = report.text() } else { verdictOk = report.ok; verdict = report.text() }
            if (report.ok) AppLog.i("Tools", report.logLine()) else AppLog.w("Tools", report.logLine())
            busy = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Tools", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            val counts = RiskLevel.entries.joinToString(", ") { r -> "${specs.count { it.risk == r }} ${r.label}" }
            Text(
                "${specs.size} registered tools ($counts). The AI will only ever be able to call tools on this list.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )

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

            SectionHeader("Registered tools")
            Group {
                specs.forEachIndexed { i, spec ->
                    if (i > 0) RowDivider()
                    ListRow(
                        spec.name, spec.description, null,
                        trailing = { StatusChip(spec.risk.label, riskColor(spec.risk, mode)) },
                        onClick = { open = if (open == spec.name) null else spec.name }
                    )
                    if (open == spec.name) SchemaBlock(spec)
                }
            }
            Spacer(Modifier.height(8.dp))
            SecondaryButton("Copy all schemas", Modifier.fillMaxWidth(), Icons.Outlined.ContentCopy) {
                copyToClipboard(ctx, "Savah tool schemas", pretty(ToolSchema.allToJson(specs)), "Schemas copied")
            }

            SectionHeader("Check a call")
            Text(
                "Paste a call as JSON. Check only validates it. Run also runs it, except high-risk tools, which wait for the confirmation dialog (Step 1.3).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            OutlinedTextField(
                callText, { callText = it.take(2000) }, Modifier.fillMaxWidth(), label = { Text("Call (JSON)") },
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), minLines = 3
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Check", Modifier.weight(1f), Icons.Outlined.CheckCircle) {
                    val (call, problem) = ToolCallParser.parse(callText)
                    val result = if (call != null) registry.validate(call) else null
                    verdictOk = result is Validation.Valid
                    verdict = problem ?: ToolCallParser.describe(result!!)
                    AppLog.i("Tools", "Checked a call: " + (if (verdictOk) "valid" else "rejected"))
                }
                SecondaryButton("Run", Modifier.weight(1f), Icons.Outlined.PlayArrow, enabled = !busy) {
                    val (call, problem) = ToolCallParser.parse(callText)
                    if (call != null) { verdict = "Running..."; verdictOk = true; run(call, false) } else { verdictOk = false; verdict = problem }
                }
                SecondaryButton("Example", Modifier.weight(1f), Icons.Outlined.Refresh) { callText = EXAMPLE_CALL; verdict = null }
            }
            verdict?.let {
                Spacer(Modifier.height(12.dp))
                Text(
                    it, style = MaterialTheme.typography.bodyMedium,
                    color = if (verdictOk) Semantic.ok(mode) else Semantic.danger(mode)
                )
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

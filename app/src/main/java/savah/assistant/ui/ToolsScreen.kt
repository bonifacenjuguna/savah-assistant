package savah.assistant.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import savah.assistant.core.AppLog
import savah.assistant.tools.Approver
import savah.assistant.tools.ConfirmationRequest
import savah.assistant.tools.RiskGate
import savah.assistant.tools.RiskLevel
import savah.assistant.tools.ToolCall
import savah.assistant.tools.ToolCallParser
import savah.assistant.tools.ToolRunner
import savah.assistant.tools.ToolSchema
import savah.assistant.tools.ToolSpec
import savah.assistant.tools.Tools
import savah.assistant.tools.Validation

private const val EXAMPLE_CALL = "{\"tool\": \"echo\", \"args\": {\"text\": \"hello\", \"times\": 2}}"

/** A confirmation waiting for the person. Completing [answer] with true is the only way a high-risk tool runs. */
private class PendingApproval(val request: ConfirmationRequest, val answer: CompletableDeferred<Boolean>)

/**
 * Roadmap Steps 1.1 to 1.4: every registered tool with its risk and schema, a box to check a call against the contract, and a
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
    var busy by remember { mutableStateOf(false) }
    var appName by rememberSaveable { mutableStateOf("") }
    var runText by rememberSaveable { mutableStateOf<String?>(null) }
    var runOk by rememberSaveable { mutableStateOf(true) }

    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var callText by rememberSaveable { mutableStateOf(EXAMPLE_CALL) }
    var verdict by rememberSaveable { mutableStateOf<String?>(null) }
    var verdictOk by rememberSaveable { mutableStateOf(true) }
    var pending by remember { mutableStateOf<PendingApproval?>(null) }

    // A screen turn while a call was running ends that call (nothing high-risk can run without the dialog). Say so, not "Running...".
    LaunchedEffect(Unit) {
        if (verdict == "Running...") { verdict = "The screen was turned while this call was running, so it was stopped. Nothing ran."; verdictOk = false }
    }

    // The one way a person approves: a dialog that completes `answer`. Anything but a tap on "Run it" is a no.
    val approver = remember {
        Approver { request ->
            val answer = CompletableDeferred<Boolean>()
            pending = PendingApproval(request, answer)
            AppLog.w("Tools", "${request.tool} is high risk: asked for confirmation")
            try { answer.await() } finally { pending = null }
        }
    }

    // Runs a call off the main thread, shows the result with its time, and writes one line to the Dev Console log.
    fun run(call: ToolCall, fromBox: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val report = withContext(Dispatchers.Default) { ToolRunner.run(registry, call, approver) }
                val shown = report.text() + "\n" + report.traceText()
                if (fromBox) { runOk = report.ok; runText = shown } else { verdictOk = report.ok; verdict = shown }
                if (report.ok) AppLog.i("Tools", report.logLine()) else AppLog.w("Tools", report.logLine())
                AppLog.i("Tools", "  " + report.traceText())
            } finally {
                busy = false
            }
        }
    }

    pending?.let { p ->
        AlertDialog(
            onDismissRequest = { p.answer.complete(false) },
            title = { Text("Confirm a high-risk tool") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    p.request.lines().forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    Text(
                        "Nothing runs unless you tap Run it. Cancel, closing this box or waiting ${RiskGate.DEFAULT_APPROVAL_TIMEOUT_MS / 1000} seconds runs nothing.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = { TextButton(onClick = { p.answer.complete(true) }) { Text("Run it") } },
            dismissButton = { TextButton(onClick = { p.answer.complete(false) }) { Text("Cancel") } }
        )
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

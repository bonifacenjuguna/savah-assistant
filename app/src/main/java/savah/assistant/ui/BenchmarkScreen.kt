package savah.assistant.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import savah.assistant.llm.BenchLog
import savah.assistant.llm.BenchResult
import savah.assistant.llm.ModelCatalog
import savah.assistant.llm.ModelStore
import savah.assistant.speech.AndroidWords
import savah.assistant.tools.ActionLogs
import savah.assistant.tools.RunReport
import savah.assistant.tools.ToolCall
import savah.assistant.tools.ToolResult
import savah.assistant.tools.ToolRunner
import savah.assistant.tools.Tools

/** Kept outside the page, so leaving it does not stop a copy or a test. */
private object BenchJobs {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    var busy by mutableStateOf<String?>(null)
    var message by mutableStateOf("")

    fun copy(ctx: Context, uri: Uri) {
        if (busy != null) return
        val app = ctx.applicationContext
        busy = "Copying the model..."
        scope.launch {
            message = try {
                withContext(Dispatchers.IO) {
                    val name = app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        ModelStore.install(input, name, app.filesDir) { done -> busy = "Copying the model: ${done / 1_048_576} MB" }
                            ?: "Model added."
                    } ?: "Could not open that file."
                }
            } catch (e: Exception) {
                "Could not add the model: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                busy = null
            }
        }
    }

    /** Tests the models one after another. */
    fun test(ctx: Context, models: List<String>, gpu: Boolean) {
        if (busy != null || models.isEmpty()) return
        val app = ctx.applicationContext
        busy = "Starting..."
        message = ""
        scope.launch {
            try {
                models.forEachIndexed { i, model ->
                    busy = "Testing ${i + 1} of ${models.size}: $model. It gives up by itself after 2 minutes."
                    val report = withContext(Dispatchers.Default) {
                        ToolRunner.run(Tools.get(app), ToolCall("benchmark_model", mapOf("model" to model, "gpu" to gpu)), recorder = ActionLogs.get(app))
                    }
                    val line = when (val result = (report as? RunReport.Done)?.result) {
                        is ToolResult.Success -> result.message
                        is ToolResult.Failure -> "$model: ${result.reason}"
                        else -> "$model: the test did not run."
                    }
                    message = if (message.isEmpty()) line else "$message\n$line"
                }
            } finally {
                busy = null
            }
        }
    }
}

@Composable
fun BenchmarkScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val confirm = rememberConfirm()
    var bump by remember { mutableIntStateOf(0) }
    var gpu by remember { mutableStateOf(false) }
    val busy = BenchJobs.busy
    val models by produceState(emptyList<String>(), bump, busy == null) { value = withContext(Dispatchers.IO) { ModelStore.list(ctx.filesDir) } }
    val results by produceState(emptyList<BenchResult>(), bump, busy == null) {
        value = withContext(Dispatchers.IO) { BenchLog(AndroidWords.folder(ctx)).items() }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) BenchJobs.copy(ctx, uri) }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Model test", onBack)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("See how fast an offline AI model runs on this phone. Download a .litertlm file, then add it here.")
            PrimaryButton("Add model file", Modifier.fillMaxWidth().padding(top = 8.dp), Dest.BENCHMARK.icon, enabled = busy == null) { pick.launch(arrayOf("*/*")) }
            busy?.let {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
                Text(it, Modifier.padding(top = 4.dp))
            }
            if (BenchJobs.message.isNotEmpty()) Text(BenchJobs.message, Modifier.padding(top = 8.dp))

            SectionHeader("To compare")
            Group {
                ModelCatalog.all.forEach { e ->
                    ListRow(e.title, (if (models.any(e::matches)) "Added. " else "Not added. ") + e.about, Dest.BENCHMARK.icon)
                }
            }

            SectionHeader("Models")
            if (models.isEmpty()) EmptyState(Dest.BENCHMARK.icon, "No model yet", "Start with a small one, about 500 MB.")
            else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !gpu, onClick = { gpu = false }, label = { Text("Processor") })
                    FilterChip(selected = gpu, onClick = { gpu = true }, label = { Text("Graphics chip") })
                }
                if (gpu) Text("On some phones the graphics chip fails or closes the app. Try the processor first.", style = MaterialTheme.typography.bodySmall)
                if (models.size > 1) PrimaryButton("Test all", Modifier.fillMaxWidth(), Icons.Outlined.PlayArrow, enabled = busy == null) {
                    BenchJobs.test(ctx, models, gpu)
                }
                Group {
                    models.forEach { m ->
                        ListRow(m, "Tap to test", Icons.Outlined.PlayArrow, enabled = busy == null, onClick = { BenchJobs.test(ctx, listOf(m), gpu) }, trailing = {
                            IconButton(enabled = busy == null, onClick = {
                                confirm("Delete this model?", m, "Delete") { ModelStore.remove(ctx.filesDir, m); bump++ }
                            }) { Icon(Icons.Outlined.Delete, "Delete $m") }
                        })
                    }
                }
            }

            if (models.isNotEmpty()) AccuracySection(models)

            if (results.isNotEmpty()) {
                SectionHeader("Results")
                ModelCatalog.fastest(results)?.let { Text("Fastest so far: ${it.model} (${it.backend})", style = MaterialTheme.typography.titleMedium) }
                Group {
                    results.forEach { r ->
                        ListRow("${if (r.short) "Short answer" else r.verdict}: ${r.model}", r.line().substringAfter(": ").substringBeforeLast(" (") + ", " + r.backend, Icons.Outlined.Speed)
                    }
                }
                TextButton(onClick = {
                    confirm("Clear the results?", "All saved model tests are removed.", "Clear") { BenchLog(AndroidWords.folder(ctx)).clear(); bump++ }
                }) { Text("Clear results") }
            }
        }
    }
}

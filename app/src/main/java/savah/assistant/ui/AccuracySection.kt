package savah.assistant.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.PlayArrow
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
import savah.assistant.brain.RuleBrain
import savah.assistant.llm.AccuracyLog
import savah.assistant.llm.AccuracyTest
import savah.assistant.llm.AndroidModelBench
import savah.assistant.llm.ModelAsker
import savah.assistant.llm.ModelStore
import savah.assistant.speech.AndroidWords

private fun rulesAnswer(text: String): AccuracyTest.Answer {
    val step = RuleBrain().think(text).steps.firstOrNull() ?: return AccuracyTest.Answer(null)
    return AccuracyTest.Answer(step.tool, step.args.values.joinToString(" ") { it.toString() })
}

private fun short(model: String) = model.removeSuffix(".litertlm").take(28)

/** Kept outside the page, so leaving it does not stop an exam. */
private object ExamJobs {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    var busy by mutableStateOf<String?>(null)
    var tried by mutableStateOf("")
    var problem by mutableStateOf("")

    @Volatile var stop = false
    var examining by mutableStateOf(false)

    private fun <T> withModel(app: Context, model: String, block: (ModelAsker) -> T): T {
        val file = ModelStore.file(app.filesDir, model) ?: error("No model called $model.")
        check(AndroidModelBench.lock.tryLock()) { "Another model test is running." }
        try {
            return ModelAsker(model, file.path, app.cacheDir.path).use(block)
        } finally {
            AndroidModelBench.lock.unlock()
        }
    }

    fun exam(ctx: Context, models: List<String>, size: Int) {
        if (busy != null) return
        val app = ctx.applicationContext
        stop = false
        problem = ""
        examining = true
        busy = "Starting..."
        scope.launch {
            try {
                val log = AccuracyLog(AndroidWords.folder(app))
                val asked = AccuracyTest.samples.take(size)
                val rules = withContext(Dispatchers.Default) { asked.map { rulesAnswer(it.text) } }
                withContext(Dispatchers.IO) { log.add(listOf(AccuracyTest.score("Rules", asked, rules, 0, System.currentTimeMillis()))) }
                for (model in models) {
                    if (stop) break
                    busy = "Loading ${short(model)}..."
                    try {
                        withContext(Dispatchers.Default) {
                            withModel(app, model) { asker ->
                                val answers = mutableListOf<AccuracyTest.Answer>()
                                var total = 0L
                                var extra = 0L
                                for ((i, sample) in asked.withIndex()) {
                                    if (stop) return@withModel
                                    busy = "${short(model)}: question ${i + 1} of ${asked.size}"
                                    val start = System.currentTimeMillis()
                                    answers += runCatching { asker.ask(sample.text) }.getOrElse { AccuracyTest.Answer(null, "(error)") }
                                    val took = System.currentTimeMillis() - start
                                    total += took
                                    if (rules[i].tool == null) extra += took
                                }
                                val at = System.currentTimeMillis()
                                log.add(listOf(
                                    AccuracyTest.score(short(model), asked, answers, total, at),
                                    AccuracyTest.score("Rules then ${short(model)}", asked, AccuracyTest.team(rules, answers), extra, at),
                                ))
                            }
                        }
                    } catch (e: Exception) {
                        problem = "${short(model)}: ${e.message ?: e.javaClass.simpleName}"
                    } catch (e: LinkageError) {
                        problem = "This phone cannot load the model library."
                    } catch (e: OutOfMemoryError) {
                        problem = "${short(model)}: not enough memory."
                    }
                }
            } finally {
                examining = false
                busy = null
            }
        }
    }

    fun tryOne(ctx: Context, model: String?, text: String) {
        if (busy != null || text.isBlank()) return
        val app = ctx.applicationContext
        busy = "Thinking..."
        tried = ""
        scope.launch {
            try {
                tried = withContext(Dispatchers.Default) {
                    fun show(a: AccuracyTest.Answer) = a.tool?.let { "$it ${a.detail}".trim() }
                        ?: ("no action" + if (a.raw.isBlank()) "" else " (it wrote: ${a.raw.trim().take(120)})")
                    val first = "Rules: ${show(rulesAnswer(text))}"
                    if (model == null) first else first + "\n${short(model)}: " + try {
                        withModel(app, model) { show(it.ask(text)) }
                    } catch (e: Exception) {
                        e.message ?: e.javaClass.simpleName
                    } catch (e: LinkageError) {
                        "this phone cannot load the model library"
                    }
                }
            } finally {
                busy = null
            }
        }
    }
}

@Composable
fun AccuracySection(models: List<String>) {
    val ctx = LocalContext.current
    val confirm = rememberConfirm()
    var bump by remember { mutableIntStateOf(0) }
    var text by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf<String?>(null) }
    var openWho by remember { mutableStateOf<String?>(null) }
    val busy = ExamJobs.busy
    val scores by produceState(emptyList<AccuracyTest.Score>(), bump, busy) {
        value = withContext(Dispatchers.IO) { AccuracyLog(AndroidWords.folder(ctx)).items() }
    }
    val model = chosen?.takeIf { it in models } ?: models.firstOrNull()

    SectionHeader("Accuracy exam")
    Text("Does it pick the right action? Nothing is really run. The full exam can take several minutes with a slow model, so keep Savah open.",
        style = MaterialTheme.typography.bodySmall)
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PrimaryButton("Quick (${AccuracyTest.QUICK})", Modifier.weight(1f), Icons.Outlined.PlayArrow, enabled = busy == null) { ExamJobs.exam(ctx, models, AccuracyTest.QUICK) }
        PrimaryButton("Full (${AccuracyTest.samples.size})", Modifier.weight(1f), Icons.Outlined.PlayArrow, enabled = busy == null) { ExamJobs.exam(ctx, models, AccuracyTest.samples.size) }
    }
    if (busy != null) {
        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
        Text(busy)
        if (ExamJobs.examining) TextButton(onClick = { ExamJobs.stop = true }) { Text("Stop after this question") }
    }
    if (ExamJobs.problem.isNotEmpty()) Text(ExamJobs.problem, color = MaterialTheme.colorScheme.error)

    listOf(AccuracyTest.samples.size, AccuracyTest.QUICK).forEach { size ->
        val group = scores.filter { it.total == size }.sortedWith(compareByDescending<AccuracyTest.Score> { it.percent }.thenBy { it.avgMs })
        if (group.isEmpty()) return@forEach
        SectionHeader(if (size == AccuracyTest.QUICK) "Quick scores" else "Full scores")
        AccuracyTest.best(group)?.let { Text("Best: ${it.who}, ${it.percent}%", style = MaterialTheme.typography.titleMedium) }
        Group {
            group.forEach { s ->
                val key = "${s.who}/${s.total}"
                ListRow("${s.percent}%  ${s.who}", s.line().substringAfter(": ") + if (s.misses.isEmpty()) "" else ". Tap for mistakes", Icons.Outlined.CheckCircle,
                    onClick = { openWho = if (openWho == key) null else key })
                LinearProgressIndicator(progress = { s.percent / 100f }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                if (openWho == key) Text(s.misses.joinToString("\n\n"), Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (scores.isNotEmpty()) TextButton(onClick = {
        confirm("Clear the scores?", "All exam scores are removed.", "Clear") { AccuracyLog(AndroidWords.folder(ctx)).clear(); bump++ }
    }) { Text("Clear scores") }

    SectionHeader("Try your own")
    if (models.size > 1) Column {
        models.forEach { m -> FilterChip(selected = m == model, onClick = { chosen = m }, label = { Text(short(m)) }) }
    }
    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Say something to Savah") })
    PrimaryButton("See what each would do", Modifier.fillMaxWidth().padding(top = 8.dp), enabled = busy == null && text.isNotBlank()) { ExamJobs.tryOne(ctx, model, text) }
    if (ExamJobs.tried.isNotEmpty()) Text(ExamJobs.tried, Modifier.padding(top = 8.dp))
}

package savah.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import savah.assistant.tools.ActionLogs
import savah.assistant.tools.ToolCall
import savah.assistant.tools.ToolRunner
import savah.assistant.tools.Tools
import kotlinx.coroutines.withContext
import savah.assistant.brain.Brains
import savah.assistant.core.AppLog
import savah.assistant.core.CrashLog
import savah.assistant.core.LogLevel
import savah.assistant.core.LogLine
import savah.assistant.core.LogLines

/**
 * The Console tab of the Developer page (Roadmap Step 0.3, moved into Developer in 0.0.2-beta.2): a live view of the app log that fills
 * the page. It reads the same on-device log as before, so lines survive rotation and restarts. Handled errors and crashes are written to
 * that log by [CrashLog], so they show up here too. Lines are coloured by level (see [LogLines]).
 */
@Composable
fun DevConsolePanel(onOpenTools: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val tick = rememberTick(1000)
    val scope = rememberCoroutineScope()
    var bump by remember { mutableIntStateOf(0) }
    var follow by rememberSaveable { mutableStateOf(true) }
    var confirmCrash by remember { mutableStateOf(false) }
    var brain by remember { mutableStateOf(Brains.activeId) }
    var pickBrain by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()

    // Read the file off the main thread. The log only ever holds the last ~400 KB, so this stays quick.
    val log by produceState("", tick, bump) {
        value = withContext(Dispatchers.IO) { AppLog.recent(ctx, 300) }
    }
    val crash = remember(tick, bump) { CrashLog.last(ctx) }
    val mode = themeMode()
    val scheme = MaterialTheme.colorScheme
    val parsed = remember(log) { LogLines.parse(log) }
    val counts = remember(parsed) { LogLines.counts(parsed) }
    val colored = remember(parsed, mode, scheme) {
        colorLog(parsed, LogColors(
            error = Semantic.danger(mode), warn = Semantic.warn(mode), info = scheme.onSurface, debug = scheme.onSurfaceVariant,
            tag = scheme.primary, stamp = scheme.onSurfaceVariant.copy(alpha = 0.7f)
        ))
    }

    LaunchedEffect(log, follow) { if (follow) scroll.scrollTo(scroll.maxValue) }

    Column(modifier.padding(horizontal = 12.dp)) {
        // One scrolling row of chips: every label is fully readable, nothing is squeezed.
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ToolChip("Add line", Icons.Outlined.Add) {
                AppLog.i("Console", "Test log line #${System.currentTimeMillis() % 100000}"); bump++
            }
            ToolChip("All levels", Icons.Outlined.Palette) {
                AppLog.d("Console", "Debug line (grey)")
                AppLog.i("Console", "Info line (normal)")
                AppLog.w("Console", "Warning line (amber)")
                AppLog.e("Console", "Error line (red)")
                bump++
            }
            ToolChip("Handled error", Icons.Outlined.BugReport) {
                runCatching { error("Test error from the Dev Console") }.onFailure { CrashLog.record(ctx, "Dev Console test", it) }
                bump++
            }
            ToolChip("Read screen in 5 s", Icons.Outlined.Visibility) {
                Toast.makeText(ctx, "Switch to the app now", Toast.LENGTH_SHORT).show()
                scope.launch {
                    val report = ToolRunner.run(Tools.get(ctx), ToolCall("read_screen", mapOf("delay_seconds" to 5)), recorder = ActionLogs.get(ctx))
                    if (!report.ok) AppLog.w("Screen", report.text())
                    bump++
                }
            }
            ToolChip("Shizuku test", Icons.Outlined.Terminal) {
                scope.launch {
                    val report = ToolRunner.run(Tools.get(ctx), ToolCall("shizuku_command", mapOf("command" to "whoami")), recorder = ActionLogs.get(ctx))
                    if (!report.ok) AppLog.w("Shizuku", report.text())
                    bump++
                }
            }
            Box {
                ToolChip("Brain: ${Brains.label(brain)}", Icons.Outlined.Psychology) { pickBrain = true }
                DropdownMenu(expanded = pickBrain, onDismissRequest = { pickBrain = false }) {
                    Brains.ids.forEach { id ->
                        DropdownMenuItem(text = { Text(Brains.label(id)) }, onClick = {
                            Brains.activeId = id; brain = id; pickBrain = false
                            AppLog.i("Brain", "Active brain: ${Brains.label(id)}"); bump++
                        })
                    }
                }
            }
            ToolChip("Tools", Icons.Outlined.Build, onOpenTools)
            ToolChip("Copy", Icons.Outlined.ContentCopy) { copyToClipboard(ctx, "Savah log", log.ifBlank { "(empty)" }, "Log copied") }
            ToolChip("Share", Icons.Outlined.Share) {
                ctx.startActivity(AppLog.shareIntent(ctx, Diagnostics.build(ctx)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            ToolChip("Clear", Icons.Outlined.Delete) { AppLog.clear(ctx); bump++ }
            ToolChip("Crash test", Icons.Outlined.Warning) { confirmCrash = true }
        }

        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${parsed.count { !it.isContinuation }} lines  ·  ${counts[LogLevel.WARN] ?: 0} warnings  ·  ${counts[LogLevel.ERROR] ?: 0} errors",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)
            )
            FilterChip(selected = follow, onClick = { follow = !follow }, label = { Text("Follow newest") })
        }

        if (crash != null) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable { copyToClipboard(ctx, "Savah crash", crash) }.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Warning, null, tint = Semantic.warn(mode))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Last crash or handled error (tap to copy)", style = MaterialTheme.typography.labelLarge)
                    Text(crash.lines().firstOrNull().orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }

        // The log takes all the height that is left.
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
            SelectionContainer {
                Text(
                    if (log.isBlank()) AnnotatedString("No log lines yet. Tap \"Add line\".") else colored,
                    modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(12.dp),
                    style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (confirmCrash) {
        AlertDialog(
            onDismissRequest = { confirmCrash = false },
            title = { Text("Crash the app on purpose?") },
            text = { Text("Savah will close. Open it again, then come back here: the crash is recorded in the log and in the crash card.") },
            confirmButton = { TextButton(onClick = { confirmCrash = false; throw IllegalStateException("Dev Console test crash (unhandled)") }) { Text("Crash") } },
            dismissButton = { TextButton(onClick = { confirmCrash = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ToolChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    AssistChip(onClick = onClick, label = { Text(label, maxLines = 1) }, leadingIcon = { Icon(icon, null, Modifier.size(18.dp)) })
}

/** The colours of one log line, picked from the theme so they stay readable in light and dark. */
private class LogColors(
    val error: Color, val warn: Color, val info: Color, val debug: Color, val tag: Color, val stamp: Color
) {
    fun message(level: LogLevel) = when (level) {
        LogLevel.ERROR -> error
        LogLevel.WARN -> warn
        LogLevel.INFO -> info
        LogLevel.DEBUG -> debug
    }
}

/** Red for errors (and their stack lines), amber for warnings, grey for debug, normal for info; the time stamp is dimmed. */
private fun colorLog(lines: List<LogLine>, c: LogColors): AnnotatedString = buildAnnotatedString {
    lines.forEachIndexed { i, line ->
        if (line.isContinuation) {
            withStyle(SpanStyle(color = c.message(line.level))) { append(line.text) }
        } else {
            withStyle(SpanStyle(color = c.stamp)) { append(line.text.substring(0, line.stampEnd)) }
            val headColor = if (line.level == LogLevel.INFO) c.tag else c.message(line.level)
            withStyle(SpanStyle(color = headColor, fontWeight = FontWeight.Bold)) { append(line.text.substring(line.stampEnd, line.headEnd)) }
            withStyle(SpanStyle(color = c.message(line.level))) { append(line.text.substring(line.headEnd)) }
        }
        if (i < lines.lastIndex) append('\n')
    }
}

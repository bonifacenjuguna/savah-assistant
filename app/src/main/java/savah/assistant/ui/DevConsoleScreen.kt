package savah.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.core.AppLog
import savah.assistant.core.CrashLog
import savah.assistant.core.LogLevel
import savah.assistant.core.LogLines

/**
 * Roadmap Step 0.3: a live view of the app log. It reads the same on-device log the Developer page uses, so lines survive
 * rotation and restarts. Handled errors and crashes are written to that log by [CrashLog], so they show up here too.
 */
@Composable
fun DevConsoleScreen(onBack: () -> Unit, onOpenTools: () -> Unit = {}) {
    val ctx = LocalContext.current
    val tick = rememberTick(1000)
    var bump by remember { mutableIntStateOf(0) }
    var follow by rememberSaveable { mutableStateOf(true) }
    var confirmCrash by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()

    // Read the file off the main thread. The log only ever holds the last ~400 KB, so this stays quick.
    val log by produceState("", tick, bump) {
        value = withContext(Dispatchers.IO) { AppLog.recent(ctx, 300) }
    }
    val crash = remember(tick, bump) { CrashLog.last(ctx) }
    val mode = themeMode()
    val scheme = MaterialTheme.colorScheme
    val colored = remember(log, mode, scheme) { colorLog(log, LogColors(
        error = Semantic.danger(mode), warn = Semantic.warn(mode), info = scheme.onSurface, debug = scheme.onSurfaceVariant,
        tag = scheme.primary, stamp = scheme.onSurfaceVariant.copy(alpha = 0.7f)
    )) }

    LaunchedEffect(log, follow) { if (follow) scroll.scrollTo(scroll.maxValue) }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Dev Console", onBack)
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Add test log line", Modifier.weight(1f), Icons.Outlined.Add) {
                    AppLog.i("Console", "Test log line #${System.currentTimeMillis() % 100000}")
                    bump++
                }
                SecondaryButton("Handled error", Modifier.weight(1f), Icons.Outlined.BugReport) {
                    runCatching { error("Test error from the Dev Console") }.onFailure { CrashLog.record(ctx, "Dev Console test", it) }
                    bump++
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("All levels", Modifier.weight(1f), Icons.Outlined.Palette) {
                    AppLog.d("Console", "Debug line (grey)")
                    AppLog.i("Console", "Info line (normal)")
                    AppLog.w("Console", "Warning line (amber)")
                    AppLog.e("Console", "Error line (red)")
                    bump++
                }
                SecondaryButton("Registered tools", Modifier.weight(1f), Icons.Outlined.Build, onClick = onOpenTools)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Copy", Modifier.weight(1f), Icons.Outlined.ContentCopy) {
                    copyToClipboard(ctx, "Savah log", log.ifBlank { "(empty)" }, "Log copied")
                }
                SecondaryButton("Share", Modifier.weight(1f), Icons.Outlined.Share) {
                    ctx.startActivity(AppLog.shareIntent(ctx, Diagnostics.build(ctx)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                SecondaryButton("Clear", Modifier.weight(1f), Icons.Outlined.Delete) { AppLog.clear(ctx); bump++ }
            }
            Spacer(Modifier.height(4.dp))
            SwitchRow("Follow newest line", "Keeps the view at the bottom while new lines arrive", follow) { follow = it }

            if (crash != null) {
                Group {
                    ListRow(
                        "Last crash or handled error", crash.lines().firstOrNull().orEmpty(), Icons.Outlined.Warning,
                        onClick = { copyToClipboard(ctx, "Savah crash", crash) }
                    )
                }
                Spacer(Modifier.height(8.dp))
            }

            Box(
                Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
            ) {
                SelectionContainer {
                    Text(
                        if (log.isBlank()) AnnotatedString("No log lines yet. Tap \"Add test log line\".") else colored,
                        modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(12.dp),
                        style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            SecondaryButton("Throw unhandled crash (test)", Modifier.fillMaxWidth(), Icons.Outlined.Warning) { confirmCrash = true }
            Spacer(Modifier.height(12.dp))
        }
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
private fun colorLog(text: String, c: LogColors): AnnotatedString = buildAnnotatedString {
    val lines = LogLines.parse(text)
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

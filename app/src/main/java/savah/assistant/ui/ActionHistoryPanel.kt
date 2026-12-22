package savah.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import savah.assistant.core.AppLog
import savah.assistant.core.ThemeMode
import savah.assistant.tools.ActionLogs
import savah.assistant.tools.ActionRecord
import savah.assistant.tools.ActionReplay
import savah.assistant.tools.ActionText
import savah.assistant.tools.Outcome
import savah.assistant.tools.ReplayResult
import savah.assistant.tools.Tools
import savah.assistant.tools.detailed

private const val HISTORY_SHOWN = 100

/**
 * The History tab of the Developer page (Roadmap Step 1.5): every action that went through the tool runner, newest first, each
 * with a Replay button. Replay runs the saved call again through the same runner and risk gate (a high-risk action asks again) and says
 * whether the result is the same. The list scrolls inside its own box.
 */
@Composable
fun DevHistoryPanel(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val mode = themeMode()
    val registry = remember { Tools.get(ctx) }
    val log = remember { ActionLogs.get(ctx) }
    val scope = rememberCoroutineScope()
    val approval = rememberApprovalState("History")
    var bump by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var noteOk by remember { mutableStateOf(true) }
    var expandedId by rememberSaveable { mutableStateOf<Long?>(null) }

    // The file is read off the main thread. It holds at most a few hundred short lines.
    val entries by produceState(emptyList<ActionRecord>(), bump) {
        value = withContext(Dispatchers.IO) { log.recent(HISTORY_SHOWN) }
    }

    fun replay(e: ActionRecord) {
        if (busy) return
        busy = true
        note = "Replaying #${e.id}..."; noteOk = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.Default) { ActionReplay.replay(e, registry, approval.approver, log) }
                note = result.text()
                noteOk = (result as? ReplayResult.Ran)?.same == true
                AppLog.i("History", result.text().lineSequence().first())
                bump++
            } finally {
                busy = false
            }
        }
    }

    ApprovalDialog(approval)

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear the history?") },
            text = { Text("This deletes every saved action on this phone. It cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch { withContext(Dispatchers.IO) { log.clear() }; note = null; expandedId = null; bump++ }
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
        )
    }

    Column(modifier.padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (entries.isEmpty()) "No actions saved yet" else "${entries.size} actions, newest first",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { copyToClipboard(ctx, "Savah action history", ActionText.all(entries), "History copied") }, enabled = entries.isNotEmpty()) { Text("Copy all") }
            TextButton(onClick = { confirmClear = true }, enabled = entries.isNotEmpty() && !busy) { Text("Clear") }
        }

        note?.let {
            Box(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh).heightIn(max = 170.dp).verticalScroll(rememberScrollState())
            ) {
                Text(
                    it, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall,
                    color = if (noteOk) Semantic.ok(mode) else Semantic.danger(mode)
                )
            }
        }

        var filter by rememberSaveable { mutableStateOf("") }
        val shown = entries.filter { it.callJson.contains(filter.trim(), ignoreCase = true) }
        if (entries.isNotEmpty()) androidx.compose.material3.OutlinedTextField(
            filter, { filter = it }, Modifier.fillMaxWidth().padding(bottom = 8.dp), label = { Text("Filter by tool or text") }, singleLine = true
        )

        // The list takes the height that is left and scrolls inside its own box.
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
            if (entries.isEmpty()) {
                Text(
                    "Nothing here yet. Run a tool (Developer > Tools, for example the echo example) and it appears here, with a Replay button.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(shown) { e ->
                        HistoryEntry(
                            e, mode, expanded = expandedId == e.id, busy = busy,
                            onToggle = { expandedId = if (expandedId == e.id) null else e.id },
                            onReplay = { replay(e) },
                            onCopy = { copyToClipboard(ctx, "Savah call", e.callJson, "Call copied") }
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun HistoryEntry(
    e: ActionRecord, mode: ThemeMode, expanded: Boolean, busy: Boolean,
    onToggle: () -> Unit, onReplay: () -> Unit, onCopy: () -> Unit
) {
    val color = when (e.outcome) {
        Outcome.OK -> Semantic.ok(mode)
        Outcome.DECLINED -> Semantic.warn(mode)
        else -> Semantic.danger(mode)
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("#${e.id}  ${e.tool}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text(
                        historyTime(e.timeMs) + (e.replayOf?.let { "  ·  replay of #$it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusChip(e.outcome.label, color)
            }
            Text(
                e.callJson, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
                maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis
            )
            Text(
                e.message, style = MaterialTheme.typography.bodySmall, color = color,
                maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis
            )
            Text(
                e.traceSummary(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis
            )
            if (expanded) {
                Text(
                    e.trace.detailed() + "\n" + (if (e.attempts > 0) "${e.attempts} ${if (e.attempts == 1) "try" else "tries"}, ${e.millis} ms" else "nothing ran"),
                    style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace
                )
            } else {
                Text("Tap for the full trace", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Replay", Modifier.weight(1f), Icons.Outlined.PlayArrow, enabled = !busy, onClick = onReplay)
            SecondaryButton("Copy call", Modifier.weight(1f), Icons.Outlined.ContentCopy, onClick = onCopy)
        }
    }
}

private fun historyTime(t: Long): String =
    java.text.SimpleDateFormat("MMM d  HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(t))

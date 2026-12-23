package savah.assistant.ui

import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import savah.assistant.capture.CaptureService
import savah.assistant.core.*
import savah.assistant.permissions.Permissions
import savah.assistant.storage.MediaItem
import kotlinx.coroutines.delay

/** Home: search, what is running now, and quick actions. History lives in Activity and History only. */
@Composable
fun HomeScreen(vm: LibraryViewModel, go: (Dest) -> Unit, onMenu: () -> Unit, openItem: (MediaItem) -> Unit) {
    val ctx = LocalContext.current
    val recording by Core.recording.collectAsStateWithLifecycle()
    val secs by Core.recordingSeconds.collectAsStateWithLifecycle()
    val observing by Core.observing.collectAsStateWithLifecycle()
    val paused by Core.observationPaused.collectAsStateWithLifecycle()
    val active by Core.activeWorkflowId.collectAsStateWithLifecycle()
    val workflows by Core.workflows.collectAsStateWithLifecycle()
    val activity by Core.activity.collectAsStateWithLifecycle()
    val lib by vm.state.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 16.dp)) {
        var query by rememberSaveable { mutableStateOf("") }
        var focused by remember { mutableStateOf(false) }
        var recents by remember { mutableStateOf(Core.store.recentSearches) }
        val focus = LocalFocusManager.current
        val showSearch = focused || query.isNotEmpty()
        fun closeSearch() { query = ""; focus.clearFocus() }
        BackHandler(enabled = showSearch) { closeSearch() }
        fun saveRecent(q: String) { Core.store.addRecentSearch(q); recents = Core.store.recentSearches }

        SearchRow(query, { query = it }, { focused = it }, showSearch, { closeSearch() }, onMenu, onSubmit = { saveRecent(query); focus.clearFocus() })

        if (showSearch) {
            val plan by androidx.compose.runtime.produceState(emptyList<savah.assistant.data.TaskEntity>() to emptyList<savah.assistant.data.NoteEntity>()) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { savah.assistant.data.Databases.tasks(ctx).list() to savah.assistant.data.Databases.notes(ctx).list() }
            }
            val own by androidx.compose.runtime.produceState(emptyList<savah.assistant.understand.PhraseBook.Entry>() to emptyList<savah.assistant.lists.ListBook.Item>()) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { savah.assistant.speech.AndroidWords.get(ctx).let { it.phrases.entries() to it.lists.items() } }.getOrDefault(value)
                }
            }
            val reminders by androidx.compose.runtime.produceState(emptyList<savah.assistant.data.ReminderEntity>()) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { savah.assistant.reminders.Reminders.dao(ctx).all() }.getOrDefault(value) }
            }
            val hits = remember(query, workflows, lib.items, activity, plan, own, reminders) {
                buildHits(query, workflows, lib.items, activity, go, openItem, plan.first, plan.second, own.first, own.second, reminders)
            }
            SearchPanel(query, hits, recents,
                onPick = { query = it },
                onClearRecents = { Core.store.recentSearches = emptyList(); recents = emptyList() },
                onHit = { h -> saveRecent(query); closeSearch(); h.action() })
            return@Column
        }

        val workflowName = workflows.firstOrNull { it.id == active }?.name
        val idle = !recording && workflowName == null && !observing
        HomeAssistant(go)
        SectionHeader("Running now")
        if (idle) {
            // Nothing to show, so nothing is boxed: one calm line.
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text("Nothing is running.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Group {
                if (recording) {
                    ListRow("Recording", "%02d:%02d".format(secs / 60, secs % 60),
                        leading = { Icon(Icons.Outlined.Videocam, null, tint = AvoRed, modifier = Modifier.size(22.dp)) },
                        trailing = {
                            Button(
                                onClick = { CaptureService.send(ctx, CaptureService.ACTION_REC_STOP) }, shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = AvoRed, contentColor = Color.White)
                            ) {
                                Icon(Icons.Outlined.Stop, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Stop")
                            }
                        })
                }
                if (workflowName != null) {
                    if (recording) RowDivider()
                    ListRow(workflowName, "Flow running", Icons.Outlined.AccountTree, trailing = {
                        DangerButton("Stop", icon = Icons.Outlined.Stop) { Core.emit(CoreEvent.EmergencyStop) }
                    })
                }
                if (observing) {
                    if (recording || workflowName != null) RowDivider()
                    ListRow(if (paused) "Observation paused" else "Observing selected apps", null, Icons.Outlined.Visibility, trailing = {
                        SecondaryButton("Stop") { Core.observing.value = false; Core.observationPaused.value = false }
                    })
                }
            }
        }

        // Setup banner: only while an essential permission is missing. When the last one is granted the ring turns green,
        // the banner shows "All set" for a moment, then it closes up.
        val tick = rememberTick(1500)
        val missingNow = remember(tick) { Permissions.missingEssentials(ctx) }
        var showSetup by remember { mutableStateOf(missingNow.isNotEmpty()) }
        LaunchedEffect(missingNow.isEmpty()) { if (missingNow.isEmpty()) { delay(1200); showSetup = false } else showSetup = true }

        if (showSetup) {
            Spacer(Modifier.height(20.dp))
            SetupBanner(granted = (Permissions.ESSENTIAL_COUNT - missingNow.size).coerceIn(0, Permissions.ESSENTIAL_COUNT), total = Permissions.ESSENTIAL_COUNT) { go(Dest.PERMISSIONS) }
        }

        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CaptureButton(Icons.Outlined.CameraAlt, "Screenshot", Modifier.weight(1f)) {
                if (EngineControl.ensure(ctx, Engine.CAPTURE, "Screenshots need the Capture Engine.")) CaptureService.send(ctx, CaptureService.ACTION_SHOT)
            }
            if (recording) CaptureButton(Icons.Outlined.Stop, "Stop recording", Modifier.weight(1f), danger = true) { CaptureService.send(ctx, CaptureService.ACTION_REC_STOP) }
            else CaptureButton(Icons.Outlined.Videocam, "Record screen", Modifier.weight(1f)) {
                if (EngineControl.ensure(ctx, Engine.CAPTURE, "Recording needs the Capture Engine.")) CaptureService.send(ctx, CaptureService.ACTION_REC_START)
            }
        }

        PrimaryButton("Talk to Savah", Modifier.fillMaxWidth().padding(top = 8.dp), Dest.VOICE_CONTROL.icon) { go(Dest.VOICE_CONTROL) }

        SectionHeader("Plan")
        ShortcutGrid(
            listOf(
                Shortcut(Dest.TODAY.icon, "Today", "Your day in one list") { go(Dest.TODAY) },
                Shortcut(Dest.TASKS.icon, "Tasks", "Add and tick off") { go(Dest.TASKS) },
                Shortcut(Dest.NOTES.icon, "Notes", "Read and search") { go(Dest.NOTES) },
                Shortcut(Dest.LISTS.icon, "Lists", "Shopping and more") { go(Dest.LISTS) },
                Shortcut(Dest.REMINDERS.icon, "Reminders", "What will ring") { go(Dest.REMINDERS) }
            )
        )

        SectionHeader("Voice")
        ShortcutGrid(
            listOf(
                Shortcut(Dest.PHRASES.icon, "Phrases", "Your own wording") { go(Dest.PHRASES) },
                Shortcut(Dest.DICTIONARY.icon, "Dictionary", "Teach your words") { go(Dest.DICTIONARY) },
                Shortcut(Dest.VOICE.icon, "Voice", "Model and accuracy") { go(Dest.VOICE) },
                Shortcut(Dest.LEARNING.icon, "Learning", "Predictions and recording") { go(Dest.LEARNING) }
            )
        )

        SectionHeader("Automate")
        ShortcutGrid(
            listOf(
                Shortcut(Icons.Outlined.AccountTree, "Build a flow", "Automate taps") { go(Dest.AUTOMATION) },
                Shortcut(Icons.Outlined.AutoAwesomeMosaic, "Templates", "Ready-made flows") { go(Dest.TEMPLATES) },
                Shortcut(Icons.Outlined.Schedule, "Schedule", "Run at set times") { go(Dest.SCHEDULES) },
                Shortcut(Icons.Outlined.Search, "Inspect an app", "See its buttons and fields") { go(Dest.INSPECTOR) }
            )
        )

        SectionHeader("More")
        ShortcutGrid(
            listOf(
                Shortcut(Icons.Outlined.History, "Activity", "Events, runs, captures") { go(Dest.ACTIVITY) },
                Shortcut(Dest.TOOLBOX.icon, "Toolbox", "Maths, text, dates") { go(Dest.TOOLBOX) },
                Shortcut(Dest.BENCHMARK.icon, "Model test", "Speed of AI models") { go(Dest.BENCHMARK) },
                Shortcut(Dest.TOOLS.icon, "Tools", "All Savah can do") { go(Dest.TOOLS) },
                Shortcut(Icons.Outlined.Lightbulb, "Help", "Getting started") { go(Dest.HELP) }
            )
        )
        Spacer(Modifier.height(24.dp))
    }
}

/** The two things people open the app to do. Saturated tonal buttons, icon beside label, sized like buttons rather than cards. */
@Composable
private fun CaptureButton(icon: ImageVector, label: String, modifier: Modifier, danger: Boolean = false, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val fg = if (danger) AvoRed else cs.onPrimaryContainer
    Row(
        modifier.avCardButton(shape = RoundedCornerShape(20.dp), tint = if (danger) AvoRed else null, container = cs.primaryContainer, onClick = onClick)
            .heightIn(min = 64.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.titleSmall, color = fg, maxLines = 1)
    }
}

private class Shortcut(val icon: ImageVector, val title: String, val subtitle: String, val onClick: () -> Unit)

/**
 * Shortcuts two to a row, so Home is about half as long as one row each. Two lines are kept for every subtitle, which keeps
 * the two tiles of a row the same height.
 */
@Composable
private fun ShortcutGrid(items: List<Shortcut>) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { sc ->
                    Column(Modifier.weight(1f).avCardButton(shape = RoundedCornerShape(20.dp), onClick = sc.onClick).padding(14.dp)) {
                        Icon(sc.icon, null, tint = cs.primary, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(sc.title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(sc.subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Red with nothing granted, amber halfway, green when everything is. */
private fun setupColor(fraction: Float, mode: ThemeMode): Color {
    val bad = Semantic.danger(mode); val mid = Semantic.warn(mode); val good = Semantic.ok(mode)
    val f = fraction.coerceIn(0f, 1f)
    return if (f < 0.5f) androidx.compose.ui.graphics.lerp(bad, mid, f * 2f) else androidx.compose.ui.graphics.lerp(mid, good, (f - 0.5f) * 2f)
}

/**
 * The Permission Centre banner. The ring is the progress and the only coloured part; the banner itself stays neutral.
 */
@Composable
private fun SetupBanner(granted: Int, total: Int, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val mode = themeMode()
    val fraction = if (total <= 0) 1f else granted / total.toFloat()
    val done = granted >= total
    val progress by animateFloatAsState(fraction, tween(500), label = "setupProgress")
    val ring by animateColorAsState(setupColor(fraction, mode), tween(500), label = "setupRing")
    Row(
        Modifier.fillMaxWidth().avCardButton(shape = RoundedCornerShape(24.dp), onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(44.dp), Alignment.Center) {
            CircularProgressIndicator(progress = { 1f }, modifier = Modifier.fillMaxSize(), color = ring.copy(alpha = 0.16f), strokeWidth = 4.dp, strokeCap = androidx.compose.ui.graphics.StrokeCap.Round)
            CircularProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxSize(), color = ring, strokeWidth = 4.dp, strokeCap = androidx.compose.ui.graphics.StrokeCap.Round)
            Icon(if (done) Icons.Outlined.Check else Icons.Outlined.Shield, null, tint = ring, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(if (done) "All set" else "Finish setup", style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 1)
            Text("$granted of $total permissions on", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1)
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

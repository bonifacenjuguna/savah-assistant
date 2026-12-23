package savah.assistant.ui

import android.Manifest
import android.content.Intent
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import savah.assistant.permissions.Permissions
import savah.assistant.speech.*
import savah.assistant.tools.*
import java.time.LocalTime
import kotlin.math.roundToInt

private val TABS = listOf("Talk", "Say", "Shortcuts", "Settings", "Status")

/** The Voice Control Center: talk, learn what to say, your own phrases, how Savah answers, and whether all is well. */
@Composable
fun VoiceControlScreen(requestPerm: (Array<String>, (Boolean) -> Unit) -> Unit, go: (Dest) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val speech = remember { AndroidSpeech.get(ctx) }
    val speaker = remember { AndroidSpeaker.get(ctx) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var bump by remember { mutableIntStateOf(0) }
    val tick = rememberTick(2000)

    val settings by produceState(TalkSettings(), bump, tick, VoiceSession.busy) { value = withContext(Dispatchers.IO) { speaker.store.settings() } }
    val status by produceState<SpeechStatus?>(null, bump, tick) { value = withContext(Dispatchers.IO) { speech.status() } }
    val voice by produceState<OutputStatus?>(null, bump, settings.voice) { value = speaker.status() }
    val health = status?.let { VoiceHealth.check(it.microphone, it.model, voice, Permissions.notifications(ctx), settings.speakReminders) }.orEmpty()
    val canListen = status?.let { it.microphone && it.model != null } == true

    fun change(edit: (TalkSettings) -> TalkSettings) {
        scope.launch { withContext(Dispatchers.IO) { speaker.store.change(edit) }; bump++ }
    }

    fun talk() {
        if (canListen) VoiceSession.listen(ctx) else tab = TABS.indexOf("Status")
    }

    fun say(text: String) { tab = 0; VoiceSession.send(ctx, text) }

    DisposableEffect(Unit) {
        VoiceSession.onPage = true
        onDispose {
            VoiceSession.onPage = false
            if (speech.live.value.active) speech.cancel()
            VoiceSession.approvals.pending?.answer?.complete(false)
        }
    }

    // The tile and the launcher shortcut open this page and start listening.
    LaunchedEffect(VoiceSession.talkRequests) {
        if (VoiceSession.takeTalkRequest()) {
            tab = 0
            delay(500)   // the microphone only works once the page is really in front
            val s = withContext(Dispatchers.IO) { speech.status() }
            if (s.microphone && s.model != null) VoiceSession.listen(ctx) else tab = TABS.indexOf("Status")
        }
    }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Voice Control", onBack)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TABS.forEachIndexed { i, name ->
                val label = if (name == "Status" && health.any { !it.ok }) "Status !" else name
                FilterChip(selected = tab == i, onClick = { tab = i }, label = { Text(label) })
            }
        }
        key(tab) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                when (TABS[tab]) {
                    "Talk" -> TalkTab(speech, speaker, settings, health, canListen, ::talk, ::say, ::change) { tab = TABS.indexOf("Status") }
                    "Say" -> SayTab(::say)
                    "Shortcuts" -> ShortcutsTab(::say)
                    "Settings" -> SettingsTab(speaker, settings, ::change)
                    else -> StatusTab(health, speaker, requestPerm, go) { bump++ }
                }
                Spacer(Modifier.height(32.dp))
            }
        }
    }
    ApprovalDialog(VoiceSession.approvals)
}

/** The big button. It breathes while idle and follows your voice while listening. */
@Composable
private fun Orb(listening: Boolean, level: Float, busy: Boolean, speaking: Boolean, label: String, onClick: () -> Unit) {
    val pulse = rememberInfiniteTransition(label = "orb")
    val breath by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(if (busy) 700 else 2200), RepeatMode.Reverse), label = "breath")
    val loud by animateFloatAsState(if (listening) level else 0f, tween(90), label = "level")
    val color = when {
        speaking -> MaterialTheme.colorScheme.tertiary
        listening -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    Box(Modifier.fillMaxWidth().height(200.dp), Alignment.Center) {
        Box(
            Modifier.size(200.dp).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
            Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val core = size.minDimension * 0.28f
                val grow = if (listening) loud else breath * 0.4f
                drawCircle(color.copy(alpha = 0.10f), core * (1.35f + grow * 0.4f))
                drawCircle(color.copy(alpha = 0.20f), core * (1.15f + grow * 0.25f))
                drawCircle(color, core)
            }
            Icon(
                if (speaking) Icons.Outlined.VolumeUp else if (listening) Icons.Outlined.GraphicEq else Icons.Outlined.Mic,
                null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(44.dp)
            )
        }
    }
}

@Composable
private fun TalkTab(
    speech: AndroidSpeech, speaker: AndroidSpeaker, settings: TalkSettings, health: List<VoiceHealth.Item>, canListen: Boolean,
    talk: () -> Unit, say: (String) -> Unit, change: ((TalkSettings) -> TalkSettings) -> Unit, showStatus: () -> Unit
) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val listening by speech.live.collectAsState()
    val speaking by speaker.speaking.collectAsState()
    val state = VoiceSession.state
    var typed by rememberSaveable { mutableStateOf("") }

    val label = when {
        speaking -> "Speaking. Tap to interrupt."
        listening.active -> "Listening. Tap to send."
        VoiceSession.busy -> "Working..."
        !canListen -> "Set up voice first"
        state.pending.isNotEmpty() -> "Waiting for your yes. Tap to answer."
        else -> "Tap to talk"
    }
    Orb(listening.active, listening.level, VoiceSession.busy, speaking, label) {
        when {
            speaking -> speaker.stop()
            listening.active -> speech.stop()
            else -> talk()
        }
    }
    Text(label, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    state.unspoken?.let { Text("Not said aloud: $it", Modifier.fillMaxWidth().padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center) }
    if (VoiceSession.problem.isNotEmpty()) Text(VoiceSession.problem, Modifier.fillMaxWidth().padding(top = 4.dp), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
    if (health.any { !it.ok }) TextButton(showStatus, Modifier.fillMaxWidth()) { Text("${VoiceHealth.headline(health)}. Show me.") }
    if (VoiceSession.busy) SecondaryButton("Stop everything", Modifier.fillMaxWidth().padding(top = 8.dp), Icons.Outlined.Stop) { VoiceSession.stop(ctx) }

    if (listening.active) VoicePanel(speech) { say(it) }

    if (state.pending.isNotEmpty() && !VoiceSession.busy) {
        SectionHeader("Waiting for you")
        Group {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                state.pending.forEach { c ->
                    Text(c.tool.replace('_', ' ') + ": " + c.args.values.filterNotNull().joinToString(", "), style = MaterialTheme.typography.titleMedium)
                }
                PrimaryButton("Do it", Modifier.fillMaxWidth().padding(top = 12.dp)) { VoiceSession.doIt(ctx) }
                SecondaryButton("Cancel", Modifier.fillMaxWidth().padding(top = 8.dp)) { VoiceSession.cancel() }
            }
        }
    }

    SectionHeader("Conversation")
    Group {
        if (state.lines.isEmpty()) EmptyState(Icons.Outlined.Forum, "Nothing yet", "Tap the circle and say \"good morning\". This is never saved.")
        else {
            val scroll = rememberScrollState()
            LaunchedEffect(state.lines.size) { scroll.animateScrollTo(scroll.maxValue) }
            Column(Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(scroll).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.lines.forEach { l -> Bubble(l) }
            }
            state.routeMs?.let { route ->
                Caption("Understood in $route ms" + (state.actionMs?.let { ", done in $it ms" } ?: ""))
            }
            RowDivider()
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton({ say("repeat") }, enabled = !VoiceSession.busy) { Text("Repeat") }
                TextButton({ clipboard.setText(AnnotatedString(state.lines.joinToString("\n") { (if (it.you) "You: " else "Savah: ") + it.text })) }) { Text("Copy") }
                TextButton({ VoiceSession.clear() }, enabled = !VoiceSession.busy) { Text("Clear") }
            }
        }
    }

    SectionHeader("Or type")
    OutlinedTextField(typed, { typed = it.take(200) }, Modifier.fillMaxWidth(), label = { Text("Type what you would say") }, maxLines = 3)
    PrimaryButton("Send", Modifier.fillMaxWidth().padding(top = 8.dp), Icons.Outlined.Send, enabled = typed.isNotBlank() && !VoiceSession.busy) { say(typed); typed = "" }

    val usual by produceState(emptyList<String>(), state.lines.size) {
        value = withContext(Dispatchers.IO) { AndroidWords.get(ctx).learning.usual(LocalTime.now().hour, 4) }
    }
    SectionHeader(if (usual.isEmpty()) "Try" else "You often say")
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        usual.ifEmpty { listOf("good morning", "what next", "battery", "torch on") }.forEach { s ->
            SuggestionChip(onClick = { say(s) }, label = { Text(s) })
        }
    }

    SectionHeader("Mode")
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val current = VoiceMode.of(settings)
        VoiceMode.values().forEach { m -> FilterChip(selected = current == m, onClick = { change(m::applyTo) }, label = { Text(m.title) }) }
    }
    Caption(VoiceMode.of(settings)?.about ?: "Your own mix. See Settings.")
}

@Composable
private fun Bubble(line: VoiceLine) {
    Box(Modifier.fillMaxWidth(), if (line.you) Alignment.CenterEnd else Alignment.CenterStart) {
        Text(
            line.text,
            Modifier.widthIn(max = 260.dp)
                .background(if (line.you) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            color = if (line.you) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

@Composable
private fun SayTab(say: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(query, { query = it.take(40) }, Modifier.fillMaxWidth().padding(top = 12.dp), label = { Text("Search what you can say") }, singleLine = true)
    Caption("Tap a line to try it without talking. Changes still ask first.")
    val found = VoiceGuide.search(query)
    if (found.isEmpty()) EmptyState(Icons.Outlined.Search, "Nothing matches", "Try \"timer\" or \"note\".")
    found.forEach { topic ->
        SectionHeader(topic.title)
        Group {
            topic.examples.forEachIndexed { i, example ->
                if (i > 0) RowDivider()
                ListRow(example, icon = Icons.Outlined.PlayArrow, onClick = { say(example) }, enabled = !VoiceSession.busy)
            }
        }
    }
}

@Composable
private fun ShortcutsTab(say: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var bump by remember { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    val routines by produceState(emptyList<Triple<Long, String, String>>(), bump, VoiceSession.busy) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                AndroidDataAccess(ctx.applicationContext).notes.list().filter { it.title.startsWith(ActionCommands.PREFIX) }.sortedBy { it.id }
                    .map { Triple(it.id, it.title.removePrefix(ActionCommands.PREFIX), it.body) }
            }.getOrDefault(emptyList())
        }
    }

    Caption("Your own words for several actions. Say the name and Savah does them.")
    SectionHeader("Your phrases")
    Group {
        if (routines.isEmpty()) EmptyState(Icons.Outlined.Bolt, "No phrases yet", "Make \"good night\" below.")
        routines.forEachIndexed { i, (id, title, commands) ->
            if (i > 0) RowDivider()
            ListRow(title, commands, Icons.Outlined.Bolt, onClick = { say("run $title") }, enabled = !VoiceSession.busy, trailing = {
                IconButton(onClick = {
                    // Deleting is high risk, so it asks in the confirmation box.
                    scope.launch {
                        val report = ToolRunner.run(Tools.get(ctx), ToolCall("delete_note", mapOf("id" to id)), VoiceSession.approvals.approver, recorder = ActionLogs.get(ctx))
                        message = if (report.ok) "Deleted." else "Not deleted."
                        bump++
                    }
                }) { Icon(Icons.Outlined.Delete, "Delete $title") }
            })
        }
    }

    SectionHeader("New phrase")
    Group {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            OutlinedTextField(name, { name = it.replace(":", "").take(40); message = "" }, Modifier.fillMaxWidth(), label = { Text("When I say") }, singleLine = true)
            OutlinedTextField(body, { body = it.take(200); message = "" }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Do this") },
                supportingText = { Text("Join steps with then: torch off then set volume to 0 percent") }, maxLines = 4)
            PrimaryButton("Save phrase", Modifier.fillMaxWidth().padding(top = 8.dp), enabled = name.isNotBlank() && body.isNotBlank()) {
                val title = name.trim()
                when {
                    routines.any { it.second.equals(title, ignoreCase = true) } -> message = "You already have that phrase."
                    Replies.control(title) != null || Replies.yesNo(title) != null -> message = "Savah already uses those words. Pick others."
                    ActionCommands.steps(body) == null -> message = "I do not understand one of those steps. Check the Say tab."
                    else -> scope.launch {
                        val report = runTool(ctx, "create_note", mapOf("title" to ActionCommands.PREFIX + title, "body" to body.trim()))
                        message = if (report.ok) "Saved. Say \"$title\"." else report.text()
                        if (report.ok) { name = ""; body = ""; bump++ }
                    }
                }
                Unit
            }
            if (message.isNotEmpty()) Text(message, Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun Chips(options: List<Pair<String, String>>, selected: String, pick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (id, title) -> FilterChip(selected = selected == id, onClick = { pick(id) }, label = { Text(title) }) }
    }
}

@Composable
private fun Level(title: String, value: Double, save: (Double) -> Unit) {
    var now by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text("$title ${(now * 10).roundToInt() / 10.0}", style = MaterialTheme.typography.bodyLarge)
        Slider(now, { now = it }, valueRange = 0.5f..2f, steps = 14, onValueChangeFinished = { save((now * 10).roundToInt() / 10.0) })
    }
}

@Composable
private fun HourRow(title: String, hour: Int, set: (Int) -> Unit) {
    ListRow(title, "%02d:00".format(hour), trailing = {
        Row {
            IconButton({ set((hour + 23) % 24) }) { Icon(Icons.Outlined.Remove, "$title earlier") }
            IconButton({ set((hour + 1) % 24) }) { Icon(Icons.Outlined.Add, "$title later") }
        }
    })
}

@Composable
private fun SettingsTab(speaker: AndroidSpeaker, s: TalkSettings, change: ((TalkSettings) -> TalkSettings) -> Unit) {
    val scope = rememberCoroutineScope()
    var tried by remember { mutableStateOf("") }
    val voices by produceState(emptyList<String>()) { value = speaker.voices() }

    SectionHeader("Answers")
    Group {
        Spacer(Modifier.height(8.dp))
        Chips(listOf("off" to "Silent", "short" to "Short", "full" to "Full"), s.reply.id) { id -> change { it.copy(reply = ReplyStyle.values().first { r -> r.id == id }) } }
        SwitchRow("Headphones only", "Stay quiet on the speaker", s.headphonesOnly) { on -> change { it.copy(headphonesOnly = on) } }
        RowDivider()
        SwitchRow("Read private things aloud", "Screen text, passwords and notifications", s.readPrivate) { on -> change { it.copy(readPrivate = on) } }
        RowDivider()
        SwitchRow("Speak reminders", "Says the reminder when it rings. Others may hear it.", s.speakReminders) { on -> change { it.copy(speakReminders = on) } }
    }

    SectionHeader("How careful")
    Group {
        Spacer(Modifier.height(8.dp))
        Chips(listOf("careful" to "Careful", "balanced" to "Balanced", "bold" to "Bold"), s.trust.id) { id -> change { it.copy(trust = Trust.values().first { t -> t.id == id }) } }
        Caption(
            when (s.trust) {
                Trust.CAREFUL -> "Asks before every change."
                Trust.BALANCED -> "Does easy-to-undo things at once. Asks before the rest."
                Trust.BOLD -> "Asks only before removing things, screen taps and typing, or when unsure."
            } + " High-risk actions always need your tap."
        )
    }

    SectionHeader("Conversation")
    Group {
        SwitchRow("Listen for my answer", "After a question, no tap needed", s.followUp) { on -> change { it.copy(followUp = on) } }
        RowDivider()
        SwitchRow("Hands free", "Keep listening after each command", s.keepListening) { on -> change { it.copy(keepListening = on) } }
    }

    SectionHeader("Quiet hours")
    Group {
        val on = s.quietFrom >= 0 && s.quietTo >= 0
        SwitchRow("Quiet at night", if (on) "No speaking between these hours" else "Off", on) { want ->
            change { it.copy(quietFrom = if (want) 22 else -1, quietTo = if (want) 6 else -1) }
        }
        if (on) {
            HourRow("From", s.quietFrom) { h -> change { it.copy(quietFrom = h) } }
            HourRow("Until", s.quietTo) { h -> change { it.copy(quietTo = h) } }
        }
    }

    SectionHeader("Voice")
    Group {
        Level("Speed", s.rate) { v -> change { it.copy(rate = v) } }
        Level("Pitch", s.pitch) { v -> change { it.copy(pitch = v) } }
        if (voices.isEmpty()) Caption("No offline English voice found yet.")
        else Column(Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
            (listOf("") + voices).forEach { v ->
                ListRow(if (v.isEmpty()) "Best voice (automatic)" else v, onClick = { change { it.copy(voice = v) } },
                    trailing = { RadioButton(selected = s.voice == v, onClick = null) })
            }
        }
        PrimaryButton("Test voice", Modifier.fillMaxWidth().padding(16.dp), Icons.Outlined.VolumeUp) {
            scope.launch {
                val result = speaker.say("Hello. This is how I sound. Your timer is set for ten minutes.")
                tried = when (result) { is SayResult.Skipped -> result.reason; is SayResult.Failed -> result.reason; else -> "" }
            }
        }
        if (tried.isNotEmpty()) Caption(tried)
    }
}

@Composable
private fun StatusTab(
    health: List<VoiceHealth.Item>, speaker: AndroidSpeaker, requestPerm: (Array<String>, (Boolean) -> Unit) -> Unit, go: (Dest) -> Unit, refresh: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var cleared by remember { mutableIntStateOf(0) }
    val numbers by produceState("", cleared, VoiceSession.busy) { value = withContext(Dispatchers.IO) { speaker.store.numbers().summary() } }
    val learned by produceState("") { value = withContext(Dispatchers.IO) { AndroidWords.get(ctx).learning.summary() } }

    fun fix(what: VoiceHealth.Fix) {
        when (what) {
            VoiceHealth.Fix.MICROPHONE -> requestPerm(arrayOf(Manifest.permission.RECORD_AUDIO)) { ok -> if (!ok) Permissions.appDetails(ctx); refresh() }
            VoiceHealth.Fix.MODEL -> go(Dest.VOICE)
            VoiceHealth.Fix.NOTIFICATIONS -> Permissions.appDetails(ctx)
            VoiceHealth.Fix.VOICE_ENGINE -> runCatching { ctx.startActivity(Intent("com.android.settings.TTS_SETTINGS")) }.onFailure { Permissions.appDetails(ctx) }
        }
    }

    SectionHeader(if (health.isEmpty()) "Checking..." else VoiceHealth.headline(health))
    Group {
        health.forEachIndexed { i, item ->
            if (i > 0) RowDivider()
            ListRow(item.title, item.detail, if (item.ok) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                onClick = item.fix?.let { f -> { fix(f) } }, trailing = if (item.fix == null) null else ({ Text("Fix", color = MaterialTheme.colorScheme.primary) }))
        }
    }

    SectionHeader("Your numbers")
    Group {
        Text(numbers, Modifier.padding(16.dp))
        TextButton({ scope.launch { withContext(Dispatchers.IO) { speaker.store.clearNumbers() }; cleared++ } }, Modifier.padding(horizontal = 8.dp)) { Text("Start again") }
    }

    SectionHeader("Make it better")
    Group {
        ListRow("Speech model and accuracy", "Import a model, run the accuracy test", Dest.VOICE.icon, onClick = { go(Dest.VOICE) })
        RowDivider()
        ListRow("Dictionary", "Your names and slang", Dest.DICTIONARY.icon, onClick = { go(Dest.DICTIONARY) })
        RowDivider()
        ListRow("Learning", learned, Dest.LEARNING.icon, onClick = { go(Dest.LEARNING) })
        RowDivider()
        ListRow("History", "Every action voice has run", Icons.Outlined.History, onClick = { go(Dest.DEVELOPER) })
    }

    QuickTilesSection()
}

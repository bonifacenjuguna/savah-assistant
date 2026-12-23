package savah.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import savah.assistant.core.*
import savah.assistant.storage.MediaItem

class Hit(val group: String, val title: String, val subtitle: String?, val icon: ImageVector, val action: () -> Unit)

private class PageEntry(val dest: Dest, val title: String, val subtitle: String, val keywords: String)

private val pages = listOf(
    PageEntry(Dest.BENCHMARK, "Model test", "How fast AI models run on this phone", "model models ai benchmark speed accuracy exam score try test llm gemma offline memory"),
    PageEntry(Dest.LISTS, "Lists", "Shopping and other lists", "list lists shopping grocery groceries buy items tick packing"),
    PageEntry(Dest.PHRASES, "Phrases", "Teach Savah your own wording", "phrase phrases teach meaning say understand wording alias"),
    PageEntry(Dest.VOICE_CONTROL, "Voice Control", "Talk, what to say, your phrases, voice settings", "voice control center centre talk assistant command phrase routine shortcut reply speak speed pitch quiet hours hands free mode careful reminders"),
    PageEntry(Dest.VOICE, "Voice", "Speak commands, speech model, accuracy test", "voice speech speak talk mic microphone listen dictate vosk model offline transcript accuracy"),
    PageEntry(Dest.LEARNING, "Learning", "What Savah learned, recording settings, export", "learning learn predict autocomplete suggestions statistics export import record send pause voice settings boost quiet"),
    PageEntry(Dest.DICTIONARY, "Dictionary", "Your words, spell check, word lists", "dictionary words spelling spell check autocorrect teach voice accent pronunciation swahili sheng slang names import"),
    PageEntry(Dest.OVERLAY, "Overlay Studio", "Orb, quick actions, window, appearance", "overlay floating orb handle window opacity corner radius icon size lock side snap tools theme gestures drag resize"),
    PageEntry(Dest.AUTOMATION, "Automation Studio", "Flows, triggers, conditions, actions, canvas", "automation automate flow flows workflow trigger condition action node canvas tag folder run stop emergency"),
    PageEntry(Dest.CAPTURE, "Capture", "Screenshots, recording, quality, library", "capture screenshot record recording quality fps bitrate scale microphone audio save location library files gallery photos videos"),
    PageEntry(Dest.LIBRARY, "Library", "Screenshots and recordings", "library files gallery screenshots recordings photos videos storage sort filter"),
    PageEntry(Dest.APPS, "Supported Apps", "Apps Savah may observe", "apps supported observe accessibility selected capabilities system background sort category"),
    PageEntry(Dest.INSPECTOR, "UI Inspector", "Browse an app's interface elements", "inspect inspector elements hierarchy ui tree"),
    PageEntry(Dest.VARIABLES, "Variables", "Values flows remember: global and local variables", "variable variables var global local value counter count store memory number text yes no date time type constant read-only hidden secret share reuse inspect"),
    PageEntry(Dest.SCHEDULES, "Schedules", "Run flows at set times", "schedule schedules scheduler timer time daily weekly repeat once recurring run later automatic alarm retry charging wifi battery"),
    PageEntry(Dest.ANALYSIS, "Smart Analysis", "Conflicts, logic checks, structure and dependencies", "analysis analyse analyze smart aai conflict conflicts clash logic contradiction dead branch unreachable dependency dependencies map weakness problem check validate review health"),
    PageEntry(Dest.NOTIF_RULES, "Notification Rules", "Notifications · run flows when a notification matches", "notification notifications rule rules trigger match keyword title text app listener access whatsapp message dismiss cooldown"),
    PageEntry(Dest.ACTIVITY, "Activity and History", "Events, flow runs, observations, captures", "activity history log events runs observations captures clear"),
    PageEntry(Dest.PERMISSIONS, "Permission Centre", "Engines, permissions and what is collected", "permission permissions privacy engines engine switch enable overlay accessibility notifications microphone storage battery data collected stored"),
    PageEntry(Dest.NOTIFICATIONS, "Notifications", "What Savah shows and how to manage it", "notifications notification channels sound alerts"),
    PageEntry(Dest.DEVELOPER, "Developer", "Console, events, crash report, diagnostics, tools", "developer console log live crash report diagnostics debug events tools test error strictmode reset overlay position"),
    PageEntry(Dest.PRIVILEGE, "Privilege Status", "Green or red for every permission tier", "privilege status tier adb secure settings usage stats logs dump shizuku device owner granted missing red green"),
    PageEntry(Dest.BACKUP, "Backup & Restore", "Export, import and restore flows and settings", "backup restore export import svx flows settings recovery password encrypt share save file history"),
    PageEntry(Dest.HELP, "Help", "Getting started, gestures, permissions, flows, troubleshooting", "help guide how to start gestures troubleshoot problem support"),
    PageEntry(Dest.ABOUT, "About", "App info, version, stored data", "about version device app info data delete wipe retention observations"),
    PageEntry(Dest.SETTINGS, "Settings", "Appearance, apps, privacy, backup and help", "settings appearance theme supported apps privacy backup help about"),
    PageEntry(Dest.APPEARANCE, "Appearance", "Device default, dark, AMOLED black or light, haptics", "appearance theme dark light amoled black device default colour haptic haptics vibration vibrate feedback"),
    PageEntry(Dest.SECURITY, "Security and lock", "Fingerprint or screen lock, encryption, emergency stop", "security lock biometric fingerprint face pin screen lock encrypt encryption recents screenshot protect protected emergency stop shake volume"),
    PageEntry(Dest.AUTO_BACKUP, "Automatic backups", "Back up on a schedule, copy to a folder", "automatic auto backup schedule folder cloud drive password keep"),
    PageEntry(Dest.RELIABILITY, "Keep Savah running", "Battery settings so flows are not cut off", "battery optimisation optimization background restricted autostart doze keep running killed stops"),
)

private val settingsHits = listOf(
    Triple("Theme", "Appearance · device default, dark, AMOLED black or light", Dest.APPEARANCE) to "theme dark light amoled black appearance colour device default",
    Triple("Data retention", "About · how long observations are kept", Dest.ABOUT) to "retention keep delete observations days",
    Triple("Delete all app data", "About", Dest.ABOUT) to "wipe erase reset data delete",
    Triple("Battery optimisation", "Permission Centre · keep the overlay alive", Dest.PERMISSIONS) to "battery optimisation unrestricted power",
    Triple("Recording quality", "Capture · frame rate, bitrate, size", Dest.CAPTURE) to "recording quality fps frame rate bitrate scale resolution",
    Triple("Record microphone", "Capture", Dest.CAPTURE) to "microphone mic audio sound record",
    Triple("Overlay size and opacity", "Overlay Studio", Dest.OVERLAY) to "overlay size opacity transparent corner radius handle icon",
    Triple("Lock orb to a side", "Overlay Studio", Dest.OVERLAY) to "lock side edge dock snap vertical move drag position reset",
    Triple("Display over other apps", "Permission Centre", Dest.PERMISSIONS) to "display over other apps overlay permission draw",
    Triple("Accessibility service", "Permission Centre", Dest.PERMISSIONS) to "accessibility service permission enable",
    Triple("Data that may be collected", "Permission Centre", Dest.PERMISSIONS) to "data categories collected text privacy",
    Triple("Last crash report", "Developer", Dest.DEVELOPER) to "crash report error copy bug",
)

private fun matches(q: String, text: String): Boolean {
    val t = text.lowercase()
    return q.lowercase().split(' ').filter { it.isNotBlank() }.all { t.contains(it) }
}

fun buildHits(q: String, workflows: List<Workflow>, items: List<MediaItem>, activity: List<ActivityEntry>, go: (Dest) -> Unit, open: (MediaItem) -> Unit,
    tasks: List<savah.assistant.data.TaskEntity> = emptyList(), notes: List<savah.assistant.data.NoteEntity> = emptyList(),
    phrases: List<savah.assistant.understand.PhraseBook.Entry> = emptyList(), listItems: List<savah.assistant.lists.ListBook.Item> = emptyList(),
    reminders: List<savah.assistant.data.ReminderEntity> = emptyList()): List<Hit> {
    val query = q.trim()
    if (query.isEmpty()) return emptyList()
    val out = ArrayList<Hit>()
    pages.filter { matches(query, it.title + " " + it.keywords) }.forEach { p -> out += Hit("Pages", p.title, p.subtitle, p.dest.icon) { go(p.dest) } }
    settingsHits.filter { (t, k) -> matches(query, t.first + " " + k) }.forEach { (t, _) -> out += Hit("Settings", t.first, t.second, Icons.Outlined.Tune) { go(t.third) } }
    workflows.filter { matches(query, it.name + " " + it.description + " " + it.folder + " " + it.tags.joinToString(" ")) }.take(5).forEach { w ->
        out += Hit("Flows", w.name, w.trigger.short() + (if (w.folder.isNotBlank()) " · ${w.folder}" else ""), Icons.Outlined.AccountTree) { go(Dest.AUTOMATION) }
    }
    items.filter { matches(query, it.name) }.take(6).forEach { m ->
        out += Hit("Captures", m.name, "${fmtDate(m.dateMs)} · ${fmtSize(m.sizeBytes)}", if (m.mime.startsWith("video")) Icons.Outlined.Movie else Icons.Outlined.Image) { open(m) }
    }
    tasks.filter { matches(query, it.title + " " + it.notes) }.take(5).forEach { t ->
        out += Hit("Tasks", t.title, if (t.done) "Done" else "Open", Dest.TASKS.icon) { go(Dest.TASKS) }
    }
    notes.filter { matches(query, it.title + " " + it.body) }.take(5).forEach { n ->
        out += Hit("Notes", n.title, n.body.take(60).ifEmpty { null }, Dest.NOTES.icon) { go(Dest.NOTES) }
    }
    phrases.filter { matches(query, it.said + " " + it.meant) }.take(5).forEach { p ->
        out += Hit("Phrases", p.said, p.meant, Dest.PHRASES.icon) { go(Dest.PHRASES) }
    }
    listItems.filter { matches(query, it.name + " " + it.list) }.take(5).forEach { i ->
        out += Hit("Lists", i.name, i.list + if (i.done) " · done" else "", Dest.LISTS.icon) { go(Dest.LISTS) }
    }
    reminders.filter { matches(query, it.title) }.take(5).forEach { r ->
        out += Hit("Reminders", r.title, if (r.done) "Shown" else "Waiting", Dest.REMINDERS.icon) { go(Dest.REMINDERS) }
    }
    activity.filter { matches(query, it.message) }.take(4).forEach { a ->
        out += Hit("Activity", a.message, "${a.engine.label} · ${fmtTime(a.time)}", Icons.Outlined.History) { go(Dest.ACTIVITY) }
    }
    return out
}

/** One pill: the menu (or back, while searching) sits inside the field, the way Google's own search bars do. */
@Composable
fun SearchRow(query: String, onQuery: (String) -> Unit, onFocus: (Boolean) -> Unit, searching: Boolean, onExit: () -> Unit, onMenu: () -> Unit, onSubmit: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).height(56.dp).clip(CircleShape).background(cs.surfaceContainerHigh).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (searching) IconButton(onClick = onExit, modifier = Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Exit search") }
        else IconButton(onClick = onMenu, modifier = Modifier.size(48.dp)) { Icon(Icons.Outlined.Menu, "Open menu") }
        Box(Modifier.weight(1f).onFocusChanged { onFocus(it.hasFocus) }, contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) Text("Search Savah", style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant, maxLines = 1)
            BasicTextField(
                value = query, onValueChange = onQuery,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
                cursorBrush = SolidColor(cs.onSurface),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() })
            )
        }
        if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }, modifier = Modifier.size(48.dp)) { Icon(Icons.Outlined.Close, "Clear search", modifier = Modifier.size(20.dp)) }
        else if (!searching) NotificationBell()
        if (query.isEmpty()) Icon(Icons.Outlined.Search, null, tint = cs.onSurfaceVariant, modifier = Modifier.padding(end = 14.dp).size(22.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchPanel(query: String, hits: List<Hit>, recents: List<String>, onPick: (String) -> Unit, onClearRecents: () -> Unit, onHit: (Hit) -> Unit) {
    if (query.isBlank()) {
        if (recents.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Recent", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f).padding(start = 16.dp))
                TextButton(onClick = onClearRecents) { Text("Clear") }
            }
            Group { recents.forEachIndexed { i, r -> if (i > 0) RowDivider(); ListRow(r, null, Icons.Outlined.History, onClick = { onPick(r) }) } }
        }
        SectionHeader("Try")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Screenshot", "Permissions", "Theme", "Flow", "Microphone", "Lock").forEach { s ->
                AssistChip(onClick = { onPick(s) }, label = { Text(s) })
            }
        }
        return
    }
    if (hits.isEmpty()) { EmptyState(Icons.Outlined.SearchOff, "No results", "Nothing matches \"${query.trim()}\". Try a page name, a setting, a flow or a file name."); return }
    hits.groupBy { it.group }.forEach { (g, list) ->
        SectionHeader(g)
        Group { list.forEachIndexed { i, h -> if (i > 0) RowDivider(); ListRow(h.title, h.subtitle, h.icon, onClick = { onHit(h) }) } }
    }
    Spacer(Modifier.height(24.dp))
}

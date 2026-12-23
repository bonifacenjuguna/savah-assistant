package savah.assistant.ui

import android.Manifest
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import savah.assistant.R
import savah.assistant.core.*
import savah.assistant.overlay.OverlayService
import savah.assistant.permissions.Permissions

// ======================================================================================================
// Notifications
// ======================================================================================================

@Composable
fun NotificationsScreen(requestPerm: (Array<String>, (Boolean) -> Unit) -> Unit, onBack: () -> Unit, startTab: Int = 0) {
    var tab by rememberSaveable { mutableIntStateOf(startTab) }
    Column(Modifier.fillMaxSize()) {
        AvTopBar("Notifications", onBack)
        TabRow(selectedTabIndex = tab, containerColor = Color.Transparent) {
            AvTab(tab == 0, { tab = 0 }, text = { Text("Overview") })
            AvTab(tab == 1, { tab = 1 }, text = { Text("Rules") })
            AvTab(tab == 2, { tab = 2 }, text = { Text("History") })
        }
        when (tab) {
            0 -> NotificationsOverview(requestPerm, openRules = { tab = 1 }, openHistory = { tab = 2 })
            1 -> NotifRulesPane(history = false)
            else -> NotifRulesPane(history = true)
        }
    }
}

@Composable
private fun NotificationsOverview(requestPerm: (Array<String>, (Boolean) -> Unit) -> Unit, openRules: () -> Unit, openHistory: () -> Unit) {
    val ctx = LocalContext.current
    val mode = themeMode()
    val tick = rememberTick(1500)
    val allowed = remember(tick) { Permissions.notifications(ctx) }
    remember { savah.assistant.notifrules.NotifRepo.init(ctx); true }   // runs once; returns true because remember must not return Unit
    val rules by savah.assistant.notifrules.NotifRepo.rules.collectAsStateWithLifecycle()
    val records by savah.assistant.notifrules.NotifRepo.records.collectAsStateWithLifecycle()
    val engine = remember(tick) { Core.status(ctx, Engine.NOTIFICATION) }
    val activeRules = rules.count { it.isActive }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        SectionHeader("Savah notifications")
        Group {
            ListRow("Show notifications", null,
                Icons.Outlined.Notifications,
                trailing = { StatusChip(if (allowed) "Allowed" else "Blocked", if (allowed) Semantic.ok(mode) else Semantic.warn(mode)) })
        }
        if (!allowed) {
            Spacer(Modifier.height(10.dp))
            PrimaryButton("Allow notifications", Modifier.fillMaxWidth(), Icons.Outlined.NotificationsActive) {
                if (Build.VERSION.SDK_INT >= 33) requestPerm(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) { ok -> if (!ok) Permissions.notificationSettings(ctx) }
                else Permissions.notificationSettings(ctx)
            }
        }

        SectionHeader("Notification rules")
        Group {
            val (txt, col) = when (engine) {
                EngineStatus.ENABLED -> "Ready" to Semantic.ok(mode)
                EngineStatus.AUTH_REQUIRED -> "Needs access" to Semantic.warn(mode)
                else -> "Off" to MaterialTheme.colorScheme.onSurfaceVariant
            }
            ListRow("Rules", if (rules.isEmpty()) "No rules yet" else "$activeRules active of ${rules.size}", Icons.Outlined.Rule,
                trailing = { StatusChip(txt, col) }, onClick = openRules)
            RowDivider()
            ListRow("Trigger history", if (records.isEmpty()) "None yet" else "${records.size} recent trigger${if (records.size == 1) "" else "s"}", Icons.Outlined.History, onClick = openHistory)
        }

        SectionHeader("Manage")
        Group {
            ListRow("System notification settings", "Channels, sound, lock screen", Icons.Outlined.Tune, onClick = { Permissions.notificationSettings(ctx) })
        }
        HelpLink("notifications", "What Savah notifies about")
        Spacer(Modifier.height(24.dp))
    }
}

// ======================================================================================================
// Developer
// ======================================================================================================

private enum class DevTab(val label: String) { CONSOLE("Console"), EVENTS("Events"), STATUS("Status"), TOOLS("Tools"), HISTORY("History") }

/**
 * The Developer page: five tabs so nothing is cramped. Console (the live app log, full height), Events (the engines' live event log,
 * scrolls on its own), Status (crash report, log settings, diagnostics, overlay, engine states), Tools (the tool contract) and
 * History (every action the tool runner did, with a Replay button, Step 1.5).
 */
@Composable
fun DeveloperScreen(onBack: () -> Unit, onOpenTools: () -> Unit = {}) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        AvTopBar("Developer", onBack)
        TabRow(selectedTabIndex = tab, containerColor = Color.Transparent) {
            // Five tabs share the width. The content version of Tab has no side padding, so every label stays whole on a narrow phone.
            DevTab.entries.forEachIndexed { i, t ->
                Tab(selected = tab == i, onClick = { tab = i }) {
                    Text(t.label, Modifier.padding(vertical = 14.dp), maxLines = 1, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        when (DevTab.entries[tab]) {
            DevTab.CONSOLE -> DevConsolePanel(onOpenTools, Modifier.weight(1f).fillMaxWidth())
            DevTab.EVENTS -> DevEventsPanel(Modifier.weight(1f).fillMaxWidth())
            DevTab.STATUS -> DevStatusPanel(Modifier.weight(1f).fillMaxWidth())
            DevTab.TOOLS -> DevToolsPanel(onOpenTools, Modifier.weight(1f).fillMaxWidth())
            DevTab.HISTORY -> DevHistoryPanel(Modifier.weight(1f).fillMaxWidth())
        }
    }
}

/** The engines' live event log. It has its own scroll area and shows at most [MAX_SHOWN] events, so it can never grow the page. */
@Composable
private fun DevEventsPanel(modifier: Modifier) {
    val ask = rememberConfirm()
    val mode = themeMode()
    val activity by Core.activity.collectAsStateWithLifecycle()
    val shown = activity.take(MAX_SHOWN)
    Column(modifier.padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (activity.isEmpty()) "No events yet" else "Showing ${shown.size} of ${activity.size} events",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { ask("Clear events?", "The event list is emptied. This cannot be undone.", "Clear") { Core.clearActivity() } }) { Text("Clear") }
        }
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
            if (shown.isEmpty()) {
                Text("Waiting for events.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(shown) { e ->
                        val col = when (e.severity) { Severity.ERROR -> Semantic.danger(mode); Severity.WARNING -> Semantic.warn(mode); else -> MaterialTheme.colorScheme.onSurface }
                        Text("${fmtTimeShort(e.time)}  ${e.engine.name.take(3)}  ${e.message}", style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), fontFamily = FontFamily.Monospace, color = col)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

private const val MAX_SHOWN = 200

@Composable
private fun DevToolsPanel(onOpenTools: () -> Unit, modifier: Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        SectionHeader("Tool contract")
        Group {
            ListRow("Registered tools", "Every tool with its risk and schema. Check and run calls", Icons.Outlined.Build, onClick = onOpenTools)
        }
        SectionHeader("Memory leaks")
        Group {
            ListRow(
                "Leak Watch", "Debug builds only. Savah's own watcher: a screen or service that is still in memory 5 seconds after it was destroyed " +
                    "shows as an amber line in the Console and is counted in Developer > Status.",
                Icons.Outlined.Memory
            )
            RowDivider()
            ListRow(
                "Leaks (LeakCanary)", "Debug builds only. It has its own Leaks icon on the home screen, runs only on this phone and has no internet access. " +
                    "Open that icon to see leaks. It can be removed from the build at any time (see docs/HANDOFF.md).",
                Icons.Outlined.Memory
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun DevStatusPanel(modifier: Modifier) {
    val ask = rememberConfirm()
    val ctx = LocalContext.current
    val s = Core.store
    val mode = themeMode()
    val tick = rememberTick(1500)
    var crash by remember { mutableStateOf(CrashLog.last(ctx)) }
    var debug by remember { mutableStateOf(s.overlayDebug) }

    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            SectionHeader("Crash report")
            Group {
                if (crash == null) ListRow("No crash recorded", "The last crash or handled error is kept here", Icons.Outlined.BugReport)
                else Column(Modifier.padding(16.dp)) {
                    Text(crash!!, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, maxLines = 12, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton("Copy", Modifier.weight(1f), Icons.Outlined.ContentCopy) { copyToClipboard(ctx, "Savah crash", crash!!) }
                        SecondaryButton("Clear", Modifier.weight(1f), Icons.Outlined.Delete) { ask("Clear the crash report?", "Copy it first if you still need it.", "Clear") { CrashLog.clear(ctx); crash = null } }
                    }
                }
            }

            SectionHeader("App log")
            var logBytes by remember { mutableStateOf(AppLog.sizeBytes(ctx)) }
            var logOn by remember { mutableStateOf(AppLog.enabled) }
            Group {
                SwitchRow("Save app log", "Keeps a short, cleaned log on this phone to help find bugs. Turn off to stop saving.", logOn) { logOn = it; AppLog.enabled = it }
                RowDivider()
                ListRow("Share log file", "Passwords, tokens and e-mail addresses are removed before anything is saved", Icons.Outlined.Share,
                    onClick = { ctx.startActivity(AppLog.shareIntent(ctx, Diagnostics.build(ctx)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) })
                RowDivider()
                ListRow("Copy recent log", "The last 150 lines", Icons.Outlined.ContentCopy,
                    onClick = { copyToClipboard(ctx, "Savah log", AppLog.recent(ctx).ifBlank { "(empty)" }, "Log copied") })
                RowDivider()
                ListRow("Clear log", "${logBytes / 1024} KB saved on this phone, never uploaded", Icons.Outlined.Delete,
                    onClick = { ask("Clear the app log?", "The saved log is removed. This cannot be undone.", "Clear") { AppLog.clear(ctx); logBytes = 0L } })
            }

            SectionHeader("Diagnostics")
            Group {
                ListRow("Copy diagnostics", "Version, device, engine and permission state, recent events", Icons.Outlined.ContentCopy,
                    onClick = { copyToClipboard(ctx, "Savah diagnostics", Diagnostics.build(ctx), "Diagnostics copied") })
            }

            SectionHeader("Accessibility")
            var keep by remember { mutableStateOf(savah.assistant.accessibility.AccessibilityKeeper.wanted(ctx)) }
            val canKeep = remember(tick) { savah.assistant.accessibility.AccessibilityKeeper.canWrite(ctx) }
            Group {
                SwitchRow(
                    "Keep Accessibility on",
                    if (canKeep) "If Android switches it off (after a reinstall, restart or crash), Savah switches it back on when it starts or is opened. Turn this off to stop that."
                    else "Needs the Secure settings permission: run scripts\\setup_adb.ps1 once from the PC. Until then Savah cannot do this.",
                    keep, enabled = canKeep
                ) { keep = it; savah.assistant.accessibility.AccessibilityKeeper.setWanted(ctx, it) }
            }

            SectionHeader("Leak Watch")
            var leakNote by remember { mutableStateOf<String?>(null) }
            val leaks = remember(tick, leakNote) { LeakWatch.counts() }
            Group {
                if (leaks == null) {
                    ListRow("Leak Watch is off", "Debug builds only. A release build never installs it.", Icons.Outlined.Memory)
                } else {
                    ListRow(
                        "Destroyed screens and services",
                        "Watched ${leaks.watched}, freed ${leaks.released}, still in memory ${leaks.stillInMemory}, waiting ${leaks.waiting}. " +
                            "An amber line in the Console names each one that stayed in memory.",
                        Icons.Outlined.Memory,
                        trailing = { if (leaks.stillInMemory == 0) StatusChip("clean", Semantic.ok(mode)) else StatusChip("${leaks.stillInMemory} leaked", Semantic.warn(mode)) }
                    )
                    RowDivider()
                    ListRow("Check now", leakNote ?: "Looks at everything whose 5 second wait is over", Icons.Outlined.Refresh, onClick = {
                        val r = LeakWatch.checkNow()
                        leakNote = if (r == null) "Leak Watch is off" else if (r.checked == 0) "Nothing is due yet (${r.notDueYet} waiting)" else "Checked ${r.checked}: ${r.released} freed, ${r.leaked} leaked"
                    })
                    RowDivider()
                    ListRow("Reset counts", "Starts the numbers again from zero", Icons.Outlined.Delete, onClick = { LeakWatch.reset(); leakNote = "Counts reset" })
                }
            }

            SectionHeader("Overlay")
            Group {
                SwitchRow("Overlay debug log", "Writes every window change and ring layout to the Events tab", debug) { debug = it; s.overlayDebug = it }
                RowDivider()
                ListRow("Reset overlay position", "Puts the orb back on the right edge, minimised", Icons.Outlined.Refresh, onClick = {
                    s.anchorFx = 1f; s.anchorFy = 0.4f; s.windowMode = WindowMode.MINIMISED
                    OverlayService.refresh(ctx)
                    android.widget.Toast.makeText(ctx, "Overlay position reset", android.widget.Toast.LENGTH_SHORT).show()
                })
            }

            SectionHeader("Engine states")
            Group {
                Engine.entries.forEachIndexed { i, e ->
                    if (i > 0) RowDivider()
                    val st = remember(tick) { Core.status(ctx, e) }
                    val col = when (st) {
                        EngineStatus.ENABLED -> Semantic.ok(mode); EngineStatus.AUTH_REQUIRED -> Semantic.warn(mode)
                        EngineStatus.UNAVAILABLE -> Semantic.danger(mode); EngineStatus.DISABLED -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    ListRow(e.label, "Switch ${if (s.engineEnabled(e)) "on" else "off"}", trailing = { StatusChip(st.name.lowercase().replace('_', ' '), col) })
                }
            }
        Spacer(Modifier.height(24.dp))
    }
}

private fun fmtTimeShort(t: Long) = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(t))

// ======================================================================================================
// Help
// ======================================================================================================

private class HelpTopic(val id: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val title: String, val body: String)

private val helpTopics = listOf(
    HelpTopic("start", Icons.Outlined.RocketLaunch, "Getting started",
        "Savah works through four engines: Overlay (floating controls), Capture (screenshots and recording), Accessibility (reading and tapping other apps) and Automation (flows you build).\n\n" +
            "You only turn on what you need, in the Permission Centre. The first time you open the app, and whenever a feature needs an engine that is off, Savah asks and takes you straight to the right permission.\n\n" +
            "Flows can be built any time. To run them, the Automation Engine must be on."),
    HelpTopic("overlay", Icons.Outlined.Layers, "Overlay",
        "Tap the orb to open quick actions. The actions fan out on the side with room, so they never run off the screen.\n\n" +
            "Press and hold the orb, or drag the window header, to move it. An open window keeps its shape while you move it: hold it (or drag the header) and it lifts slightly, then stays where you drop it. To make it an orb, tap the minimise button; the orb then moves and settles on an edge. The sun in the quick actions switches the orb between Light, Dark and AMOLED Black. Drag a corner of the window, or pinch with two fingers, to resize it.\n\n" +
            "Settings in Overlay Studio:\n" +
            "• Snap to screen edge: the orb settles on the nearest edge (top, bottom or side) and goes flat against it.\n" +
            "• Lock orb to a side: the orb stays on its edge and slides only up and down. The open window follows it.\n" +
            "• Lock overlay: visible but touch-through, so taps reach the apps below. Unlock it from the notification.\n" +
            "• Tap outside to minimise: a tap outside the expanded window minimises it and still reaches the app underneath.\n" +
            "• Status pill: a small separate window while a flow runs or observation is on. It keeps clear of the control window.\n" +
            "• Tools: hold the handle and drag a tool up or down to reorder. Switch a tool off to hide it from the overlay. \"Turn off overlay\" adds a button that switches the overlay off from its own menu (turn it back on in Savah). \"Lock overlay\" is hidden by default.\n" +
            "• Reset position and size moves the window back to the right edge at its default size.\n\n" +
            "Touches outside the overlay always reach the app below. Savah never covers system bars or display cutouts. During screen recording the overlay is hidden, because Android would otherwise record it; use the notification to pause or stop. If you revoke Display over other apps, the overlay turns itself off."),
    HelpTopic("permissions", Icons.Outlined.Shield, "Permissions and engines",
        "The Permission Centre is the only place engines are switched on or off. Other pages ask there when they need one.\n\n" +
            "• Display over other apps lets the overlay appear. Without it the overlay cannot appear.\n" +
            "• The accessibility service lets Savah read screen elements and tap, only in apps you choose in Supported Apps, and never in password fields. Android only lets you enable it in Settings. Without it, observation, the inspector and automation stay off; overlay and capture still work.\n" +
            "• Notifications show the status of the overlay and recordings. Without them the services still run, but you will not see their status notification.\n" +
            "• Microphone is only for recordings with audio. Without it recordings are silent.\n" +
            "• Photos and videos let the Library list captures made by Savah after a reinstall, or edited by other apps. Without it new captures are still saved, but the Library may not list files that Savah did not create in this install.\n" +
            "• Notification access lets Savah read notifications from the apps you approve, to start your notification rules. Without it, rules cannot start flows.\n" +
            "• Unrestricted battery keeps the overlay alive longer on aggressive power managers. Without it, Android may stop the overlay when the device idles.\n\n" +
            "Screen capture is asked by Android each time a capture session starts and cannot be granted ahead of time. Savah ends the session after two idle minutes.\n\n" +
            "You can take any permission back in Android settings. Savah notices and tells you what stopped working."),
    HelpTopic("capture", Icons.Outlined.Videocam, "Screenshots, recording and Library",
        "Captures are saved to Pictures/Savah and Movies/Savah in shared storage, so the gallery and file managers can see them. They stay on your device if you clear Savah's data or uninstall it. Older Android versions need storage permission to write there; newer ones do not.\n\n" +
            "Screenshots hide the floating overlay for an instant so it does not appear. Video cannot exclude it, so the overlay is hidden while recording; use the notification to pause or stop. Apps that block capture (banking, secure screens and some video apps) appear black. A capture session ends by itself after two idle minutes to save battery.\n\n" +
            "Record microphone is separate from video. Internal device audio is not captured.\n\n" +
            "Library lists your screenshots and recordings. You can browse, share, rename and delete them. Deleting removes the file from your device storage and cannot be undone. Without media access, Savah lists only files created by this install; allow access to see earlier captures and changes made by other apps."),
    HelpTopic("apps", Icons.Outlined.Apps, "Supported apps and the inspector",
        "Every app is on to begin with, system apps and newly installed ones too. Turn off any you want Savah to leave alone, such as banking or password apps. An app that is on can be observed and worked with, for the capabilities you enable. Whether an app is observable or automatable depends on what it exposes to accessibility. Password fields are skipped and nothing leaves your device.\n\n" +
            "The UI Inspector shows the accessible elements of a screen. The fastest way: open the target app and tap Inspect screen in the floating window. The result appears in the inspector. Savah cannot inspect itself, apps you turned off or protected screens."),
    HelpTopic("flows", Icons.Outlined.AccountTree, "Building a flow",
        "A flow is a trigger, conditions and actions you connect. Start from a template or build your own. Open Automate and tap New flow. The editor opens on Steps, a list that reads top to bottom: When something happens, Then do this.\n\n" +
            "Tap a highlighted word to change it. Amber words still need a value. Tap the round + under a card to add the next step, or a small + between cards to insert one. " +
            "An Only if… step splits into Yes and No lanes. Steps that are not linked to the trigger never run.\n\n" +
            "Tap More on a card for waits, what happens if a step fails, and connections. The bar at the bottom tells you what to do next, and Test run is always there. The timeout stops the whole flow if it takes too long. Emergency stop always works.\n\n" +
            "Automatic triggers run only while the chosen app is in front, and steps act on that app. A flow needs a trigger, so it cannot be deleted; change its type instead. Flows made before the visual builder are converted to nodes and keep running as before until you save.\n\n" +
            "Switch to Canvas for the same flow as a map: drag cards, pull from a dot to link them, pinch to zoom. Both views edit the same flow.\n\n" +
            "Tap the name at the top of the editor to rename the flow. If you leave it empty, it is saved as Flow 1, Flow 2 and so on. In the flow list, the three-dot menu has Info, which shows when the flow was created, last changed and last run."),
    HelpTopic("debug", Icons.Outlined.BugReport, "Debugging a flow",
        "Open a flow and tap Debug. Pick Simulation (a pretend screen, nothing touches the phone), Observe (real screen, nothing tapped) or On device (runs for real, one step at a time). The flow starts stopped before the first step.\n\n" +
            "Tap the dot on a step to add a breakpoint. At a stop, Continue runs on, Step runs one step, Skip step passes it, and Go Yes or Go No tries the other branch. Pause stops before the next step. The same buttons are on the status pill, so you can use them while another app is in front.\n\n" +
            "Variables shows what each one holds, whether it is global, local or temporary, and where it came from; text read from the screen stays hidden until you tap the eye. A temporary variable can be saved as a global from there. Watch follows expressions like n > 3. Trace is the timeline, and Failure explains why a step failed and offers fixes.\n\n" +
            "Replay forces the answers of a past run in the pretend screen. Explore all paths lists every route and warns about steps that never run or a timeout that is too short. On the phone, risky taps stop first, a Protected flow asks for your fingerprint, and a session left alone ends itself."),
    HelpTopic("variables", VariablesIcon, "Variables",
        "Variables in the menu (also a button on the Automate tab) is where flows keep values. A global variable is shared by every flow and keeps its value between runs. A local variable belongs to one flow, is saved with it, and can either keep its value or start fresh every run. Make one with the + button, or from a flow's settings under Variables.\\n\\n" +
            "Each variable has a type: Text, Number, Yes / No, Date or Time. A value that does not fit is refused and the step fails with the reason, so a counter can never turn into words. A number can have a lowest and highest value. Read-only makes a variable a constant that flows can read but only you can change.\\n\\n" +
            "Hide the value to show it as dots, ask before showing it and keep it out of backups. Text read from the screen is not saved by accident: a variable that is kept refuses it unless you turn on Can hold text read from the screen for that one, and then it is always hidden.\\n\\n" +
            "A flow looks a name up in its own local variables first, then in the globals. Setting a name that is a saved variable changes that variable; any other name is temporary and gone when the run ends. In a step, tap a variable name to pick from the list. Renaming a global offers to update every flow that uses it.\\n\\n" +
            "The Live tab shows a running flow's variables as they change and what changed recently. Check finds mistakes before they cost a run: a name read but never set, a value that will be refused, a read-only variable that a flow changes, screen text going into a variable that cannot keep it. Debugging works on a copy of your variables unless you choose to change the real ones on the phone.\\n\\n" +
            "Good to know: renaming a local variable starts it again from its starting value, because its saved value belongs to the old name (renaming a global keeps its value). Saving a temporary variable as a global from the debugger applies from the next run, not the one you are debugging. Smart Analysis does not look at variables yet; the Check tab here does."),
    HelpTopic("scripting", Icons.Outlined.Code, "Scripts",
        "Every flow has three views: Steps, Canvas and Script. A script is the same flow written as JavaScript. Turn on Runs this flow at the top of the Script tab and the flow runs its script instead of its steps. The steps are kept untouched, so you can switch back at any time.\n\n" +
            "New to it? Tap Examples, or Write from my steps to get a script that does exactly what your steps do. Every step, condition and trigger can be written as a script. The other way round is not possible in general, because a script can do things a diagram cannot show.\n\n" +
            "A script can only do what you allow under Permissions: see the screen, tap and scroll, open apps, take screenshots, show messages, use variables, change shared variables. Taps only reach the apps in Supported Apps and passwords are never read. Limits stop a script that loops forever or does too much. A script that arrives in a backup, template or shared file comes with everything switched off.\n\n" +
            "Run tries it in Simulate (a pretend screen), Observe (real screen, nothing tapped) or On this phone. Tap a line number for a breakpoint, then Debug to step through it and see its values. The Console shows what it wrote, Trace every call it made, and text read from the screen stays hidden until you tap the eye.\n\n" +
            "Good to know: Python is not available; it cannot be restricted the way scripts must be here. Renaming a variable does not rewrite scripts. Your saved scripts are in Scripts in the menu, and are not in .svx backups yet; a flow's own script is."),
    HelpTopic("triggers", Icons.Outlined.Bolt, "Triggers, variables and shortcuts",
        "Besides a button, an app opening or text on screen, a flow can start when the charger is connected or disconnected, Wi-Fi connects or disconnects, a Bluetooth device connects or disconnects, or you arrive at or leave a place. Savah only learns that it connected or disconnected: no network or device names. " +
            "A place trigger needs location permission (set \"Allow all the time\" for it to work in the background), compares your position on the phone and never stores or sends it.\n\n" +
            "Variables let a flow count and decide. Set variable stores a value (name=value; use {other} for another variable and {n}+1 to count). Read an element's text copies text from the screen into a variable, and Read the words on screen does the same with text recognition (Android 11 or newer, only in your Supported Apps). " +
            "Then use If with Variable equals, contains, is greater than or is less than. {time}, {date}, {app}, {flow} and {weekday} are always available. A variable you make up inside a step is temporary and gone when the run ends; to keep one, see Variables.\n\n" +
            "Star a flow to list it first, show it on the Savah flows widget (up to three) and in the Savah icon's long-press menu (up to four). The flow menu also has Version history (the last ten versions, restorable), Protect with fingerprint or lock, and Share…, which makes a signed file with that flow only.\n\n" +
            "Stop a running flow with Emergency stop, by shaking the phone firmly, or by pressing both volume keys. Each can be switched off in Settings, Security and lock."),
    HelpTopic("lock", Icons.Outlined.Lock, "Lock, protection and backups",
        "Settings, Security and lock turns on a lock that asks for your fingerprint, face or screen lock (Android does the check; Savah never sees it). Choose when it locks again, hide Savah in Recents, and choose which actions ask again: restoring or making a backup, sharing a flow, turning on the Accessibility Engine or opening the Library. " +
            "The overlay, tiles, widget and shortcuts can ask first as well. The lock covers the app only; schedules, rules and triggers keep running.\n\n" +
            "Your flows, schedules, rules and history are stored encrypted on the phone, which protects them if someone copies the app's files. That does not need your fingerprint, so background work keeps going. Backups are always readable by Savah and can be password-protected. A check also covers a second action within 30 seconds, and Protected flows always ask.\n\n" +
            "Automatic backups (Settings, Automatic backups) make a backup on a schedule and can copy it to a folder you choose, if it is protected with a password. You can save the backup password behind your fingerprint. Importing a flow shows who signed it and a safety review before anything changes.\n\n" +
            "If flows stop running by themselves, see Keep Savah running in Settings."),
    HelpTopic("schedules", Icons.Outlined.Schedule, "Schedules",
        "Schedules in the menu run one of your flows at a time you choose: once, every day, on certain weekdays, or every few hours. Each schedule shows when it runs next. Android allows background work at most every 15 minutes, and you can have a limited number of schedules.\n\n" +
            "Android decides exactly when background work runs, so timing is approximate: a few minutes late, and longer while the phone is idle or Savah is battery-restricted. Allow unrestricted battery to improve it, or turn on Run at the exact time for a schedule. That uses an exact alarm, costs a little more battery and needs the Alarms & reminders access, which Savah uses only for schedules you mark as exact. Even then Android may not run it on the dot if the phone is off.\n\n" +
            "Stay on a time zone keeps a schedule at the same clock time wherever you travel. Off, the time follows your phone's time zone.\n\n" +
            "Flows that tap, scroll or open apps need the phone awake and unlocked, because Android does not let an app unlock the phone. Opening apps from the background also needs Display over other apps. If the phone is locked, the run waits and can run late up to the time you set (Run late up to), otherwise it is recorded as missed, never skipped silently. " +
            "Scheduled screenshots only work after you have taken one, because Android asks for capture permission each session. A flow's own trigger is ignored in a schedule: it runs at the scheduled time.\n\n" +
            "You can also require charging, a battery level, Wi-Fi, or an idle phone (Android's Doze mode, usually overnight; it can delay the run a lot, and flows that tap the screen cannot run then). A run waits until these are true.\n\n" +
            "If a run fails it retries a limited number of times, then tells you. After several failed runs in a row the schedule pauses itself, and Run now lets you try again by hand. Deleting a schedule does not delete its flow."),
    HelpTopic("analysis", Icons.Outlined.Insights, "Smart Analysis",
        "Smart Analysis (in the menu) reads your flows, schedules and notification rules and points out problems before they bite. It only reads: it never runs, changes or switches anything on, and nothing leaves your phone.\n\n" +
            "• Conflicts: two flows waiting for the same event (only one runs), schedules that land on the same minute, a flow that starts another by opening its app, loops, and notification rules that hide or duplicate each other.\n" +
            "• Logic: checks that contradict an earlier check so a branch can never run, the same check twice, branches that do the same thing, and notification rules whose words can never all match.\n" +
            "• Structure: timeouts shorter than the flow needs, screenshots right after opening an app, steps with no app open, flows that keep failing in your history.\n" +
            "• Dependencies: a map of what starts what, missing flows or apps, engines that are off, and what would stop working if a flow were removed.\n\n" +
            "Each finding says how sure AAI is. Certain means it is provable from your settings. Likely and Possible mean it depends on timing or on what is on screen, so treat them as a prompt to look, not as a fault. Seen in history means it already happened.\n\n" +
            "Ignore hides a finding you have looked at; Show ignored brings it back. When you switch a flow on, Savah checks it first and tells you about serious problems, and you can still turn it on anyway. Copy report puts a plain-text report on the clipboard. It does not check variables yet; use Check on the Variables page for that."),
    HelpTopic("notifrules", Icons.Outlined.Rule, "Notification rules",
        "A rule watches notifications from apps you approve and runs a flow when one matches words you choose, in its title or text. You build rules in the Rules tab of Notifications in the menu.\n\n" +
            "First turn on the Notification Engine in the Permission Centre and grant Notification access in Android settings. Then approve the apps you want, and write a rule. Apps you do not approve are never read. " +
            "If Android says the setting is restricted, open Savah's App info, tap the ⋮ menu and choose Allow restricted settings.\n\n" +
            "Savah looks at a notification only long enough to check it against your rules. It never stores or uploads the text, and the history shows which rule ran, not what the notification said. Android can hide the text of sensitive notifications, and a rule never matches text it cannot see. Notifications from Savah itself are ignored. Switch the engine off and it stops at once.\n\n" +
            "When several rules match one notification, the one with the highest priority (P1) handles it, unless you let lower ones run too. Ongoing notifications (music players, timers) are ignored unless you include them. Show recent notifications is off by default; when on, the last few notifications from approved apps are kept in memory only, never saved, so you can pick words, and are wiped when the engine is switched off.\n\n" +
            "To stop loops and floods, repeats are ignored, each rule has a cooldown and an hourly limit, a flow's own side effects are ignored for 30 seconds, and a rule that keeps firing is paused. " +
            "Flows that tap or open apps cannot run on a locked phone: the rule can wait for an unlock, or skip and say why. Dismissing the original notification is off unless you turn it on for that rule; then only notifications the app allows to be cleared are removed, after the rule has done its job."),
    HelpTopic("notifications", Icons.Outlined.NotificationsActive, "Notifications from Savah",
        "• Overlay is running: a quiet notification with Hide and Show, and Lock or Unlock.\n" +
            "• Recording in progress: shows the time with Pause and Stop. Android requires it while the screen is recorded.\n" +
            "• Scheduled flows: only when a scheduled run fails, is missed, or pauses a schedule (and successes, if you ask).\n" +
            "• Notification rules: only when a rule stops itself because it looks like a loop. Never the text of any notification.\n\n" +
            "Savah never sends promotions or anything to other devices. Notifications only mirror what is running on this phone."),
    HelpTopic("backup", Icons.Outlined.SettingsBackupRestore, "Backup and restore",
        "Backup & Restore in the menu saves your flows, global variables, overlay, supported apps and settings to a .svx file. You choose where it goes: a folder, a cloud drive app, or the share sheet. Nothing is uploaded by Savah, and it works with no network at all.\n\n" +
            "Add a password and the file is encrypted. Savah cannot recover a forgotten password.\n\n" +
            "When you restore, you first see exactly what is in the file and what would change. Nothing is overwritten unless you choose Replace, and a recovery point of your current data is saved first; if anything fails, it is all put back. " +
            "Add missing keeps everything you have and only adds. Replace makes the list match the backup exactly. Imported flows arrive switched off unless you change that.\n\n" +
            "The last 5 recovery points are kept on this phone only. Restoring one puts back what it held; flows you created since are kept.\n\n" +
            "Not included: screenshots, recordings, history, crash logs and search history. Schedules and notification rules are not part of backups yet, so note them down before wiping the phone. Engine switches and permissions cannot be restored; you switch engines on again."),
    HelpTopic("haptics", Icons.Outlined.Vibration, "Haptic feedback",
        "Haptic feedback is a small vibration for switches, finished flows, captures, unlocks and the emergency stop. Light, Medium and Strong change how firm it feels; Try it plays the finished-flow pattern.\n\n" +
            "Switch it off in Settings, Appearance and Savah never vibrates. Your phone's own touch feedback setting is separate and is not changed."),
    HelpTopic("autobackup", Icons.Outlined.Backup, "Automatic backups",
        "Savah checks every few hours and makes a backup when one is due. Each backup is read back to check it. Nothing is uploaded: a copy only leaves the app if you pick a folder.\n\n" +
            "Folder: pick any folder, including one a cloud drive app offers, to keep a copy that survives losing the phone. A copy outside the app is only made when it is protected with a password.\n\n" +
            "Password: it is kept on this phone, locked with a key in the Android Keystore, so backups can run while the phone is locked. Write it down: without it a protected backup cannot be opened, and Savah cannot recover it.\n\n" +
            "Backups kept inside the app are removed if Savah is uninstalled, so choose a folder to keep one safe. To restore, use Backup and restore and pick the file."),
    HelpTopic("running", Icons.Outlined.BatteryChargingFull, "Keeping Savah running",
        "Android saves battery by stopping apps it thinks you are not using. For schedules, notification rules and triggers (the charger, Wi-Fi, Bluetooth and places) to start on time, Savah needs to be left alone.\n\n" +
            "If flows still stop by themselves: allow background activity (choose Unrestricted if your phone offers it), allow auto-start (Xiaomi, Oppo, Vivo, Huawei, Samsung and others hide it under Security, Battery or App launch), and lock Savah in Recents (long-press it in the app switcher and choose Lock).\n\n" +
            "Savah never asks for these without telling you why, and none of them let it do anything more than keep running."),
    HelpTopic("tiles", Icons.Outlined.GridView, "Quick tiles",
        "Tap a tile to add it to your quick settings panel. Android asks you to confirm. If a tile says Added but you removed it, tap it again: Android re-checks and offers to add it.\n\n" +
            "On phones that cannot ask, pull the panel down, tap the pencil, and drag the Savah tiles into it."),
    HelpTopic("privacy", Icons.Outlined.Lock, "Your data and privacy",
        "Savah keeps your data on this phone and sends none of it anywhere. It does not use the internet.\n\n" +
            "Only the apps you select are observed, and password fields are skipped. Observations are kept in memory for the retention period you choose, never written to disk. You can delete them any time in About.\n\n" +
            "Screenshots and recordings live in Pictures/Savah and Movies/Savah and stay after uninstall; manage them in Library.\n\n" +
            "Delete all app data erases your flows, overlay settings, selected apps and history. Your screenshots and recordings are kept. It cannot be undone."),
    HelpTopic("trouble", Icons.Outlined.Build, "Troubleshooting",
        "The overlay does not appear: check Display over other apps in the Permission Centre, then look in the notification for Show.\n\n" +
            "Flows do not tap anything: the Accessibility Engine must be on and the target app must be in Supported Apps.\n\n" +
            "Screenshots are black: the app blocks capture (banking and some video apps do).\n\nRecordings are silent: allow the microphone and switch on Record microphone in Capture.\n\n" +
            "The overlay is stuck somewhere odd: Developer has Reset overlay position, and Overlay Studio has Reset position and size.\n\n" +
            "Schedules run late: see Schedules above for timing options.")
)

@Composable
fun HelpScreen(onBack: () -> Unit, initialTopic: String? = null) {
    val ctx = LocalContext.current
    val focus = helpTopics.firstOrNull { it.id == initialTopic }
    var open by remember(initialTopic) { mutableStateOf(focus?.id) }

    @Composable
    fun Topic(t: HelpTopic) {
        Group {
            Row(Modifier.fillMaxWidth().clickable { open = if (open == t.id) null else t.id }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(t.icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(16.dp))
                Text(t.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Icon(if (open == t.id) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (open == t.id) Text(t.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 54.dp, end = 16.dp, bottom = 16.dp))
        }
    }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Help", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (focus != null) {
                SectionHeader("About the page you came from")
                Topic(focus)
                SectionHeader("All topics")
            }
            helpTopics.filter { it.id != focus?.id }.forEach { Topic(it) }
            SectionHeader("Still stuck?")
            Group {
                ListRow("Show the flow editor tip again", "The short note at the top of the Steps view", Icons.Outlined.Lightbulb, onClick = {
                    Core.store.flowTipSeen = false
                    android.widget.Toast.makeText(ctx, "It will show next time you open a flow", android.widget.Toast.LENGTH_SHORT).show()
                })
            }
            Spacer(Modifier.height(16.dp))
            ActionCard(Icons.Outlined.BugReport, "Copy diagnostics", "A plain-text summary of your setup to paste into a bug report. Nothing is sent anywhere.", "Copy diagnostics") {
                copyToClipboard(ctx, "Savah diagnostics", Diagnostics.build(ctx), "Diagnostics copied")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ======================================================================================================
// About: app info and data
// ======================================================================================================

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val observations by Core.observations.collectAsStateWithLifecycle()
    val flows by Core.workflows.collectAsStateWithLifecycle()
    var retention by remember { mutableFloatStateOf(Core.store.retentionDays.toFloat()) }
    var confirmObs by remember { mutableStateOf(false) }
    var confirmWipe by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("About", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest), Alignment.Center) {
                    Image(painterResource(R.drawable.ic_logo_color), null, Modifier.size(34.dp))
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text("Savah", style = MaterialTheme.typography.titleLarge)
                    Text("Version ${appVersionName(ctx)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            SectionHeader("App info")
            Group {
                ListRow("Savah", "Advanced on-device phone-control assistant", Icons.Outlined.Android)
                RowDivider()
                ListRow("Device", "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", Icons.Outlined.PhoneAndroid)
                RowDivider()
                ListRow("App info", "Permissions and storage in Android settings", Icons.Outlined.Info, onClick = { Permissions.appDetails(ctx) })
            }
            HelpLink("privacy", "Your data and privacy")

            SectionHeader("Data")
            Group {
                SliderRow("Keep observations for", retention, 1f..30f, "${retention.toInt()} days",
                    onFinished = { Core.store.retentionDays = retention.toInt(); Core.pruneByRetention() }) { retention = it }
            }
            Spacer(Modifier.height(12.dp))
            ActionCard(Icons.Outlined.DeleteSweep, "Stored observations",
                if (observations.isEmpty()) "None right now" else "${observations.size} items in memory",
                "Delete stored observations") { confirmObs = true }
            ActionCard(Icons.Outlined.DeleteForever, "All app data",
                "Flows, settings, apps and history",
                "Delete all app data", danger = true) { confirmWipe = true }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmObs) AlertDialog(
        onDismissRequest = { confirmObs = false },
        title = { Text("Delete stored observations?") },
        text = { Text("Collected app data is removed. Flows and settings stay.") },
        confirmButton = { TextButton(onClick = { confirmObs = false; Core.clearObservations() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmObs = false }) { Text("Cancel") } }
    )

    if (confirmWipe) AlertDialog(
        onDismissRequest = { confirmWipe = false },
        title = { Text("Delete all app data?") },
        text = {
            Text("This erases ${flows.size} flow${if (flows.size == 1) "" else "s"}, your overlay settings, your Supported Apps choices and all history. " +
                "Screenshots, recordings and your profile are kept. This cannot be undone.")
        },
        confirmButton = {
            TextButton(onClick = {
                confirmWipe = false
                Core.workflows.value.forEach { Core.deleteWorkflow(it.id) }
                Core.clearActivity(); Core.clearRuns(); Core.clearObservations()
                Core.store.resetApps(savah.assistant.apps.AndroidApps.packages(ctx))
                Core.store.resetOverlayAppearance()
                OverlayService.refresh(ctx)
            }) { Text("Delete everything", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text("Cancel") } }
    )
}

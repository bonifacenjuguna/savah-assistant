package savah.assistant.ui

import androidx.compose.material.icons.outlined.Calculate
import android.Manifest
import android.app.Activity
import android.graphics.Color as AColor
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import savah.assistant.core.*
import savah.assistant.permissions.Permissions
import savah.assistant.security.AppLock
import savah.assistant.security.AuthLevel
import savah.assistant.security.Biometrics
import savah.assistant.security.LockScreen
import savah.assistant.security.StepUp
import android.view.WindowManager

/** A FragmentActivity (a kind of ComponentActivity) because the system fingerprint / face prompt needs one. */
class MainActivity : FragmentActivity() {

    private val requestedScreen = mutableStateOf<String?>(null)
    private val libraryVm: LibraryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        if (savah.assistant.BuildConfig.DEBUG) DebugGates.installStrictMode()   // debug builds only, logs and never crashes
        installSplashScreen()   // must run before super.onCreate: hands over from the launch theme to Theme.Savah
        super.onCreate(savedInstanceState)
        Core.init(this)
        Thread { runCatching { savah.assistant.accessibility.AccessibilityKeeper.ensureOn(applicationContext, "Savah was opened") } }.start()
        savah.assistant.backup.AutoBackupWorker.apply(this)
        Core.updateSystemDark(this)
        AppLock.onCreate()
        // bring schedules back in line with the clock (after a restart, update or time-zone change), off the main thread
        Thread { runCatching { savah.assistant.schedule.Scheduler.replanAll(applicationContext) } }.start()
        applyBars(Core.theme.value)
        requestedScreen.value = intent?.getStringExtra("screen")
        setContent {
            val mode by Core.theme.collectAsStateWithLifecycle()
            SideEffect { applyBars(mode) }
            LaunchedEffect(mode) { SplashTheme.sync(this@MainActivity, mode) }   // next launch shows this theme's splash
            val secure by AppLock.secureWindow.collectAsStateWithLifecycle()
            // hides the app in the Recents list and blocks screenshots of it, when the person chose that
            SideEffect { if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
            SavahTheme(mode) {
                Box(Modifier.fillMaxSize()) {
                    SavahApp(libraryVm, requestedScreen.value) { requestedScreen.value = null }
                    val locked by AppLock.locked.collectAsStateWithLifecycle()
                    if (locked) LockScreen()
                }
            }
        }
    }

    /** Theme, size and rotation changes no longer rebuild the screen (see the manifest), so follow the system theme here. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        Core.updateSystemDark(this)
    }

    override fun onStart() {
        super.onStart()
        AppLock.onStart()
    }

    override fun onStop() {
        AppLock.onStop()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        EngineControl.reconcile(this)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        requestedScreen.value = intent.getStringExtra("screen")
    }

    /** System bars follow the app theme: light icons on AMOLED Black, dark icons on Light. */
    private fun applyBars(mode: ThemeMode) {
        val t = Tokens.of(mode)
        if (t.dark) enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT)
        ) else enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AColor.TRANSPARENT, AColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AColor.TRANSPARENT, AColor.TRANSPARENT)
        )
        window.setBackgroundDrawable(ColorDrawable(t.bg))
    }
}

enum class Dest(val title: String, val icon: ImageVector, val tab: Boolean) {
    HOME("Home", Icons.Outlined.Home, true),
    AUTOMATION("Automate", Icons.Outlined.AccountTree, true),
    OVERLAY("Overlay", Icons.Outlined.Layers, true),
    SETTINGS("Settings", Icons.Outlined.Settings, true),

    // reached from the menu (NOTIF_RULES is only a shortcut into the Rules tab of Notifications)
    CAPTURE("Capture", Icons.Outlined.Videocam, false),
    ACTIVITY("Activity and History", Icons.Outlined.History, false),
    INSPECTOR("UI Inspector", Icons.Outlined.Search, false),
    PERMISSIONS("Permission Centre", Icons.Outlined.Shield, false),
    NOTIFICATIONS("Notifications", Icons.Outlined.NotificationsActive, false),
    PRIVILEGE("Privilege Status", Icons.Outlined.VerifiedUser, false),
    CONSOLE("Dev Console", Icons.Outlined.Terminal, false),
    DEVELOPER("Developer", DevCodeIcon, false),
    SCHEDULES("Schedules", Icons.Outlined.Schedule, false),
    TEMPLATES("Templates", Icons.Outlined.AutoAwesomeMosaic, false),
    VARIABLES("Variables", VariablesIcon, false),
    SCRIPTS("Scripts", Icons.Outlined.Code, false),
    ANALYSIS("Smart Analysis", Icons.Outlined.Insights, false),
    NOTIF_RULES("Notification Rules", Icons.Outlined.Rule, false),
    BACKUP("Backup & Restore", Icons.Outlined.SettingsBackupRestore, false),
    HELP("Help", Icons.Outlined.Lightbulb, false),
    ABOUT("About", Icons.Outlined.Info, false),

    // reached from inside another page
    LIBRARY("Library", Icons.Outlined.PhotoLibrary, false),
    APPS("Supported Apps", Icons.Outlined.Apps, false),
    APPEARANCE("Appearance", Icons.Outlined.Palette, false),
    SECURITY("Security and lock", Icons.Outlined.Lock, false),
    AUTO_BACKUP("Automatic backups", Icons.Outlined.Backup, false),
    RELIABILITY("Keep Savah running", Icons.Outlined.BatteryChargingFull, false),
    TOOLS("Tools", Icons.Outlined.Build, false),

    // reached from the menu (Step 2.1)
    REMINDERS("Reminders", Icons.Outlined.Alarm, false),
    TODAY("Today", Icons.Outlined.Today, false),
    TASKS("Tasks", Icons.Outlined.TaskAlt, false),
    NOTES("Notes", Icons.Outlined.StickyNote2, false),
    LISTS("Lists", Icons.Outlined.Checklist, false),
    PHRASES("Phrases", Icons.Outlined.Forum, false),
    TOOLBOX("Toolbox", Icons.Outlined.Calculate, false),
    VOICE_CONTROL("Voice Control", Icons.Outlined.RecordVoiceOver, false),
    VOICE("Voice", Icons.Outlined.Mic, false),
    DICTIONARY("Dictionary", Icons.Outlined.MenuBook, false),
    LEARNING("Learning", Icons.Outlined.Insights, false),
    BENCHMARK("Model test", Icons.Outlined.Speed, false)
}

/** Returns a function that asks for runtime permissions and reports whether all were granted. */
@Composable
fun rememberPermRequester(): (Array<String>, (Boolean) -> Unit) -> Unit {
    var callback by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        val cb = callback; callback = null
        cb?.invoke(res.values.all { it })
    }
    return remember(launcher) { { perms, done -> callback = done; launcher.launch(perms) } }
}

@Composable
fun SavahApp(vm: LibraryViewModel, requested: String?, consumed: () -> Unit) {
    val ctx = LocalContext.current
    // Saved, so a rebuilt screen comes back on the same page. The Library is left out: it may need the fingerprint again.
    val stack: SnapshotStateList<Dest> = rememberSaveable(saver = listSaver<SnapshotStateList<Dest>, String>(
        save = { s -> s.map { it.name } },
        restore = { names ->
            val pages = names.mapNotNull { n -> Dest.entries.firstOrNull { it.name == n && it != Dest.LIBRARY } }
            pages.ifEmpty { listOf(Dest.HOME) }.toMutableStateList()
        }
    )) { mutableStateListOf(Dest.HOME) }
    var previewUri by remember { mutableStateOf<String?>(null) }
    var disclosure by remember { mutableStateOf<Engine?>(null) }
    val libState by vm.state.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val requestPerm = rememberPermRequester()
    val current = stack.last()
    // Keeps each page's saved state (scroll position, tab) while another page is open, so coming back lands where the person left.
    val pageState = rememberSaveableStateHolder()

    var returnToDrawer by remember { mutableStateOf(false) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var helpTopic by remember { mutableStateOf<String?>(null) }

    val activity = remember(ctx) { Biometrics.activityOf(ctx) }
    fun go(d: Dest) {
        // the Library holds screenshots and recordings: ask again first if the person chose that
        if (d == Dest.LIBRARY && activity != null && stack.last() != Dest.LIBRARY && AppLock.needsAuth(AuthLevel.STEP, StepUp.LIBRARY)) {
            AppLock.stepUp(activity, StepUp.LIBRARY, "Open the Library of captures") { stack.add(Dest.LIBRARY) }
            return
        }
        if (d == Dest.HELP) helpTopic = null
        if (d.tab) returnToDrawer = false
        if (d.tab) { stack.clear(); stack.add(Dest.HOME); if (d != Dest.HOME) stack.add(d) }
        else if (stack.last() != d) stack.add(d)
    }

    val openHelp: (String?) -> Unit = { t -> go(Dest.HELP); helpTopic = t }

    SideEffect { AaiNav.go = { go(Dest.ANALYSIS) }; TemplatesNav.go = { go(Dest.TEMPLATES) }; VariablesNav.go = { go(Dest.VARIABLES) } }

    LaunchedEffect(requested) {
        if (requested != null) {
            Dest.entries.firstOrNull { it.name.equals(requested, true) }?.let { go(it) }
            consumed()
        }
    }

    // Files deleted or changed in the background: refresh when returning to the app.
    val owner = LocalLifecycleOwner.current
    val appCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) { vm.refresh(); Core.pruneByRetention() } }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }

    // Library messages and system consent dialogs live here so every screen can trigger them.
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { vm.consentResult(it.resultCode == Activity.RESULT_OK) }
    LaunchedEffect(libState.consent) { libState.consent?.let { consent.launch(IntentSenderRequest.Builder(it).build()) } }
    LaunchedEffect(libState.message) { libState.message?.let { snack.showSnackbar(it); vm.messageShown() } }

    fun popBack() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
        if (stack.size == 1 && returnToDrawer) { returnToDrawer = false; scope.launch { drawer.open() } }
    }
    BackHandler(enabled = previewUri != null || stack.size > 1) {
        if (previewUri != null) previewUri = null else popBack()
    }

    fun finishEnable(e: Engine) {
        if (e == Engine.CAPTURE && !Permissions.legacyWrite(ctx)) {
            Toast.makeText(ctx, "On this Android version Savah needs storage permission to save captures.", Toast.LENGTH_LONG).show(); return
        }
        EngineControl.setEnabled(ctx, e, true)?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() }
    }

    val toggle: (Engine, Boolean) -> Unit = { e, on ->
        if (!on) {
            EngineControl.setEnabled(ctx, e, false)?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() }
        } else {
            val perms = ArrayList<String>()
            if ((e == Engine.OVERLAY || e == Engine.CAPTURE) && Build.VERSION.SDK_INT >= 33 && !Permissions.notifications(ctx)) perms += Manifest.permission.POST_NOTIFICATIONS
            if (e == Engine.CAPTURE && !Permissions.legacyWrite(ctx)) perms += Manifest.permission.WRITE_EXTERNAL_STORAGE
            val proceed: () -> Unit = {
                if ((e == Engine.ACCESSIBILITY || e == Engine.CAPTURE || e == Engine.NOTIFICATION) && !Core.store.disclosureSeen(e)) disclosure = e else finishEnable(e)
            }
            // turning on the Accessibility Engine can ask for the fingerprint / screen lock again, if the person chose that
            val gated: () -> Unit = {
                if (e == Engine.ACCESSIBILITY && activity != null) AppLock.stepUp(activity, StepUp.ENGINE, "Turn on the Accessibility Engine", proceed) else proceed()
            }
            if (perms.isEmpty()) gated() else requestPerm(perms.toTypedArray()) { gated() }
        }
    }

    disclosure?.let { e ->
        AlertDialog(
            onDismissRequest = { disclosure = null },
            title = { Text(when (e) { Engine.ACCESSIBILITY -> "Before you enable Accessibility"; Engine.NOTIFICATION -> "Before you enable Notification rules"; else -> "Before you enable Capture" }) },
            text = {
                Text(
                    if (e == Engine.NOTIFICATION)
                        "Savah asks Android for Notification access. Once granted it can read the title and text of notifications, but it only looks at apps you approve, " +
                        "only to check them against your rules, and it never stores or uploads what it reads. Notifications from Savah itself are ignored. " +
                        "Rules never dismiss a notification unless you switch that on for the rule. You can switch the Notification Engine off at any time and it stops at once."
                    else if (e == Engine.ACCESSIBILITY)
                        "Savah uses Android's accessibility service to read visible text, labels and element info, and to tap or scroll, " +
                        "only in apps you select in Supported Apps and only for the data categories you allow. Password fields are never read. " +
                        "Collected data stays on your device and you can pause, review and delete it at any time."
                    else
                        "Savah asks Android for permission to capture your screen. Screenshots are saved to Pictures/Savah and recordings " +
                        "to Movies/Savah, so other apps can see them. While recording, a notification stays visible with Pause and Stop. " +
                        "Protected content is not captured."
                )
            },
            confirmButton = {
                TextButton(onClick = { disclosure = null; Core.store.markDisclosure(e); finishEnable(e) }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { disclosure = null }) { Text("Cancel") } }
        )
    }

    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }

    // The permission sheet: first launch, revoked permissions, or a feature that needs an engine that is off.
    val prompt by Core.permissionPrompt.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        if (!Core.store.onboardingDone && Core.permissionPrompt.value == null) {
            Core.permissionPrompt.value = Core.PermissionPrompt(
                title = "Set up Savah", body = "", engines = Engine.entries.filter { it != Engine.NOTIFICATION }, firstRun = true
            )
        }
    }
    prompt?.let { p ->
        PermissionSheet(
            prompt = p,
            onGrant = { e -> toggle(e, true) },
            onDismiss = {
                if (p.firstRun) Core.store.onboardingDone = true
                Core.permissionPrompt.value = null
            }
        )
    }

    // the first-run tour (also replayable from Help); shown once the permission sheet is out of the way
    var tour by remember { mutableStateOf(false) }
    SideEffect { TourNav.show = { tour = true } }
    LaunchedEffect(prompt) { if (!Core.store.tourDone && Core.store.onboardingDone && prompt == null) tour = true }

    val preview = previewUri?.let { vm.find(it) }
    Box(Modifier.fillMaxSize()) {
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen || (current == Dest.HOME && previewUri == null),
        drawerContent = { AppDrawer { d -> scope.launch { drawer.close() }; go(d); returnToDrawer = true } }
    ) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            if (previewUri == null && current.tab && !EditorState.open) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Dest.entries.filter { it.tab }.forEach { d ->
                        NavigationBarItem(
                            selected = current == d, onClick = { go(d) },
                            icon = { Icon(d.icon, d.title) }, label = { Text(d.title, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer, selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedTextColor = MaterialTheme.colorScheme.onSurface, unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                    }
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(bottom = pad.calculateBottomPadding()).fillMaxSize()) {
            if (previewUri != null) {
                PreviewScreen(preview, vm) { previewUri = null }
            } else {
                val back: () -> Unit = { popBack() }
                CompositionLocalProvider(LocalOpenHelp provides openHelp) {
                pageState.SaveableStateProvider(current.name) {
                when (current) {
                    Dest.HOME -> HomeScreen(vm, ::go, { scope.launch { drawer.open() } }) { previewUri = it.uri.toString() }
                    Dest.OVERLAY -> AfterFirstFrame { OverlayStudioScreen() }
                    Dest.AUTOMATION -> AfterFirstFrame { AutomationStudioScreen() }
                    Dest.SETTINGS -> SettingsScreen(::go)
                    Dest.CAPTURE -> CaptureStudioScreen(vm, requestPerm, back) { go(Dest.LIBRARY) }
                    Dest.LIBRARY -> LibraryScreen(vm, back, { previewUri = it.uri.toString() }) { go(Dest.CAPTURE) }
                    Dest.ACTIVITY -> ActivityScreen(vm, back, { previewUri = it.uri.toString() }) { go(Dest.LIBRARY) }
                    Dest.INSPECTOR -> InspectorScreen(back)
                    Dest.PERMISSIONS -> PermissionCentreScreen(toggle, requestPerm, back)
                    Dest.NOTIFICATIONS -> NotificationsScreen(requestPerm, back)
                    Dest.PRIVILEGE -> PrivilegeStatusScreen(back)
                    Dest.TOOLS -> ToolsScreen(back)
                    Dest.TOOLBOX -> ToolboxScreen(back)
                    Dest.VOICE_CONTROL -> VoiceControlScreen(requestPerm, { go(it) }, back)
                    Dest.VOICE -> VoiceScreen(requestPerm, { go(Dest.DICTIONARY) }, { go(Dest.LEARNING) }, back)
                    Dest.LEARNING -> LearningScreen(back)
                    Dest.BENCHMARK -> BenchmarkScreen(back)
                    Dest.DICTIONARY -> DictionaryScreen(back)
                    Dest.TODAY -> TodayScreen(requestPerm, { go(it) }, back)
                    Dest.TASKS -> TasksScreen(back)
                    Dest.NOTES -> NotesScreen(back)
                    Dest.LISTS -> ListsScreen(back)
                    Dest.PHRASES -> PhrasesScreen(back)
                    Dest.REMINDERS -> RemindersScreen(back)
                    Dest.DEVELOPER, Dest.CONSOLE -> DeveloperScreen(back) { go(Dest.TOOLS) }   // the console now lives in the Developer page
                    Dest.BACKUP -> BackupRestoreScreen(back)
                    Dest.SCHEDULES -> SchedulerScreen(back)
                    Dest.TEMPLATES -> TemplatesScreen(back)
                    Dest.VARIABLES -> VariablesScreen(back) { go(it) }
                    Dest.SCRIPTS -> ScriptsScreen(back) { go(it) }
                    Dest.ANALYSIS -> AnalysisScreen(back)
                    Dest.NOTIF_RULES -> NotificationsScreen(requestPerm, back, startTab = 1)
                    Dest.HELP -> HelpScreen(back, helpTopic)
                    Dest.ABOUT -> AboutScreen(back)
                    Dest.APPS -> SupportedAppsScreen(back)
                    Dest.APPEARANCE -> AppearanceScreen(back)
                    Dest.SECURITY -> SecurityScreen(back)
                    Dest.AUTO_BACKUP -> AutoBackupScreen(back)
                    Dest.RELIABILITY -> ReliabilityScreen(back)
                }
                }
                }
            }
        }
    }
    }
    if (tour) TourOverlay { tour = false; Core.store.tourDone = true }
    }
}

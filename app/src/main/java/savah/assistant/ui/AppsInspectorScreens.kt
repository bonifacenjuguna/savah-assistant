package savah.assistant.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import savah.assistant.accessibility.SavahAccessibilityService
import savah.assistant.apps.*
import savah.assistant.core.*
import savah.assistant.permissions.Permissions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppEntry(val pkg: String, val label: String)

/** App icons are loaded off the main thread and kept in memory so scrolling the list stays smooth. */
private val iconCache = LruCache<String, Bitmap>(160)

@Composable
fun SupportedAppIcon(pkg: String, size: androidx.compose.ui.unit.Dp = 40.dp) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(iconCache.get(pkg), pkg) {
        if (value == null) value = withContext(Dispatchers.IO) {
            runCatching {
                val px = (size.value * ctx.resources.displayMetrics.density).toInt().coerceAtLeast(48)
                ctx.packageManager.getApplicationIcon(pkg).toBitmap(px, px).also { iconCache.put(pkg, it) }
            }.getOrNull()
        }
    }
    val b = bmp
    if (b != null) Image(b.asImageBitmap(), null, Modifier.size(size).clip(RoundedCornerShape(10.dp)))
    else Box(Modifier.size(size).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant), Alignment.Center) {
        Icon(Icons.Outlined.Apps, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(size / 2))
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun SupportedAppsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val s = Core.store
    var selected by remember { mutableStateOf(s.selectedApps) }
    val apps by produceState<List<CatalogApp>?>(null) {
        value = withContext(Dispatchers.IO) {
            val all = AndroidApps.catalog(ctx)
            s.includeNewApps(all.map { it.pkg })
            all
        }
        selected = s.selectedApps
    }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(AppFilter.ALL) }
    var sort by rememberSaveable { mutableStateOf(AppSort.NAME) }
    var grouping by rememberSaveable { mutableStateOf(AppGrouping.KIND) }
    // sections the person opened or closed by hand; Background starts closed because it is long and technical
    var toggled by remember { mutableStateOf(emptySet<String>()) }
    var open by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    val fg by Core.foregroundPackage.collectAsStateWithLifecycle()

    val list = apps
    val shown = remember(list, query, filter, sort, selected) { AppCatalog.show(list.orEmpty(), query, filter, selected, sort) }
    val sections = remember(shown, grouping) { AppCatalog.sections(shown, grouping) }

    fun turn(pkgs: List<String>, on: Boolean) {
        selected = if (on) selected + pkgs else selected - pkgs.toSet()
        s.selectedApps = selected
        Core.log(Engine.ACCESSIBILITY, (if (on) "Turned on " else "Turned off ") + "${pkgs.size} app(s) in Supported Apps")
    }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Supported Apps", onBack) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Sort and select") }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    AppSort.entries.forEach { o ->
                        DropdownMenuItem({ Text(o.label) }, onClick = { sort = o; menu = false },
                            trailingIcon = { if (sort == o) Icon(Icons.Outlined.Check, "Chosen") })
                    }
                    HorizontalDivider()
                    AppGrouping.entries.forEach { o ->
                        DropdownMenuItem({ Text(o.label) }, onClick = { grouping = o; menu = false },
                            trailingIcon = { if (grouping == o) Icon(Icons.Outlined.Check, "Chosen") })
                    }
                    HorizontalDivider()
                    DropdownMenuItem({ Text("Turn on all shown (${shown.size})") }, onClick = { turn(shown.map { it.pkg }, true); menu = false })
                    DropdownMenuItem({ Text("Turn off all shown (${shown.size})") }, onClick = { turn(shown.map { it.pkg }, false); menu = false })
                }
            }
        }
        if (list == null) { Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }; return@Column }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item {
                OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Search apps") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) }, modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppFilter.entries.forEach { f ->
                        val count = list.count { AppCatalog.matches(it, f, selected) }
                        FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text("${f.label} $count") })
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${list.count { it.pkg in selected }} of ${list.size} on · ${sort.label}", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HelpLink("apps", "What selecting does", Modifier.padding(top = 0.dp))
                }
            }
            if (shown.isEmpty()) item { EmptyState(Icons.Outlined.Search, "No apps found", "Try a different name or filter.") }
            sections.forEach { (title, members) ->
                val startsClosed = title == AppKind.BACKGROUND.label && filter != AppFilter.BACKGROUND
                val expanded = query.isNotBlank() || (startsClosed == (title in toggled))
                item(key = "section:$title") {
                    Row(
                        Modifier.fillMaxWidth().clickable { toggled = if (title in toggled) toggled - title else toggled + title },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionHeader("$title (${members.size})", Modifier.weight(1f))
                        Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, if (expanded) "Close" else "Open")
                    }
                }
                if (expanded) items(members, key = { it.pkg }) { a ->
                    val on = a.pkg in selected
                    Group(Modifier.padding(vertical = 3.dp)) {
                        ListRow(
                            a.label,
                            a.pkg + "\n" + (if (!on) "Off" else capLine(s.appCapabilities(a.pkg))) + if (fg == a.pkg) " · active now" else "",
                            leading = { SupportedAppIcon(a.pkg) },
                            onClick = if (on) ({ open = if (open == a.pkg) null else a.pkg }) else null,
                            trailing = { AvSwitch(checked = on, onCheckedChange = { turn(listOf(a.pkg), it) }) }
                        )
                        if (on && open == a.pkg) {
                            var caps by remember(a.pkg) { mutableStateOf(s.appCapabilities(a.pkg)) }
                            listOf("OBSERVE" to "Observe and collect data", "INTERACT" to "Let flows tap and scroll", "CAPTURE" to "Let flows take screenshots", "NOTIFICATIONS" to "Use its notifications to start rules").forEach { (k, label) ->
                                RowDivider()
                                SwitchRow(label, null, k in caps) { v -> caps = if (v) caps + k else caps - k; s.setAppCapabilities(a.pkg, caps) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun capLine(c: Set<String>) =
    "On · " + (listOf("OBSERVE" to "observe", "INTERACT" to "interact", "CAPTURE" to "capture", "NOTIFICATIONS" to "notifications").filter { it.first in c }.joinToString(", ") { it.second }.ifBlank { "no capabilities" })

@Composable
fun InspectorScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val tree by Core.inspectorTree.collectAsStateWithLifecycle()
    val connected by Core.accessibilityConnected.collectAsStateWithLifecycle()
    val mode = themeMode()
    var auto by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    val tick = rememberTick(2000)

    fun refresh() {
        if (!EngineControl.ensure(ctx, Engine.ACCESSIBILITY, "The inspector needs the Accessibility Engine.")) { auto = false; return }
        val svc = SavahAccessibilityService.instance
        if (svc == null) { msg = "The accessibility service is starting. Try again in a moment."; return }
        val t = svc.snapshotTree()
        Core.setInspectorTree(t)
        msg = if (t.isEmpty()) "Nothing to show. Add the app in Supported Apps, then use Inspect screen." else null
    }
    LaunchedEffect(tick, auto) { if (auto) refresh() }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("UI Inspector", onBack) {
            IconButton(onClick = { Core.setInspectorTree(emptyList()); msg = null }) { Icon(Icons.Outlined.Close, "Clear") }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item {
                EngineHint(Engine.ACCESSIBILITY, "The Accessibility Engine is off.")
                Group {
                    SwitchRow("Auto-refresh every 2 s", null, auto) { auto = it }
                }
                Spacer(Modifier.height(10.dp))
                PrimaryButton("Capture hierarchy now", Modifier.fillMaxWidth(), Icons.Outlined.Refresh) { refresh() }
                HelpLink("apps", "Fastest way to inspect")
                msg?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Semantic.warn(mode), modifier = Modifier.padding(bottom = 8.dp)) }
                if (tree.isNotEmpty()) SectionHeader("${tree.size} elements")
            }
            items(tree.size) { i ->
                val n = tree[i]
                Column(Modifier.padding(start = (n.depth.coerceAtMost(10) * 8).dp, top = 6.dp, bottom = 6.dp)) {
                    Text(n.className + (if (n.clickable) "  clickable" else "") + (if (n.scrollable) "  scrollable" else ""), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    n.text?.takeIf { it.isNotBlank() }?.let { Text("text: $it", style = MaterialTheme.typography.bodySmall) }
                    n.description?.takeIf { it.isNotBlank() }?.let { Text("description: $it", style = MaterialTheme.typography.bodySmall) }
                    n.viewId?.let { Text("id: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = FontFamily.Monospace) }
                    Text("bounds: ${n.bounds}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (tree.isEmpty() && msg == null) item { EmptyState(Icons.Outlined.Search, "No snapshot yet", "Capture a supported app to see its elements.") }
        }
    }
}

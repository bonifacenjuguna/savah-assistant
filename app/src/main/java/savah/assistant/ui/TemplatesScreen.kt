package savah.assistant.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import savah.assistant.backup.BackupManager
import savah.assistant.backup.FlowSigner
import savah.assistant.core.*
import savah.assistant.security.AppLock
import savah.assistant.security.Biometrics
import savah.assistant.security.StepUp
import savah.assistant.templates.*
import savah.assistant.templates.FlowTemplate   // explicit, so it wins over the editor's own internal FlowTemplate in this package
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** Lets any screen open Templates: TemplatesNav.open(). MainActivity sets [go]. */
object TemplatesNav {
    var go: (() -> Unit)? = null
    fun open() { go?.invoke() }
}

private fun TemplateCategory.icon(): ImageVector = when (this) {
    TemplateCategory.STARTER -> Icons.Outlined.Flag
    TemplateCategory.SCREEN -> Icons.Outlined.TouchApp
    TemplateCategory.CAPTURE -> Icons.Outlined.PhotoCamera
    TemplateCategory.POWER -> Icons.Outlined.BatteryChargingFull
    TemplateCategory.CONNECT -> Icons.Outlined.Wifi
    TemplateCategory.PLACES -> Icons.Outlined.Place
    TemplateCategory.ROUTINE -> Icons.Outlined.AccountTree
    TemplateCategory.CUSTOM -> Icons.Outlined.Person
}

private fun uniqueFlowName(base: String): String {
    val used = Core.workflows.value.map { it.name.trim().lowercase() }.toSet()
    val b = base.trim().ifBlank { "Flow" }
    if (b.lowercase() !in used) return b
    var n = 2
    while ("${b.take(54)} $n".lowercase() in used) n++
    return "${b.take(54)} $n"
}

private fun launchableApps(ctx: android.content.Context): List<AppEntry> {
    val pm = ctx.packageManager
    val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(i, 0).map { AppEntry(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
        .filter { it.pkg != ctx.packageName }.distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
}

private fun appName(ctx: android.content.Context, pkg: String): String =
    runCatching { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)

// ======================================================================================================
// The screen
// ======================================================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplatesScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    remember { TemplateRepo.init(ctx); true }
    val mine by TemplateRepo.mine.collectAsStateWithLifecycle()
    val favs by TemplateRepo.favorites.collectAsStateWithLifecycle()
    val recent by TemplateRepo.recent.collectAsStateWithLifecycle()
    val flows by Core.workflows.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Workflow?>(null) }

    editing?.let { w -> FlowEditor(w) { editing = null }; return }

    var tab by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<TemplateCategory?>(null) }
    var onlySaved by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<FlowTemplate?>(null) }
    var importing by remember { mutableStateOf<TemplateImport?>(null) }
    var sharing by remember { mutableStateOf<FlowTemplate?>(null) }
    var deleting by remember { mutableStateOf<FlowTemplate?>(null) }
    var renaming by remember { mutableStateOf<FlowTemplate?>(null) }
    var pickFlow by remember { mutableStateOf(false) }
    var fromFlow by remember { mutableStateOf<Workflow?>(null) }
    val activity = remember(ctx) { Biometrics.activityOf(ctx) }

    BackHandler(enabled = detail != null) { detail = null }

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            try { importing = withContext(Dispatchers.IO) { TemplateTransfer.parse(BackupManager.readFrom(ctx, uri)) } }
            catch (e: Exception) { Toast.makeText(ctx, friendly(e), Toast.LENGTH_LONG).show() }
        }
    }
    val pickFile = { openLauncher.launch(arrayOf("*/*")) }

    fun add(t: FlowTemplate, values: Map<String, String>, name: String, openEditor: Boolean, addSupport: Boolean) {
        val err = t.check(values)
        if (err != null) { Toast.makeText(ctx, err, Toast.LENGTH_LONG).show(); return }
        val w = t.instantiate(values, UUID.randomUUID().toString(), uniqueFlowName(name))
        if (addSupport && w.targetPackage.isNotBlank()) Core.store.selectedApps = Core.store.selectedApps + w.targetPackage
        TemplateRepo.markUsed(t.id)
        val needsSetup = w.graph?.issues(w, Core.store.selectedApps)?.any { it.blocking } == true
        detail = null
        if (openEditor || needsSetup) {
            if (needsSetup && !openEditor) Toast.makeText(ctx, "One more thing to set up. Opening the editor.", Toast.LENGTH_SHORT).show()
            editing = w
        } else {
            Core.saveWorkflow(w)
            Toast.makeText(ctx, "Added \"${w.name}\". It is switched off until you turn it on in Automate.", Toast.LENGTH_LONG).show()
        }
    }

    fun shareTemplate(t: FlowTemplate, who: String) {
        val go = {
            try { ctx.startActivity(TemplateTransfer.share(ctx, TemplateTransfer.export(ctx, listOf(t), who))) }
            catch (e: Exception) { Toast.makeText(ctx, "Could not share: ${e.message}", Toast.LENGTH_LONG).show() }
        }
        if (activity != null) AppLock.stepUp(activity, StepUp.SHARE, "Share \"${t.name}\"", go) else go()
    }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Templates", onBack, actions = {
            IconButton(onClick = pickFile) { Icon(Icons.Outlined.FileUpload, "Import a template file") }
        })
        PillTabs(listOf("Discover", "My templates", "Community"), tab, { tab = it }, Modifier.padding(horizontal = 16.dp, vertical = 6.dp))

        when (tab) {
            0 -> DiscoverTab(
                all = BuiltInTemplates.all, everything = BuiltInTemplates.all + mine, favs = favs, recent = recent,
                query = query, onQuery = { query = it }, category = category, onCategory = { category = it },
                onlySaved = onlySaved, onOnlySaved = { onlySaved = it },
                onOpen = { detail = it }, onSave = { TemplateRepo.toggleFavorite(it.id) }
            )
            1 -> MineTab(
                mine = mine, favs = favs, onOpen = { detail = it }, onImport = pickFile, onFromFlow = { pickFlow = true },
                onShare = { sharing = it }, onRename = { renaming = it }, onDelete = { deleting = it }
            )
            else -> CommunityTab(onImport = pickFile, onMine = { tab = 1 })
        }
    }

    detail?.let { t ->
        TemplateSheet(t, saved = t.id in favs, onSave = { TemplateRepo.toggleFavorite(t.id) }, onClose = { detail = null }, onAdd = { v, n, open, sup -> add(t, v, n, open, sup) })
    }

    importing?.let { imp ->
        ImportDialog(imp, onClose = { importing = null }) { trust ->
            val sig = imp.signature?.takeIf { it.valid }
            var added = 0
            imp.templates.forEach { t -> if (TemplateRepo.save(t.copy(signer = sig?.fingerprint.orEmpty(), signerName = sig?.signerName.orEmpty()))) added++ }
            if (trust && sig != null) Core.store.trustedSigners = Core.store.trustedSigners + sig.fingerprint
            importing = null; tab = 1
            Toast.makeText(ctx, if (added == imp.templates.size) "Added $added template${if (added == 1) "" else "s"}" else "Added $added. The limit of saved templates was reached.", Toast.LENGTH_LONG).show()
        }
    }

    sharing?.let { t ->
        var who by remember(t.id) { mutableStateOf(t.author.takeIf { it != "Me" && it != "Unknown" } ?: "") }
        AlertDialog(
            onDismissRequest = { sharing = null }, title = { Text("Share \"${t.name}\"") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("The file holds this template only: no settings, no history, nothing from your phone. It is signed with a key that stays on this phone, so whoever opens it can see it was not changed after it left you.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(who, { who = it.take(40) }, singleLine = true, label = { Text("Sign as (optional)") })
                    Text("Your signing fingerprint: ${FlowSigner.myFingerprint() ?: "not available"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { sharing = null; shareTemplate(t, who.trim()) }) { Text("Share") } },
            dismissButton = { TextButton(onClick = { sharing = null }) { Text("Cancel") } }
        )
    }

    deleting?.let { t ->
        AlertDialog(
            onDismissRequest = { deleting = null }, title = { Text("Delete \"${t.name}\"?") },
            text = { Text("Flows you already made from it are not touched.") },
            confirmButton = { TextButton(onClick = { TemplateRepo.delete(t.id); deleting = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }
        )
    }

    renaming?.let { t ->
        TemplateFormDialog("Edit details", t.name, t.tagline, t.category, showAppSwitch = false, confirm = "Save", onClose = { renaming = null }) { n, tag, cat, _ ->
            TemplateRepo.save(t.copy(name = n, tagline = tag, category = cat, flow = t.flow.copy(name = n))); renaming = null
        }
    }

    if (pickFlow) {
        AlertDialog(
            onDismissRequest = { pickFlow = false }, title = { Text("Pick a flow") },
            text = {
                if (flows.isEmpty()) Text("You have no flows yet. Make one in Automate, then come back.")
                else Column(Modifier.verticalScroll(rememberScrollState())) {
                    flows.forEach { w ->
                        ListRow(w.name, w.description.ifBlank { w.trigger.short() }, Icons.Outlined.AccountTree, onClick = {
                            pickFlow = false
                            if (w.guarded && activity != null) AppLock.guardFlow(activity, "Use \"${w.name}\" as a template") { fromFlow = w } else fromFlow = w
                        })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickFlow = false }) { Text("Close") } }
        )
    }
    fromFlow?.let { w -> SaveAsTemplateDialog(w) { fromFlow = null; tab = 1 } }
}

// ======================================================================================================
// Discover
// ======================================================================================================

@Composable
private fun DiscoverTab(
    all: List<FlowTemplate>, everything: List<FlowTemplate>, favs: Set<String>, recent: Map<String, Long>,
    query: String, onQuery: (String) -> Unit, category: TemplateCategory?, onCategory: (TemplateCategory?) -> Unit,
    onlySaved: Boolean, onOnlySaved: (Boolean) -> Unit, onOpen: (FlowTemplate) -> Unit, onSave: (FlowTemplate) -> Unit
) {
    val browsing = query.isBlank() && category == null && !onlySaved
    val base = if (query.isBlank()) all else everything
    val shown = TemplateTools.search(base, query).filter { (category == null || it.category == category) && (!onlySaved || it.id in favs) }
    val featured = all.filter { it.featured }
    val recents = recent.entries.sortedByDescending { it.value }.mapNotNull { e -> everything.firstOrNull { it.id == e.key } }.take(6)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        OutlinedTextField(
            query, onQuery, singleLine = true, placeholder = { Text("Search templates") },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Outlined.Close, "Clear search") } },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(browsing, { onCategory(null); onOnlySaved(false) }, { Text("All") })
            FilterChip(onlySaved, { onOnlySaved(!onlySaved) }, { Text("Saved") }, leadingIcon = { Icon(Icons.Filled.Star, null, Modifier.size(16.dp)) })
            TemplateCategory.entries.filter { it != TemplateCategory.CUSTOM }.forEach { c ->
                FilterChip(category == c, { onCategory(if (category == c) null else c) }, { Text(c.label) }, leadingIcon = { Icon(c.icon(), null, Modifier.size(16.dp)) })
            }
        }

        if (browsing && featured.isNotEmpty()) {
            SectionHeader("Featured")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                featured.forEach { t -> FeaturedCard(t) { onOpen(t) } }
            }
        }
        if (browsing && recents.isNotEmpty()) {
            SectionHeader("Used recently")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                recents.forEach { t -> AssistChip(onClick = { onOpen(t) }, label = { Text(t.name, maxLines = 1) }, leadingIcon = { Icon(t.category.icon(), null, Modifier.size(16.dp)) }) }
            }
        }

        if (shown.isEmpty()) {
            EmptyState(Icons.Outlined.SearchOff, "Nothing here", if (onlySaved) "Tap the star on a template to keep it here." else "No template matches. Try fewer words or another category.",
                "Clear", onAction = { onQuery(""); onCategory(null); onOnlySaved(false) })
        } else if (browsing || query.isBlank() && category == null) {
            TemplateCategory.entries.forEach { c ->
                val inCat = shown.filter { it.category == c }
                if (inCat.isNotEmpty()) {
                    SectionHeader(c.label)
                    Caption(c.blurb, Modifier.padding(start = 4.dp, bottom = 8.dp))
                    Group { inCat.forEachIndexed { i, t -> if (i > 0) RowDivider(); TemplateRow(t, t.id in favs, { onSave(t) }) { onOpen(t) } } }
                }
            }
        } else {
            SectionHeader("${shown.size} template${if (shown.size == 1) "" else "s"}")
            Group { shown.forEachIndexed { i, t -> if (i > 0) RowDivider(); TemplateRow(t, t.id in favs, { onSave(t) }) { onOpen(t) } } }
        }
        Caption("Templates are plain flows with blanks. Adding one never switches it on, and you can read every step before you do.", Modifier.padding(top = 16.dp, start = 4.dp, bottom = 24.dp))
    }
}

@Composable
private fun TemplateRow(t: FlowTemplate, saved: Boolean, onSave: () -> Unit, onClick: () -> Unit) {
    ListRow(
        t.name, t.tagline, leading = { IconTile(t.category.icon(), MaterialTheme.colorScheme.primary, size = 40.dp) },
        trailing = {
            IconButton(onClick = onSave) {
                Icon(if (saved) Icons.Filled.Star else Icons.Outlined.StarBorder, if (saved) "Remove ${t.name} from saved" else "Save ${t.name}",
                    tint = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        onClick = onClick
    )
}

@Composable
private fun FeaturedCard(t: FlowTemplate, onClick: () -> Unit) {
    val mode = themeMode()
    Column(Modifier.width(250.dp).avCardButton(tint = MaterialTheme.colorScheme.primary, onClick = onClick).padding(16.dp)) {
        IconTile(t.category.icon(), MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text(t.name, style = MaterialTheme.typography.titleSmall, maxLines = 2)
        Text(t.tagline, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(12.dp))
        StatusChip(t.difficulty.label, if (t.difficulty == Difficulty.EASY) Semantic.ok(mode) else Semantic.warn(mode))
    }
}

// ======================================================================================================
// My templates
// ======================================================================================================

@Composable
private fun MineTab(
    mine: List<FlowTemplate>, favs: Set<String>, onOpen: (FlowTemplate) -> Unit, onImport: () -> Unit, onFromFlow: () -> Unit,
    onShare: (FlowTemplate) -> Unit, onRename: (FlowTemplate) -> Unit, onDelete: (FlowTemplate) -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("From a flow", Modifier.weight(1f), Icons.Outlined.Add, onClick = onFromFlow)
            SecondaryButton("Import file", Modifier.weight(1f), onClick = onImport)
        }
        if (mine.isEmpty()) {
            EmptyState(Icons.Outlined.AutoAwesomeMosaic, "Nothing here yet",
                "Turn any flow you built into a template, with the app left as a blank, and reuse it for another app in one tap. Or import one a friend sent you.",
                "Make one from a flow", onAction = onFromFlow)
        } else {
            SectionHeader("${mine.size} saved")
            Group {
                mine.forEachIndexed { i, t ->
                    if (i > 0) RowDivider()
                    var menu by remember(t.id) { mutableStateOf(false) }
                    ListRow(
                        t.name, listOfNotNull(t.category.label, if (t.source == TemplateSource.IMPORTED) "imported" else null, if (t.signer.isNotBlank()) "signed" else null, if (t.slots.isEmpty()) null else "${t.slots.size} blank${if (t.slots.size == 1) "" else "s"}").joinToString(" · "),
                        leading = { IconTile(t.category.icon(), MaterialTheme.colorScheme.primary, size = 40.dp) },
                        trailing = {
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More options for ${t.name}") }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text("Use") }, leadingIcon = { Icon(Icons.Outlined.PlayArrow, null) }, onClick = { menu = false; onOpen(t) })
                                    DropdownMenuItem(text = { Text("Edit details") }, leadingIcon = { Icon(Icons.Outlined.Edit, null) }, onClick = { menu = false; onRename(t) })
                                    DropdownMenuItem(text = { Text("Share…") }, leadingIcon = { Icon(Icons.Outlined.Share, null) }, onClick = { menu = false; onShare(t) })
                                    DropdownMenuItem(text = { Text("Delete", color = MaterialTheme.colorScheme.error) }, leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) }, onClick = { menu = false; onDelete(t) })
                                }
                            }
                        },
                        onClick = { onOpen(t) }
                    )
                }
            }
        }
        Caption("Your templates stay on this phone, sealed with the same key as your flows. Sharing one makes a signed file and asks for your fingerprint or lock first, if you chose that.", Modifier.padding(top = 16.dp, start = 4.dp, bottom = 24.dp))
    }
}

// ======================================================================================================
// Community
// ======================================================================================================

@Composable
private fun CommunityTab(onImport: () -> Unit, onMine: () -> Unit) {
    val mode = themeMode()
    var trusted by remember { mutableStateOf(Core.store.trustedSigners) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Column(Modifier.fillMaxWidth().padding(top = 8.dp).avCardButton(tint = MaterialTheme.colorScheme.primary, enabled = false, role = androidx.compose.ui.semantics.Role.Image) {}.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(Icons.Outlined.Public, MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Community library", style = MaterialTheme.typography.titleMedium)
                    Text("Coming later", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
            Text("A place to find flows other people made, and to publish yours. Savah does not connect to anything for this yet, so nothing is uploaded or downloaded.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp))
        }

        SectionHeader("How it will work")
        Group {
            ListRow("Reviewed before they appear", "Each entry is read by a person and checked with the same safety review you see here.", Icons.Outlined.Shield)
            RowDivider()
            ListRow("Signed by their publisher", "A publisher signs with a key. You see the fingerprint and whether you trust it.", Icons.Outlined.VerifiedUser)
            RowDivider()
            ListRow("You stay in charge", "Adding never switches a flow on. You read what it does, fill in the blanks, then decide.", Icons.Outlined.Tune)
            RowDivider()
            ListRow("Works offline once added", "A template you added lives on your phone like any other.", Icons.Outlined.Download)
        }

        SectionHeader("Until then")
        Group {
            ListRow("Share a template as a file", "Open My templates, tap the three dots on one, then Share. Anyone with Savah can import it.", Icons.Outlined.Share, onClick = onMine)
            RowDivider()
            ListRow("Import a template file", "Signed files show who signed them before anything is added.", Icons.Outlined.FileUpload, onClick = onImport)
        }

        SectionHeader("Publishers you trust")
        Group {
            if (trusted.isEmpty()) ListRow("No one yet", "When you import a signed file you can choose to trust its signer. They appear here.", Icons.Outlined.Info)
            else trusted.sorted().forEachIndexed { i, fp ->
                if (i > 0) RowDivider()
                ListRow(fp, "Trusted signing key", Icons.Outlined.VerifiedUser, trailing = {
                    TextButton(onClick = { Core.store.trustedSigners = Core.store.trustedSigners - fp; trusted = Core.store.trustedSigners }) { Text("Remove") }
                })
            }
        }
        Caption("Trust is per key, never per name. Remove a key and its files show as \"new signer\" again.", Modifier.padding(top = 8.dp, start = 4.dp, bottom = 24.dp))
    }
}

// ======================================================================================================
// Detail sheet
// ======================================================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemplateSheet(t: FlowTemplate, saved: Boolean, onSave: () -> Unit, onClose: () -> Unit, onAdd: (Map<String, String>, String, Boolean, Boolean) -> Unit) {
    val ctx = LocalContext.current
    val mode = themeMode()
    val values = remember(t.id) { mutableStateMapOf<String, String>().apply { t.slots.forEach { put(it.key, it.default) } } }
    var name by remember(t.id) { mutableStateOf(t.name) }
    var addSupport by remember(t.id) { mutableStateOf(true) }
    var pickingFor by remember(t.id) { mutableStateOf<String?>(null) }
    val selected = remember { Core.store.selectedApps }

    val filled = t.instantiate(values.toMap(), "preview", name)
    val problem = t.check(values.toMap())
    val pkg = filled.targetPackage
    val needsSupport = pkg.isNotBlank() && !TemplateFlow.tokenLeft(pkg) && pkg !in selected
    val setupLeft = filled.graph?.issues(filled, selected + (if (needsSupport && addSupport) setOf(pkg) else emptySet()))?.filter { it.blocking }.orEmpty()
    val notes = FlowSafety.review(filled)

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(t.category.icon(), MaterialTheme.colorScheme.primary, size = 48.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.name, style = MaterialTheme.typography.titleLarge)
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusChip(t.difficulty.label, if (t.difficulty == Difficulty.EASY) Semantic.ok(mode) else Semantic.warn(mode))
                        StatusChip(t.source.label, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(onClick = onSave) {
                    Icon(if (saved) Icons.Filled.Star else Icons.Outlined.StarBorder, if (saved) "Remove from saved" else "Save",
                        tint = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(t.description, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp))
            if (t.source != TemplateSource.BUILT_IN) {
                Caption(
                    "From ${t.author} (as they describe themselves)" + if (t.signer.isNotBlank()) ". Signed with key ${t.signer}" + if (t.signer in Core.store.trustedSigners) ", which you trust." else ", a key you have not marked as trusted." else ". Not signed.",
                    Modifier.padding(top = 6.dp)
                )
            }

            if (t.slots.isNotEmpty()) {
                SectionHeader("Fill in the blanks")
                Group {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        t.slots.forEach { s ->
                            when (s.kind) {
                                SlotKind.APP -> {
                                    val cur = values[s.key].orEmpty()
                                    Column {
                                        Text(s.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
                                        OutlinedButton(onClick = { pickingFor = s.key }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = MaterialTheme.shapes.small) {
                                            if (cur.isNotBlank()) { SupportedAppIcon(cur, 28.dp); Spacer(Modifier.width(10.dp)) }
                                            Text(if (cur.isBlank()) "Choose an app" else appName(ctx, cur), Modifier.weight(1f), maxLines = 1)
                                            Icon(Icons.Outlined.KeyboardArrowDown, null)
                                        }
                                        if (s.hint.isNotBlank()) Caption(s.hint, Modifier.padding(top = 4.dp))
                                    }
                                }
                                else -> OutlinedTextField(
                                    values[s.key].orEmpty(), { values[s.key] = it.take(200) }, singleLine = true, label = { Text(s.label) },
                                    supportingText = if (s.hint.isNotBlank()) ({ Text(s.hint) }) else null,
                                    keyboardOptions = KeyboardOptions(keyboardType = if (s.kind == SlotKind.NUMBER) KeyboardType.Number else KeyboardType.Text),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            SectionHeader("Name of your flow")
            OutlinedTextField(name, { name = it.take(60) }, singleLine = true, modifier = Modifier.fillMaxWidth())

            SectionHeader("What it will do")
            Group {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TemplateText.outline(filled).forEachIndexed { i, line ->
                        val indent = line.takeWhile { it == ' ' }.length
                        Row(Modifier.padding(start = (indent * 3).dp), verticalAlignment = Alignment.Top) {
                            Text(if (i == 0) "▸" else "•", color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(18.dp))
                            Text(line.trim(), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            SectionHeader("What it needs")
            Group {
                t.needs().forEachIndexed { i, n ->
                    if (i > 0) RowDivider()
                    val ok: Boolean? = when {
                        n.engine != null -> Core.status(ctx, n.engine) == EngineStatus.ENABLED
                        n == Need.SUPPORTED_APP -> if (pkg.isBlank() || TemplateFlow.tokenLeft(pkg)) null else pkg in selected || (needsSupport && addSupport)
                        else -> null
                    }
                    ListRow(n.label, when (n) {
                        Need.ACCESSIBILITY -> "Reads and taps the screen of the app you chose"
                        Need.AUTOMATION -> "Runs the flow"
                        Need.CAPTURE -> "Saves the screenshot to your Library"
                        Need.LOCATION -> "For the place you will pick on the map"
                        Need.SUPPORTED_APP -> "Savah only works in apps you allow"
                    }, trailing = {
                        when (ok) {
                            true -> StatusChip("Ready", Semantic.ok(mode))
                            false -> StatusChip("Off", Semantic.warn(mode))
                            null -> {}
                        }
                    })
                }
            }
            Caption("Anything marked Off can be switched on later. The flow is added switched off either way.", Modifier.padding(top = 6.dp, start = 4.dp))
            if (needsSupport) SwitchRow("Add ${appName(ctx, pkg)} to Supported Apps", "Needed before this flow can touch that app", addSupport) { addSupport = it }

            SectionHeader("Safety review")
            Group {
                notes.forEachIndexed { i, n ->
                    if (i > 0) RowDivider()
                    ListRow(n.text, null, if (n.level == SafetyLevel.WARNING) Icons.Outlined.ErrorOutline else Icons.Outlined.Info)
                }
            }
            Caption("This only reads the flow and describes it. It cannot prove anything is safe, so look at what it taps before you switch it on.", Modifier.padding(top = 6.dp, start = 4.dp))

            Spacer(Modifier.height(16.dp))
            if (problem != null) Text(problem, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
            else if (setupLeft.isNotEmpty()) Text("One thing is left to set: " + setupLeft.first().message.replaceFirstChar { it.lowercase() } + " You will do it in the editor.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
            PrimaryButton(if (setupLeft.isNotEmpty()) "Add and finish setup" else "Add to my flows", Modifier.fillMaxWidth(), Icons.Outlined.Add, enabled = problem == null && name.isNotBlank()) {
                onAdd(values.toMap(), name, false, needsSupport && addSupport)
            }
            if (setupLeft.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                SecondaryButton("Add and open in the editor", Modifier.fillMaxWidth(), Icons.Outlined.Edit, enabled = problem == null && name.isNotBlank()) {
                    onAdd(values.toMap(), name, true, needsSupport && addSupport)
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    pickingFor?.let { key ->
        AppPickerDialog(onDismiss = { pickingFor = null }) { values[key] = it; pickingFor = null }
    }
}

/** Small helper kept out of the data model: whether a string still holds an unfilled [[blank]]. */
private object TemplateFlow {
    fun tokenLeft(s: String) = FlowTemplate.TOKEN.containsMatchIn(s)
}

@Composable
private fun AppPickerDialog(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    val apps by produceState<List<AppEntry>?>(null) { value = withContext(Dispatchers.IO) { launchableApps(ctx) } }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Choose an app") },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, singleLine = true, placeholder = { Text("Search apps") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, modifier = Modifier.fillMaxWidth())
                val list = apps?.filter { q.isBlank() || it.label.contains(q, true) }
                if (list == null) Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp) }
                else Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
                    list.forEach { a ->
                        ListRow(a.label, null, leading = { SupportedAppIcon(a.pkg, 36.dp) }, onClick = { onPick(a.pkg) })
                    }
                    if (list.isEmpty()) Text("No app matches.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// ======================================================================================================
// Import, save-as-template
// ======================================================================================================

@Composable
private fun ImportDialog(imp: TemplateImport, onClose: () -> Unit, onAdd: (trust: Boolean) -> Unit) {
    val mode = themeMode()
    val sig = imp.signature
    val known = sig != null && sig.valid && sig.fingerprint in Core.store.trustedSigners
    var trust by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (imp.templates.size == 1) "Add this template?" else "Add ${imp.templates.size} templates?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    sig == null -> Text("Not signed. Anyone could have made this file, so read what each template does before you use it.", style = MaterialTheme.typography.bodySmall)
                    !sig.valid -> Text("The signature does not match. The file was changed after it was signed. Do not add it unless you know why.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    known -> Row(verticalAlignment = Alignment.CenterVertically) { StatusChip("Trusted", Semantic.ok(mode)); Spacer(Modifier.width(8.dp)); Text("${sig.signerName.ifBlank { "No name given" }}\n${sig.fingerprint}", style = MaterialTheme.typography.bodySmall) }
                    else -> {
                        Row(verticalAlignment = Alignment.CenterVertically) { StatusChip("New signer", Semantic.warn(mode)); Spacer(Modifier.width(8.dp)); Text("${sig.signerName.ifBlank { "No name given" }}\n${sig.fingerprint}", style = MaterialTheme.typography.bodySmall) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Trust this signer next time. Only if you know who it is and checked the fingerprint with them.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            AvSwitch(trust, { trust = it })
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                imp.templates.forEach { t ->
                    val worst = FlowSafety.worst(FlowSafety.review(t.instantiate(t.slots.associate { it.key to it.default.ifBlank { "x" } }, "preview")))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t.name, style = MaterialTheme.typography.titleSmall)
                            Text(t.tagline.ifBlank { t.category.label }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        when (worst) {
                            SafetyLevel.WARNING -> StatusChip("Check first", MaterialTheme.colorScheme.error)
                            SafetyLevel.CAUTION -> StatusChip("Note", Semantic.warn(mode))
                            SafetyLevel.INFO -> StatusChip("Looks plain", Semantic.ok(mode))
                        }
                    }
                }
                imp.warnings.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text("Adding only saves the template. Using it shows the full review, and the flow arrives switched off.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(trust) }) { Text(if (sig != null && !sig.valid) "Add anyway" else "Add") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}

@Composable
private fun TemplateFormDialog(
    title: String, name0: String, tagline0: String, category0: TemplateCategory, showAppSwitch: Boolean, confirm: String,
    onClose: () -> Unit, onConfirm: (name: String, tagline: String, category: TemplateCategory, blankApp: Boolean) -> Unit
) {
    var name by remember { mutableStateOf(name0) }
    var tagline by remember { mutableStateOf(tagline0) }
    var cat by remember { mutableStateOf(category0) }
    var blank by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onClose, title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it.take(60) }, singleLine = true, label = { Text("Name") })
                OutlinedTextField(tagline, { tagline = it.take(120) }, label = { Text("One line about it") }, maxLines = 2)
                DropdownField("Category", TemplateCategory.entries.toList(), cat, { it.label }) { cat = it }
                if (showAppSwitch) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Leave the app as a blank, so it can be used with another app", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    AvSwitch(blank, { blank = it })
                }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onConfirm(name.trim(), tagline.trim(), cat, blank) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}

/** Saves a flow you already have as a template. Used from the flow's menu and from My templates. [onDone] runs after it is saved or cancelled. */
@Composable
fun SaveAsTemplateDialog(w: Workflow, onDone: () -> Unit) {
    val ctx = LocalContext.current
    remember { TemplateRepo.init(ctx); true }
    TemplateFormDialog("Save as template", w.name, w.description, TemplateCategory.CUSTOM, showAppSwitch = w.targetPackage.isNotBlank(), confirm = "Save", onClose = onDone) { n, tag, cat, blank ->
        val t = TemplateTools.fromFlow(w, n, tag, cat, "", blank)
        val ok = TemplateRepo.save(t)
        Toast.makeText(ctx, if (ok) "Saved to My templates" else "You have reached the limit of saved templates.", Toast.LENGTH_LONG).show()
        onDone()
    }
}

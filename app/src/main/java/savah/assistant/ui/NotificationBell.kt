package savah.assistant.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddTask
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import savah.assistant.notifrules.Inbox
import savah.assistant.notifrules.SavahNotificationListener as Listener
import savah.assistant.tools.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationBell() {
    val ctx = LocalContext.current
    var items by remember { mutableStateOf<List<Inbox.Item>?>(null) }
    var open by remember { mutableStateOf(false) }
    var tick by remember { mutableStateOf(0) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LiveRefresh(tick, 2000) { items = withContext(Dispatchers.Default) { Listener.inbox() }; now = System.currentTimeMillis() }

    IconButton(onClick = { open = true }) {
        BadgedBox(badge = { items?.size?.takeIf { it > 0 }?.let { Badge { Text(if (it > 99) "99+" else "$it") } } }) {
            Icon(Icons.Outlined.Notifications, "Notifications, ${items?.size ?: 0}")
        }
    }
    if (!open) return
    ModalBottomSheet(onDismissRequest = { open = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        NotificationPanel(items, now, onChanged = { tick++ }, onClose = { open = false })
    }
}

@Composable
private fun NotificationPanel(items: List<Inbox.Item>?, now: Long, onChanged: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val confirm = rememberConfirm()
    var filter by remember { mutableStateOf<Inbox.Kind?>(null) }
    var expanded by remember { mutableStateOf<String?>(null) }
    // Hidden at once, because Android removes a dismissed notification a moment later.
    var gone by remember { mutableStateOf(emptySet<String>()) }
    val dismiss = { key: String -> gone = gone + key; Listener.dismiss(key); onChanged() }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
        if (items == null) {
            EmptyState(Icons.Outlined.Notifications, "Notification access is off", "Allow it to see your notifications here.", "Allow access", {
                ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            })
            return@Column
        }
        val all = items.filter { it.key !in gone }
        val shown = Inbox.sort(all).filter { filter == null || Inbox.kind(it) == filter }
        val clearable = shown.filter { it.clearable }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Notifications", style = MaterialTheme.typography.titleLarge)
                Text(if (all.isEmpty()) "Nothing waiting" else "${all.size} waiting",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (clearable.isNotEmpty()) FilledTonalButton(onClick = {
                confirm("Clear ${clearable.size} notification${if (clearable.size == 1) "" else "s"}?", "Ongoing ones stay.", "Clear") {
                    gone = gone + clearable.map { it.key }
                    clearable.forEach { Listener.dismiss(it.key) }
                    onChanged()
                }
            }) {
                Icon(Icons.Outlined.DeleteSweep, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (filter == null) "Clear all" else "Clear shown")
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(filter == null, { filter = null }, { Text("All ${all.size}") })
            Inbox.Kind.entries.forEach { k ->
                val count = all.count { Inbox.kind(it) == k }
                if (count > 0 || filter == k) FilterChip(filter == k, { filter = k }, { Text("${k.label} $count") })
            }
        }
        if (shown.isEmpty()) EmptyState(Icons.Outlined.NotificationsNone, "All clear", "New notifications show up here.")
        LazyColumn(Modifier.heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.key }) { n ->
                NotificationCard(n, now, expanded == n.key, onToggle = { expanded = if (expanded == n.key) null else n.key }, onDismiss = { dismiss(n.key) }, onChanged = onChanged, onClose = onClose)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun NotificationCard(n: Inbox.Item, now: Long, open: Boolean, onToggle: () -> Unit, onDismiss: () -> Unit, onChanged: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var added by remember { mutableStateOf(false) }
    val swipe = rememberSwipeToDismissBoxState(confirmValueChange = { value ->
        if (value != SwipeToDismissBoxValue.Settled && n.clearable) { onDismiss(); true } else false
    })

    SwipeToDismissBox(
        state = swipe,
        enableDismissFromStartToEnd = n.clearable,
        enableDismissFromEndToStart = n.clearable,
        backgroundContent = {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 20.dp)) {
                Icon(Icons.Outlined.Delete, null, Modifier.align(Alignment.CenterStart), tint = MaterialTheme.colorScheme.onErrorContainer)
                Icon(Icons.Outlined.Delete, null, Modifier.align(Alignment.CenterEnd), tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    ) {
        Card(onClick = onToggle, shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)) {
            Column(Modifier.fillMaxWidth().animateContentSize().padding(12.dp)) {
                Row {
                    SenderIcon(n.pkg, n.app)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${n.app}  •  ${Inbox.age(n.since, now)}", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (n.title.isNotBlank()) Text(n.title, style = MaterialTheme.typography.titleSmall,
                            maxLines = if (open) 4 else 1, overflow = TextOverflow.Ellipsis)
                        if (n.text.isNotBlank()) Text(n.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (open) 12 else 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (n.clearable) IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) { Icon(Icons.Outlined.Close, "Dismiss ${n.app}", Modifier.size(18.dp)) }
                }
                Inbox.code(n)?.let { code ->
                    FilledTonalButton(onClick = { clip.setText(AnnotatedString(code)) }, modifier = Modifier.padding(start = 52.dp, top = 6.dp)) {
                        Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy $code")
                    }
                }
                if (open) FlowRow(Modifier.padding(start = 44.dp, top = 4.dp)) {
                    CardAction(Icons.Outlined.OpenInNew, "Open") { Listener.open(n.key); onClose() }
                    CardAction(Icons.Outlined.Snooze, "Snooze 1h") { Listener.snooze(n.key, 3_600_000L); onChanged() }
                    CardAction(Icons.Outlined.AddTask, if (added) "Task added" else "Make task", enabled = !added) {
                        added = true
                        scope.launch(Dispatchers.Default) {
                            ToolRunner.run(Tools.get(ctx), ToolCall("create_task", mapOf("title" to "${n.app}: ${n.title}".take(80))), recorder = ActionLogs.get(ctx))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CardAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled) {
        Icon(icon, null, Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label)
    }
}

private fun loadIcon(ctx: Context, pkg: String): ImageBitmap? =
    runCatching { ctx.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull()

/** The app's own icon, or its first letter when Android will not give one. */
@Composable
private fun SenderIcon(pkg: String, app: String) {
    val ctx = LocalContext.current
    val icon by produceState<ImageBitmap?>(null, pkg) { value = withContext(Dispatchers.IO) { loadIcon(ctx, pkg) } }
    val shape = Modifier.size(40.dp).clip(CircleShape)
    val picture = icon
    if (picture != null) Image(picture, null, shape)
    else Box(shape.background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
        Text(app.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

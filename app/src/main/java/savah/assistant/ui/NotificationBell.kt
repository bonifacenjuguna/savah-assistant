package savah.assistant.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import savah.assistant.notifrules.Inbox
import savah.assistant.notifrules.SavahNotificationListener as Listener
import savah.assistant.tools.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NotificationBell() {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<Inbox.Item>?>(null) }
    var open by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf<Inbox.Kind?>(null) }
    var tick by remember { mutableStateOf(0) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LiveRefresh(tick, 2000) { items = withContext(Dispatchers.Default) { Listener.inbox() }; now = System.currentTimeMillis() }

    IconButton(onClick = { open = true }) {
        BadgedBox(badge = { items?.size?.takeIf { it > 0 }?.let { Badge { Text(if (it > 99) "99+" else "$it") } } }) {
            Icon(Icons.Outlined.Notifications, "Notifications, ${items?.size ?: 0}")
        }
    }
    if (!open) return
    ModalBottomSheet(onDismissRequest = { open = false }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            val all = items
            if (all == null) {
                Text("Allow notification access to use the bell.")
                Button(onClick = { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("Allow access") }
                return@Column
            }
            Text(Inbox.digest(all), style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(filter == null, { filter = null }, { Text("All") })
                Inbox.Kind.entries.forEach { k -> FilterChip(filter == k, { filter = k }, { Text(k.label) }) }
                AssistChip({ Inbox.noise(all).forEach { Listener.dismiss(it.key) }; tick++ }, { Text("Sweep ${Inbox.noise(all).size} other") })
            }
            val shown = Inbox.sort(all).filter { filter == null || Inbox.kind(it) == filter }
            if (shown.isEmpty()) Text("All clear.", Modifier.padding(24.dp))
            LazyColumn(Modifier.heightIn(max = 480.dp)) {
                items(shown, key = { it.key }) { n ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text("${n.app} - ${Inbox.kind(n).label} - ${Inbox.age(n.since, now)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(n.title, style = MaterialTheme.typography.titleSmall)
                        Text(n.text, maxLines = 3)
                        FlowRow {
                            Inbox.code(n)?.let { c -> TextButton({ clip.setText(AnnotatedString(c)) }) { Text("Copy $c") } }
                            TextButton({ Listener.open(n.key); open = false }) { Text("Open") }
                            TextButton({ Listener.snooze(n.key, 3_600_000L); tick++ }) { Text("Snooze 1h") }
                            TextButton({
                                scope.launch(Dispatchers.Default) {
                                    ToolRunner.run(Tools.get(ctx), ToolCall("create_task", mapOf("title" to "${n.app}: ${n.title}".take(80))), recorder = ActionLogs.get(ctx))
                                }
                            }) { Text("Make task") }
                            if (n.clearable) TextButton({ Listener.dismiss(n.key); tick++ }) { Text("Dismiss") }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

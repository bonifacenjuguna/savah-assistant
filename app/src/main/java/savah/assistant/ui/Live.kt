@file:Suppress("DEPRECATION")

package savah.assistant.ui

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/** Read-only tools whose answer can change by itself, so what is on screen should follow. */
val LIVE_TOOLS = setOf("battery_status", "network_status", "storage_status", "memory_status", "screen_state", "ringer_status", "get_time", "next_reminder", "overdue_tasks", "tasks_due_soon", "list_tasks", "list_reminders", "suggest_next_task", "notification_center", "daily_briefing", "week_agenda")

/** Runs [refresh] again and again, only while the app is in front, so nothing drains the battery in the background. */
@Composable
fun LiveRefresh(key: Any?, everyMs: Long, refresh: suspend () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val latest by rememberUpdatedState(refresh)
    LaunchedEffect(owner, key) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                latest()
                delay(everyMs)
            }
        }
    }
}

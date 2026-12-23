package savah.assistant.notifrules

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.content.ContextCompat
import savah.assistant.automation.AutomationEngine
import savah.assistant.core.Core
import savah.assistant.core.Engine
import savah.assistant.core.LeakWatch
import savah.assistant.core.Severity
import savah.assistant.permissions.Permissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Android's NotificationListenerService. It only exists once the user grants Notification access in Android settings;
 * Savah never tries to get around that. Everything it receives goes straight to [NotifDispatcher], which ignores apps that
 * were not approved. The service is bound by the system, so it is also what keeps this process alive while rules are in use.
 */
class SavahNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var unlockReceiver: BroadcastReceiver? = null
    private var sweeper: Job? = null

    override fun onCreate() {
        super.onCreate()
        Core.init(this); NotifRepo.init(this); AutomationEngine.start(this)
    }

    override fun onDestroy() {
        stopHelpers()
        scope.cancel()
        super.onDestroy()
        LeakWatch.watch(this, "service")
    }

    override fun onListenerConnected() {
        instance = this
        Core.log(Engine.NOTIFICATION, "Notification listener connected")
        // flows that were waiting for the phone to be unlocked run when it is
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { scope.launch { runCatching { NotifRuntime.dispatcher(applicationContext).onUnlocked() } } }
        }
        unlockReceiver = receiver
        ContextCompat.registerReceiver(this, receiver, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_NOT_EXPORTED)
        sweeper = scope.launch {
            while (isActive) { delay(60_000); runCatching { NotifRuntime.dispatcher(applicationContext).sweep() } }
        }
    }

    override fun onListenerDisconnected() {
        instance = null
        stopHelpers()
        Core.log(Engine.NOTIFICATION, "Notification listener disconnected", Severity.WARNING)
        // Android sometimes drops listeners (after an update, or on aggressive power managers). Ask to be bound again,
        // but only when the user still wants the engine on and has not revoked access.
        if (Core.store.engineEnabled(Engine.NOTIFICATION) && Permissions.notificationListener(this)) requestRebindIfNeeded(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (!Core.store.engineEnabled(Engine.NOTIFICATION)) return
        if (sbn.packageName == packageName) return
        // Apps the user did not approve are not even read: the title and text are never touched.
        val ports = AndroidNotifPorts(applicationContext)
        if (!ports.approved(sbn.packageName)) return
        val n = sbn.notification ?: return
        val x = n.extras
        val event = NotifEvent(
            pkg = sbn.packageName, key = sbn.key, id = sbn.id, tag = sbn.tag,
            title = x?.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            text = (x?.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: x?.getCharSequence(Notification.EXTRA_TEXT))?.toString(),
            postTime = sbn.postTime,
            ongoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0,
            groupSummary = (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0,
            clearable = sbn.isClearable
        )
        NotifRepo.addSample(NotifRepo.Sample(event.postTime, event.pkg, ports.appLabel(event.pkg), event.title, event.text))   // only if the user turned samples on
        scope.launch { runCatching { NotifRuntime.dispatcher(applicationContext).onPosted(event) } }
    }

    private fun stopHelpers() {
        sweeper?.cancel(); sweeper = null
        unlockReceiver?.let { runCatching { unregisterReceiver(it) } }; unlockReceiver = null
    }

    companion object {
        @Volatile private var instance: SavahNotificationListener? = null

        fun isConnected() = instance != null

        /** Live notifications for the bell, or null without access. */
        fun inbox(): List<Inbox.Item>? {
            val s = instance ?: return null
            return runCatching {
                s.activeNotifications.filter { it.packageName != s.packageName && it.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY == 0 }.map { n ->
                    val x = n.notification.extras
                    val app = runCatching { s.packageManager.getApplicationLabel(s.packageManager.getApplicationInfo(n.packageName, 0)).toString() }.getOrDefault(n.packageName)
                    Inbox.Item(n.key, app, x.getCharSequence("android.title")?.toString().orEmpty(), x.getCharSequence("android.text")?.toString().orEmpty(), n.postTime, n.isClearable, n.notification.category == android.app.Notification.CATEGORY_MESSAGE,
                        // An app that updates a notification resets postTime, so its own earlier time is used when it gives one.
                        n.notification.`when`.takeIf { it in 1..n.postTime } ?: n.postTime, n.packageName)
                }
            }.getOrNull()
        }
        fun snooze(key: String, ms: Long) { runCatching { instance?.snoozeNotification(key, ms) } }
        fun open(key: String) { runCatching { instance?.activeNotifications?.firstOrNull { it.key == key }?.notification?.contentIntent?.send() } }

        /** Asks Android to dismiss one notification. Android decides; the result is not confirmed back. */
        fun dismiss(key: String): Boolean {
            val s = instance ?: return false
            return runCatching { s.cancelNotification(key); true }.getOrDefault(false)
        }

        /** Used when the engine is switched off: stops the service receiving anything. */
        fun requestUnbind() { runCatching { instance?.requestUnbind() } }

        /** Asks Android to bind the listener again if access is granted but it is not connected (a known issue after updates). */
        fun requestRebindIfNeeded(ctx: Context) {
            if (instance == null && Permissions.notificationListener(ctx))
                runCatching { NotificationListenerService.requestRebind(ComponentName(ctx, SavahNotificationListener::class.java)) }
        }
    }
}

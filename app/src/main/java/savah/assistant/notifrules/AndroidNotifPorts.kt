package savah.assistant.notifrules

import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import savah.assistant.R
import savah.assistant.automation.FlowReadiness
import savah.assistant.core.Core
import savah.assistant.core.Engine
import savah.assistant.permissions.Permissions
import savah.assistant.schedule.ExecOutcome
import savah.assistant.schedule.FlowFacts
import savah.assistant.schedule.FlowTraits
import savah.assistant.schedule.Preflight
import savah.assistant.ui.MainActivity
import java.util.UUID

/** The real-world side of notification rules: the Notification Engine switch, Supported Apps, the Automation Engine and the screen state. */
class AndroidNotifPorts(private val ctx: Context) : NotifPorts {
    private val labels = HashMap<String, String>()

    override fun now() = System.currentTimeMillis()
    override val selfPackage: String get() = ctx.packageName

    override fun engineOn() = Core.store.engineEnabled(Engine.NOTIFICATION) && Permissions.notificationListener(ctx)

    override fun approved(pkg: String): Boolean =
        pkg in Core.store.selectedApps && "NOTIFICATIONS" in Core.store.appCapabilities(pkg)

    override fun appLabel(pkg: String): String = labels.getOrPut(pkg) {
        runCatching { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
    }

    override fun rules() = NotifRepo.rules.value
    override fun saveRule(r: NotifRule) = NotifRepo.save(r)

    override fun flow(id: String): FlowFacts? = Core.workflows.value.firstOrNull { it.id == id }?.let { FlowFacts(it.id, it.name, FlowTraits.needsUi(it)) }

    override fun screenReady(): Boolean {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        val km = ctx.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        return pm.isInteractive && !km.isKeyguardLocked
    }

    override suspend fun preflight(flowId: String): Preflight = FlowReadiness.check(ctx, flowId)
    override suspend fun execute(flowId: String): ExecOutcome = FlowReadiness.execute(flowId)

    override fun dismiss(key: String) = SavahNotificationListener.dismiss(key)
    override fun record(r: TriggerRecord) = NotifRepo.addRecord(r)
    override fun newId(): String = UUID.randomUUID().toString()

    /** Tells the user a rule stopped itself. The message names the rule and the reason, never any notification content. */
    override fun notifyPaused(rule: NotifRule, reason: String) {
        if (!Permissions.notifications(ctx)) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("svx_notif_rules", "Notification rules", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            ctx, rule.id.hashCode(), Intent(ctx, MainActivity::class.java).putExtra("screen", "NOTIF_RULES").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(ctx, "svx_notif_rules").setSmallIcon(R.drawable.ic_logo).setContentTitle("Rule paused: ${rule.name}")
            .setContentText(reason).setStyle(NotificationCompat.BigTextStyle().bigText(reason)).setContentIntent(open).setAutoCancel(true).build()
        runCatching { nm.notify(("svx-rule-" + rule.id).hashCode(), n) }
    }
}

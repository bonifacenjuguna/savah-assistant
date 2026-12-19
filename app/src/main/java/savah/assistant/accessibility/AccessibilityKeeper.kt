package savah.assistant.accessibility

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import savah.assistant.core.AppLog
import savah.assistant.core.Core

/**
 * Switches Savah's own Accessibility Service back on when Android turned it off (found on the owner's phone: it kept going Off, most
 * likely after each reinstall during development, or after a crash, which Android answers by disabling the service).
 *
 * It only works because the owner granted WRITE_SECURE_SETTINGS once from the PC (scripts/setup_adb). Without that permission it does nothing.
 * It runs when Savah is opened, after the phone starts and after Savah is updated or reinstalled. It never runs while Savah is closed
 * and the person switches Accessibility off by hand, and it can be turned off in Developer > Status ("Keep Accessibility on").
 */
object AccessibilityKeeper {
    private const val PREFS = "savah_keeper"
    private const val KEY_WANTED = "keep_accessibility_on"
    private const val SERVICE_CLASS = "savah.assistant.accessibility.SavahAccessibilityService"

    fun wanted(ctx: Context): Boolean = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_WANTED, true)
    fun setWanted(ctx: Context, on: Boolean) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_WANTED, on).apply() }

    fun canWrite(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** Checks and, if needed, repairs. Quick, but call it off the main thread. Writes one line to the log saying what it found. */
    fun ensureOn(ctx: Context, reason: String): String {
        val app = ctx.applicationContext
        val msg = when {
            !wanted(app) -> "Accessibility keeper is off in Developer > Status, so nothing was changed ($reason)."
            Core.isAccessibilityEnabled(app) -> "Accessibility is on ($reason)."
            !canWrite(app) -> "Accessibility is OFF ($reason) and Savah cannot switch it on: the Secure settings permission is missing. Run scripts\\setup_adb.ps1."
            else -> runCatching {
                val cr = app.contentResolver
                val flat = "${app.packageName}/$SERVICE_CLASS"
                val now = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, withService(now, flat))
                Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
                "Accessibility was OFF ($reason). Savah switched it back on."
            }.getOrElse { "Accessibility is OFF ($reason) and switching it on failed: ${it.javaClass.simpleName}." }
        }
        if (msg.contains("OFF")) AppLog.w("Keeper", msg) else AppLog.i("Keeper", msg)
        return msg
    }

    /**
     * Adds [service] (written `package/package.Class`) to the stored list `a:b:c`, keeping every other service and adding nothing twice.
     * The short form `package/.Class` that some phones store counts as the same service. Pure text, so it is unit tested.
     */
    internal fun withService(current: String?, service: String): String {
        val entries = current.orEmpty().split(':').map { it.trim() }.filter { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        if (entries.any { sameService(it, service) }) return entries.joinToString(":")
        return (entries + service).joinToString(":")
    }

    internal fun sameService(a: String, b: String): Boolean = full(a).equals(full(b), ignoreCase = true)

    private fun full(entry: String): String {
        val slash = entry.indexOf('/')
        if (slash < 0) return entry
        val pkg = entry.substring(0, slash)
        val cls = entry.substring(slash + 1)
        return pkg + "/" + if (cls.startsWith(".")) pkg + cls else cls
    }
}

/** Runs after the phone starts and after Savah is updated or reinstalled (every build), and puts Accessibility back if Android switched it off. */
class AccessibilityKeeperReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reason = if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) "after an update or reinstall" else "after the phone started"
        val pending = goAsync()
        Thread {
            try { AccessibilityKeeper.ensureOn(context, reason) } finally { pending.finish() }
        }.start()
    }
}

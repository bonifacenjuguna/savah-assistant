package savah.assistant.permissions

import android.Manifest
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** How one privilege looks on the Privilege Status screen. */
enum class PrivState {
    /** Granted: green. */
    GRANTED,

    /** Needed and not granted: red. */
    MISSING,

    /** Not needed yet, or not set up by choice (for example Device Owner): grey. */
    OPTIONAL,

    /** Part of the plan but not built yet (for example Shizuku): grey. */
    PLANNED
}

/**
 * One line of the Privilege Status screen. [tier] follows PROJECT_SPEC.md section 4 (0 to 4).
 * [fix] is the ADB command that grants it, shown and copied when the privilege is missing.
 */
data class PrivilegeItem(
    val tier: Int,
    val label: String,
    val detail: String,
    val state: PrivState,
    val fix: String? = null,
    /** Tapping the row asks for this permission on the phone. */
    val askShizuku: Boolean = false
)

/** Pure text and counting helpers, kept free of Android classes so they can be unit tested. */
object PrivilegeReport {
    /** Only MISSING counts against the app. OPTIONAL and PLANNED are never red. */
    fun missing(items: List<PrivilegeItem>): List<PrivilegeItem> = items.filter { it.state == PrivState.MISSING }

    /** Items that are required right now: everything except OPTIONAL and PLANNED. */
    fun required(items: List<PrivilegeItem>): List<PrivilegeItem> =
        items.filter { it.state == PrivState.GRANTED || it.state == PrivState.MISSING }

    fun headline(items: List<PrivilegeItem>): String {
        val req = required(items)
        val ok = req.count { it.state == PrivState.GRANTED }
        return if (req.isEmpty()) "Nothing to check" else if (ok == req.size) "All $ok ${if (ok == 1) "privilege" else "privileges"} granted" else "$ok of ${req.size} privileges granted"
    }

    /** The ADB commands that would fix everything missing, one per line, without duplicates. */
    fun fixCommands(items: List<PrivilegeItem>): String =
        missing(items).mapNotNull { it.fix }.distinct().joinToString("\n")

    fun toText(items: List<PrivilegeItem>, version: String): String = buildString {
        appendLine("Savah privilege status ($version)")
        appendLine(headline(items))
        items.groupBy { it.tier }.toSortedMap().forEach { (tier, list) ->
            appendLine()
            appendLine("Tier $tier: ${tierName(tier)}")
            list.forEach { appendLine("  [${tag(it.state)}] ${it.label}: ${it.detail}") }
        }
    }

    fun tierName(tier: Int): String = when (tier) {
        0 -> "Standard permissions"
        1 -> "ADB-granted permissions"
        2 -> "Accessibility Service"
        3 -> "Shizuku"
        4 -> "Device Owner"
        else -> "Other"
    }

    private fun tag(s: PrivState) = when (s) {
        PrivState.GRANTED -> " OK "
        PrivState.MISSING -> "FAIL"
        PrivState.OPTIONAL -> "OPT "
        PrivState.PLANNED -> "SOON"
    }
}

/** Reads the real, current state of every privilege tier from Android. Nothing here changes any setting. */
object PrivilegeStatus {
    private const val PKG = "savah.assistant"

    fun collect(ctx: Context): List<PrivilegeItem> {
        val pkg = ctx.packageName
        fun item(tier: Int, label: String, ok: Boolean, okText: String, missingText: String, fix: String?) =
            PrivilegeItem(tier, label, if (ok) okText else missingText, if (ok) PrivState.GRANTED else PrivState.MISSING, if (ok) null else fix)

        fun pmGrant(perm: String) = "adb shell pm grant $pkg android.permission.$perm"
        fun appOp(op: String) = "adb shell appops set $pkg $op allow"

        return listOf(
            // Tier 0: the person grants these in normal dialogs.
            item(0, "Notifications", Permissions.notifications(ctx), "Savah can show notifications", "Notifications are off or not allowed", pmGrant("POST_NOTIFICATIONS")),
            item(0, "Microphone", Permissions.microphone(ctx), "Allowed", "Not allowed (needed for voice, Menu > Voice > Voice)", pmGrant("RECORD_AUDIO")),
            item(0, "Calendar", Permissions.calendar(ctx), "Savah can read and add calendar events", "Not allowed (needed for create_event and Today, Step 2.4)", pmGrant("READ_CALENDAR") + " ; " + pmGrant("WRITE_CALENDAR")),
            item(0, "Photos and videos", Permissions.mediaRead(ctx), "Allowed", "Not allowed", pmGrant("READ_MEDIA_IMAGES")),

            // Tier 1: granted once from the PC with scripts/setup_adb.
            item(1, "Secure settings", granted(ctx, Manifest.permission.WRITE_SECURE_SETTINGS), "Savah can switch its own Accessibility Service on", "Missing: Savah cannot enable Accessibility by itself", pmGrant("WRITE_SECURE_SETTINGS")),
            item(1, "Read logs", granted(ctx, "android.permission.READ_LOGS"), "Allowed", "Missing", pmGrant("READ_LOGS")),
            item(1, "Dump system services", granted(ctx, "android.permission.DUMP"), "Allowed", "Missing", pmGrant("DUMP")),
            item(1, "Usage statistics", usageStats(ctx), "Savah can see which app is in front", "Missing", appOp("GET_USAGE_STATS")),
            item(1, "Display over other apps", Permissions.overlay(ctx), "Allowed", "Missing", appOp("SYSTEM_ALERT_WINDOW")),
            item(1, "Exact alarms", exactAlarms(ctx), "Reminders can fire on time", "Missing: reminders may be late", appOp("SCHEDULE_EXACT_ALARM")),
            item(1, "Notification access", Permissions.notificationListener(ctx), "Savah can read notifications", "Missing",
                "adb shell cmd notification allow_listener $pkg/savah.assistant.notifrules.SavahNotificationListener"),
            item(1, "Unrestricted battery", Permissions.batteryUnrestricted(ctx), "Android will not stop Savah in the background", "Android may stop Savah in the background", "adb shell dumpsys deviceidle whitelist +$pkg"),

            // Tier 2
            item(2, "Accessibility Service", Permissions.accessibility(ctx), "Running: Savah can read and operate the screen", "Not running", "scripts/setup_adb -EnableAccessibility  (or --enable-accessibility)"),

            // Tier 3 and 4 are planned in the roadmap. They are never red.
            shizuku(ctx),
            deviceOwner(ctx)
        )
    }

    /** Step 3.1: what is granted or running right now.  */
    fun grants(ctx: Context): Set<Grant> = buildSet {
        if (Permissions.calendar(ctx)) add(Grant.CALENDAR)
        if (Permissions.notificationListener(ctx)) add(Grant.NOTIFICATION_ACCESS)
        if (usageStats(ctx)) add(Grant.USAGE_STATS)
        if (granted(ctx, Manifest.permission.WRITE_SECURE_SETTINGS)) add(Grant.SECURE_SETTINGS)
        // The running service, not just the switch in Android's settings.
        if (savah.assistant.accessibility.SavahAccessibilityService.instance != null) add(Grant.ACCESSIBILITY)
        if (shizuku(ctx).state == PrivState.GRANTED) add(Grant.SHIZUKU)
        if (deviceOwner(ctx).state == PrivState.GRANTED) add(Grant.DEVICE_OWNER)
    }

    /** Optional: without it, Accessibility takes over. So it is never red. */
    private fun shizuku(ctx: Context): PrivilegeItem {
        val state = savah.assistant.shizuku.AndroidShell.stateOf(ctx)
        return if (state == savah.assistant.shizuku.ShizukuState.READY) PrivilegeItem(3, "Shizuku", "Savah can run its fixed commands", PrivState.GRANTED)
        else PrivilegeItem(3, "Shizuku", state.help, PrivState.OPTIONAL, askShizuku = state == savah.assistant.shizuku.ShizukuState.NO_PERMISSION)
    }

    private fun deviceOwner(ctx: Context): PrivilegeItem {
        val owner = runCatching {
            (ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager).isDeviceOwnerApp(ctx.packageName)
        }.getOrDefault(false)
        return if (owner) PrivilegeItem(4, "Device Owner", "Savah is the Device Owner", PrivState.GRANTED)
        else PrivilegeItem(4, "Device Owner", "Not set. Optional (roadmap Step 3.4, spare phone first)", PrivState.OPTIONAL)
    }

    private fun granted(ctx: Context, perm: String) =
        ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED

    private fun usageStats(ctx: Context): Boolean = runCatching {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), ctx.packageName)
        mode == AppOpsManager.MODE_ALLOWED ||
            (mode == AppOpsManager.MODE_DEFAULT && granted(ctx, Manifest.permission.PACKAGE_USAGE_STATS))
    }.getOrDefault(false)

    private fun exactAlarms(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        return runCatching { (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms() }.getOrDefault(false)
    }

    /** The package name the ADB scripts use. Kept here so a rename is caught by the unit test. */
    const val EXPECTED_PACKAGE = PKG
}

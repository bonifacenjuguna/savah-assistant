package savah.assistant.tools

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/** What happened when Savah asked Android to open an app. */
sealed class LaunchOutcome {
    object Started : LaunchOutcome()
    object NoLaunchScreen : LaunchOutcome()
    data class Blocked(val reason: String) : LaunchOutcome()
}

/** The part of Android that [OpenAppTool] needs, so the tool can be tested with a pretend phone. */
interface AppLauncher {
    fun installedApps(): List<AppEntry>
    fun launch(packageName: String): LaunchOutcome

    /** The package of the app on screen right now, or null when Savah cannot tell (for example Accessibility is off). Step 1.4. */
    fun foregroundPackage(): String? = null
}

/** The real thing. Only apps that have a launcher icon are visible (the manifest's `queries` allows exactly that). */
class AndroidAppLauncher(context: Context) : AppLauncher {
    private val app = context.applicationContext

    override fun installedApps(): List<AppEntry> {
        val pm = app.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val found = if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION") pm.queryIntentActivities(intent, 0)
        }
        return found.map { AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    override fun foregroundPackage(): String? =
        savah.assistant.accessibility.SavahAccessibilityService.instance?.activePackage()?.takeIf { it.isNotEmpty() }

    override fun launch(packageName: String): LaunchOutcome {
        val intent = app.packageManager.getLaunchIntentForPackage(packageName) ?: return LaunchOutcome.NoLaunchScreen
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            app.startActivity(intent)
            LaunchOutcome.Started
        } catch (e: ActivityNotFoundException) {
            LaunchOutcome.NoLaunchScreen
        } catch (e: SecurityException) {
            LaunchOutcome.Blocked(e.message ?: "Android refused")
        }
    }
}

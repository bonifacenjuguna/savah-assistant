package savah.assistant.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager

/** Reads the installed apps from Android. Call it off the main thread: a phone has hundreds. */
object AndroidApps {
    private fun installed(ctx: Context): List<PackageInfo> =
        @Suppress("DEPRECATION") ctx.packageManager.getInstalledPackages(0)

    /** Every installed package except Savah itself, system ones included. */
    fun packages(ctx: Context): List<String> = installed(ctx).map { it.packageName }.filter { it != ctx.packageName }

    fun catalog(ctx: Context): List<CatalogApp> {
        val pm: PackageManager = ctx.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val withIcon = pm.queryIntentActivities(launcher, 0).map { it.activityInfo.packageName }.toSet()
        return installed(ctx).filter { it.packageName != ctx.packageName }.map { p ->
            val info = p.applicationInfo
            val system = info != null && info.flags and ApplicationInfo.FLAG_SYSTEM != 0
            CatalogApp(
                pkg = p.packageName,
                label = info?.loadLabel(pm)?.toString() ?: p.packageName,
                kind = when {
                    !system -> AppKind.YOURS
                    p.packageName in withIcon -> AppKind.SYSTEM
                    else -> AppKind.BACKGROUND
                },
                category = category(info?.category),
                installed = p.firstInstallTime,
                updated = p.lastUpdateTime
            )
        }
    }

    /** For pickers: the supported apps a person would recognise (they have an icon, or are in [keep]), by name. */
    fun pickable(ctx: Context, selected: Set<String>, keep: Set<String> = emptySet()): List<String> {
        val pm = ctx.packageManager
        return selected.filter { it in keep || pm.getLaunchIntentForPackage(it) != null }.sortedBy { pkg ->
            runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg).lowercase()
        }
    }

    private fun category(c: Int?): String = when (c) {
        ApplicationInfo.CATEGORY_GAME -> "Games"
        ApplicationInfo.CATEGORY_AUDIO -> "Music and audio"
        ApplicationInfo.CATEGORY_VIDEO -> "Video"
        ApplicationInfo.CATEGORY_IMAGE -> "Photos"
        ApplicationInfo.CATEGORY_SOCIAL -> "Social"
        ApplicationInfo.CATEGORY_NEWS -> "News"
        ApplicationInfo.CATEGORY_MAPS -> "Maps and travel"
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Productivity"
        else -> CatalogApp.OTHER
    }
}

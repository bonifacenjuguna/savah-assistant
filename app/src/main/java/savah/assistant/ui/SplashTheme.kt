package savah.assistant.ui

import android.app.Activity
import android.os.Build
import savah.assistant.R
import savah.assistant.core.ThemeMode

/**
 * Keeps the launch splash (the Savah logo on the app's own background) in step with the theme chosen inside the app.
 *
 * Android 13+ remembers a splash theme for the next launch, so Light, Dark and AMOLED Black each get their own background. The logo has no background of its own: a dark mark on the Light splash, a white mark on Dark and AMOLED.
 * Android 12 and older cannot change the splash at run time: there it follows the device's dark mode (Theme.Savah.Starting).
 */
object SplashTheme {
    fun sync(activity: Activity, mode: ThemeMode) {
        if (Build.VERSION.SDK_INT < 33) return
        val style = when (mode) {
            ThemeMode.LIGHT -> R.style.Theme_Savah_Starting_Light
            ThemeMode.DARK -> R.style.Theme_Savah_Starting_Dark
            ThemeMode.AMOLED -> R.style.Theme_Savah_Starting_Amoled
            ThemeMode.SYSTEM -> R.style.Theme_Savah_Starting
        }
        runCatching { activity.splashScreen.setSplashScreenTheme(style) }
    }
}

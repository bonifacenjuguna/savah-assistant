package savah.assistant.tools

/** A pretend phone for the tests: a fixed list of apps, and a record of what was asked to open. */
class FakeLauncher(
    private val apps: List<AppEntry> = DEFAULT_APPS,
    private val outcome: LaunchOutcome = LaunchOutcome.Started
) : AppLauncher {
    val launched = mutableListOf<String>()
    override fun installedApps(): List<AppEntry> = apps
    override fun launch(packageName: String): LaunchOutcome { launched += packageName; return outcome }

    companion object {
        val DEFAULT_APPS = listOf(
            AppEntry("Chrome", "com.android.chrome"),
            AppEntry("Calculator", "com.google.android.calculator"),
            AppEntry("Camera", "com.android.camera"),
            AppEntry("Files", "com.google.android.apps.nbu.files"),
            AppEntry("Files", "com.android.documentsui"),
            AppEntry("Google Maps", "com.google.android.apps.maps"),
            AppEntry("Café Notes", "org.example.cafenotes"),
            AppEntry("Settings", "com.android.settings")
        )
    }
}

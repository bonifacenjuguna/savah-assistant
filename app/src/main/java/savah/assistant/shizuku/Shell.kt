package savah.assistant.shizuku

enum class ShizukuState(val help: String) {
    NOT_INSTALLED("The Shizuku app is not installed."),
    NOT_RUNNING("Shizuku is installed but not started. Open Shizuku and start it."),
    TOO_OLD("This Shizuku is too old. Update it."),
    NO_PERMISSION("Savah is not allowed yet. Privilege Status > Shizuku, tap to allow."),
    READY("Ready")
}

data class ShellResult(val exitCode: Int, val output: String)

/** The phone behind `shizuku_command`. Tests use a pretend one. */
interface Shell {
    fun state(): ShizukuState
    /** Null when Savah could not connect, so nothing ran. */
    suspend fun run(argv: List<String>): ShellResult?
    /** The Accessibility fallback for Back, Home and Recents. Null when Accessibility is not running. */
    fun accessibilityKey(key: String): Boolean?
    /** Shows the output in Developer > Console. */
    fun show(text: String) {}

    companion object {
        val Unavailable: Shell = object : Shell {
            override fun state() = ShizukuState.NOT_INSTALLED
            override suspend fun run(argv: List<String>): ShellResult? = null
            override fun accessibilityKey(key: String): Boolean? = null
        }
    }
}

package savah.assistant.shizuku

/**
 * Step 3.3: the complete list of commands Savah may run through Shizuku. No text typed by a person or an AI ever reaches the
 * shell: each argument is picked from a list here. Pure Kotlin, unit tested.
 */
object ShellCommands {
    val COMMANDS = listOf("whoami", "get_setting", "key", "open_settings")
    val KEYS = mapOf("home" to 3, "back" to 4, "recents" to 187)
    val SETTINGS = mapOf(
        "screen_brightness" to "system", "screen_off_timeout" to "system",
        "airplane_mode_on" to "global", "wifi_on" to "global",
        "enabled_accessibility_services" to "secure"
    )

    /** The exact command, or null when something needed is missing or not on the list. */
    fun argv(command: String, key: String?, setting: String?): List<String>? = when (command) {
        "whoami" -> listOf("id")
        "get_setting" -> SETTINGS[setting]?.let { listOf("settings", "get", it, setting!!) }
        "key" -> KEYS[key]?.let { listOf("input", "keyevent", it.toString()) }
        "open_settings" -> listOf("am", "start", "-a", "android.settings.SETTINGS")
        else -> null
    }
}

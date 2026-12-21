package savah.assistant.permissions

/**
 * Roadmap Step 3.1: for each job, which privilege does it best, and what takes over when that one is missing.
 * Pure Kotlin (no Android), so the fallback order is unit tested. [PrivilegeStatus.grants] reads the real phone.
 */
enum class Mechanism(val tier: Int, val label: String) {
    STANDARD(0, "Android permission"), ADB(1, "ADB grant"), ACCESSIBILITY(2, "Accessibility"), SHIZUKU(3, "Shizuku"), DEVICE_OWNER(4, "Device Owner")
}

/** One thing that can be granted or running on the phone. */
enum class Grant { CALENDAR, NOTIFICATION_ACCESS, USAGE_STATS, SECURE_SETTINGS, ACCESSIBILITY, SHIZUKU, DEVICE_OWNER }

/** One way to do a job: a [mechanism] that needs [needs] (null: nothing to grant). */
data class Way(val mechanism: Mechanism, val needs: Grant?)

private val viaShizuku = Way(Mechanism.SHIZUKU, Grant.SHIZUKU)
private val viaAccessibility = Way(Mechanism.ACCESSIBILITY, Grant.ACCESSIBILITY)

/** [ways] is in order of preference: the first one that is available wins. */
enum class Capability(val label: String, val ways: List<Way>) {
    OPEN_APPS("Open apps", listOf(Way(Mechanism.STANDARD, null))),
    READ_SCREEN("Read the screen", listOf(viaAccessibility)),
    TAP_AND_TYPE("Tap, type and scroll", listOf(viaShizuku, viaAccessibility)),
    NAVIGATE("Back, Home and Recents", listOf(viaShizuku, viaAccessibility)),
    CALENDAR("Read and add calendar events", listOf(Way(Mechanism.STANDARD, Grant.CALENDAR))),
    NOTIFICATIONS("Read notifications", listOf(Way(Mechanism.ADB, Grant.NOTIFICATION_ACCESS))),
    APP_USAGE("See app usage", listOf(Way(Mechanism.ADB, Grant.USAGE_STATS))),
    KEEP_ACCESSIBILITY("Switch Accessibility back on", listOf(Way(Mechanism.ADB, Grant.SECURE_SETTINGS))),
    FORCE_STOP("Force stop an app", listOf(viaShizuku)),
    SUSPEND_APPS("Suspend or hide an app", listOf(Way(Mechanism.DEVICE_OWNER, Grant.DEVICE_OWNER), viaShizuku))
}

data class Choice(val capability: Capability, val usable: List<Mechanism>) {
    val best: Mechanism? get() = usable.firstOrNull()

    fun text(): String {
        val first = best ?: return "Needs " + capability.ways.joinToString(" or ") { it.mechanism.label }
        val rest = usable.drop(1)
        return "Via ${first.label}" + if (rest.isEmpty()) "" else ", then ${rest.joinToString(", ") { it.label }}"
    }
}

object PrivilegeManager {
    fun choose(capability: Capability, grants: Set<Grant>): Choice =
        Choice(capability, capability.ways.filter { it.needs == null || it.needs in grants }.map { it.mechanism })

    fun all(grants: Set<Grant>): List<Choice> = Capability.values().map { choose(it, grants) }

    fun toText(grants: Set<Grant>): String =
        "What Savah can do now\n" + all(grants).joinToString("\n") { "  ${it.capability.label}: ${it.text()}" }
}

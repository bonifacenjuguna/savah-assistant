package savah.assistant.script

import org.json.JSONArray
import org.json.JSONObject

/**
 * Scripting (v0.0.5). A flow can be run by a script instead of by its Steps and Canvas. Everything in this package is pure Kotlin
 * (apart from the JavaScript interpreter it embeds), so it is unit-tested on a plain JVM. A script reaches the phone only through
 * the same [savah.assistant.debug.DeviceIO], [savah.assistant.debug.Timing] and [savah.assistant.vars.VarSpace] a visual flow uses,
 * which is why Simulation, Observe mode, Supported Apps and the variable rules apply to scripts without a line of extra code.
 */

/** The language a script is written in. Python is listed so the choice is visible, but it is not available (see docs/SCRIPTING.md). */
enum class ScriptLanguage(val label: String, val extension: String, val available: Boolean, val blurb: String) {
    JAVASCRIPT("JavaScript", "js", true, "ES5 with let, const, arrow functions and template strings."),
    PYTHON("Python", "py", false, "Not available yet. Python cannot be restricted the way scripts must be here.");

    companion object {
        fun parse(s: String?): ScriptLanguage = entries.firstOrNull { it.name == s } ?: JAVASCRIPT
    }
}

/**
 * What a script may do. Each one is granted by the person, for that script only, and checked at the moment of the call, so a script
 * cannot do anything it was not given even if it is written to try. [risk]: 0 harmless, 1 reads or opens things, 2 acts for you.
 */
enum class ScriptPermission(val label: String, val hint: String, val risk: Int) {
    SCREEN_READ("See the screen", "Check what is on screen and read its text. Password fields are never read.", 1),
    SCREEN_ACT("Tap and scroll", "Tap elements, scroll, and press Back or Home, in the apps you chose in Supported Apps.", 2),
    APPS("Open apps", "Open apps that are in Supported Apps.", 1),
    SCREENSHOT("Take screenshots", "Save screenshots to your Library.", 1),
    MESSAGES("Show messages", "Show short messages on the screen.", 0),
    VARIABLES("Use variables", "Read any variable. Change this run's temporary variables and this flow's own saved ones.", 0),
    GLOBALS("Change shared variables", "Change global variables, which every flow can see.", 1);

    companion object {
        fun parseAll(a: JSONArray?): Set<ScriptPermission> {
            if (a == null) return emptySet()
            val out = LinkedHashSet<ScriptPermission>()
            for (i in 0 until a.length()) entries.firstOrNull { it.name == a.optString(i) }?.let { out += it }
            return out
        }
    }
}

/** Fixed ceilings that no setting can raise. They exist so that a script, however it is written, cannot hurt the phone or the app. */
object ScriptCaps {
    const val MAX_SOURCE = 40_000
    /** How often (in interpreter instructions) the engine checks the limits. */
    const val OBSERVE_EVERY = 1_000
    const val MAX_OPS_CEILING = 200_000_000L
    const val MAX_ACTIONS_CEILING = 2_000
    const val MAX_SECONDS_CEILING = 600
    const val MAX_STACK = 150
    const val MAX_LOG_LINES = 1_000
    const val MAX_LOG_LINE = 2_000
    const val MAX_SLEEP_MS = 60_000L
    const val MAX_WAIT_MS = 60_000L
    /** How much memory a run may add. Measured, not guessed. */
    const val HEAP_GROWTH_BYTES = 96L * 1024L * 1024L
    const val MAX_TRACE = 400
    const val MAX_STEP_LOG = 60
    const val MAX_TAINT = 60
    const val MAX_NAME = 60
    const val MAX_LIBRARY = 200
}

/**
 * The budget of one run. [maxOps] counts interpreter operations (a loop that never ends reaches it in about a second),
 * [maxActions] counts taps, scrolls, Back and Home presses, app launches and screenshots, and [maxSeconds] (0 = use the flow's
 * timeout) is the time the script may run, not counting time spent paused in the debugger.
 */
data class ScriptLimits(val maxOps: Long = 20_000_000L, val maxActions: Int = 300, val maxSeconds: Int = 0) {
    fun clamped() = ScriptLimits(
        maxOps.coerceIn(10_000L, ScriptCaps.MAX_OPS_CEILING),
        maxActions.coerceIn(1, ScriptCaps.MAX_ACTIONS_CEILING),
        maxSeconds.coerceIn(0, ScriptCaps.MAX_SECONDS_CEILING)
    )

    companion object {
        val LIGHT = ScriptLimits(2_000_000L, 60, 0)
        val STANDARD = ScriptLimits()
        val HEAVY = ScriptLimits(100_000_000L, 1_000, 0)
        val PRESETS = listOf("Light" to LIGHT, "Standard" to STANDARD, "Heavy" to HEAVY)
    }
}

/**
 * A flow's script. [enabled] says the flow runs this script instead of its Steps and Canvas; the steps are kept either way, so
 * turning it off brings them straight back. [granted] is never shared: a script that arrives in a backup, a shared flow or a
 * template comes without permissions (see [withoutGrants]) and has to be allowed again by the person who received it.
 */
data class FlowScript(
    val language: ScriptLanguage = ScriptLanguage.JAVASCRIPT,
    val source: String = "",
    val granted: Set<ScriptPermission> = emptySet(),
    val limits: ScriptLimits = ScriptLimits(),
    val enabled: Boolean = false
) {
    fun withoutGrants(): FlowScript = copy(granted = emptySet())

    /** Permissions the code asks for, found by reading it (never by running it). */
    fun needs(): Set<ScriptPermission> = ScriptScan.analyze(source).needs

    /** What it asks for that has not been granted yet. */
    fun missing(): Set<ScriptPermission> = needs() - granted

    fun hasCode(): Boolean = ScriptScan.hasCode(source)

    fun toJson(): JSONObject = JSONObject()
        .put("l", language.name).put("s", source)
        .put("g", JSONArray(granted.map { it.name }))
        .put("lim", JSONObject().put("ops", limits.maxOps).put("act", limits.maxActions).put("sec", limits.maxSeconds))
        .apply { if (enabled) put("on", true) }
}

/** Never throws. Anything unreadable falls back to a safe default (no permissions, standard limits). */
fun JSONObject.toFlowScript(): FlowScript = runCatching {
    val lim = optJSONObject("lim")
    FlowScript(
        ScriptLanguage.parse(optString("l")),
        optString("s").take(ScriptCaps.MAX_SOURCE),
        ScriptPermission.parseAll(optJSONArray("g")),
        if (lim == null) ScriptLimits() else ScriptLimits(lim.optLong("ops", 20_000_000L), lim.optInt("act", 300), lim.optInt("sec", 0)).clamped(),
        optBoolean("on", false)
    )
}.getOrDefault(FlowScript())

enum class ProblemLevel { ERROR, WARNING, INFO }

/** One thing wrong, or worth knowing, about a script. [line] and [column] start at 1; line 0 means the script as a whole. */
data class ScriptProblem(
    val line: Int,
    val column: Int,
    val level: ProblemLevel,
    val message: String,
    val hint: String = ""
) {
    val isError: Boolean get() = level == ProblemLevel.ERROR
    fun where(): String = if (line <= 0) "" else if (column > 0) "Line $line, column $column" else "Line $line"
}

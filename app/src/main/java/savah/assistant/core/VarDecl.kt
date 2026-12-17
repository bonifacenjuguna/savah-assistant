package savah.assistant.core

import org.json.JSONArray
import org.json.JSONObject

/** What kind of value a variable holds. Values are always kept as text; the type decides what is accepted and how two values compare. */
enum class VarType(val label: String, val blurb: String) {
    TEXT("Text", "Any words or characters"),
    NUMBER("Number", "Whole or decimal numbers, for counting and comparing"),
    BOOLEAN("Yes / No", "Either yes or no"),
    DATE("Date", "A day, written like 2026-12-31"),
    TIME("Time", "A time of day, written like 07:30")
}

/** Where a variable lives. A global is shared by every flow. A local belongs to one flow and travels with it. */
enum class VarScope(val label: String) { GLOBAL("Global"), LOCAL("Local") }

object VarLimits {
    const val MAX_GLOBALS = 100
    const val MAX_LOCALS_PER_FLOW = 32
    const val MAX_DESC = 120
    const val MAX_HISTORY = 8
    const val MAX_HISTORY_VALUE = 120
}

/**
 * The definition of a variable: its name, type and rules. A flow carries the definitions of its own local variables (so they are
 * copied, backed up, shared and versioned with it); the global ones are kept in the Variable Manager's own store.
 *
 * [initial] is the starting value. [persist] only matters for a local: false means it goes back to [initial] at the start of every run,
 * true means it keeps its value between runs. A global always keeps its value.
 * [readOnly] variables can be read by flows but only changed by hand. [sensitive] values are hidden in the app and never exported.
 * [allowScreen] lets a variable that outlives a run hold text read from the screen; such values are hidden and never exported either.
 */
data class VarDecl(
    val name: String,
    val type: VarType = VarType.TEXT,
    val initial: String = "",
    val persist: Boolean = true,
    val readOnly: Boolean = false,
    val sensitive: Boolean = false,
    val allowScreen: Boolean = false,
    val min: Double? = null,
    val max: Double? = null,
    val description: String = ""
) {
    /** Hidden in lists and never exported. Anything that can hold screen text counts. */
    val masked: Boolean get() = sensitive || allowScreen
}

fun VarDecl.toJson(): JSONObject = JSONObject().put("n", name).put("t", type.name).put("i", initial).put("p", persist)
    .apply {
        if (readOnly) put("ro", true)
        if (sensitive) put("sn", true)
        if (allowScreen) put("sc", true)
        if (min != null) put("mn", min)
        if (max != null) put("mx", max)
        if (description.isNotBlank()) put("d", description)
    }

/** Null when the object is not a usable definition (bad name). Never throws. */
fun JSONObject.toVarDecl(): VarDecl? = runCatching {
    val n = optString("n")
    if (!FlowVars.isValidName(n)) return@runCatching null
    val t = runCatching { VarType.valueOf(optString("t", "TEXT")) }.getOrDefault(VarType.TEXT)
    fun num(k: String): Double? =
        if (has(k) && !isNull(k)) optDouble(k, Double.NaN).takeIf { !it.isNaN() && !it.isInfinite() } else null
    VarDecl(
        n, t, optString("i").take(FlowVars.MAX_VALUE), optBoolean("p", true), optBoolean("ro", false),
        optBoolean("sn", false), optBoolean("sc", false), num("mn"), num("mx"), optString("d").take(VarLimits.MAX_DESC)
    )
}.getOrNull()

fun List<VarDecl>.toVarJson(): JSONArray = JSONArray(map { it.toJson() })

/** Reads a list of definitions, dropping unusable ones and repeated names (first wins). */
fun parseVarDecls(a: JSONArray?, cap: Int = VarLimits.MAX_LOCALS_PER_FLOW): List<VarDecl> {
    if (a == null) return emptyList()
    val seen = HashSet<String>()
    val out = ArrayList<VarDecl>()
    for (i in 0 until a.length()) {
        val d = a.optJSONObject(i)?.toVarDecl() ?: continue
        if (seen.add(d.name.lowercase()) && out.size < cap) out += d
    }
    return out
}

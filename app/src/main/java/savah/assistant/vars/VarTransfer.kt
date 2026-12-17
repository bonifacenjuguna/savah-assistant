package savah.assistant.vars

import savah.assistant.core.*
import org.json.JSONArray
import org.json.JSONObject

/**
 * Moving global variables between phones (inside a .svx backup). The file holds each variable's definition and, for variables that are
 * not hidden, its current value. Hidden values (sensitive, or able to hold screen text) are never written: the variable travels with
 * its starting value only. Reading is defensive: whatever is damaged or does not fit its own type is dropped.
 */
object VarTransfer {
    enum class Mode { SKIP, ADD_MISSING, REPLACE }

    class MergeResult(val globals: List<GlobalVar>, val added: Int, val replaced: Int, val kept: Int, val dropped: Int)

    fun export(globals: List<GlobalVar>): String = JSONObject().put("v", 1).put("globals", JSONArray(globals.map { g ->
        val d = if (g.decl.masked) g.decl.copy(initial = "") else g.decl
        d.toJson().apply {
            if (!g.decl.masked && g.state.value.isNotEmpty()) put("cur", g.state.value)
        }
    })).toString()

    /** Null when the text is not a variables file at all. */
    fun parse(text: String): List<GlobalVar>? = runCatching {
        val o = JSONObject(text)
        val a = o.optJSONArray("globals") ?: return@runCatching null
        val seen = HashSet<String>()
        val out = ArrayList<GlobalVar>()
        for (i in 0 until a.length()) {
            val go = a.optJSONObject(i) ?: continue
            val d = go.toVarDecl() ?: continue
            if (!seen.add(d.name.lowercase()) || out.size >= VarLimits.MAX_GLOBALS) continue
            val start = VarRules.safeInitial(d)
            val cur = if (go.has("cur") && !d.masked) VarRules.validate(d, go.optString("cur")).let { if (it.ok) it.value else start } else start
            out += GlobalVar(d.copy(initial = start), VarState(cur))
        }
        out
    }.getOrNull()

    fun merge(existing: List<GlobalVar>, incoming: List<GlobalVar>, mode: Mode, now: Long): MergeResult {
        if (mode == Mode.SKIP) return MergeResult(existing, 0, 0, existing.size, incoming.size)
        val out = LinkedHashMap<String, GlobalVar>()
        existing.forEach { out[it.decl.name.lowercase()] = it }
        var added = 0; var replaced = 0; var kept = 0; var dropped = 0
        for (g in incoming) {
            val key = g.decl.name.lowercase()
            val cur = out[key]
            val imported = g.copy(state = VarState(g.state.value, now, "Import"))
            when {
                cur == null -> if (out.size >= VarLimits.MAX_GLOBALS) dropped++ else { out[key] = imported; added++ }
                mode == Mode.REPLACE -> { out[key] = imported.copy(decl = g.decl.copy(name = cur.decl.name)); replaced++ }
                else -> kept++
            }
        }
        return MergeResult(out.values.toList(), added, replaced, kept, dropped)
    }

    /** The global variables a flow depends on, as definitions to travel with it (starting values only). */
    fun requiredBy(w: Workflow, globals: List<GlobalVar>): List<GlobalVar> {
        val used = VarUsage.uses(w).keys
        return globals.filter { it.decl.name in used && w.vars.none { l -> l.name == it.decl.name } }
            .map { GlobalVar(it.decl, VarState(VarRules.safeInitial(it.decl))) }
    }
}

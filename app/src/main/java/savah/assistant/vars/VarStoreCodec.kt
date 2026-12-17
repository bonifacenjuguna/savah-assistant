package savah.assistant.vars

import savah.assistant.core.FlowVars
import savah.assistant.core.VarLimits
import savah.assistant.core.toJson
import savah.assistant.core.toVarDecl
import org.json.JSONArray
import org.json.JSONObject

/** Reads and writes the stored variables as JSON. Reading never throws: damaged parts are dropped. */
object VarStoreCodec {
    const val VERSION = 1

    fun stateToJson(s: VarState): JSONObject = JSONObject().put("v", s.value).put("a", s.at).put("b", s.by)
        .apply {
            if (s.screen) put("s", true)
            if (s.history.isNotEmpty()) put("h", JSONArray(s.history.map { e ->
                JSONObject().put("a", e.at).put("b", e.by).apply { e.old?.let { put("o", it) }; e.new?.let { put("n", it) } }
            }))
        }

    fun stateFromJson(o: JSONObject?): VarState {
        if (o == null) return VarState("")
        val h = o.optJSONArray("h")
        val hist = if (h == null) emptyList() else (0 until h.length()).mapNotNull { i ->
            val e = h.optJSONObject(i) ?: return@mapNotNull null
            VarEdit(e.optLong("a"), e.optString("b").take(60), if (e.has("o")) e.optString("o").take(VarLimits.MAX_HISTORY_VALUE) else null, if (e.has("n")) e.optString("n").take(VarLimits.MAX_HISTORY_VALUE) else null)
        }.take(VarLimits.MAX_HISTORY)
        return VarState(o.optString("v").take(FlowVars.MAX_VALUE), o.optLong("a"), o.optString("b").take(60), o.optBoolean("s", false), hist)
    }

    fun toJson(s: VarSnapshot): String = JSONObject().put("v", VERSION)
        .put("globals", JSONArray(s.globals.map { g -> g.decl.toJson().put("st", stateToJson(g.state)) }))
        .put("locals", JSONObject().also { root ->
            s.locals.forEach { (flow, map) ->
                if (map.isNotEmpty()) root.put(flow, JSONObject().also { o -> map.forEach { (n, st) -> o.put(n, stateToJson(st)) } })
            }
        }).toString()

    fun parse(text: String): VarSnapshot = runCatching {
        val o = JSONObject(text)
        val seen = HashSet<String>()
        val globals = ArrayList<GlobalVar>()
        val ga = o.optJSONArray("globals")
        if (ga != null) for (i in 0 until ga.length()) {
            val go = ga.optJSONObject(i) ?: continue
            val d = go.toVarDecl() ?: continue
            if (!seen.add(d.name.lowercase()) || globals.size >= VarLimits.MAX_GLOBALS) continue
            globals += GlobalVar(d, stateFromJson(go.optJSONObject("st")))
        }
        val locals = LinkedHashMap<String, Map<String, VarState>>()
        val lo = o.optJSONObject("locals")
        if (lo != null) for (flow in lo.keys().asSequence().toList()) {
            val m = lo.optJSONObject(flow) ?: continue
            val states = LinkedHashMap<String, VarState>()
            for (n in m.keys().asSequence().toList()) if (FlowVars.isValidName(n)) states[n] = stateFromJson(m.optJSONObject(n))
            if (states.isNotEmpty()) locals[flow] = states
        }
        VarSnapshot(globals, locals)
    }.getOrDefault(VarSnapshot())
}

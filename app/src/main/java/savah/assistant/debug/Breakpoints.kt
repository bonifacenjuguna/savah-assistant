package savah.assistant.debug

import org.json.JSONArray
import org.json.JSONObject

/**
 * A breakpoint on one node: the run stops just before that node runs.
 *  - [condition] (optional) is a watch expression; the run only stops when it is true ("n > 3").
 *  - [everyNth] (optional) stops on every Nth time the node is reached, for flows run again and again.
 *  - [logMessage] turns it into a log point: it writes a line to the trace and never stops. {name} shows a variable (never one read from the screen).
 *  - [once] disables the breakpoint after it has stopped the run once.
 */
data class Breakpoint(
    val nodeId: String,
    val enabled: Boolean = true,
    val condition: String = "",
    val everyNth: Int = 0,
    val logMessage: String = "",
    val once: Boolean = false
) {
    val isLogPoint: Boolean get() = logMessage.isNotBlank()
}

/**
 * All the breakpoints of one flow, plus the "stop on" rules that are not tied to a node.
 * These live beside the flow, never inside it: they are not shared, backed up or exported with it, and a flow that starts by itself
 * never stops at one (only a debug session you start yourself does).
 */
data class BreakpointSet(
    val points: List<Breakpoint> = emptyList(),
    /** Stop at a step that failed, before the flow gives up, so it can be retried, skipped or inspected. */
    val onFailure: Boolean = true,
    /** On device only: stop before a step that taps something that sounds like paying, sending or deleting. */
    val beforeRisky: Boolean = true,
    /** Stop at every condition, to see which way it will go. */
    val onEveryCondition: Boolean = false,
    /** Stop just after one of these variables changes (a watchpoint). */
    val onVarChange: Set<String> = emptySet()
) {
    fun at(nodeId: String): Breakpoint? = points.firstOrNull { it.nodeId == nodeId }
    fun has(nodeId: String): Boolean = points.any { it.nodeId == nodeId }
    val activeIds: Set<String> get() = points.filter { it.enabled && !it.isLogPoint }.map { it.nodeId }.toSet()
    val logIds: Set<String> get() = points.filter { it.enabled && it.isLogPoint }.map { it.nodeId }.toSet()

    fun toggle(nodeId: String): BreakpointSet =
        if (has(nodeId)) copy(points = points.filterNot { it.nodeId == nodeId })
        else if (points.size >= MAX_POINTS) this else copy(points = points + Breakpoint(nodeId))

    fun put(b: Breakpoint): BreakpointSet =
        if (has(b.nodeId)) copy(points = points.map { if (it.nodeId == b.nodeId) b else it })
        else if (points.size >= MAX_POINTS) this else copy(points = points + b)

    fun remove(nodeId: String) = copy(points = points.filterNot { it.nodeId == nodeId })

    /** Drops breakpoints on nodes that no longer exist (a deleted step), so nothing refers to a ghost. */
    fun pruned(existing: Set<String>): BreakpointSet = copy(points = points.filter { it.nodeId in existing })

    companion object {
        const val MAX_POINTS = 64
        const val MAX_FLOWS = 200
    }
}

/** Saving breakpoints for all flows, as one small piece of JSON kept (encrypted) in the app's storage. Tolerant of anything unreadable. */
object BreakpointStore {
    fun toJson(all: Map<String, BreakpointSet>): String {
        val o = JSONObject()
        all.entries.filter { (_, s) -> s.points.isNotEmpty() || !s.onFailure || !s.beforeRisky || s.onEveryCondition || s.onVarChange.isNotEmpty() }
            .take(BreakpointSet.MAX_FLOWS).forEach { (id, s) ->
                o.put(id, JSONObject()
                    .put("p", JSONArray(s.points.take(BreakpointSet.MAX_POINTS).map { b ->
                        JSONObject().put("n", b.nodeId).put("e", b.enabled).put("c", b.condition.take(WatchExpr.MAX_LENGTH))
                            .put("k", b.everyNth).put("l", b.logMessage.take(120)).put("o", b.once)
                    }))
                    .put("f", s.onFailure).put("r", s.beforeRisky).put("a", s.onEveryCondition)
                    .put("v", JSONArray(s.onVarChange.take(16).toList())))
            }
        return o.toString()
    }

    fun parse(text: String): Map<String, BreakpointSet> = runCatching {
        val o = JSONObject(text)
        val out = LinkedHashMap<String, BreakpointSet>()
        for (id in o.keys().asSequence().toList().take(BreakpointSet.MAX_FLOWS)) {
            val s = o.optJSONObject(id) ?: continue
            val pa = s.optJSONArray("p")
            val points = if (pa == null) emptyList() else (0 until pa.length()).mapNotNull { i ->
                val b = pa.optJSONObject(i) ?: return@mapNotNull null
                val n = b.optString("n"); if (n.isBlank()) return@mapNotNull null
                Breakpoint(n, b.optBoolean("e", true), b.optString("c").take(WatchExpr.MAX_LENGTH), b.optInt("k", 0).coerceIn(0, 1000), b.optString("l").take(120), b.optBoolean("o", false))
            }.distinctBy { it.nodeId }.take(BreakpointSet.MAX_POINTS)
            val va = s.optJSONArray("v")
            out[id] = BreakpointSet(
                points, s.optBoolean("f", true), s.optBoolean("r", true), s.optBoolean("a", false),
                if (va == null) emptySet() else (0 until va.length()).mapNotNull { j -> va.optString(j).takeIf { n -> savah.assistant.core.FlowVars.isValidName(n) } }.toSet()
            )
        }
        out
    }.getOrDefault(emptyMap())
}

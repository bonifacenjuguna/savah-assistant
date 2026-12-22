package savah.assistant.debug

import savah.assistant.core.*
import org.json.JSONArray
import org.json.JSONObject

/** The one wording for a step in the run log, shared by the interpreter and by replay, so a recorded run can be matched to a flow. */
object StepLabel {
    fun of(s: Step): String = when (s.action) {
        ActionType.SET_VAR, ActionType.READ_TEXT, ActionType.READ_OCR -> "${s.action.label}: ${s.target.substringBefore('=').trim()}"
        ActionType.WAIT -> "Wait: ${s.target.ifBlank { "1000" }} ms"
        else -> if (s.target.isBlank()) s.action.label else "${s.action.label}: ${s.target.take(40)}"
    }
    fun condition(c: Condition, yes: Boolean) = "If ${c.type.label} → ${if (yes) "yes" else "no"}"
    fun conditionPrefix(c: Condition) = "If ${c.type.label} → "
}

/** One node as a past run went through it. [changes] are the variables that visit changed; a value read from the screen is never kept. */
data class VisitRecord(
    val nodeId: String,
    val kind: NodeKind,
    val state: Int,
    val yes: Boolean? = null,
    val ms: Long = 0L,
    val changes: List<Pair<String, String>> = emptyList()
)

/**
 * What a past run decided and found, so it can be looked at again or run again in simulation. It holds the path through the flow, every
 * condition's answer, how each step went and (for runs you debugged) the variables' values that did not come from the screen.
 * It never holds text read from the screen: such a value is stored as [SCREEN_MARK].
 */
data class ReplayContext(
    val flowId: String,
    val flowName: String,
    val flowKey: Int,
    val startedAt: Long,
    val mode: String,
    val ok: Boolean,
    val detail: String,
    val visits: List<VisitRecord>,
    /** True when it was recorded by the debugger (has variable values); false when rebuilt from the run history. */
    val exact: Boolean,
    /** The recorded run was longer than the history keeps, so the end is not known. */
    val truncated: Boolean = false,
    /** The flow no longer matches the recorded run at this step number (null when it does). */
    val divergedAt: Int? = null
) {
    /** The variables as they were after visit [index] (the values that were kept). */
    fun variablesAfter(index: Int): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        visits.take((index + 1).coerceAtLeast(0)).forEach { v -> v.changes.forEach { (n, value) -> out[n] = value } }
        return out
    }

    fun matches(g: FlowGraph): Boolean = ReplayKeys.of(g) == flowKey

    companion object {
        const val SCREEN_MARK = "⟨screen⟩"

        /**
         * Rebuilds the path of any past run from the run history (which keeps one line per step), so even a run that started by itself,
         * at night, can be replayed. Returns null when the run has nothing to replay (it was refused before the first step).
         */
        fun fromRunRecord(r: RunRecord, w: Workflow): ReplayContext? {
            val g = w.graph ?: return null
            if (r.steps.isEmpty()) return null
            val trig = g.trigger() ?: return null
            val visits = ArrayList<VisitRecord>()
            var idx = 0
            var cur = g.next(trig.id, 0)
            var diverged: Int? = null
            while (cur != null && idx < r.steps.size) {
                val entry = r.steps[idx]
                when (cur.kind) {
                    NodeKind.CONDITION -> {
                        val c = cur.condition
                        if (c == null || !entry.label.startsWith(StepLabel.conditionPrefix(c))) { diverged = idx; break }
                        val yes = entry.label.endsWith("yes")
                        visits += VisitRecord(cur.id, NodeKind.CONDITION, entry.result, yes, entry.ms)
                        idx++
                        cur = g.next(cur.id, if (yes) 0 else 1)
                    }
                    NodeKind.ACTION -> {
                        val s = cur.step
                        if (s == null || entry.label != StepLabel.of(s)) { diverged = idx; break }
                        visits += VisitRecord(cur.id, NodeKind.ACTION, entry.result, null, entry.ms)
                        idx++
                        if (entry.result == FlowInterpreter.FAILED) break
                        cur = g.next(cur.id, 0)
                    }
                    NodeKind.TRIGGER -> break
                }
            }
            if (diverged == null && idx < r.steps.size) diverged = idx
            return ReplayContext(
                w.id, w.name, ReplayKeys.of(g), r.time, "history", r.success, r.detail, visits,
                exact = false, truncated = r.steps.size >= FlowInterpreter.MAX_LOG, divergedAt = diverged
            )
        }
    }
}

object ReplayKeys {
    /** A fingerprint of what a flow does (not where its boxes sit), stable between runs of the app. */
    fun of(g: FlowGraph): Int {
        val sb = StringBuilder()
        g.nodes.sortedBy { it.id }.forEach { n ->
            sb.append(n.id).append('|').append(n.kind.name).append('|').append(n.trigger.name).append('|').append(n.value).append('|')
            n.condition?.let { sb.append(it.type.name).append(':').append(it.value) }
            sb.append('|')
            n.step?.let { sb.append(it.action.name).append(':').append(it.target).append(':').append(it.onFail.name).append(':').append(it.waitTimeoutMs) }
            sb.append(';')
        }
        g.edges.sortedWith(compareBy({ it.from }, { it.port })).forEach { sb.append(it.from).append('>').append(it.port).append('>').append(it.to).append(';') }
        return sb.toString().hashCode()
    }
}

/**
 * Gives the answers of a recorded run back to the interpreter, one node visit at a time. Conditions take the recorded branch and steps
 * that touch the screen take the recorded result; steps that do not (variables, waits, stop) run normally.
 */
class ReplayOracle(private val ctx: ReplayContext, private val g: FlowGraph) {
    private val next = HashMap<String, Int>()
    private val byNode: Map<String, List<VisitRecord>> = ctx.visits.groupBy { it.nodeId }
    var divergences = 0
        private set

    /** The directive for this visit, or null when the recording has nothing for it (the flow changed): the simulation then decides. */
    fun take(nodeId: String): NodeDirective? {
        val list = byNode[nodeId]
        val i = next.getOrDefault(nodeId, 0)
        if (list == null || i >= list.size) { divergences++; return null }
        next[nodeId] = i + 1
        val v = list[i]
        val node = g.node(nodeId) ?: return null
        return when (node.kind) {
            NodeKind.CONDITION -> v.yes?.let { NodeDirective.ForceBranch(it) }
            NodeKind.ACTION -> when (node.step?.action) {
                ActionType.CLICK, ActionType.SCROLL_FORWARD, ActionType.SCROLL_BACKWARD, ActionType.LAUNCH_APP, ActionType.SCREENSHOT,
                ActionType.BACK, ActionType.HOME, ActionType.READ_TEXT, ActionType.READ_OCR, ActionType.RUN_TOOL -> NodeDirective.Outcome(v.state == FlowInterpreter.OK)
                else -> null
            }
            NodeKind.TRIGGER -> null
        }
    }
}

/** Keeping the replay recordings of debugged runs: a few per flow, small, encrypted by the storage layer, never part of a backup. */
object ReplayStore {
    const val PER_FLOW = 5
    const val TOTAL = 25
    const val MAX_CHARS = 150_000
    private const val MAX_VALUE = 80

    fun toJson(all: Map<String, List<ReplayContext>>): String {
        val flat = all.flatMap { (_, l) -> l.take(PER_FLOW) }.sortedByDescending { it.startedAt }.take(TOTAL)
        var chars = 0
        val kept = ArrayList<ReplayContext>()
        for (c in flat) {
            val size = c.visits.sumOf { v -> 40 + v.changes.sumOf { it.first.length + it.second.length + 6 } } + c.detail.length + 80
            if (chars + size > MAX_CHARS) continue
            chars += size; kept += c
        }
        val o = JSONObject()
        kept.groupBy { it.flowId }.forEach { (id, list) ->
            o.put(id, JSONArray(list.map { c ->
                JSONObject().put("t", c.startedAt).put("n", c.flowName.take(60)).put("k", c.flowKey).put("m", c.mode).put("ok", c.ok)
                    .put("d", LogRedactor.redact(c.detail).take(200)).put("x", c.exact).put("tr", c.truncated)
                    .put("v", JSONArray(c.visits.take(FlowInterpreter.MAX_HOPS).map { v ->
                        JSONObject().put("n", v.nodeId).put("k", v.kind.name).put("s", v.state).put("m", v.ms)
                            .put("y", when (v.yes) { true -> 1; false -> 0; null -> -1 })
                            .put("c", JSONArray(v.changes.take(FlowVars.MAX_VARS).map { (n, value) ->
                                JSONArray().put(n).put(if (value == ReplayContext.SCREEN_MARK) value else LogRedactor.redact(value.take(MAX_VALUE)))
                            }))
                    }))
            }))
        }
        return o.toString()
    }

    fun parse(text: String): Map<String, List<ReplayContext>> = runCatching {
        val o = JSONObject(text)
        val out = LinkedHashMap<String, List<ReplayContext>>()
        for (id in o.keys().asSequence().toList()) {
            val a = o.optJSONArray(id) ?: continue
            out[id] = (0 until a.length()).mapNotNull { i ->
                val c = a.optJSONObject(i) ?: return@mapNotNull null
                val va = c.optJSONArray("v") ?: return@mapNotNull null
                val visits = (0 until va.length()).mapNotNull { j ->
                    val v = va.optJSONObject(j) ?: return@mapNotNull null
                    val kind = runCatching { NodeKind.valueOf(v.optString("k")) }.getOrNull() ?: return@mapNotNull null
                    val ca = v.optJSONArray("c")
                    VisitRecord(
                        v.optString("n"), kind, v.optInt("s"), when (v.optInt("y", -1)) { 1 -> true; 0 -> false; else -> null }, v.optLong("m"),
                        if (ca == null) emptyList() else (0 until ca.length()).mapNotNull { k ->
                            val pair = ca.optJSONArray(k) ?: return@mapNotNull null
                            pair.optString(0) to pair.optString(1)
                        }
                    )
                }
                ReplayContext(id, c.optString("n"), c.optInt("k"), c.optLong("t"), c.optString("m"), c.optBoolean("ok"), c.optString("d"), visits, c.optBoolean("x", true), c.optBoolean("tr", false))
            }
        }
        out
    }.getOrDefault(emptyMap())

    /** Adds a recording, newest first, and drops the oldest ones past the limits. */
    fun add(all: Map<String, List<ReplayContext>>, c: ReplayContext): Map<String, List<ReplayContext>> {
        val mine = (listOf(c) + all[c.flowId].orEmpty()).take(PER_FLOW)
        return all + (c.flowId to mine)
    }

    fun remove(all: Map<String, List<ReplayContext>>, flowId: String) = all - flowId
}

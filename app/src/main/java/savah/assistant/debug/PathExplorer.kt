package savah.assistant.debug

import savah.assistant.core.*
import kotlinx.coroutines.runBlocking

/** One way through the flow: which nodes it visits, how it ends, and how long it could take. */
data class FlowPath(
    val nodeIds: List<String>,
    /** Condition answers that lead down this path (node id to Yes/No). */
    val choices: Map<String, Boolean>,
    val ending: String,
    val bestMs: Long,
    val worstMs: Long,
    /** Result of running exactly this path in simulation; null when it was not run. */
    val simulated: String? = null
)

/** What happens to the flow if this step fails. */
data class FailureEffect(val nodeId: String, val title: String, val fatal: Boolean)

data class PathReport(
    val paths: List<FlowPath>,
    val totalPaths: Long,
    val unreachable: List<String>,
    val failureEffects: List<FailureEffect>,
    val timeoutMs: Long,
    val slowest: FlowPath?,
    val notes: List<String>
) {
    val truncated: Boolean get() = totalPaths > paths.size
    val timeoutRisk: Boolean get() = slowest != null && slowest.worstMs > timeoutMs
}

/**
 * "Explore all paths": works out every way a flow can go (each condition answered Yes and No), how long the slowest could take against
 * the flow's timeout, what happens when each step fails, and which steps can never run. Each path is also run once in simulation with
 * its answers forced, so a step that is not set up properly shows up here instead of at 3 a.m.
 *
 * Forced answers can describe a path that no real screen would produce (for example a variable that is never above 5 being asked "above 5?"),
 * so the report says "can", not "will".
 */
object PathExplorer {
    const val MAX_PATHS = 64

    fun explore(w: Workflow, g: FlowGraph): PathReport {
        val trig = g.trigger()
        val notes = ArrayList<String>()
        if (trig == null) return PathReport(emptyList(), 0, emptyList(), emptyList(), w.timeoutMs, null, listOf("The flow has no trigger."))
        val paths = ArrayList<FlowPath>()
        var total = 0L

        fun cost(n: FlowNode): Pair<Long, Long> = when (n.kind) {
            NodeKind.CONDITION -> FlowInterpreter.CONDITION_PAUSE_MS to FlowInterpreter.CONDITION_PAUSE_MS
            NodeKind.ACTION -> n.step?.let { s ->
                when (s.action) {
                    ActionType.WAIT -> (s.target.toLongOrNull()?.coerceIn(0, 60_000) ?: 1000L).let { it to it }
                    ActionType.CLICK -> FlowInterpreter.STEP_PAUSE_MS to (s.waitTimeoutMs + FlowInterpreter.STEP_PAUSE_MS)
                    else -> FlowInterpreter.STEP_PAUSE_MS to FlowInterpreter.STEP_PAUSE_MS
                }
            } ?: (0L to 0L)
            NodeKind.TRIGGER -> 0L to 0L
        }

        fun walk(cur: FlowNode?, ids: List<String>, choices: Map<String, Boolean>, best: Long, worst: Long, endedBy: String?) {
            if (cur == null) {
                total++
                if (paths.size < MAX_PATHS) paths += FlowPath(ids, choices, endedBy ?: "Completes", best, worst)
                return
            }
            if (cur.id in ids) return   // cannot happen (loops are refused) but never recurse for ever
            val (b, wc) = cost(cur)
            val nextIds = ids + cur.id
            when (cur.kind) {
                NodeKind.CONDITION -> {
                    for (yes in listOf(true, false)) {
                        val nxt = g.next(cur.id, if (yes) 0 else 1)
                        walk(nxt, nextIds, choices + (cur.id to yes), best + b, worst + wc, if (nxt == null) "Ends here (nothing connected to ${if (yes) "Yes" else "No"})" else null)
                    }
                }
                NodeKind.ACTION -> {
                    if (cur.step?.action == ActionType.STOP) walk(null, nextIds, choices, best + b, worst + wc, "Stops with a Stop step")
                    else walk(g.next(cur.id, 0), nextIds, choices, best + b, worst + wc, null)
                }
                NodeKind.TRIGGER -> walk(null, nextIds, choices, best, worst, null)
            }
        }
        walk(g.next(trig.id, 0), emptyList(), emptyMap(), 0, 0, null)

        val covered = paths.flatMap { it.nodeIds }.toSet()
        val reach = g.reachableFrom(trig.id)
        val unreachable = g.nodes.filter { it.kind != NodeKind.TRIGGER && it.id !in reach }.map { NodeNaming.title(it) }

        val effects = g.nodes.filter { it.id in reach && it.kind == NodeKind.ACTION }.mapNotNull { n ->
            val s = n.step ?: return@mapNotNull null
            if (s.action == ActionType.STOP || s.action == ActionType.WAIT || s.action == ActionType.NOTIFY || s.action == ActionType.SCREENSHOT) null
            else FailureEffect(n.id, NodeNaming.title(n), fatal = s.onFail == FailureMode.STOP)
        }

        // run each path once in simulation with its answers forced
        val simulated = paths.map { p ->
            val result = runCatching { simulate(w, g, p.choices) }.getOrElse { "Error: ${it.message}" }
            p.copy(simulated = result)
        }
        if (total > paths.size) notes += "The flow has $total paths; the first ${paths.size} are shown."
        if (covered.size < reach.size - 1) notes += "Some reachable steps were not on any listed path."
        val slowest = simulated.maxByOrNull { it.worstMs }
        if (slowest != null && slowest.worstMs > w.timeoutMs)
            notes += "The slowest path could need ${slowest.worstMs / 1000} s if every wait used its full time, but the flow's timeout is ${w.timeoutMs / 1000} s."
        return PathReport(simulated, total, unreachable, effects, w.timeoutMs, slowest, notes)
    }

    private class ForcedHooks(private val choices: Map<String, Boolean>) : DebugHooks {
        override val active = true
        override suspend fun beforeNode(v: NodeVisit, run: RunView): NodeDirective =
            if (v.node.kind == NodeKind.CONDITION) choices[v.node.id]?.let { NodeDirective.ForceBranch(it) } ?: NodeDirective.Run else NodeDirective.Run
        override fun afterNode(v: NodeVisit, o: NodeOutcome, run: RunView) {}
        override suspend fun onFailure(v: NodeVisit, f: FailureContext, run: RunView) = FailureDirective.FAIL
        override fun onVarChanged(name: String, change: VarChange, origin: VarOrigin) {}
    }

    private fun simulate(w: Workflow, g: FlowGraph, choices: Map<String, Boolean>): String {
        val t = VirtualTiming()
        val interp = FlowInterpreter(SimulatedDevice(Scenario.HAPPY, t, w.targetPackage), t, RunObserver.None, ForcedHooks(choices), Deadline(t, w.timeoutMs))
        return try { runBlocking { interp.run(w, g) } } catch (e: FlowStop) { (if (e.success) "Stopped: " else "Fails: ") + (e.message ?: "") }
    }
}

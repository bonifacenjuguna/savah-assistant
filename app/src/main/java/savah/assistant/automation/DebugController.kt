package savah.assistant.automation

import savah.assistant.core.*
import savah.assistant.debug.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The Android side of the Flow Debugger (v0.0.4): builds a session from the person's settings and starts it.
 * Simulation runs here, on a pretend screen, and never touches the Automation Engine or the run history.
 * Observe and On-device runs go through [AutomationEngine.debug], which takes the engine like any other run.
 */
object DebugController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // ---- breakpoints and recordings are stored per flow, encrypted ----

    fun breakpoints(flowId: String): BreakpointSet =
        BreakpointStore.parse(Core.store.debugBreakpointsJson)[flowId] ?: BreakpointSet(beforeRisky = Core.store.debugPauseRisky)

    fun saveBreakpoints(flowId: String, set: BreakpointSet) {
        val all = BreakpointStore.parse(Core.store.debugBreakpointsJson).toMutableMap()
        all[flowId] = set
        Core.store.debugBreakpointsJson = BreakpointStore.toJson(all)
    }

    fun recordings(flowId: String): List<ReplayContext> = ReplayStore.parse(Core.store.debugReplaysJson)[flowId].orEmpty()

    fun clearRecordings(flowId: String) { Core.store.debugReplaysJson = ReplayStore.toJson(ReplayStore.remove(ReplayStore.parse(Core.store.debugReplaysJson), flowId)) }

    private fun keep(c: ReplayContext) {
        Core.store.debugReplaysJson = ReplayStore.toJson(ReplayStore.add(ReplayStore.parse(Core.store.debugReplaysJson), c))
    }

    /** Past runs of this flow that can be replayed: the debugger's own recordings first, then reconstructions from the run history. */
    fun replayChoices(w: Workflow): List<ReplayContext> {
        val own = recordings(w.id)
        val fromHistory = Core.runs.value.filter { it.workflowId == w.id && !it.debug && it.steps.isNotEmpty() }
            .take(5).mapNotNull { runCatching { ReplayContext.fromRunRecord(it, w) }.getOrNull() }
        return own + fromHistory
    }

    /** Starts a session. Returns null when it started, or the reason it did not. */
    /**
     * [realVariables] only matters on the device: the run then changes your real saved variables. Otherwise (and always in a
     * simulation or when only observing) it works on a copy, so debugging never changes a counter you rely on.
     */
    fun start(w: Workflow, graph: FlowGraph, mode: DebugMode, scenario: Scenario = Scenario.HAPPY, replay: ReplayContext? = null, watches: List<String> = emptyList(), realVariables: Boolean = false): String? {
        val st = Core.store
        val config = DebugConfig(startPaused = st.debugStartPaused, idleAbortMs = st.debugIdleMinutes * 60_000L, keepReplay = st.debugKeepReplay)
        val bps = breakpoints(w.id)
        val timing: Timing = if (mode == DebugMode.SIMULATE) VirtualTiming() else RealTiming
        val session = DebugSession(w, graph, mode, timing, config, bps, watches, replay, if (mode == DebugMode.SIMULATE) scenario else null)
        session.varSpace = if (realVariables && mode == DebugMode.DEVICE) savah.assistant.vars.VarRepo.live(w) else savah.assistant.vars.VarRepo.sandbox(w)
        session.onEnded = { rec -> if (rec != null && mode != DebugMode.SIMULATE) runCatching { keep(rec) } }
        if (mode != DebugMode.SIMULATE) return AutomationEngine.debug(w, session)
        if (!DebugHub.begin(session)) return "A debug session is already open"
        DebugRunner.start(scope, session, SimulatedDevice(scenario, timing, w.targetPackage))
        return null
    }

    /** Every path through the flow, run in simulation. Touches nothing. */
    fun explore(w: Workflow, graph: FlowGraph): PathReport = PathExplorer.explore(w, graph)
}

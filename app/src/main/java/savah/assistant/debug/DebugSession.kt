package savah.assistant.debug

import savah.assistant.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

enum class Phase { RUNNING, PAUSED, ENDED }

enum class PauseReason(val label: String) {
    START("Ready to start"), STEP("Stepped"), USER("Paused by you"), BREAKPOINT("Breakpoint"), CONDITION("At a condition"),
    WATCHPOINT("A watched variable changed"), RUN_TO("Reached the step you chose"), SAFEGUARD("Safeguard"), FAILURE("A step failed")
}

/** Why the run is stopped, and what can be done about it here. */
data class PauseInfo(
    val reason: PauseReason,
    val nodeId: String,
    val title: String,
    val detail: String = "",
    val canSkip: Boolean = false,
    val canForce: Boolean = false,
    val preview: String? = null,
    val failure: FailureReport? = null,
    val warning: String? = null
)

data class WatchResult(val expr: String, val value: WatchValue, val changed: Boolean)

data class EndSummary(
    val ok: Boolean, val detail: String, val activeMs: Long, val nodesRun: Int,
    val failure: FailureReport?, val stoppedByYou: Boolean
)

data class DebugConfig(
    /** Stop before the first step, so the target app can be put in front and breakpoints set. */
    val startPaused: Boolean = true,
    /** A stopped session that nobody touches for this long ends itself, so it never holds the Automation Engine for ever. */
    val idleAbortMs: Long = 5 * 60_000L,
    /** False for automatic runs such as Explore all paths: no stop of any kind. */
    val interactive: Boolean = true,
    val maxTrace: Int = 2000,
    val keepReplay: Boolean = true
)

/** Everything the debug screen shows, as one immutable snapshot. */
data class DebugState(
    val phase: Phase,
    val mode: DebugMode,
    val flowId: String,
    val flowName: String,
    val currentNode: String? = null,
    val pause: PauseInfo? = null,
    val pausePending: Boolean = false,
    val nodeStates: Map<String, Int> = emptyMap(),
    val variables: List<VarInfo> = emptyList(),
    val watches: List<WatchResult> = emptyList(),
    val hop: Int = 0,
    val elapsedMs: Long = 0L,
    val end: EndSummary? = null,
    val replaying: Boolean = false
)

internal sealed class Command {
    object Continue : Command()
    object StepOver : Command()
    data class RunTo(val nodeId: String) : Command()
    object Skip : Command()
    data class Force(val yes: Boolean) : Command()
    object Retry : Command()
    object SkipFailed : Command()
    data class SetVar(val name: String, val value: String) : Command()
    object Abort : Command()
}

/**
 * One debugging session of one flow. The interpreter asks it before every node (and when a step fails) whether to go on; it answers by
 * running straight through, or by pausing until the person decides.
 *
 * Safety by construction:
 *  - a session exists only because the person started it, so flows that start by themselves never stop at a breakpoint;
 *  - it works on a copy of the flow taken at the start, so editing the flow meanwhile changes nothing mid-run;
 *  - time spent paused does not count against the flow's timeout (see [Deadline]);
 *  - a stopped session that is left alone ends itself after [DebugConfig.idleAbortMs];
 *  - values read from the screen stay in memory and are masked ([VarInfo.tainted]).
 *
 * The commands ([resume], [stepOver] and the rest) are safe to call from any thread and are ignored unless the run is actually stopped.
 */
class DebugSession(
    val flow: Workflow,
    val graph: FlowGraph,
    val mode: DebugMode,
    val timing: Timing,
    val config: DebugConfig = DebugConfig(),
    breakpoints: BreakpointSet = BreakpointSet(),
    watches: List<String> = emptyList(),
    replay: ReplayContext? = null,
    val scenario: Scenario? = null
) : DebugHooks {

    val deadline = Deadline(timing, flow.timeoutMs)
    override val active: Boolean get() = true

    /** Set by whoever starts the run: how to cancel it when it is not stopped at a node. */
    /** The saved variables this session runs with. Set by whoever starts it: a copy (so nothing real changes) or the live ones. */
    @Volatile var varSpace: savah.assistant.vars.VarSpace? = null
    @Volatile var onAbortRequest: () -> Unit = {}
    /** Called once when the session ends, with the recording of the run (null for a simulation or when recordings are off). */
    @Volatile var onEnded: (ReplayContext?) -> Unit = {}

    @Volatile private var bps: BreakpointSet = breakpoints.pruned(graph.nodes.map { it.id }.toSet())
    @Volatile private var watchList: List<String> = watches.filter { WatchExpr.isValid(it) }.distinct().take(MAX_WATCHES)
    private val oracle: ReplayOracle? = replay?.let { ReplayOracle(it, graph) }
    val replaying: Boolean = replay != null

    private val _state = MutableStateFlow(DebugState(Phase.RUNNING, mode, flow.id, flow.name, replaying = replaying))
    val state: StateFlow<DebugState> get() = _state
    private val _trace = MutableStateFlow<List<TraceEvent>>(emptyList())
    val trace: StateFlow<List<TraceEvent>> get() = _trace

    private val commands = Channel<Command>(Channel.UNLIMITED)
    private val paused = AtomicBoolean(false)
    private val pauseRequested = AtomicBoolean(false)
    @Volatile private var abortFlag = false

    private enum class StepMode { CONTINUE, STEP }
    private var stepMode = if (config.startPaused) StepMode.STEP else StepMode.CONTINUE
    private var runTo: String? = null
    private var currentNode: String? = null
    private var watchHit: String? = null
    private var run: RunView? = null
    private var nodesRun = 0
    private var firstGate = true
    private var offAppAcknowledged = false
    private var lastFailure: FailureReport? = null
    private val startedAt = System.currentTimeMillis()

    private val hits = HashMap<String, Int>()
    private val spent = HashSet<String>()
    private val riskyAsked = HashSet<Int>()
    private val nodeStates = HashMap<String, Int>()
    private val visits = ArrayList<VisitRecord>()
    private val pendingChanges = ArrayList<Pair<String, String>>()
    private val varHistory = HashMap<String, ArrayDeque<VarChange>>()
    private var lastVarValues: Map<String, String> = emptyMap()
    private var lastWatchValues: Map<String, String> = emptyMap()

    private val traceLock = Any()
    private val traceBuf = ArrayDeque<TraceEvent>()
    private var seq = 0

    companion object {
        const val MAX_WATCHES = 12
        private const val HISTORY = 8
    }

    fun attach(r: RunView) { run = r }

    init { note(TraceKind.START, null, "${mode.label}: ${flow.name}", if (replaying) "Replaying a recorded run" else "") }

    // ---------------------------------------------------------------- commands (UI side)

    private fun send(c: Command) { if (paused.get()) commands.trySend(c) }
    fun resume() = send(Command.Continue)
    fun stepOver() = send(Command.StepOver)
    fun runTo(nodeId: String) = send(Command.RunTo(nodeId))
    fun skipNode() = send(Command.Skip)
    fun forceBranch(yes: Boolean) = send(Command.Force(yes))
    fun retry() = send(Command.Retry)
    fun skipFailedStep() = send(Command.SkipFailed)
    fun setVariable(name: String, value: String) = send(Command.SetVar(name, value))

    /** Pauses before the next node. A step that is already running finishes first; it cannot be interrupted half way. */
    fun requestPause() {
        if (paused.get() || _state.value.phase == Phase.ENDED) return
        pauseRequested.set(true)
        _state.value = _state.value.copy(pausePending = true)
    }

    /** Stops the run: at once when it is stopped at a node, otherwise by cancelling it. */
    fun abort() {
        if (_state.value.phase == Phase.ENDED) return
        abortFlag = true
        if (paused.get()) commands.trySend(Command.Abort) else onAbortRequest()
    }

    fun breakpoints(): BreakpointSet = bps
    fun setBreakpoints(s: BreakpointSet) { bps = s.pruned(graph.nodes.map { it.id }.toSet()) }
    fun watches(): List<String> = watchList
    fun setWatches(list: List<String>) {
        watchList = list.map { it.trim() }.filter { WatchExpr.isValid(it) }.distinct().take(MAX_WATCHES)
        if (paused.get()) run?.let { publish(Phase.PAUSED, _state.value.pause, it) }
    }

    // ---------------------------------------------------------------- trace

    private fun note(kind: TraceKind, nodeId: String?, title: String, detail: String = "", result: Int = 0, ms: Long = 0L) {
        synchronized(traceLock) {
            traceBuf.addLast(TraceEvent(++seq, deadline.elapsed(), kind, nodeId, title, detail, result, ms))
            while (traceBuf.size > config.maxTrace) traceBuf.removeFirst()
        }
    }

    private fun traceSnapshot(): List<TraceEvent> = synchronized(traceLock) { traceBuf.toList() }

    // ---------------------------------------------------------------- hooks (engine side)

    override suspend fun beforeNode(v: NodeVisit, run: RunView): NodeDirective {
        this.run = run
        val node = v.node
        currentNode = node.id
        if (abortFlag) return NodeDirective.Abort("Stopped from the debugger")
        val recorded = oracle?.take(node.id)
        if (oracle != null && recorded == null && node.kind != NodeKind.TRIGGER && (node.kind == NodeKind.CONDITION || node.step?.action in ORACLE_ACTIONS))
            note(TraceKind.INFO, node.id, "Not in the recording", "The pretend screen decides this one.")
        val base: NodeDirective = recorded ?: NodeDirective.Run
        if (!config.interactive) return base

        val vv = run.varView()
        val reasons = ArrayList<Pair<PauseReason, String>>()
        var warning: String? = null

        // breakpoints: hit counts and log points are updated on every visit, whether or not something else stops the run here
        bps.at(node.id)?.takeIf { it.enabled && node.id !in spent }?.let { b ->
            val n = (hits[node.id] ?: 0) + 1
            hits[node.id] = n
            val cond = if (b.condition.isBlank()) true else WatchExpr.truth(b.condition, vv)
            val everyOk = b.everyNth <= 1 || n % b.everyNth == 0
            if (cond != false && everyOk) {
                if (b.isLogPoint) note(TraceKind.LOGPOINT, node.id, WatchExpr.template(b.logMessage, vv), "visit $n")
                else {
                    reasons += PauseReason.BREAKPOINT to (when {
                        cond == null -> "The breakpoint's condition could not be worked out, so it stopped to be safe."
                        b.condition.isNotBlank() -> "Condition true: ${b.condition}"
                        b.everyNth > 1 -> "Visit $n"
                        else -> ""
                    })
                    if (b.once) spent += node.id
                }
            }
        }
        watchHit?.let { reasons += PauseReason.WATCHPOINT to "\"$it\" changed"; watchHit = null }
        if (bps.onEveryCondition && node.kind == NodeKind.CONDITION) reasons += PauseReason.CONDITION to ""
        if (runTo == node.id) { reasons += PauseReason.RUN_TO to ""; runTo = null }
        if (mode == DebugMode.DEVICE && bps.beforeRisky && node.kind == NodeKind.ACTION && node.step?.action == ActionType.CLICK && riskyAsked.add(v.visit)) {
            val t = run.expand(node.step.target)
            FlowSafety.RISKY_WORDS.firstOrNull { t.contains(it, ignoreCase = true) }?.let { word ->
                warning = "This step taps something that contains \"$word\", a word that often confirms a payment, a message or a deletion. It is about to happen for real."
                reasons += PauseReason.SAFEGUARD to "Risky word: $word"
            }
        }
        if (pauseRequested.getAndSet(false)) reasons += PauseReason.USER to ""
        if (firstGate && config.startPaused) reasons += PauseReason.START to ""
        if (stepMode == StepMode.STEP && reasons.none { it.first == PauseReason.START }) reasons += PauseReason.STEP to ""
        firstGate = false

        val chosen = PRIORITY.firstNotNullOfOrNull { p -> reasons.firstOrNull { it.first == p } }
        if (chosen == null) { markRunning(); return base }
        return pauseAt(v, run, chosen.first, chosen.second, warning, base)
    }

    private val PRIORITY = listOf(
        PauseReason.SAFEGUARD, PauseReason.BREAKPOINT, PauseReason.WATCHPOINT, PauseReason.CONDITION, PauseReason.RUN_TO,
        PauseReason.USER, PauseReason.START, PauseReason.STEP
    )
    private val ORACLE_ACTIONS = setOf(
        ActionType.CLICK, ActionType.SCROLL_FORWARD, ActionType.SCROLL_BACKWARD, ActionType.LAUNCH_APP, ActionType.SCREENSHOT,
        ActionType.BACK, ActionType.HOME, ActionType.READ_TEXT, ActionType.READ_OCR, ActionType.RUN_TOOL
    )

    private fun needsTargetApp(n: FlowNode): Boolean = when (n.kind) {
        NodeKind.ACTION -> n.step?.action in FlowGraph.A11Y_ACTIONS
        NodeKind.CONDITION -> n.condition?.let { savah.assistant.logic.Logic.needsScreen(it, flow.logic) } == true
        NodeKind.TRIGGER -> false
    }

    private fun markRunning() {
        val s = _state.value
        _state.value = s.copy(phase = Phase.RUNNING, pause = null, pausePending = pauseRequested.get(), currentNode = currentNode, nodeStates = HashMap(nodeStates), hop = run?.hop ?: s.hop, elapsedMs = deadline.elapsed())
    }

    private suspend fun pauseAt(v: NodeVisit, run: RunView, reason: PauseReason, detail: String, warning: String?, base: NodeDirective): NodeDirective {
        val node = v.node
        val title = NodeNaming.title(node)
        paused.set(true)
        drain()
        deadline.pause()
        try {
            val info = PauseInfo(
                reason, node.id, title, detail,
                canSkip = node.kind == NodeKind.ACTION, canForce = node.kind == NodeKind.CONDITION,
                preview = run.preview(node), warning = warning
            )
            note(TraceKind.PAUSE, node.id, reason.label, if (detail.isNotEmpty()) "$title · $detail" else title)
            publish(Phase.PAUSED, info, run)
            while (true) {
                val cmd = withTimeoutOrNull(config.idleAbortMs) { commands.receive() } ?: return idleAbort()
                when (cmd) {
                    Command.Continue, Command.StepOver -> {
                        // stepping on while another app is in front: ask once, then go on if the person insists
                        if (mode == DebugMode.DEVICE && needsTargetApp(node) && run.targetPackage().isNotBlank() && !offAppAcknowledged) {
                            val front = run.deviceActivePackage()
                            if (front != run.targetPackage()) {
                                offAppAcknowledged = true
                                val w = "The flow's app is not in front (${front.ifBlank { "no readable window" }}). Bring it to the front, then continue. Continue again to go on anyway."
                                note(TraceKind.SAFEGUARD, node.id, "Target app is not in front", front)
                                publish(Phase.PAUSED, info.copy(warning = w), run)
                                continue
                            }
                        }
                        offAppAcknowledged = false
                        stepMode = if (cmd == Command.StepOver) StepMode.STEP else StepMode.CONTINUE
                        if (cmd == Command.Continue) runTo = null
                        note(TraceKind.RESUME, node.id, if (cmd == Command.StepOver) "Step" else "Continue")
                        return base
                    }
                    is Command.RunTo -> {
                        if (graph.node(cmd.nodeId) == null || cmd.nodeId == node.id || cmd.nodeId !in graph.reachableFrom(node.id)) {
                            note(TraceKind.INFO, node.id, "Cannot run to that step", "It cannot be reached from here.")
                            continue
                        }
                        stepMode = StepMode.CONTINUE; runTo = cmd.nodeId
                        note(TraceKind.RESUME, node.id, "Run to a step", graph.node(cmd.nodeId)?.let { NodeNaming.title(it) }.orEmpty())
                        return base
                    }
                    Command.Skip -> {
                        if (!info.canSkip) continue
                        stepMode = StepMode.STEP
                        note(TraceKind.SKIP, node.id, "Skipped", title)
                        return NodeDirective.Skip
                    }
                    is Command.Force -> {
                        if (!info.canForce) continue
                        stepMode = StepMode.STEP
                        run.noteIntervention("forced \"$title\" to ${if (cmd.yes) "Yes" else "No"}")
                        note(TraceKind.FORCE, node.id, if (cmd.yes) "Forced Yes" else "Forced No", title)
                        return NodeDirective.ForceBranch(cmd.yes)
                    }
                    is Command.SetVar -> {
                        val ok = run.setVariable(cmd.name, cmd.value)
                        if (ok) run.noteIntervention("changed {${cmd.name}} by hand")
                        note(TraceKind.EDIT, node.id, if (ok) "Changed {${cmd.name}} by hand" else "Could not set {${cmd.name}}: it may be read-only, or need another kind of value")
                        publish(Phase.PAUSED, info, run)
                    }
                    Command.Abort -> return NodeDirective.Abort("Stopped from the debugger")
                    Command.Retry, Command.SkipFailed -> {}
                }
            }
            @Suppress("UNREACHABLE_CODE") return base
        } finally {
            paused.set(false)
            deadline.resume()
        }
    }

    private fun idleAbort(): NodeDirective.Abort {
        val minutes = (config.idleAbortMs / 60_000L).coerceAtLeast(1)
        note(TraceKind.INFO, currentNode, "Session ended", "Nothing was touched for $minutes minute(s), so the run was stopped to free the Automation Engine.")
        abortFlag = true
        return NodeDirective.Abort("Debug session ended after $minutes minute(s) without activity")
    }

    private fun drain() { while (commands.tryReceive().isSuccess) { /* drop commands that arrived while it was running */ } }

    override fun afterNode(v: NodeVisit, o: NodeOutcome, run: RunView) {
        nodeStates[v.node.id] = o.state
        val node = v.node
        val title = NodeNaming.title(node)
        if (node.kind == NodeKind.CONDITION) {
            val forcedNote = if (o.forced) " (forced; the screen said ${if (o.natural == true) "Yes" else "No"})" else ""
            note(TraceKind.CONDITION, node.id, title, "→ ${if (o.yes == true) "Yes" else "No"}$forcedNote", o.state)
        } else {
            note(TraceKind.NODE, node.id, title, if (!o.performed && mode != DebugMode.DEVICE && o.state != FlowInterpreter.SKIPPED) "not performed" else "", o.state, o.ms)
        }
        visits += VisitRecord(node.id, node.kind, o.state, o.yes, o.ms, pendingChanges.toList())
        pendingChanges.clear()
        if (o.state != FlowInterpreter.SKIPPED || !o.forced) nodesRun++
    }

    override fun onVarChanged(name: String, change: VarChange, origin: VarOrigin) {
        val h = varHistory.getOrPut(name) { ArrayDeque() }
        h.addFirst(change); while (h.size > HISTORY) h.removeLast()
        pendingChanges += name to (if (change.tainted) ReplayContext.SCREEN_MARK else change.new.orEmpty())
        val shown = if (change.tainted) "(from the screen)" else "= ${LogRedactor.redact(change.new.orEmpty().take(40))}"
        note(TraceKind.VARIABLE, currentNode, "{$name} ${origin.label}", shown)
        if (name in bps.onVarChange) watchHit = name
    }

    override suspend fun onFailure(v: NodeVisit, f: FailureContext, run: RunView): FailureDirective {
        this.run = run
        val report = FailureInspector.inspect(f)
        lastFailure = report
        note(TraceKind.FAILURE, v.node.id, report.title, report.what, FlowInterpreter.FAILED)
        if (!config.interactive || !bps.onFailure || abortFlag) return FailureDirective.FAIL
        paused.set(true)
        drain()
        deadline.pause()
        try {
            val info = PauseInfo(PauseReason.FAILURE, v.node.id, NodeNaming.title(v.node), report.title, canSkip = false, canForce = false, failure = report)
            note(TraceKind.PAUSE, v.node.id, PauseReason.FAILURE.label, report.title)
            publish(Phase.PAUSED, info, run)
            while (true) {
                val cmd = withTimeoutOrNull(config.idleAbortMs) { commands.receive() }
                if (cmd == null) { idleAbort(); return FailureDirective.FAIL }
                when (cmd) {
                    Command.Retry -> { stepMode = StepMode.STEP; note(TraceKind.RETRY, v.node.id, "Trying again", NodeNaming.title(v.node)); return FailureDirective.RETRY }
                    Command.SkipFailed -> { stepMode = StepMode.STEP; run.noteIntervention("carried on past a failed step"); note(TraceKind.SKIP, v.node.id, "Carried on past the failure", NodeNaming.title(v.node)); return FailureDirective.CONTINUE }
                    is Command.SetVar -> {
                        val ok = run.setVariable(cmd.name, cmd.value)
                        if (ok) run.noteIntervention("changed {${cmd.name}} by hand")
                        note(TraceKind.EDIT, v.node.id, if (ok) "Changed {${cmd.name}} by hand" else "Could not set {${cmd.name}}: it may be read-only, or need another kind of value")
                        publish(Phase.PAUSED, info, run)
                    }
                    Command.Abort, Command.Continue, Command.StepOver -> return FailureDirective.FAIL
                    else -> {}
                }
            }
            @Suppress("UNREACHABLE_CODE") return FailureDirective.FAIL
        } finally {
            paused.set(false)
            deadline.resume()
        }
    }

    // ---------------------------------------------------------------- state

    private fun publish(phase: Phase, pause: PauseInfo?, run: RunView) {
        val raw = run.variables()
        val vars = raw.map { v ->
            v.copy(changed = v.origin != VarOrigin.SYSTEM && lastVarValues[v.name] != v.value, history = varHistory[v.name]?.toList().orEmpty())
        }
        lastVarValues = raw.associate { it.name to it.value }
        val vv = run.varView()
        val watchRes = watchList.map { e ->
            val value = WatchExpr.evaluate(e, vv)
            WatchResult(e, value, lastWatchValues[e] != null && lastWatchValues[e] != value.text)
        }
        lastWatchValues = watchRes.associate { it.expr to it.value.text }
        _state.value = DebugState(
            phase, mode, flow.id, flow.name, currentNode, pause, pausePending = pauseRequested.get(), nodeStates = HashMap(nodeStates),
            variables = vars, watches = watchRes, hop = run.hop, elapsedMs = deadline.elapsed(), end = _state.value.end, replaying = replaying
        )
        _trace.value = traceSnapshot()
    }

    /** Called once by whoever ran the flow, when it is over. */
    fun finish(end: RunEnd) {
        if (_state.value.phase == Phase.ENDED) return
        val stopped = end.cancelled || end.kind == FailureKind.ABORTED || (abortFlag && !end.ok)
        val failure = when {
            end.ok || stopped -> null
            lastFailure != null && (end.kind == null || end.kind == lastFailure!!.kind) -> lastFailure
            else -> FailureInspector.fromStop(end.detail, end.kind, end.nodeId ?: currentNode, flow.timeoutMs)
        }
        val summary = EndSummary(end.ok, end.detail, deadline.elapsed(), nodesRun, failure, stopped)
        note(TraceKind.END, currentNode, if (end.ok) "Finished" else if (stopped) "Stopped" else "Failed", LogRedactor.redact(end.detail), if (end.ok) FlowInterpreter.OK else FlowInterpreter.FAILED)
        val r = run
        val vars = r?.variables()?.map { v -> v.copy(history = varHistory[v.name]?.toList().orEmpty()) } ?: emptyList()
        val replay = if (mode != DebugMode.SIMULATE && config.keepReplay && visits.isNotEmpty())
            ReplayContext(flow.id, flow.name, ReplayKeys.of(graph), startedAt, mode.name, end.ok, LogRedactor.redact(end.detail), visits.toList(), exact = true)
        else null
        deadline.pause()
        _state.value = _state.value.copy(
            phase = Phase.ENDED, pause = null, pausePending = false, nodeStates = HashMap(nodeStates), variables = vars,
            hop = r?.hop ?: _state.value.hop, elapsedMs = deadline.elapsed(), end = summary
        )
        _trace.value = traceSnapshot()
        runCatching { onEnded(replay) }
    }

    /** The recording of this run so far, for the exported trace and the replay list. */
    fun visitsSoFar(): List<VisitRecord> = visits.toList()
}

/** Runs a debug session on a coroutine scope: simulated runs here, device runs through the Automation Engine (which sets the same things up with the real device). */
object DebugRunner {
    fun start(scope: CoroutineScope, session: DebugSession, device: DeviceIO, observer: RunObserver = RunObserver.None, onDone: (RunEnd) -> Unit = {}): Job {
        val interp = FlowInterpreter(device, session.timing, observer, session, session.deadline, fixedTime = session.scenario?.fixedTime, fixedDate = session.scenario?.fixedDate, space = session.varSpace)
        session.attach(interp)
        val job = scope.launch {
            val end: RunEnd = try {
                RunEnd(true, interp.run(session.flow, session.graph), steps = interp.stepLog.toList())
            } catch (e: FlowStop) {
                RunEnd(e.success, e.message ?: "Stopped", e.kind, e.nodeId, steps = interp.stepLog.toList())
            } catch (e: CancellationException) {
                RunEnd(false, "Cancelled", cancelled = true, steps = interp.stepLog.toList())
            } catch (e: Exception) {
                RunEnd(false, "Error: ${e.message}", FailureKind.UNEXPECTED, steps = interp.stepLog.toList())
            }
            withContext(NonCancellable) { interp.clearVars(); session.finish(end); onDone(end) }
        }
        session.onAbortRequest = { job.cancel() }
        return job
    }
}

/** The one debug session the app has at a time. The screen watches [session]; starting a second one while the first is not over is refused. */
object DebugHub {
    private val _session = MutableStateFlow<DebugSession?>(null)
    val session: StateFlow<DebugSession?> get() = _session

    val isActive: Boolean get() = _session.value?.state?.value?.phase.let { it != null && it != Phase.ENDED }

    /** False when another session is still going. */
    @Synchronized fun begin(s: DebugSession): Boolean {
        if (isActive) return false
        _session.value = s
        return true
    }

    /** Closes the session screen once it has ended (or after it was stopped). */
    @Synchronized fun clear() { if (!isActive) _session.value = null }
}

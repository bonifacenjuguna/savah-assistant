package savah.assistant.debug

import savah.assistant.core.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Builds small flows for the debugger tests. Ids are readable so assertions are too. */
internal class FlowBuilder(private val pkg: String = "com.example.app") {
    private val nodes = ArrayList<FlowNode>()
    private val edges = ArrayList<FlowEdge>()
    init { nodes += FlowNode("t", NodeKind.TRIGGER, 0f, 0f) }

    fun action(id: String, a: ActionType, target: String = "", onFail: FailureMode = FailureMode.STOP, wait: Long = 5000, after: String? = null, port: Int = 0): FlowBuilder {
        nodes += FlowNode(id, NodeKind.ACTION, 0f, 0f, step = Step(a, target, onFail = onFail, waitTimeoutMs = wait)); link(after, port, id); return this
    }
    fun cond(id: String, t: ConditionType, v: String, after: String? = null, port: Int = 0): FlowBuilder {
        nodes += FlowNode(id, NodeKind.CONDITION, 0f, 0f, condition = Condition(t, v)); link(after, port, id); return this
    }
    private var last: String = "t"
    private var lastPort = 0
    private fun link(after: String?, port: Int, id: String) {
        val from = after ?: last; val p = if (after == null) lastPort else port
        edges += FlowEdge(from, p, id); last = id; lastPort = 0
    }
    fun edge(from: String, port: Int, to: String): FlowBuilder { edges += FlowEdge(from, port, to); return this }

    fun graph() = FlowGraph(nodes = nodes.toList(), edges = edges.toList())
    fun workflow(timeoutMs: Long = 60_000, id: String = "f1") = Workflow(id, "Test flow", targetPackage = pkg, graph = graph(), schema = 2, timeoutMs = timeoutMs)
}

internal fun <T> blocking(timeoutMs: Long = 10_000, block: suspend CoroutineScope.() -> T): T = runBlocking { withTimeout(timeoutMs) { block() } }

internal suspend fun DebugSession.awaitPaused(): PauseInfo = state.first { it.phase == Phase.PAUSED }.pause!!
internal suspend fun DebugSession.awaitEnded(): DebugState = state.first { it.phase == Phase.ENDED }

internal fun CoroutineScope.startSim(
    w: Workflow, scenario: Scenario = Scenario.HAPPY, bps: BreakpointSet = BreakpointSet(), config: DebugConfig = DebugConfig(),
    watches: List<String> = emptyList(), replay: ReplayContext? = null, mode: DebugMode = DebugMode.SIMULATE, device: DeviceIO? = null
): Pair<DebugSession, Job> {
    val t = VirtualTiming()
    val s = DebugSession(w, w.graph!!, mode, t, config, bps, watches, replay, scenario)
    return s to DebugRunner.start(this, s, device ?: SimulatedDevice(scenario, t, w.targetPackage))
}

/** A device whose answers a test sets directly, to stand in for the real phone. */
internal class FakeDevice : DeviceIO {
    var isConnected = true
    var front = "com.example.app"
    var present = mutableSetOf<String>()
    var texts = mutableMapOf<String, ElementRead>()
    val clicks = ArrayList<String>()
    override val performsActions = true
    override fun connected() = isConnected
    override fun activePackage() = front
    override fun click(target: String) = (target in present).also { if (it) clicks += target }
    override fun scroll(target: String, forward: Boolean) = true
    override fun launch(pkg: String) = true
    override fun canLaunch(pkg: String) = true
    override fun screenshot() {}
    override suspend fun message(text: String) {}
    override fun back() = true
    override fun home() = true
    override fun readElement(selector: String) = texts[selector] ?: ElementRead.Missing
    override suspend fun readScreenText(): String? = null
    override fun elementExists(label: String) = label in present
    override fun elementText(label: String) = (texts[label] as? ElementRead.Text)?.value
    override fun visibleLabels(limit: Int) = present.toList().take(limit)
}

/** For @Test methods, which must return void whatever the last line of the body evaluates to. */
internal fun blockingTest(timeoutMs: Long = 10_000, block: suspend CoroutineScope.() -> Any?) { blocking(timeoutMs) { block(); Unit } }

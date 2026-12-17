package savah.assistant.aai

import savah.assistant.core.ActionType
import savah.assistant.core.Condition
import savah.assistant.core.ConditionType
import savah.assistant.core.FlowEdge
import savah.assistant.core.FlowGraph
import savah.assistant.core.FlowNode
import savah.assistant.core.NodeKind
import savah.assistant.core.Step
import savah.assistant.core.TriggerType
import savah.assistant.core.Workflow
import savah.assistant.notifrules.NotifRule
import savah.assistant.schedule.Schedule
import savah.assistant.schedule.utc
import java.time.ZoneId

/** Monday 30 November 2026, 00:00 UTC. Every test clock starts here so schedule maths is the same everywhere. */
val T0 = utc(2026, 11, 30, 0, 0)

fun step(a: ActionType, target: String = "", timeout: Long = 5000, guard: Condition? = null) = Step(a, target, guard, waitTimeoutMs = timeout)

/** A flow written as a plain list of steps (the older format), which AAI converts to a graph. */
fun flow(
    id: String, name: String = "Flow $id", pkg: String = "com.shop", trigger: TriggerType = TriggerType.MANUAL, value: String = "",
    enabled: Boolean = true, maxRuns: Int = 1, timeout: Long = 60_000, vararg steps: Step
) = Workflow(id = id, name = name, targetPackage = pkg, trigger = trigger, triggerValue = value, steps = steps.toList(), maxRuns = maxRuns, timeoutMs = timeout, enabled = enabled)

/** A flow drawn node by node, for branches. */
class FlowBuilder {
    val nodes = ArrayList<FlowNode>()
    val edges = ArrayList<FlowEdge>()
    private var n = 0
    fun trigger(t: TriggerType = TriggerType.MANUAL, v: String = ""): String = "n${n++}".also { nodes += FlowNode(it, NodeKind.TRIGGER, 0f, 0f, t, v) }
    fun act(a: ActionType, target: String = "", timeout: Long = 5000): String = "n${n++}".also { nodes += FlowNode(it, NodeKind.ACTION, 0f, 0f, step = step(a, target, timeout)) }
    fun cond(t: ConditionType, v: String = ""): String = "n${n++}".also { nodes += FlowNode(it, NodeKind.CONDITION, 0f, 0f, condition = Condition(t, v)) }
    fun link(from: String, to: String, port: Int = 0) { edges += FlowEdge(from, port, to) }
    fun graph() = FlowGraph(FlowGraph.CURRENT, nodes.toList(), edges.toList())
}

fun graphFlow(
    id: String, name: String = "Flow $id", pkg: String = "com.shop", trigger: TriggerType = TriggerType.MANUAL, value: String = "",
    enabled: Boolean = true, build: FlowBuilder.(String) -> Unit
): Workflow {
    val b = FlowBuilder()
    val t = b.trigger(trigger, value)
    b.build(t)
    return Workflow(id = id, name = name, targetPackage = pkg, trigger = trigger, triggerValue = value, enabled = enabled, graph = b.graph())
}

fun snap(
    flows: List<Workflow>, schedules: List<Schedule> = emptyList(), rules: List<NotifRule> = emptyList(),
    apps: Set<String>? = null, now: Long = T0, zone: String = "UTC", configure: (AaiSnapshot) -> AaiSnapshot = { it }
): AaiSnapshot {
    val pkgs = apps ?: (flows.map { it.targetPackage } + flows.flatMap { f -> f.steps.filter { it.action == ActionType.LAUNCH_APP }.map { it.target } } + rules.flatMap { it.apps }).filter { it.isNotBlank() }.toSet()
    return configure(AaiSnapshot(workflows = flows, schedules = schedules, rules = rules, supportedApps = pkgs, nowMs = now, zone = ZoneId.of(zone)))
}

fun analyze(s: AaiSnapshot) = AaiEngine.analyze(s)

fun AaiReport.code(code: String) = findings.filter { it.code == code }
fun AaiReport.has(code: String) = findings.any { it.code == code }
fun AaiReport.titles() = findings.map { it.code }

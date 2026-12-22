package savah.assistant.vars

import savah.assistant.logic.BlockKind
import savah.assistant.logic.Expr
import savah.assistant.logic.Logic
import savah.assistant.logic.LogicBlock
import savah.assistant.core.*

/** How a flow uses one variable name. */
data class VarUse(val reads: Boolean, val writes: Boolean) {
    operator fun plus(o: VarUse) = VarUse(reads || o.reads, writes || o.writes)
}

/** A step that gives a variable a value written in the flow itself (no {placeholders}), for checking it against the variable's type. */
data class VarLiteralWrite(val name: String, val value: String)

/**
 * Finds where flows use variables and rewrites those places when a variable is renamed. A flow uses a variable when a step sets or reads
 * it, when a condition compares it, or when a {name} appears in a step's text. Pure Kotlin, unit-tested.
 */
object VarUsage {
    private fun placeholdersOf(text: String): Set<String> = FlowVars.names(text)

    private val ConditionType.isVar get() = name.startsWith("VAR_")

    private fun addAll(m: MutableMap<String, VarUse>, names: Collection<String>, u: VarUse) { names.forEach { m[it] = (m[it] ?: VarUse(false, false)) + u } }

    private fun stepUse(s: Step, m: MutableMap<String, VarUse>, blocks: List<LogicBlock>) {
        s.guard?.let { condUse(it, m, blocks) }
        when (s.action) {
            ActionType.SET_VAR, ActionType.READ_TEXT -> {
                val sp = FlowVars.split(s.target)
                if (sp != null) {
                    addAll(m, listOf(sp.first), VarUse(false, true))
                    val formula = s.action == ActionType.SET_VAR && sp.second.trimStart().startsWith("=")
                    addAll(m, if (formula) Logic.varsInExpr(sp.second.trimStart().substring(1), blocks) else placeholdersOf(sp.second), VarUse(true, false))
                }
            }
            ActionType.RUN_TOOL -> {
                savah.assistant.tools.ToolStep.variable(s.target)?.let { addAll(m, listOf(it), VarUse(false, true)) }
                addAll(m, placeholdersOf(savah.assistant.tools.ToolStep.json(s.target)), VarUse(true, false))
            }
            ActionType.READ_OCR -> {
                val n = s.target.substringBefore('=').trim()
                if (FlowVars.isValidName(n)) addAll(m, listOf(n), VarUse(false, true))
            }
            else -> addAll(m, placeholdersOf(s.target), VarUse(true, false))
        }
    }

    private fun condUse(c: Condition, m: MutableMap<String, VarUse>, blocks: List<LogicBlock>) {
        if (c.type == ConditionType.EXPR || c.type == ConditionType.LOGIC) addAll(m, Logic.varsIn(c, blocks), VarUse(true, false))
        else if (c.type.isVar) {
            val sp = FlowVars.split(c.value)
            if (sp != null) { addAll(m, listOf(sp.first), VarUse(true, false)); addAll(m, placeholdersOf(sp.second), VarUse(true, false)) }
        } else addAll(m, placeholdersOf(c.value), VarUse(true, false))
    }

    /** Every variable name a flow touches, and how. Built-in names are included; the caller decides what to do with them. */
    fun uses(w: Workflow): Map<String, VarUse> {
        val m = LinkedHashMap<String, VarUse>()
        val g = w.graph
        if (g != null) g.nodes.forEach { n -> n.step?.let { stepUse(it, m, w.logic) }; n.condition?.let { condUse(it, m, w.logic) } }
        else { w.steps.forEach { stepUse(it, m, w.logic) }; w.branches.forEach { b -> condUse(b.condition, m, w.logic); b.steps.forEach { stepUse(it, m, w.logic) } } }
        // a script names its variables in plain text, so they are found by reading it (renaming a variable does not rewrite scripts)
        w.script?.let { sc ->
            val f = savah.assistant.script.ScriptScan.analyze(sc.source)
            addAll(m, f.varsRead, VarUse(true, false))
            addAll(m, f.varsWritten, VarUse(false, true))
        }
        for (b in w.logic) {
            val reads = if (b.kind == BlockKind.EXPRESSION) Logic.varsInExpr(b.body, w.logic) - b.params.toSet()
            else Logic.varsIn(Condition(ConditionType.LOGIC, b.body), w.logic)
            addAll(m, reads, VarUse(true, false))
        }
        return m
    }

    /** Steps that set a variable to a plain typed-in value, so the value can be checked against the variable's type. */
    fun literalWrites(w: Workflow): List<VarLiteralWrite> {
        val steps = w.allSteps()
        return steps.filter { it.action == ActionType.SET_VAR }.mapNotNull { s ->
            val sp = FlowVars.split(s.target) ?: return@mapNotNull null
            if (sp.second.contains('{') || sp.second.trimStart().startsWith("=")) null else VarLiteralWrite(sp.first, sp.second)
        }
    }

    /** Steps that read screen text into a variable. */
    fun screenWrites(w: Workflow): Set<String> = w.allSteps().mapNotNull { s ->
        when (s.action) {
            ActionType.READ_TEXT -> FlowVars.split(s.target)?.first
            ActionType.READ_OCR -> s.target.substringBefore('=').trim().takeIf { FlowVars.isValidName(it) }
            ActionType.RUN_TOOL -> savah.assistant.tools.ToolStep.variable(s.target)
            else -> null
        }
    }.toSet()

    /** Names used inside messages that are shown on screen (Show message steps). */
    fun shownInMessages(w: Workflow): Set<String> = w.allSteps().filter { it.action == ActionType.NOTIFY }.flatMap { placeholdersOf(it.target) }.toSet()

    // ------------------------------------------------------------------ rename

    private fun renameIn(text: String, from: String, to: String) = FlowVars.rename(text, from, to)

    private fun renameStep(s: Step, from: String, to: String): Step {
        val guard = s.guard?.let { renameCond(it, from, to) }
        val target = when (s.action) {
            ActionType.SET_VAR, ActionType.READ_TEXT -> {
                val sp = FlowVars.split(s.target)
                if (sp == null) s.target else (if (sp.first == from) to else sp.first) + "=" + (
                    if (s.action == ActionType.SET_VAR && sp.second.trimStart().startsWith("=")) "=" + Expr.rename(sp.second.trimStart().substring(1), from, to)
                    else renameIn(sp.second, from, to))
            }
            ActionType.READ_OCR -> {
                val n = s.target.substringBefore('=')
                if (n.trim() == from) to + s.target.substring(n.length) else s.target
            }
            ActionType.RUN_TOOL -> {
                val name = savah.assistant.tools.ToolStep.variable(s.target)
                val body = renameIn(savah.assistant.tools.ToolStep.json(s.target), from, to)
                if (name == null) body else (if (name == from) to else name) + "=" + body
            }
            else -> renameIn(s.target, from, to)
        }
        return s.copy(target = target, guard = guard)
    }

    private fun renameCond(c: Condition, from: String, to: String): Condition = Logic.renameVar(c, from, to)

    /** The flow with every use of [from] changed to [to]. */
    fun rename(w: Workflow, from: String, to: String): Workflow {
        if (from == to) return w
        val g = w.graph
        return w.copy(
            steps = w.steps.map { renameStep(it, from, to) },
            branches = w.branches.map { b -> Branch(renameCond(b.condition, from, to), b.steps.map { renameStep(it, from, to) }) },
            graph = g?.copy(nodes = g.nodes.map { n -> n.copy(step = n.step?.let { renameStep(it, from, to) }, condition = n.condition?.let { renameCond(it, from, to) }) }),
            vars = w.vars.map { if (it.name == from) it.copy(name = to) else it },
            logic = w.logic.map { Logic.renameInBlock(it, from, to) }
        )
    }

    /** Flows that use [name] (not counting flows that have a local of the same name, which hides a global). */
    fun flowsUsingGlobal(name: String, flows: List<Workflow>): List<Workflow> =
        flows.filter { f -> f.vars.none { it.name == name } && uses(f).containsKey(name) }

    fun flowsUsingLocal(name: String, flow: Workflow): Boolean = uses(flow).containsKey(name)
}

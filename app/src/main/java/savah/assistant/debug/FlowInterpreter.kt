package savah.assistant.debug

import savah.assistant.core.*
import savah.assistant.logic.ExprEnv
import savah.assistant.logic.Logic
import savah.assistant.logic.LogicBlock
import savah.assistant.logic.ScreenProbe
import savah.assistant.logic.isLogic
import savah.assistant.vars.VarRules
import savah.assistant.vars.VarSpace
import savah.assistant.vars.VarWrite
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Raised to end a run on purpose: a Stop step ([success] true), a failed step, a safety limit, a timeout, or the debugger's stop. */
class FlowStop(message: String, val success: Boolean, val kind: FailureKind? = null, val nodeId: String? = null) : Exception(message)

/** Tells the screen which node is running and how finished nodes went (1 done, 2 failed, 3 skipped). */
interface RunObserver {
    fun active(nodeId: String?)
    fun state(nodeId: String, state: Int)

    object None : RunObserver {
        override fun active(nodeId: String?) {}
        override fun state(nodeId: String, state: Int) {}
    }
}

/** What the debugger may look at, and change, while a run is stopped. Only the run's own thread calls these. */
interface RunView {
    val hop: Int
    fun variables(): List<VarInfo>
    fun varView(): VarView
    /** Sets a variable by hand (marked as edited). False when the name is invalid or the 32-variable limit is reached. */
    fun setVariable(name: String, value: String): Boolean
    fun elapsedMs(): Long
    fun expand(text: String): String
    fun targetPackage(): String
    fun deviceConnected(): Boolean
    fun deviceActivePackage(): String
    /** What the node would find or do right now, without doing it. Null when that cannot be known safely. */
    fun preview(node: FlowNode): String?
    /** Records that the debugger changed the run (skipped a step, edited a variable), so a later failure can mention it. */
    fun noteIntervention(text: String)
}

/** The debugger's side of the interpreter. A normal run uses [NoDebug], which does nothing and costs nothing. */
interface DebugHooks {
    val active: Boolean
    suspend fun beforeNode(v: NodeVisit, run: RunView): NodeDirective
    fun afterNode(v: NodeVisit, o: NodeOutcome, run: RunView)
    suspend fun onFailure(v: NodeVisit, f: FailureContext, run: RunView): FailureDirective
    fun onVarChanged(name: String, change: VarChange, origin: VarOrigin)
}

object NoDebug : DebugHooks {
    override val active = false
    override suspend fun beforeNode(v: NodeVisit, run: RunView) = NodeDirective.Run
    override fun afterNode(v: NodeVisit, o: NodeOutcome, run: RunView) {}
    override suspend fun onFailure(v: NodeVisit, f: FailureContext, run: RunView) = FailureDirective.FAIL
    override fun onVarChanged(name: String, change: VarChange, origin: VarOrigin) {}
}

/**
 * Runs a flow. This is the one place where steps and conditions are carried out: the Automation Engine uses it with the real phone,
 * and the debugger uses it with a simulated or observe-only phone. Behaviour for a normal run is exactly what the engine did before
 * v0.0.4 (same waits, same stop rules, same step log); the debugger only adds the optional [hooks] and an optional [deadline].
 *
 * One interpreter runs one flow once. Variables live in it and vanish with it.
 */
class FlowInterpreter(
    private val device: DeviceIO,
    private val timing: Timing,
    private val observer: RunObserver = RunObserver.None,
    private val hooks: DebugHooks = NoDebug,
    private val deadline: Deadline? = null,
    private val clock: () -> java.util.Date = { java.util.Date() },
    private val fixedTime: String? = null,
    private val fixedDate: String? = null,
    /** The saved (global and local) variables this run can see. Null means the flow only has its own temporary variables, as before. */
    private val space: VarSpace? = null,
    /** Told the temporary and saved variables whenever one changes, so a screen can show a run live. Values are handed over as they are; the screen masks them. */
    private val live: ((List<VarInfo>) -> Unit)? = null
) : RunView {

    companion object {
        const val OK = 1
        const val FAILED = 2
        const val SKIPPED = 3
        const val MAX_HOPS = 500
        const val MAX_LOG = 60
        /** Pauses the engine always made: after a step, and after a condition. Kept identical. */
        const val STEP_PAUSE_MS = 250L
        const val CONDITION_PAUSE_MS = 150L
        const val POLL_MS = 300L
    }

    private class VarMeta(var origin: VarOrigin, var tainted: Boolean, var hop: Int)

    private val vars = HashMap<String, String>()
    private val meta = HashMap<String, VarMeta>()
    private val log = ArrayList<StepResult>()
    private val interventions = ArrayList<String>()
    private var flow: Workflow? = null
    private var lastRead: ElementRead? = null
    private val startedAt = timing.now()
    /** Why the last variable write was refused. Never holds a value. */
    private var varError: String? = null

    override var hop: Int = 0
        private set

    /** One line per step, as the run history keeps them. Readable after a cancel or a timeout too. */
    val stepLog: List<StepResult> get() = log

    fun clearVars() { vars.clear(); meta.clear(); live?.invoke(emptyList()) }

    // ---------------------------------------------------------------- RunView

    private fun systemVars(w: Workflow): Map<String, String> {
        val now = clock()
        return mapOf(
            "time" to (fixedTime ?: java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(now)),
            "date" to (fixedDate ?: java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(now)),
            "app" to w.targetPackage,
            "flow" to w.name,
            "weekday" to java.text.SimpleDateFormat("EEE", java.util.Locale.US).format(now)
        )
    }

    /** Always-available variables, then the flow's own (which win if they share a name). */
    private fun allVars(w: Workflow): Map<String, String> = systemVars(w) + (space?.snapshot() ?: emptyMap()) + vars

    /** True when the value came from the screen, or was worked out from something that did. */
    private fun screenDerived(name: String): Boolean = meta[name]?.tainted == true || space?.isScreen(name) == true

    /** Like [x], but a hidden variable shows as dots. For text that is shown on screen. */
    private fun xShown(w: Workflow, text: String): String {
        val hidden = space?.maskedNames().orEmpty()
        if (hidden.isEmpty()) return x(w, text)
        return FlowVars.expand(text, allVars(w) + hidden.associateWith { VarInfo.MASK })
    }

    private fun x(w: Workflow, text: String) = FlowVars.expand(text, allVars(w))

    override fun expand(text: String): String = flow?.let { x(it, text) } ?: text
    override fun targetPackage(): String = flow?.targetPackage.orEmpty()
    override fun deviceConnected(): Boolean = device.connected()
    override fun deviceActivePackage(): String = device.activePackage()
    override fun elapsedMs(): Long = deadline?.elapsed() ?: (timing.now() - startedAt)
    override fun noteIntervention(text: String) { if (interventions.size < 20) interventions += text }

    override fun variables(): List<VarInfo> {
        val w = flow
        val sys = if (w == null) emptyList() else systemVars(w).map { (k, v) -> VarInfo(k, v, VarOrigin.SYSTEM, false, false, 0) }
        val saved = space?.entries().orEmpty().sortedBy { it.name }.map { e ->
            val m = meta[e.name]
            VarInfo(
                e.name, e.state.value, m?.origin ?: VarOrigin.STORED, (m?.tainted ?: e.state.screen) || e.decl.masked, false, m?.hop ?: 0,
                scope = e.scope, type = e.decl.type, readOnly = e.decl.readOnly, masked = e.decl.masked
            )
        }
        return sys + saved + vars.entries.sortedBy { it.key }.map { (k, v) ->
            val m = meta[k]
            VarInfo(k, v, m?.origin ?: VarOrigin.LITERAL, m?.tainted ?: false, false, m?.hop ?: 0)
        }
    }

    override fun varView(): VarView {
        val tainted = meta.filter { it.value.tainted }.keys + (space?.maskedNames() ?: emptySet())
        val w = flow ?: return VarView(vars.toMap() + (space?.snapshot() ?: emptyMap()), tainted)
        return VarView(allVars(w), tainted)
    }

    override fun setVariable(name: String, value: String): Boolean =
        put(name, value, VarOrigin.EDITED, tainted = false)

    private fun put(name: String, value: String, origin: VarOrigin, tainted: Boolean): Boolean {
        val sp = space
        if (sp != null && sp.has(name)) {
            val old = sp.read(name)
            val by = if (origin == VarOrigin.EDITED) "Debugger" else flow?.name.orEmpty()
            val r = if (origin == VarOrigin.EDITED) sp.set(name, value, by) else sp.write(name, value, tainted, by)
            return when (r) {
                is VarWrite.Stored -> {
                    meta[name] = VarMeta(origin, tainted, hop)
                    if (hooks.active) hooks.onVarChanged(name, VarChange(hop, old, r.value, tainted || sp.isMasked(name)), origin)
                    live?.invoke(variables())
                    true
                }
                is VarWrite.Rejected -> { varError = r.message; false }
                VarWrite.NotDeclared -> false
            }
        }
        val old = vars[name]
        if (!FlowVars.put(vars, name, value)) return false
        meta[name] = VarMeta(origin, tainted, hop)
        if (hooks.active) hooks.onVarChanged(name, VarChange(hop, old, vars[name], tainted), origin)
        live?.invoke(variables())
        return true
    }

    override fun preview(node: FlowNode): String? = runCatching {
        val w = flow ?: return@runCatching null
        when (node.kind) {
            NodeKind.CONDITION -> node.condition?.let { c ->
                val pureVars = !Logic.needsScreen(c, w.logic)
                if (!pureVars && device.simulated) null
                else if (evaluate(c, w)) "Would go Yes" else "Would go No"
            }
            NodeKind.ACTION -> node.step?.let { s ->
                if (device.simulated) return@let null
                when (s.action) {
                    ActionType.CLICK -> if (!device.connected()) "Accessibility is not connected"
                        else if (device.elementExists(x(w, s.target))) "The element is on screen now" else "The element is not on screen now"
                    ActionType.READ_TEXT -> {
                        val sel = FlowVars.split(s.target)?.second.orEmpty()
                        when (device.readElement(x(w, sel))) {
                            is ElementRead.Text -> "The element is on screen and has text"
                            ElementRead.Secret -> "That is a password field and will not be read"
                            ElementRead.Empty -> "The element is on screen but has no text"
                            ElementRead.Missing -> "The element is not on screen now"
                        }
                    }
                    ActionType.LAUNCH_APP -> if (device.canLaunch(s.target.ifBlank { w.targetPackage })) "The app can be opened" else "The app cannot be opened"
                    else -> null
                }
            }
            NodeKind.TRIGGER -> null
        }
    }.getOrNull()

    // ---------------------------------------------------------------- running

    /** The line shown for a step in the run log. Never contains variable values or text read from the screen. */
    private fun label(s: Step): String = StepLabel.of(s)

    private fun addLog(r: StepResult) { if (log.size < MAX_LOG) log += r }

    private fun checkDeadline() {
        if (deadline != null && deadline.exceeded()) throw FlowStop("Timed out after ${deadline.limitMs / 1000}s", false, FailureKind.TIMEOUT)
    }

    /** Sleeps in slices when a debug deadline is set, so the time budget is honoured during long waits. */
    private suspend fun nap(ms: Long) {
        var left = ms
        while (left > 0) {
            val c = if (deadline != null) minOf(left, 250L) else left
            timing.sleep(c)
            left -= c
            checkDeadline()
        }
    }

    private suspend fun waitFor(timeoutMs: Long, check: () -> Boolean): Boolean {
        val end = timing.now() + timeoutMs
        while (timing.now() <= end) {
            if (check()) return true
            nap(POLL_MS)
        }
        return false
    }

    private class StepRun(val ok: Boolean, val ms: Long)

    private suspend fun tracked(w: Workflow, s: Step, node: FlowNode?, v: NodeVisit?, dir: NodeDirective): StepRun {
        val t0 = timing.now()
        fun ms() = timing.now() - t0
        try {
            val ok = runStep(w, s, node, v, dir)
            addLog(StepResult(label(s), if (ok) OK else SKIPPED, ms()))
            return StepRun(ok, ms())
        } catch (e: FlowStop) {
            addLog(StepResult(label(s), if (e.success) OK else FAILED, ms()))
            throw e
        } catch (e: CancellationException) {
            addLog(StepResult(label(s), FAILED, ms()))
            throw e
        }
    }

    /** Walks a visual flow: trigger, then follow the edges. A condition continues through Yes (port 0) or No (port 1). */
    suspend fun run(w: Workflow, g: FlowGraph): String {
        flow = w
        space?.beginRun()
        val trig = g.trigger() ?: throw FlowStop("Flow has no trigger", false, FailureKind.CONFIG)
        observer.state(trig.id, OK)
        var cur = g.next(trig.id, 0)
        var steps = 0
        var visit = 0
        while (cur != null) {
            currentCoroutineContext().ensureActive()
            if (++hop > MAX_HOPS) throw FlowStop("Stopped: too many steps", false, FailureKind.LIMIT, cur.id)
            checkDeadline()
            val node = cur
            observer.active(node.id)
            val v = NodeVisit(node, visit++, hop)
            val dir = if (hooks.active) hooks.beforeNode(v, this) else NodeDirective.Run
            if (dir is NodeDirective.Abort) throw FlowStop(dir.reason, false, FailureKind.ABORTED, node.id)
            // the debugger may have taken time to answer; the run's own budget does not count it
            checkDeadline()
            when (node.kind) {
                NodeKind.CONDITION -> {
                    val c = node.condition ?: throw FlowStop("A condition is not configured", false, FailureKind.CONFIG, node.id)
                    val natural = evaluate(c, w)
                    val forced: Boolean? = when (dir) { is NodeDirective.ForceBranch -> dir.yes; is NodeDirective.Outcome -> dir.ok; else -> null }
                    val yes = forced ?: natural
                    addLog(StepResult(StepLabel.condition(c, yes), OK, 0L))
                    observer.state(node.id, OK)
                    if (hooks.active) hooks.afterNode(v, NodeOutcome(OK, yes, natural, forced != null && forced != natural), this)
                    nap(CONDITION_PAUSE_MS)
                    cur = g.next(node.id, if (yes) 0 else 1)
                }
                NodeKind.ACTION -> {
                    val st = node.step ?: throw FlowStop("An action is not configured", false, FailureKind.CONFIG, node.id)
                    if (dir is NodeDirective.Skip) {
                        addLog(StepResult(label(st), SKIPPED, 0L))
                        observer.state(node.id, SKIPPED)
                        interventions += "skipped \"${NodeNaming.title(node)}\""
                        if (hooks.active) hooks.afterNode(v, NodeOutcome(SKIPPED, forced = true, performed = false), this)
                        cur = g.next(node.id, 0)
                    } else {
                        try {
                            val r = tracked(w, st, node, v, dir)
                            observer.state(node.id, if (r.ok) OK else SKIPPED)
                            if (hooks.active) hooks.afterNode(v, NodeOutcome(if (r.ok) OK else SKIPPED, ms = r.ms, performed = device.performsActions), this)
                        } catch (e: FlowStop) {
                            observer.state(node.id, if (e.success) OK else FAILED)
                            if (hooks.active) hooks.afterNode(v, NodeOutcome(if (e.success) OK else FAILED, performed = device.performsActions), this)
                            throw if (e.nodeId == null) FlowStop(e.message ?: "", e.success, e.kind, node.id) else e
                        }
                        steps++
                        cur = g.next(node.id, 0)
                    }
                }
                NodeKind.TRIGGER -> cur = null
            }
        }
        observer.active(null)
        return "Completed $steps step(s)"
    }

    /** Runs a flow made before the visual builder existed (steps, then the first branch whose condition holds). No debugger stops here. */
    suspend fun runLegacy(w: Workflow): String {
        flow = w
        space?.beginRun()
        var n = 0
        for (s in w.steps) { tracked(w, s, null, null, NodeDirective.Run); n++ }
        if (w.branches.isNotEmpty()) {
            val branch = w.branches.firstOrNull { evaluate(it.condition, w) }
            if (branch != null) {
                for (s in branch.steps) { tracked(w, s, null, null, NodeDirective.Run); n++ }
            } else if (w.fallbackStop) {
                throw FlowStop("No branch matched; stopped (safe default)", false)
            }
        }
        return "Completed $n step(s)"
    }

    /** Runs one step on its own (the "Test this step" button). */
    suspend fun runSingle(w: Workflow, s: Step): Boolean { flow = w; return tracked(w, s, null, null, NodeDirective.Run).ok }

    private suspend fun runStep(w: Workflow, s: Step, node: FlowNode?, v: NodeVisit?, dir: NodeDirective): Boolean {
        currentCoroutineContext().ensureActive()
        if (s.guard != null && !evaluate(s.guard, w)) {
            if (s.onFail == FailureMode.STOP) throw FlowStop("Guard failed for '${s.action.label}'", false, FailureKind.GUARD)
            return false
        }
        var attempts = 0
        while (true) {
            attempts++
            varError = null
            val success = perform(w, s, dir)
            if (success || s.onFail != FailureMode.STOP) {
                if (s.action != ActionType.WAIT) nap(STEP_PAUSE_MS)
                return success
            }
            // the step failed and the flow would stop here
            val text = "Step failed: ${s.action.label} ${s.target}".trim() + (varError?.let { " ($it)" } ?: "")
            if (!hooks.active || node == null || v == null) throw FlowStop(text, false, failureKindOf(w, s))
            val ctx = failureContext(w, node, s, attempts)
            when (hooks.onFailure(v, ctx, this)) {
                FailureDirective.RETRY -> continue
                FailureDirective.CONTINUE -> { if (s.action != ActionType.WAIT) nap(STEP_PAUSE_MS); return false }
                FailureDirective.FAIL -> throw FlowStop(text, false, FailureInspector.inspect(ctx).kind, node.id)
            }
        }
    }

    private fun failureKindOf(w: Workflow, s: Step): FailureKind = FailureInspector.inspect(failureContext(w, null, s, 1, withLabels = false)).kind

    private fun failureContext(w: Workflow, node: FlowNode?, s: Step, attempts: Int, withLabels: Boolean = true): FailureContext {
        val name = when (s.action) {
            ActionType.SET_VAR, ActionType.READ_TEXT, ActionType.READ_OCR -> s.target.substringBefore('=').trim()
            ActionType.RUN_TOOL -> savah.assistant.tools.ToolStep.variable(s.target).orEmpty()
            else -> ""
        }
        return FailureContext(
            node = node, step = s, deviceConnected = device.connected(), activePackage = device.activePackage(), expectedPackage = w.targetPackage,
            labels = if (withLabels && hooks.active) runCatching { device.visibleLabels(40) }.getOrDefault(emptyList()) else emptyList(),
            vars = varView(), attempts = attempts, interventions = interventions.toList(), read = lastRead,
            varCapReached = name.isNotEmpty() && name !in vars && space?.has(name) != true && vars.size >= FlowVars.MAX_VARS,
            simulated = device.simulated, expandedTarget = x(w, s.target), varProblem = varError
        )
    }

    /** Carries out one attempt of a step. Throws [FlowStop] to end the run; otherwise says whether the step worked. */
    private suspend fun perform(w: Workflow, s: Step, dir: NodeDirective): Boolean {
        val forced: Boolean? = (dir as? NodeDirective.Outcome)?.ok
        return when (s.action) {
            ActionType.CLICK -> { val t = x(w, s.target); forced ?: waitFor(s.waitTimeoutMs) { device.click(t) } }
            ActionType.SCROLL_FORWARD -> forced ?: device.scroll(x(w, s.target), true)
            ActionType.SCROLL_BACKWARD -> forced ?: device.scroll(x(w, s.target), false)
            ActionType.WAIT -> { nap(s.target.toLongOrNull()?.coerceIn(0, 60_000) ?: 1000); true }
            ActionType.LAUNCH_APP -> forced ?: device.launch(s.target.ifBlank { w.targetPackage })
            ActionType.SCREENSHOT -> { if (forced == null) device.screenshot(); forced ?: true }
            ActionType.NOTIFY -> { if (forced == null) device.message(xShown(w, s.target).ifBlank { "Savah: ${w.name}" }); true }
            ActionType.BACK -> forced ?: device.back()
            ActionType.HOME -> forced ?: device.home()
            ActionType.STOP -> throw FlowStop("Stopped by flow step", true)
            ActionType.SET_VAR -> {
                val (name, raw) = FlowVars.split(s.target) ?: throw FlowStop("Set variable needs a name and a value, like count=0", false, FailureKind.CONFIG)
                if (raw.trimStart().startsWith("=")) {
                    // a formula: =({a} + {b}) * 2, =upper({name}), =if({n} > 3, "big", "small"), =@total
                    val src = raw.trimStart().substring(1)
                    val (text, note) = Logic.value(src, LogicEnv(w))
                    if (text == null) { varError = note; false }
                    else {
                        val used = Logic.varsInExpr(src, w.logic)
                        val fromScreen = Logic.readsScreenText(src, w.logic) || used.any { screenDerived(it) || space?.isMasked(it) == true }
                        put(name, text, VarOrigin.COMPUTED, fromScreen)
                    }
                } else {
                    val refs = placeholdersIn(raw)
                    put(name, FlowVars.resolve(raw, allVars(w)), if (refs.isEmpty()) VarOrigin.LITERAL else VarOrigin.COMPUTED, refs.any { screenDerived(it) })
                }
            }
            ActionType.READ_TEXT -> {
                val (name, selector) = FlowVars.split(s.target) ?: throw FlowStop("Read text needs a name and an element, like price=Total", false, FailureKind.CONFIG)
                val r = if (forced == false) ElementRead.Missing else device.readElement(x(w, selector))
                lastRead = r
                // never read what is typed into a password field
                val text = (r as? ElementRead.Text)?.value ?: if (forced == true) "⟨not kept⟩" else null
                text != null && put(name, text, VarOrigin.SCREEN, tainted = true)
            }
            ActionType.RUN_TOOL -> {
                val name = savah.assistant.tools.ToolStep.variable(s.target)
                val (call, error) = savah.assistant.tools.ToolCallParser.parse(savah.assistant.tools.ToolStep.json(s.target))
                if (call == null) throw FlowStop("Run tool: $error", false, FailureKind.CONFIG)
                // placeholders are filled in value by value, so a quote inside a variable cannot break the call
                val filled = call.copy(args = call.args.mapValues { (_, v) -> if (v is String) savah.assistant.tools.ToolStep.value(v, x(w, v)) else v })
                val (ok, answer) = if (forced != null) forced to "" else device.runTool(filled)
                // the answer can hold words from the screen or notes, so it is treated as private
                ok && (name == null || put(name, answer, VarOrigin.SCREEN, tainted = true))
            }
            ActionType.READ_OCR -> {
                val name = s.target.substringBefore('=').trim()
                if (!FlowVars.isValidName(name)) throw FlowStop("Read screen text needs a variable name", false, FailureKind.CONFIG)
                val text = if (forced == false) null else if (forced == true) "⟨not kept⟩" else if (!device.connected()) null else device.readScreenText()
                text != null && put(name, text, VarOrigin.SCREEN, tainted = true)
            }
        }
    }

    private fun typedTest(op: FlowVars.Op, spec: String, w: Workflow): Boolean =
        VarRules.test(op, spec, allVars(w)) { n -> space?.typeOf(n) }

    /** What expressions, groups and blocks see while this flow runs: its variables, its blocks and (when connected) the screen. */
    private inner class LogicEnv(private val w: Workflow) : ExprEnv {
        private val view = allVars(w)
        private val probe = object : ScreenProbe {
            override fun exists(label: String) = device.elementExists(label)
            override fun text(label: String) = device.elementText(label)
            override fun activePackage() = device.activePackage()
        }
        override fun variable(name: String): String? = view[name]
        override fun typeOf(name: String) = space?.typeOf(name)
        override fun screen(): ScreenProbe? = if (device.connected()) probe else null
        override fun block(name: String): LogicBlock? = w.logic.firstOrNull { it.name == name }
        override fun leaf(c: Condition): Boolean {
            val op = FlowVars.opOf(c.type)
            if (op != null) return typedTest(op, c.value, w)
            val v = FlowVars.expand(c.value, view)
            return when (c.type) {
                ConditionType.ELEMENT_EXISTS -> device.elementExists(v)
                ConditionType.ELEMENT_MISSING -> !device.elementExists(v)
                ConditionType.TEXT_EQUALS -> device.elementText(v) == v
                ConditionType.TEXT_CONTAINS -> device.elementText(v)?.contains(v, true) == true
                ConditionType.APP_ACTIVE -> device.activePackage() == (c.value.ifBlank { w.targetPackage })
                else -> false
            }
        }
    }

    private fun evaluate(c: Condition, w: Workflow): Boolean {
        // conditions on variables look at nothing on the screen, so they work without the accessibility service
        val varOp = FlowVars.opOf(c.type)
        if (varOp != null) return typedTest(varOp, c.value, w)
        if (c.type.isLogic) {
            // expressions and groups: a problem or an unavailable screen counts as No, and the log says which (never the values)
            val r = Logic.evaluate(c, LogicEnv(w))
            r.note?.let { addLog(StepResult("Check problem: $it", SKIPPED, 0L)) }
            return r.value
        }
        if (!device.connected()) return false
        val v = x(w, c.value)
        return when (c.type) {
            ConditionType.ELEMENT_EXISTS -> device.elementExists(v)
            ConditionType.ELEMENT_MISSING -> !device.elementExists(v)
            ConditionType.TEXT_EQUALS -> device.elementText(v) == v
            ConditionType.TEXT_CONTAINS -> device.elementText(v)?.contains(v, true) == true
            ConditionType.APP_ACTIVE -> device.activePackage() == (c.value.ifBlank { w.targetPackage })
            else -> false
        }
    }
}

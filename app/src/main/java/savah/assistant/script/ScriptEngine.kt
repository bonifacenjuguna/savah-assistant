package savah.assistant.script

import savah.assistant.core.Condition
import savah.assistant.core.ConditionType
import savah.assistant.core.FlowVars
import savah.assistant.core.StepResult
import savah.assistant.core.VarScope
import savah.assistant.core.VarType
import savah.assistant.core.Workflow
import savah.assistant.debug.DebugMode
import savah.assistant.debug.Deadline
import savah.assistant.debug.DeviceIO
import savah.assistant.debug.ElementRead
import savah.assistant.debug.Timing
import savah.assistant.debug.VarInfo
import savah.assistant.debug.VarOrigin
import savah.assistant.debug.VirtualTiming
import savah.assistant.logic.ExprEnv
import savah.assistant.logic.Logic
import savah.assistant.logic.LogicBlock
import savah.assistant.logic.SafeRegex
import savah.assistant.logic.ScreenProbe
import savah.assistant.vars.VarRules
import savah.assistant.vars.VarSpace
import savah.assistant.vars.VarWrite
import kotlinx.coroutines.runBlocking
import org.mozilla.javascript.BaseFunction
import org.mozilla.javascript.ClassShutter
import org.mozilla.javascript.Context
import org.mozilla.javascript.ContextFactory
import org.mozilla.javascript.EvaluatorException
import org.mozilla.javascript.Function
import org.mozilla.javascript.RhinoException
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import org.mozilla.javascript.ScriptRuntime
import org.mozilla.javascript.Undefined
import org.mozilla.javascript.debug.DebugFrame
import org.mozilla.javascript.debug.DebuggableScript
import org.mozilla.javascript.debug.Debugger
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

// ---------------------------------------------------------------------------------------------------------------- results

enum class LogLevel { LOG, INFO, WARN, ERROR, DEBUG, SYSTEM }

/**
 * One line of the Console. [text] is what the script wrote; [shown] is the same line with anything that came from the screen
 * replaced by dots. The screen shows [shown] unless the person chooses to reveal. Neither is ever stored or exported.
 */
class ScriptLogEntry(val level: LogLevel, val atMs: Long, val line: Int, val text: String, val shown: String) {
    val hidden: Boolean get() = text != shown
}

/** One call to the phone, as the Trace tab lists it. [result]: 1 done, 2 failed, 3 skipped. Never holds a value or a label. */
class ScriptTrace(val atMs: Long, val line: Int, val call: String, val result: Int, val ms: Long)

enum class OutcomeKind(val label: String) {
    FINISHED("Finished"), STOPPED("Stopped by the script"), FAILED("Failed by the script"), ERROR("Error"), LIMIT("Limit reached"),
    PERMISSION("Permission missing"), TIMEOUT("Timed out"), CANCELLED("Cancelled"), SYNTAX("Syntax error")
}

class ScriptOutcome(
    val kind: OutcomeKind,
    val ok: Boolean,
    /** One sentence for the run history. Never holds values read from the screen. */
    val detail: String,
    val problem: ScriptProblem?,
    val ops: Long,
    val actions: Int,
    val elapsedMs: Long,
    val steps: List<StepResult>
)

/** Ends a run on purpose. It is an Error, not an Exception, so a script's own try/catch can never swallow it. */
class ScriptAbort(val kind: OutcomeKind, message: String, val line: Int = 0) : Error(message)

/** Where a run reports to. The screen's session implements it; tests use [NoSink]. */
interface ScriptSink {
    fun log(e: ScriptLogEntry)
    fun trace(t: ScriptTrace)
    fun vars(list: List<VarInfo>)
    /** Called at quiet moments (while sleeping, when paused, at the end) so a throttled screen can catch up. */
    fun flush()
}

object NoSink : ScriptSink {
    override fun log(e: ScriptLogEntry) {}
    override fun trace(t: ScriptTrace) {}
    override fun vars(list: List<VarInfo>) {}
    override fun flush() {}
}

// ---------------------------------------------------------------------------------------------------------------- debugger control

enum class DebugCommand { CONTINUE, STEP_OVER, STEP_INTO, STEP_OUT, ABORT }

class ScriptLocal(val name: String, val value: String, val tainted: Boolean)

class PauseInfo(val line: Int, val reason: String, val locals: List<ScriptLocal>)

/** The debugger's side of one run: breakpoints in, pause reports out, and the person's commands. Thread safe. */
class ScriptDebugControl(breakpoints: Set<Int>, val startPaused: Boolean = false) {
    @Volatile var breakpoints: Set<Int> = breakpoints
    @Volatile var listener: ((PauseInfo?) -> Unit)? = null
    internal val commands = LinkedBlockingQueue<DebugCommand>()
    fun send(c: DebugCommand) { commands.offer(c) }
}

// ---------------------------------------------------------------------------------------------------------------- host

/**
 * Everything one run of a script can touch, and the rules for touching it. The JavaScript side is a thin layer over this class:
 * each function in `av`, `vars` and `console` calls one method here. All checks (permission, action budget, time, Supported Apps,
 * variable rules) are made here, in Kotlin, at the moment of the call, so no script can get around them.
 */
class ScriptHost(
    val flow: Workflow,
    val script: FlowScript,
    val mode: DebugMode,
    private val device: DeviceIO,
    private val timing: Timing,
    private val space: VarSpace?,
    private val supportedApps: Set<String>,
    private val sink: ScriptSink = NoSink,
    private val clock: () -> java.util.Date = { java.util.Date() },
    private val fixedTime: String? = null,
    private val fixedDate: String? = null,
    val debug: ScriptDebugControl? = null
) {
    companion object {
        const val OK = 1
        const val FAILED = 2
        const val SKIPPED = 3
        const val POLL_MS = 300L
        const val MASK = "•••••"
    }

    private val limits = script.limits.clamped()
    private val limitMs: Long = if (limits.maxSeconds > 0) limits.maxSeconds * 1000L else flow.timeoutMs
    val deadline = Deadline(timing, limitMs)
    private val wallStart = System.nanoTime()
    private val heapBase = usedHeap()

    @Volatile var cancelled = false
    var ops = 0L; private set
    var actions = 0; private set
    private var ticks = 0
    private var logCount = 0

    private val temp = LinkedHashMap<String, String>()
    private val tempKind = HashMap<String, Char>()
    private val tempScreen = HashSet<String>()
    private val screenStrings = LinkedHashSet<String>()
    private val timers = HashMap<String, Long>()
    private val steps = ArrayList<StepResult>()

    val stepLog: List<StepResult> get() = steps
    fun elapsedMs(): Long = deadline.elapsed()
    fun cancel() { cancelled = true }
    fun flushSink() = sink.flush()

    private fun usedHeap(): Long { val rt = Runtime.getRuntime(); return rt.totalMemory() - rt.freeMemory() }

    // ------------------------------------------------------------------------------------------ limits

    fun checkAlive() {
        if (cancelled || Thread.currentThread().isInterrupted) throw ScriptAbort(OutcomeKind.CANCELLED, "Stopped")
        if (deadline.exceeded()) throw ScriptAbort(OutcomeKind.TIMEOUT, "Timed out after ${limitMs / 1000}s", currentLine())
        if (timing is VirtualTiming && (System.nanoTime() - wallStart) / 1_000_000L > 20_000L)
            throw ScriptAbort(OutcomeKind.LIMIT, "The simulation ran for too long without finishing", currentLine())
    }

    /** Called by the engine every [ScriptCaps.OBSERVE_EVERY] interpreter instructions. */
    fun tick(count: Int) {
        ops += count
        checkAlive()
        if (ops > limits.maxOps) throw ScriptAbort(OutcomeKind.LIMIT, "Operation limit reached (${limits.maxOps}). The script may be in a loop that never ends. A loop needs a way out, or a higher limit in Limits.", currentLine())
        if ((++ticks and 31) == 0 && usedHeap() - heapBase > ScriptCaps.HEAP_GROWTH_BYTES)
            throw ScriptAbort(OutcomeKind.LIMIT, "The script is using too much memory.", currentLine())
    }

    fun currentLine(): Int {
        // Context.getSourcePositionFromStack is package-private in Rhino 1.7.15. A plain EvaluatorException(String) does NOT
        // fill in its line number (it stays 0), but ScriptRuntime.constructError(String, String) reads the current script
        // position itself and builds the error with it, so the line is read from that.
        return runCatching { ScriptRuntime.constructError("Error", "").lineNumber() }.getOrDefault(0).coerceAtLeast(0)
    }

    private fun jsError(message: String): RuntimeException = ScriptRuntime.constructError("Error", message)

    // ------------------------------------------------------------------------------------------ permissions and actions

    private fun need(p: ScriptPermission, what: String) {
        if (p !in script.granted) throw ScriptAbort(OutcomeKind.PERMISSION, "$what needs the “${p.label}” permission. Allow it in Permissions.", currentLine())
    }

    private fun countAction() {
        if (++actions > limits.maxActions)
            throw ScriptAbort(OutcomeKind.LIMIT, "Action limit reached (${limits.maxActions} taps, scrolls and launches). Raise it in Limits if this is expected.", currentLine())
    }

    private fun rec(call: String, line: Int, result: Int, t0: Long) {
        val ms = timing.now() - t0
        sink.trace(ScriptTrace(deadline.elapsed(), line, call, result, ms))
        if (steps.size < ScriptCaps.MAX_STEP_LOG) steps += StepResult("Line $line · $call", result, ms)
    }

    /** Blocks in slices so a stop, the time limit and the debugger's pause are noticed quickly. */
    fun nap(ms: Long) {
        var left = ms
        while (left > 0) {
            val c = minOf(left, 200L)
            try { runBlocking { timing.sleep(c) } } catch (e: InterruptedException) { throw ScriptAbort(OutcomeKind.CANCELLED, "Stopped") }
            left -= c
            sink.flush()
            checkAlive()
        }
    }

    private fun waitUntil(timeoutMs: Long, check: () -> Boolean): Boolean {
        val end = timing.now() + timeoutMs.coerceIn(0L, ScriptCaps.MAX_WAIT_MS)
        while (true) {
            if (check()) return true
            if (timing.now() >= end) return false
            nap(POLL_MS)
        }
    }

    private fun short(s: String) = if (s.length > 40) s.take(40) + "…" else s

    private fun act(call: String, perm: ScriptPermission, optional: Boolean, failure: () -> String, run: () -> Boolean): Boolean {
        need(perm, call)
        val line = currentLine(); val t0 = timing.now()
        countAction()
        val ok = run()
        rec(call.removePrefix("av."), line, if (ok) OK else if (optional) SKIPPED else FAILED, t0)
        if (!ok && !optional) throw jsError(failure())
        return ok
    }

    private fun noAccessibility() = if (!device.connected()) " The accessibility service is not connected." else ""

    fun click(label: String, timeoutMs: Long, optional: Boolean): Boolean =
        act("av.click", ScriptPermission.SCREEN_ACT, optional, { "Click failed: “${short(label)}” was not found in ${timeoutMs / 1000.0}s." + noAccessibility() }) {
            waitUntil(timeoutMs) { device.click(label) }
        }

    fun scroll(label: String, forward: Boolean, optional: Boolean): Boolean =
        act(if (forward) "av.scrollForward" else "av.scrollBack", ScriptPermission.SCREEN_ACT, optional, { "Nothing could be scrolled." + noAccessibility() }) {
            device.scroll(label, forward)
        }

    fun back(optional: Boolean): Boolean = act("av.back", ScriptPermission.SCREEN_ACT, optional, { "Back could not be pressed." + noAccessibility() }) { device.back() }
    fun home(optional: Boolean): Boolean = act("av.home", ScriptPermission.SCREEN_ACT, optional, { "Home could not be pressed." + noAccessibility() }) { device.home() }

    fun launch(pkgArg: String?, optional: Boolean): Boolean {
        need(ScriptPermission.APPS, "av.launch")
        val pkg = (pkgArg ?: flow.targetPackage).trim()
        if (pkg.isEmpty()) throw jsError("av.launch needs an app. Pass a package name, or choose a target app for the flow.")
        if (pkg !in supportedApps && pkg != flow.targetPackage) throw jsError("“$pkg” is not in Supported Apps. Add it there first.")
        return act("av.launch", ScriptPermission.APPS, optional, { "The app “$pkg” could not be opened." }) { device.launch(pkg) }
    }

    fun screenshot() {
        act("av.screenshot", ScriptPermission.SCREENSHOT, false, { "" }) { device.screenshot(); true }
    }

    fun toast(message: String) {
        need(ScriptPermission.MESSAGES, "av.toast")
        val line = currentLine(); val t0 = timing.now()
        try { runBlocking { device.message(message.take(200).ifBlank { "Savah: ${flow.name}" }) } } catch (e: InterruptedException) { throw ScriptAbort(OutcomeKind.CANCELLED, "Stopped") }
        rec("toast", line, OK, t0)
    }

    fun sleep(msArg: Double) {
        val ms = if (msArg.isNaN()) 0L else msArg.toLong().coerceIn(0L, ScriptCaps.MAX_SLEEP_MS)
        val line = currentLine(); val t0 = timing.now()
        nap(ms)
        rec("sleep", line, OK, t0)
    }

    fun now(): Double = timing.now().toDouble()

    // ------------------------------------------------------------------------------------------ the screen

    fun connected(): Boolean = device.connected()

    fun exists(label: String): Boolean { need(ScriptPermission.SCREEN_READ, "av.exists"); return device.connected() && device.elementExists(label) }

    fun waitFor(label: String, timeoutMs: Long): Boolean {
        need(ScriptPermission.SCREEN_READ, "av.waitFor")
        val line = currentLine(); val t0 = timing.now()
        val ok = device.connected() && waitUntil(timeoutMs) { device.elementExists(label) }
        rec("waitFor", line, if (ok) OK else SKIPPED, t0)
        return ok
    }

    fun waitGone(label: String, timeoutMs: Long): Boolean {
        need(ScriptPermission.SCREEN_READ, "av.waitGone")
        val line = currentLine(); val t0 = timing.now()
        val ok = !device.connected() || waitUntil(timeoutMs) { !device.elementExists(label) }
        rec("waitGone", line, if (ok) OK else SKIPPED, t0)
        return ok
    }

    /** The text of an element. Null when it is not there or is a password field. */
    fun text(label: String): String? {
        need(ScriptPermission.SCREEN_READ, "av.text")
        if (!device.connected()) return null
        return when (val r = device.readElement(label)) {
            is ElementRead.Text -> { remember(r.value); r.value }
            ElementRead.Empty -> ""
            ElementRead.Secret, ElementRead.Missing -> null
        }
    }

    fun read(label: String): String {
        need(ScriptPermission.SCREEN_READ, "av.read")
        val line = currentLine(); val t0 = timing.now()
        val r = if (device.connected()) device.readElement(label) else ElementRead.Missing
        return when (r) {
            is ElementRead.Text -> { remember(r.value); rec("read", line, OK, t0); r.value }
            else -> {
                rec("read", line, FAILED, t0)
                throw jsError(when (r) {
                    ElementRead.Secret -> "“${short(label)}” is a password field. Its content is never read."
                    ElementRead.Empty -> "“${short(label)}” is on screen but has no text."
                    else -> "“${short(label)}” was not found." + noAccessibility()
                })
            }
        }
    }

    fun readScreen(optional: Boolean): String? {
        need(ScriptPermission.SCREEN_READ, "av.readScreen")
        val line = currentLine(); val t0 = timing.now()
        val t = if (!device.connected()) null else try { runBlocking { device.readScreenText() } } catch (e: InterruptedException) { throw ScriptAbort(OutcomeKind.CANCELLED, "Stopped") }
        rec("readScreen", line, if (t != null) OK else if (optional) SKIPPED else FAILED, t0)
        if (t == null && !optional) throw jsError("No words could be read from the screen." + noAccessibility())
        if (t != null) remember(t)
        return t
    }

    fun activeApp(): String { need(ScriptPermission.SCREEN_READ, "av.activeApp"); return device.activePackage() }

    fun isActive(pkg: String?): Boolean {
        need(ScriptPermission.SCREEN_READ, "av.isActive")
        return device.connected() && device.activePackage() == (pkg ?: flow.targetPackage)
    }

    // ------------------------------------------------------------------------------------------ variables

    private fun systemVars(): Map<String, String> {
        val now = clock()
        return mapOf(
            "time" to (fixedTime ?: java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(now)),
            "date" to (fixedDate ?: java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(now)),
            "app" to flow.targetPackage,
            "flow" to flow.name,
            "weekday" to java.text.SimpleDateFormat("EEE", java.util.Locale.US).format(now)
        )
    }

    private fun allVars(): Map<String, String> = systemVars() + (space?.snapshot() ?: emptyMap()) + temp

    /** The value as a JavaScript value: numbers and yes/no variables come back typed. Null when there is no such variable. */
    fun varGet(name: String): Any? {
        need(ScriptPermission.VARIABLES, "vars.get")
        return varValue(name)
    }

    private fun varValue(name: String): Any? {
        val raw: String = temp[name] ?: space?.read(name) ?: systemVars()[name] ?: return null
        val type = if (name in temp) null else space?.typeOf(name)
        val kind = if (name in temp) tempKind[name] else null
        return when {
            type == VarType.NUMBER || kind == 'n' -> if (raw.isBlank()) null else (raw.trim().toDoubleOrNull() ?: raw)
            type == VarType.BOOLEAN || kind == 'b' -> if (raw.isBlank()) null else (raw.trim().equals("true", ignoreCase = true))
            else -> raw
        }
    }

    fun varHas(name: String): Boolean {
        need(ScriptPermission.VARIABLES, "vars.has")
        return name in temp || space?.has(name) == true || name in systemVars()
    }

    fun varNames(): List<String> {
        need(ScriptPermission.VARIABLES, "vars.names")
        return (systemVars().keys + (space?.entries()?.map { it.decl.name } ?: emptyList()) + temp.keys).distinct()
    }

    fun varSet(name: String, value: Any?): Any? {
        need(ScriptPermission.VARIABLES, "vars.set")
        if (!FlowVars.isValidName(name)) throw jsError("“${short(name)}” is not a valid variable name. Start with a letter; use letters, digits and _ (up to 24).")
        if (name in FlowVars.SYSTEM) throw jsError("“$name” is built in and cannot be changed.")
        val text = try { ScriptValues.toVarText(value) } catch (e: IllegalArgumentException) { throw jsError(e.message ?: "That value cannot be stored.") }
        val fromScreen = isTainted(text)
        val sp = space
        if (sp != null && sp.has(name)) {
            if (sp.scopeOf(name) == VarScope.GLOBAL) need(ScriptPermission.GLOBALS, "Changing the shared variable “$name”")
            when (val r = sp.write(name, text, fromScreen, flow.name)) {
                is VarWrite.Stored -> { sink.vars(variables()); return varValue(name) }
                is VarWrite.Rejected -> throw jsError(r.message)
                VarWrite.NotDeclared -> {}
            }
        }
        if (name !in temp && temp.size >= FlowVars.MAX_VARS) throw jsError("A script can use at most ${FlowVars.MAX_VARS} temporary variables. Declare the others in Variables.")
        temp[name] = text.take(FlowVars.MAX_VALUE)
        tempKind[name] = ScriptValues.kindOf(value)
        if (fromScreen) tempScreen += name else tempScreen -= name
        sink.vars(variables())
        return varValue(name)
    }

    fun varAdd(name: String, amount: Double): Any? {
        need(ScriptPermission.VARIABLES, "vars.add")
        val cur = temp[name] ?: space?.read(name)
        val n = if (cur == null || cur.isBlank()) 0.0 else (cur.trim().toDoubleOrNull() ?: throw jsError("“$name” is not a number, so nothing can be added to it."))
        return varSet(name, n + amount)
    }

    /** Every variable the script can see, for the Variables tab. Text that came from the screen is marked, never hidden here. */
    fun variables(): List<VarInfo> {
        val out = ArrayList<VarInfo>()
        systemVars().forEach { (k, v) -> out += VarInfo(k, v, VarOrigin.SYSTEM, false, false, 0) }
        space?.entries()?.sortedBy { it.decl.name }?.forEach { e ->
            if (e.decl.name !in temp) out += VarInfo(e.decl.name, e.state.value, VarOrigin.STORED, e.state.screen || e.decl.masked || isTainted(e.state.value), false, 0,
                scope = e.scope, type = e.decl.type, readOnly = e.decl.readOnly, masked = e.decl.masked)
        }
        temp.entries.sortedBy { it.key }.forEach { (k, v) ->
            out += VarInfo(k, v, if (k in tempScreen) VarOrigin.SCREEN else VarOrigin.COMPUTED, k in tempScreen, false, 0)
        }
        return out
    }

    // ------------------------------------------------------------------------------------------ privacy: text from the screen

    /** Notes text that came from the screen, so it can be hidden in the Console and kept out of variables that outlive the run. */
    private fun remember(t: String?) {
        if (t.isNullOrBlank()) return
        val add = ArrayList<String>()
        if (t.length <= 500) add += t.trim() else add += t.take(500).trim()
        if (t.contains('\n')) t.lineSequence().map { it.trim() }.filter { it.length >= 4 }.take(40).forEach { add += it.take(200) }
        for (s in add) {
            screenStrings.remove(s); screenStrings.add(s)
            while (screenStrings.size > ScriptCaps.MAX_TAINT) { val it = screenStrings.iterator(); it.next(); it.remove() }
        }
    }

    /** True when the text is, contains, or is a piece of something read from the screen. Best effort: see docs/SCRIPTING.md. */
    fun isTainted(v: String): Boolean {
        if (v.isEmpty() || screenStrings.isEmpty()) return false
        val t = v.trim()
        for (s in screenStrings) {
            if (s == t) return true
            if (s.length >= 3 && t.contains(s)) return true
            if (t.length >= 3 && s.contains(t)) return true
        }
        return false
    }

    fun mask(text: String): String {
        if (text.isEmpty() || screenStrings.isEmpty()) return text
        var r = text
        for (s in screenStrings.sortedByDescending { it.length }) if (s.length >= 3 && r.contains(s)) r = r.replace(s, MASK)
        return r
    }

    // ------------------------------------------------------------------------------------------ checks and formulas

    private inner class Env : ExprEnv {
        private val view = allVars()
        private val probe = object : ScreenProbe {
            override fun exists(label: String) = device.elementExists(label)
            override fun text(label: String) = device.elementText(label)
            override fun activePackage() = device.activePackage()
        }
        override fun variable(name: String): String? = view[name]
        override fun typeOf(name: String): VarType? = space?.typeOf(name)
        override fun screen(): ScreenProbe? = if (ScriptPermission.SCREEN_READ in script.granted && device.connected()) probe else null
        override fun block(name: String): LogicBlock? = flow.logic.firstOrNull { it.name == name }
        override fun leaf(c: Condition): Boolean {
            val op = FlowVars.opOf(c.type)
            if (op != null) return VarRules.test(op, c.value, view) { n -> space?.typeOf(n) }
            if (screen() == null) return false
            val v = FlowVars.expand(c.value, view)
            return when (c.type) {
                ConditionType.ELEMENT_EXISTS -> device.elementExists(v)
                ConditionType.ELEMENT_MISSING -> !device.elementExists(v)
                ConditionType.TEXT_EQUALS -> device.elementText(v) == v
                ConditionType.TEXT_CONTAINS -> device.elementText(v)?.contains(v, true) == true
                ConditionType.APP_ACTIVE -> device.activePackage() == c.value.ifBlank { flow.targetPackage }
                else -> false
            }
        }
    }

    fun check(typeName: String, value: String): Boolean {
        val type = ConditionType.entries.firstOrNull { it.name == typeName }
            ?: throw jsError("Unknown condition type “${short(typeName)}”. Use a name such as VAR_EQUALS, ELEMENT_EXISTS or EXPR.")
        val isVar = FlowVars.opOf(type) != null
        val isLogic = type == ConditionType.EXPR || type == ConditionType.LOGIC
        if (isVar || isLogic) need(ScriptPermission.VARIABLES, "av.check") else need(ScriptPermission.SCREEN_READ, "av.check")
        return evalCondition(Condition(type, value))
    }

    private fun evalCondition(c: Condition): Boolean {
        val r = Logic.evaluate(c, Env())
        r.note?.let { log(LogLevel.WARN, "Check problem: $it") }
        return r.value
    }

    fun expr(text: String): Boolean { need(ScriptPermission.VARIABLES, "av.expr"); return evalCondition(Condition(ConditionType.EXPR, text)) }

    fun formula(text: String): String {
        need(ScriptPermission.VARIABLES, "av.formula")
        val src = text.trim().removePrefix("=")
        val (value, note) = Logic.value(src, Env())
        return value ?: throw jsError(note ?: "The formula could not be worked out.")
    }

    fun fmt(template: String): String { need(ScriptPermission.VARIABLES, "av.fmt"); return FlowVars.expand(template, allVars()) }

    fun matches(text: String, pattern: String): Boolean {
        val r = SafeRegex.fullMatch(pattern, text)
        if (r == null) log(LogLevel.WARN, "av.matches: that pattern could not be used (too long, not valid, or too much work).")
        return r == true
    }

    // ------------------------------------------------------------------------------------------ output

    fun log(level: LogLevel, text0: String) {
        val text = if (text0.length > ScriptCaps.MAX_LOG_LINE) text0.take(ScriptCaps.MAX_LOG_LINE) + "…" else text0
        if (logCount >= ScriptCaps.MAX_LOG_LINES) {
            if (logCount == ScriptCaps.MAX_LOG_LINES) { logCount++; sink.log(ScriptLogEntry(LogLevel.SYSTEM, deadline.elapsed(), 0, "Log limit reached. Later lines are not kept.", "Log limit reached. Later lines are not kept.")) }
            return
        }
        logCount++
        sink.log(ScriptLogEntry(level, deadline.elapsed(), currentLine(), text, mask(text)))
    }

    fun timerStart(label: String) { timers[label] = timing.now() }
    fun timerEnd(label: String) {
        val t0 = timers.remove(label)
        if (t0 == null) log(LogLevel.WARN, "No timer called “$label”.") else log(LogLevel.INFO, "$label: ${timing.now() - t0} ms")
    }

    fun stop(message: String?): Nothing = throw ScriptAbort(OutcomeKind.STOPPED, message?.take(200)?.ifBlank { null } ?: "Stopped by the script", currentLine())
    fun fail(message: String?): Nothing = throw ScriptAbort(OutcomeKind.FAILED, message?.take(200)?.ifBlank { null } ?: "Failed by the script", currentLine())

    val modeName: String get() = when (mode) { DebugMode.SIMULATE -> "simulate"; DebugMode.OBSERVE -> "observe"; DebugMode.DEVICE -> "device" }
}

/** Conversions between JavaScript values and variable text. */
object ScriptValues {
    fun toVarText(v: Any?): String = when {
        v == null || Undefined.isUndefined(v) -> ""
        v is CharSequence -> v.toString()
        v is Boolean -> v.toString()
        v is Number -> {
            val d = v.toDouble()
            if (d.isNaN() || d.isInfinite()) throw IllegalArgumentException("That is not a finite number.")
            if (d == Math.rint(d) && Math.abs(d) < 1e15) d.toLong().toString() else java.math.BigDecimal.valueOf(d).stripTrailingZeros().toPlainString()
        }
        else -> throw IllegalArgumentException("Variables hold text, numbers or yes/no, not objects. Use JSON.stringify(...) to keep an object as text.")
    }

    fun kindOf(v: Any?): Char = when (v) { is Number -> 'n'; is Boolean -> 'b'; else -> 's' }
}

// ---------------------------------------------------------------------------------------------------------------- engine

object ScriptEngine {
    /** The script is wrapped in a function so that `return` works at the top and nothing leaks into the global scope. No line break is added in front, so line numbers stay true. */
    internal const val PREFIX = "(function(){"
    internal const val SUFFIX = "\n})();"

    private class Sandbox(val host: ScriptHost) : ContextFactory() {
        override fun makeContext(): Context {
            val cx = super.makeContext()
            cx.setOptimizationLevel(-1)
            cx.setLanguageVersion(Context.VERSION_ES6)
            cx.setInstructionObserverThreshold(ScriptCaps.OBSERVE_EVERY)
            cx.setMaximumInterpreterStackDepth(ScriptCaps.MAX_STACK)
            return cx
        }

        override fun observeInstructionCount(cx: Context, instructionCount: Int) { host.tick(instructionCount) }
    }

    /** A function whose body is Kotlin. Nothing of the app is reachable from JavaScript except through these. */
    private class HostFn(private val fname: String, private val body: (Array<Any?>) -> Any?) : BaseFunction() {
        override fun getFunctionName(): String = fname
        override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<Any?>): Any? = body(args)
        override fun construct(cx: Context, scope: Scriptable, args: Array<Any?>): Scriptable { throw ScriptRuntime.typeError("$fname is not a constructor") }
    }

    private fun present(a: Any?): Boolean = a != null && !Undefined.isUndefined(a)

    private fun argText(args: Array<Any?>, i: Int, fn: String): String {
        val a = args.getOrNull(i)
        if (!present(a)) throw ScriptRuntime.constructError("Error", "$fn needs a text value as argument ${i + 1}.")
        return Context.toString(a)
    }

    private fun optText(args: Array<Any?>, i: Int): String? = args.getOrNull(i).let { if (present(it)) Context.toString(it) else null }
    private fun optNumber(args: Array<Any?>, i: Int): Double? = args.getOrNull(i).let { if (present(it)) Context.toNumber(it) else null }

    private fun option(opts: Any?, key: String): Any? {
        val o = opts as? Scriptable ?: return null
        val v = ScriptableObject.getProperty(o, key)
        return if (v === Scriptable.NOT_FOUND || !present(v)) null else v
    }

    private fun optional(opts: Any?): Boolean = option(opts, "optional").let { it != null && Context.toBoolean(it) }
    private fun timeout(opts: Any?, def: Long): Long = option(opts, "timeout").let { if (it == null) def else Context.toNumber(it).toLong() }

    private fun jsonOf(scope: Scriptable, v: Any?): String {
        val cx = Context.getCurrentContext() ?: return v.toString()
        return try {
            val json = ScriptableObject.getProperty(scope, "JSON") as Scriptable
            val fn = ScriptableObject.getProperty(json, "stringify") as Function
            val r = fn.call(cx, scope, json, arrayOf<Any?>(v))
            if (present(r)) Context.toString(r) else Context.toString(v)
        } catch (e: RuntimeException) { Context.toString(v) }
    }

    private fun show(scope: Scriptable, v: Any?): String = when {
        v == null -> "null"
        Undefined.isUndefined(v) -> "undefined"
        v is CharSequence -> v.toString()
        v is Number || v is Boolean -> Context.toString(v)
        v is Function -> "[function]"
        v is Scriptable -> if (v.className == "Error") Context.toString(v) else jsonOf(scope, v)
        else -> v.toString()
    }

    private fun install(scope: ScriptableObject, host: ScriptHost) {
        val cx = Context.getCurrentContext()
        val locked = ScriptableObject.READONLY or ScriptableObject.PERMANENT

        fun obj(): ScriptableObject = cx.newObject(scope) as ScriptableObject
        fun ScriptableObject.fn(name: String, body: (Array<Any?>) -> Any?) {
            val f = HostFn(name, body)
            ScriptRuntime.setFunctionProtoAndParent(f, scope)
            defineProperty(name, f, locked)
        }
        fun list(items: List<Any?>): Any? = cx.newArray(scope, items.toTypedArray())
        fun logger(level: LogLevel): (Array<Any?>) -> Any? = { a -> host.log(level, a.joinToString(" ") { show(scope, it) }); Undefined.instance }

        val av = obj()
        // looking at the screen
        av.fn("exists") { a -> host.exists(argText(a, 0, "av.exists")) }
        av.fn("waitFor") { a -> host.waitFor(argText(a, 0, "av.waitFor"), (optNumber(a, 1) ?: 5000.0).toLong()) }
        av.fn("waitGone") { a -> host.waitGone(argText(a, 0, "av.waitGone"), (optNumber(a, 1) ?: 5000.0).toLong()) }
        av.fn("text") { a -> host.text(argText(a, 0, "av.text")) }
        av.fn("read") { a -> host.read(argText(a, 0, "av.read")) }
        av.fn("readScreen") { a -> host.readScreen(optional(a.getOrNull(0))) }
        av.fn("activeApp") { _ -> host.activeApp() }
        av.fn("isActive") { a -> host.isActive(optText(a, 0)) }
        av.fn("connected") { _ -> host.connected() }
        // tapping and scrolling
        av.fn("click") { a -> host.click(argText(a, 0, "av.click"), timeout(a.getOrNull(1), 5000L), optional(a.getOrNull(1))) }
        av.fn("scrollForward") { a -> scrollArgs(a, host, true) }
        av.fn("scrollBack") { a -> scrollArgs(a, host, false) }
        av.fn("back") { a -> host.back(optional(a.getOrNull(0))) }
        av.fn("home") { a -> host.home(optional(a.getOrNull(0))) }
        // apps, screenshots, messages
        av.fn("launch") { a ->
            val first = a.getOrNull(0)
            val pkg = if (present(first) && first !is Scriptable) Context.toString(first) else null
            val opts = if (pkg == null) first else a.getOrNull(1)
            host.launch(pkg, optional(opts))
        }
        av.fn("screenshot") { _ -> host.screenshot(); Undefined.instance }
        av.fn("toast") { a -> host.toast(argText(a, 0, "av.toast")); Undefined.instance }
        // checks and formulas
        av.fn("check") { a -> host.check(argText(a, 0, "av.check"), optText(a, 1) ?: "") }
        av.fn("expr") { a -> host.expr(argText(a, 0, "av.expr")) }
        av.fn("formula") { a -> host.formula(argText(a, 0, "av.formula")) }
        av.fn("fmt") { a -> host.fmt(argText(a, 0, "av.fmt")) }
        av.fn("matches") { a -> host.matches(argText(a, 0, "av.matches"), argText(a, 1, "av.matches")) }
        // control
        av.fn("sleep") { a -> host.sleep(optNumber(a, 0) ?: 0.0); Undefined.instance }
        av.fn("stop") { a -> host.stop(optText(a, 0)) }
        av.fn("fail") { a -> host.fail(optText(a, 0)) }
        av.fn("now") { _ -> host.now() }
        av.defineProperty("mode", host.modeName, locked)
        av.defineProperty("dryRun", host.mode != DebugMode.DEVICE, locked)
        av.defineProperty("flow", host.flow.name, locked)
        av.defineProperty("target", host.flow.targetPackage, locked)
        av.sealObject()

        val vars = obj()
        vars.fn("get") { a ->
            val v = host.varGet(argText(a, 0, "vars.get"))
            if (v == null && a.size > 1 && present(a[1])) a[1] else v
        }
        vars.fn("set") { a -> host.varSet(argText(a, 0, "vars.set"), a.getOrNull(1)) }
        vars.fn("has") { a -> host.varHas(argText(a, 0, "vars.has")) }
        vars.fn("add") { a -> host.varAdd(argText(a, 0, "vars.add"), optNumber(a, 1) ?: 1.0) }
        vars.fn("names") { _ -> list(host.varNames()) }
        vars.sealObject()

        val console = obj()
        console.fn("log", logger(LogLevel.LOG))
        console.fn("info", logger(LogLevel.INFO))
        console.fn("warn", logger(LogLevel.WARN))
        console.fn("error", logger(LogLevel.ERROR))
        console.fn("debug", logger(LogLevel.DEBUG))
        console.fn("assert") { a ->
            if (!Context.toBoolean(a.getOrNull(0))) host.log(LogLevel.ERROR, "Assertion failed" + (if (a.size > 1) ": " + a.drop(1).joinToString(" ") { show(scope, it) } else ""))
            Undefined.instance
        }
        console.fn("time") { a -> host.timerStart(optText(a, 0) ?: "default"); Undefined.instance }
        console.fn("timeEnd") { a -> host.timerEnd(optText(a, 0) ?: "default"); Undefined.instance }
        console.sealObject()

        scope.defineProperty("av", av, locked)
        scope.defineProperty("vars", vars, locked)
        scope.defineProperty("console", console, locked)
        val sleepFn = HostFn("sleep") { a -> host.sleep(optNumber(a, 0) ?: 0.0); Undefined.instance }
        ScriptRuntime.setFunctionProtoAndParent(sleepFn, scope)
        scope.defineProperty("sleep", sleepFn, locked)
    }

    private fun scrollArgs(a: Array<Any?>, host: ScriptHost, forward: Boolean): Any? {
        val first = a.getOrNull(0)
        val label = if (present(first) && first !is Scriptable) Context.toString(first) else ""
        val opts = if (present(first) && first !is Scriptable) a.getOrNull(1) else first
        return host.scroll(label, forward, optional(opts))
    }

    /** Finds a mistake in the way the script is written, without running any of it. Null when it reads correctly. */
    fun syntax(source: String): ScriptProblem? {
        val factory = ContextFactory()
        val cx = factory.enterContext()
        try {
            cx.setOptimizationLevel(-1)
            cx.setLanguageVersion(Context.VERSION_ES6)
            cx.compileString(PREFIX + source + SUFFIX, "script", 1, null)
            return null
        } catch (e: RhinoException) {
            return problemOf(e, ProblemLevel.ERROR)
        } finally {
            Context.exit()
        }
    }

    private fun problemOf(e: RhinoException, level: ProblemLevel): ScriptProblem {
        val line = e.lineNumber()
        var col = e.columnNumber()
        if (line == 1 && col > PREFIX.length) col -= PREFIX.length
        return ScriptProblem(if (line < 1) 0 else line, if (col < 0) 0 else col, level, friendly(e.details() ?: e.message ?: "Something is wrong here."))
    }

    internal fun friendly(msg: String): String = when {
        msg.startsWith("missing ; before statement") -> "Unexpected text here. A ; or a line break is missing before it."
        msg.startsWith("missing ) after argument list") -> "A closing ) is missing after the arguments."
        msg.startsWith("missing ) in parenthetical") -> "A closing ) is missing."
        msg.startsWith("missing } after function body") || msg.startsWith("missing } in compound statement") -> "A closing } is missing."
        msg.startsWith("unterminated string literal") -> "A string is missing its closing quote."
        msg.startsWith("invalid return") -> "return is not allowed here."
        msg.startsWith("syntax error") -> "This is not written correctly."
        else -> msg
    }

    /**
     * Runs [script] with [host]. Blocks until it ends, so call it on a worker thread (see ScriptRunner). Never throws: every way a
     * run can end becomes a [ScriptOutcome].
     */
    fun execute(source: String, host: ScriptHost): ScriptOutcome {
        fun outcome(kind: OutcomeKind, ok: Boolean, detail: String, problem: ScriptProblem?) =
            ScriptOutcome(kind, ok, host.mask(detail), problem, host.ops, host.actions, host.elapsedMs(), host.stepLog.toList())

        if (source.length > ScriptCaps.MAX_SOURCE) return outcome(OutcomeKind.SYNTAX, false, "The script is longer than ${ScriptCaps.MAX_SOURCE} characters.", ScriptProblem(0, 0, ProblemLevel.ERROR, "The script is too long."))
        val factory = Sandbox(host)
        var entered = false
        try {
            val cx = factory.enterContext()
            entered = true
            cx.setClassShutter(ClassShutter { false })
            val scope = cx.initSafeStandardObjects(null, false)
            install(scope, host)
            val dbg = host.debug
            if (dbg != null) {
                cx.setGeneratingDebug(true)
                cx.setOptimizationLevel(-1)
                cx.setDebugger(DebuggerImpl(host, dbg), null)
            }
            val compiled = try {
                cx.compileString(PREFIX + source + SUFFIX, "script", 1, null)
            } catch (e: EvaluatorException) {
                val p = problemOf(e, ProblemLevel.ERROR)
                return outcome(OutcomeKind.SYNTAX, false, "Syntax error" + (if (p.line > 0) " on line ${p.line}" else "") + ": ${p.message}", p)
            }
            compiled.exec(cx, scope)
            return outcome(OutcomeKind.FINISHED, true, "Script finished · ${host.actions} action${if (host.actions == 1) "" else "s"}", null)
        } catch (e: ScriptAbort) {
            val p = if (e.line > 0) ScriptProblem(e.line, 0, ProblemLevel.ERROR, e.message ?: "") else null
            return when (e.kind) {
                OutcomeKind.STOPPED -> outcome(OutcomeKind.STOPPED, true, e.message ?: "Stopped by the script", null)
                OutcomeKind.FAILED -> outcome(OutcomeKind.FAILED, false, e.message ?: "Failed by the script", p)
                OutcomeKind.CANCELLED -> outcome(OutcomeKind.CANCELLED, false, "Cancelled", null)
                else -> outcome(e.kind, false, (if (e.line > 0) "Line ${e.line}: " else "") + (e.message ?: e.kind.label), p)
            }
        } catch (e: RhinoException) {
            val p = problemOf(e, ProblemLevel.ERROR)
            return outcome(OutcomeKind.ERROR, false, (if (p.line > 0) "Line ${p.line}: " else "") + p.message, p)
        } catch (e: StackOverflowError) {
            return outcome(OutcomeKind.LIMIT, false, "Too many nested calls. A function may be calling itself without end.", ScriptProblem(0, 0, ProblemLevel.ERROR, "Too many nested calls."))
        } catch (e: OutOfMemoryError) {
            return outcome(OutcomeKind.LIMIT, false, "The script ran out of memory.", ScriptProblem(0, 0, ProblemLevel.ERROR, "The script ran out of memory."))
        } catch (e: Exception) {
            return outcome(OutcomeKind.ERROR, false, "Internal error: ${e.javaClass.simpleName}", null)
        } finally {
            if (entered) Context.exit()
        }
    }

    // ------------------------------------------------------------------------------------------ debugger

    private enum class Stepping { NONE, OVER, INTO, OUT }

    private class DebuggerImpl(private val host: ScriptHost, private val ctl: ScriptDebugControl) : Debugger {
        private var depth = 0
        private var stepping = if (ctl.startPaused) Stepping.INTO else Stepping.NONE
        private var stepDepth = 0

        override fun handleCompilationDone(cx: Context, fnOrScript: DebuggableScript, source: String) {}

        override fun getFrame(cx: Context, fnOrScript: DebuggableScript): DebugFrame = Frame(fnOrScript.isTopLevel)

        private fun preview(v: Any?): String = when {
            v == null -> "null"
            Undefined.isUndefined(v) -> "undefined"
            v is CharSequence -> "\"" + v.toString().take(80) + "\""
            v is Number || v is Boolean -> Context.toString(v)
            v is Function -> "function"
            v is Scriptable -> if (v.className == "Array") "Array" else "{…}"
            else -> v.toString().take(80)
        }

        private fun locals(activation: Scriptable?): List<ScriptLocal> {
            if (activation == null) return emptyList()
            val out = ArrayList<ScriptLocal>()
            val ids = try { ScriptableObject.getPropertyIds(activation) } catch (e: RuntimeException) { return emptyList() }
            for (id in ids) {
                if (id !is String || id == "arguments") continue
                val v = try { activation.get(id, activation) } catch (e: RuntimeException) { continue }
                if (v is Function) continue
                val text = preview(v)
                val tainted = v is CharSequence && host.isTainted(v.toString())
                out += ScriptLocal(id, if (tainted) ScriptHost.MASK else text, tainted)
                if (out.size >= 40) break
            }
            return out
        }

        private fun pause(line: Int, reason: String, activation: Scriptable?) {
            host.checkAlive()
            val info = PauseInfo(line, reason, locals(activation))
            ctl.commands.clear()
            host.deadline.pause()
            host.flushSink()
            ctl.listener?.invoke(info)
            var cmd: DebugCommand? = null
            try {
                while (cmd == null) {
                    if (host.cancelled || Thread.currentThread().isInterrupted) throw ScriptAbort(OutcomeKind.CANCELLED, "Stopped")
                    cmd = ctl.commands.poll(100, TimeUnit.MILLISECONDS)
                }
            } catch (e: InterruptedException) {
                throw ScriptAbort(OutcomeKind.CANCELLED, "Stopped")
            } finally {
                host.deadline.resume()
                ctl.listener?.invoke(null)
            }
            when (cmd) {
                DebugCommand.CONTINUE -> stepping = Stepping.NONE
                DebugCommand.STEP_OVER -> { stepping = Stepping.OVER; stepDepth = depth }
                DebugCommand.STEP_INTO -> stepping = Stepping.INTO
                DebugCommand.STEP_OUT -> { stepping = Stepping.OUT; stepDepth = depth }
                else -> throw ScriptAbort(OutcomeKind.CANCELLED, "Stopped from the debugger")
            }
        }

        private inner class Frame(private val topLevel: Boolean) : DebugFrame {
            private var activation: Scriptable? = null

            override fun onEnter(cx: Context, activation: Scriptable, thisObj: Scriptable, args: Array<Any?>) { this.activation = activation; depth++ }

            override fun onLineChange(cx: Context, lineNumber: Int) {
                // the outer script only holds the wrapper function; the person's own lines are all inside functions
                if (topLevel) return
                val hit = lineNumber in ctl.breakpoints
                val step = when (stepping) {
                    Stepping.INTO -> true
                    Stepping.OVER -> depth <= stepDepth
                    Stepping.OUT -> depth < stepDepth
                    Stepping.NONE -> false
                }
                if (hit || step) pause(lineNumber, if (hit) "Breakpoint" else "Step", activation)
            }

            override fun onExceptionThrown(cx: Context, ex: Throwable) {}
            override fun onExit(cx: Context, byThrow: Boolean, resultOrException: Any?) { depth-- }
            override fun onDebuggerStatement(cx: Context) { if (!topLevel) pause(host.currentLine(), "debugger statement", activation) }
        }
    }
}

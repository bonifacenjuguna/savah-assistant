package savah.assistant.script

import savah.assistant.core.ActionType
import savah.assistant.core.Condition
import savah.assistant.core.ConditionType
import savah.assistant.core.FailureMode
import savah.assistant.core.FlowGraph
import savah.assistant.core.FlowNode
import savah.assistant.core.FlowVars
import savah.assistant.core.NodeKind
import savah.assistant.core.Step
import savah.assistant.core.Workflow
import savah.assistant.debug.NodeNaming
import savah.assistant.logic.Logic

class GeneratedScript(val source: String, val notes: List<String>)

/**
 * Writes a flow's Steps and Canvas as a script. Every step, condition and trigger can be written this way, so nothing a flow
 * can do is out of reach of a script. (The other direction, script to steps, is not possible in general: a script can do things
 * a diagram cannot show. That is why the flow keeps its steps untouched while it runs a script.)
 *
 * The result is plain, readable code that does the same thing: each step becomes one call, each condition an `if`, and a step that
 * several paths join becomes a small function so nothing is repeated. Conditions that have no neat spelling (groups, variable
 * comparisons) go through `av.check`, which is the very code the Steps and Canvas use, so they cannot behave differently.
 */
object FlowToScript {
    private val NUM = Regex("^-?(0|[1-9][0-9]*)(\\.[0-9]+)?$")
    private val OPERAND = "(\\{[A-Za-z][A-Za-z0-9_]{0,23}\\}|-?[0-9]+(?:\\.[0-9]+)?)"
    private val ARITH = Regex("^\\s*$OPERAND\\s*([+\\-*/])\\s*$OPERAND\\s*$")

    fun quote(s: String): String {
        val sb = StringBuilder("\"")
        for (ch in s) when {
            ch == '\\' -> sb.append("\\\\")
            ch == '"' -> sb.append("\\\"")
            ch == '\n' -> sb.append("\\n")
            ch == '\r' -> sb.append("\\r")
            ch == '\t' -> sb.append("\\t")
            ch < ' ' -> sb.append("\\u%04x".format(ch.code))
            else -> sb.append(ch)
        }
        return sb.append('"').toString()
    }

    /** Text that may mention {variables}: plain when it does not, through av.fmt when it does. */
    private fun text(s: String): String = if (s.contains('{')) "av.fmt(${quote(s)})" else quote(s)

    private fun clean(s: String) = s.replace('\n', ' ').replace('\r', ' ')

    fun generate(w: Workflow): GeneratedScript {
        val g = w.graph ?: FlowGraph.fromLegacy(w)
        return Gen(w, g).run()
    }

    private class Gen(val w: Workflow, val g: FlowGraph) {
        val sb = StringBuilder()
        val notes = ArrayList<String>()
        var merges: Set<String> = emptySet()

        fun line(level: Int, s: String) { sb.append("  ".repeat(level)).append(s).append('\n') }

        fun fn(id: String) = "step_" + id.replace(Regex("[^A-Za-z0-9_]"), "_")

        fun run(): GeneratedScript {
            val trig = g.trigger()
            line(0, "// ${clean(w.name.ifBlank { "Flow" })}")
            line(0, "// Written from this flow's steps. The steps are kept, so you can switch back at any time.")
            if (trig != null) line(0, "// Trigger: ${trig.trigger.label}" + (if (trig.value.isNotBlank() && !trig.trigger.system) " (${clean(trig.value.take(60))})" else ""))
            if (w.targetPackage.isNotBlank()) line(0, "// Target app: ${clean(w.targetPackage)}")
            sb.append('\n')

            val reach = trig?.let { g.reachableFrom(it.id) } ?: emptySet()
            val indeg = HashMap<String, Int>()
            for (e in g.edges) if (e.from in reach && e.to in reach) indeg[e.to] = (indeg[e.to] ?: 0) + 1
            merges = g.nodes.filter { it.id in reach && it.kind != NodeKind.TRIGGER && (indeg[it.id] ?: 0) >= 2 }.map { it.id }.toSet()

            val start = trig?.let { g.target(it.id, 0) }
            if (start == null) line(0, "// Nothing is connected to the trigger yet.")
            else chain(start, 0, true)

            for (id in merges) {
                sb.append('\n')
                line(0, "// Reached by more than one path, so it is written once.")
                line(0, "function ${fn(id)}() {")
                chain(id, 1, true)
                line(0, "}")
            }

            val loose = g.nodes.count { it.id !in reach && it.kind != NodeKind.TRIGGER }
            if (loose > 0) notes += "$loose step${if (loose == 1) " is" else "s are"} not connected to the trigger, so they never ran and were left out."
            if (merges.isNotEmpty()) notes += "Steps that several paths lead into became functions (${merges.joinToString(", ") { fn(it) }})."
            if (trig != null && trig.trigger != savah.assistant.core.TriggerType.MANUAL)
                notes += "The trigger (${trig.trigger.label.lowercase()}) is still a setting of the flow. The script is what runs once it starts."
            if (g.nodes.any { it.step?.guard != null }) notes += "Step guards were written as if statements."
            return GeneratedScript(sb.toString().trimEnd() + "\n", notes)
        }

        /** Writes the nodes from [startId] on. A condition writes both of its paths, so nothing follows it. */
        fun chain(startId: String?, level: Int, entry: Boolean) {
            var cur = startId
            var first = true
            var guard = 0
            while (cur != null && guard++ < 2000) {
                val n = g.node(cur) ?: return
                if (cur in merges && !(entry && first)) { line(level, "return ${fn(cur)}();"); return }
                first = false
                when (n.kind) {
                    NodeKind.TRIGGER -> cur = g.target(n.id, 0)
                    NodeKind.ACTION -> { action(n, level); if (n.ports == 0) return; cur = g.target(n.id, 0) }
                    NodeKind.CONDITION -> { condition(n, level); return }
                }
            }
        }

        fun condition(n: FlowNode, level: Int) {
            val c = n.condition
            if (c == null) { line(level, "// A condition here was not set up."); return }
            if (c.type == ConditionType.LOGIC || c.type == ConditionType.EXPR) line(level, "// " + clean(Logic.title(c)).take(100))
            line(level, "if (${cond(c)}) {")
            branch(g.target(n.id, 0), level + 1, "nothing is connected to Yes")
            line(level, "} else {")
            branch(g.target(n.id, 1), level + 1, "nothing is connected to No, so the flow ends here")
            line(level, "}")
        }

        fun branch(id: String?, level: Int, emptyNote: String) {
            val before = sb.length
            chain(id, level, false)
            if (sb.length == before) line(level, "// $emptyNote")
        }

        fun cond(c: Condition): String = when (c.type) {
            ConditionType.ELEMENT_EXISTS -> "av.exists(${text(c.value)})"
            ConditionType.APP_ACTIVE -> if (c.value.isBlank()) "av.isActive()" else "av.isActive(${quote(c.value)})"
            else -> "av.check(${quote(c.type.name)}, ${quote(c.value)})"
        }

        fun opts(s: Step, extra: String? = null): String {
            val parts = ArrayList<String>()
            if (extra != null) parts += extra
            if (s.onFail == FailureMode.CONTINUE) parts += "optional: true"
            return if (parts.isEmpty()) "" else "{ ${parts.joinToString(", ")} }"
        }

        fun args(vararg a: String): String = a.filter { it.isNotEmpty() }.joinToString(", ")

        fun action(n: FlowNode, level: Int) {
            val s = n.step ?: run { line(level, "// An action here was not set up."); return }
            line(level, "// " + clean(NodeNaming.title(n)).take(100))
            val guard = s.guard
            var lv = level
            if (guard != null) { line(level, "if (${cond(guard)}) {"); lv = level + 1 }
            body(s, lv)
            if (guard != null) {
                if (s.onFail == FailureMode.STOP) { line(level, "} else {"); line(level + 1, "av.fail(${quote("Guard failed for '${s.action.label}'")});") }
                line(level, "}")
            }
        }

        fun body(s: Step, lv: Int) {
            val t = s.target
            when (s.action) {
                ActionType.CLICK -> line(lv, "av.click(${args(text(t), opts(s, if (s.waitTimeoutMs != 5000L) "timeout: ${s.waitTimeoutMs}" else null))});")
                ActionType.SCROLL_FORWARD -> line(lv, "av.scrollForward(${args(if (t.isBlank()) "" else text(t), opts(s))});")
                ActionType.SCROLL_BACKWARD -> line(lv, "av.scrollBack(${args(if (t.isBlank()) "" else text(t), opts(s))});")
                ActionType.WAIT -> line(lv, "av.sleep(${t.toLongOrNull()?.coerceIn(0, 60_000) ?: 1000});")
                ActionType.LAUNCH_APP -> line(lv, "av.launch(${args(if (t.isBlank()) "" else quote(t), opts(s))});")
                ActionType.SCREENSHOT -> line(lv, "av.screenshot();")
                ActionType.NOTIFY -> line(lv, "av.toast(${if (t.isBlank()) quote("Savah: " + clean(w.name)) else text(t)});")
                ActionType.BACK -> line(lv, "av.back(${opts(s)});")
                ActionType.HOME -> line(lv, "av.home(${opts(s)});")
                ActionType.STOP -> line(lv, "av.stop();")
                ActionType.SET_VAR -> setVar(s, lv)
                ActionType.READ_TEXT -> {
                    val sp = FlowVars.split(t)
                    if (sp == null) line(lv, "// Read text: needs a name and an element, so it was skipped.")
                    else if (s.onFail == FailureMode.CONTINUE) {
                        line(lv, "{")
                        line(lv + 1, "const found = av.text(${text(sp.second)});")
                        line(lv + 1, "if (found !== null) vars.set(${quote(sp.first)}, found);")
                        line(lv, "}")
                    } else line(lv, "vars.set(${quote(sp.first)}, av.read(${text(sp.second)}));")
                }
                ActionType.RUN_TOOL -> line(lv, "// Run tool: scripts cannot run tools yet, so this step was skipped.")
                ActionType.READ_OCR -> {
                    val name = t.substringBefore('=').trim()
                    if (!FlowVars.isValidName(name)) line(lv, "// Read screen text: needs a variable name, so it was skipped.")
                    else if (s.onFail == FailureMode.CONTINUE) {
                        line(lv, "{")
                        line(lv + 1, "const found = av.readScreen({ optional: true });")
                        line(lv + 1, "if (found !== null) vars.set(${quote(name)}, found);")
                        line(lv, "}")
                    } else line(lv, "vars.set(${quote(name)}, av.readScreen());")
                }
            }
        }

        fun operand(o: String): String =
            if (o.startsWith("{")) "Number(vars.get(${quote(o.substring(1, o.length - 1))}))" else o

        fun setVar(s: Step, lv: Int) {
            val sp = FlowVars.split(s.target)
            if (sp == null) { line(lv, "// Set variable: needs a name and a value, so it was skipped."); return }
            val name = sp.first
            val raw = sp.second
            val trimmed = raw.trim()
            when {
                trimmed.startsWith("=") -> line(lv, "vars.set(${quote(name)}, av.formula(${quote(trimmed.substring(1))}));")
                ARITH.matches(raw) -> {
                    val m = ARITH.matchEntire(raw)!!
                    line(lv, "vars.set(${quote(name)}, ${operand(m.groupValues[1])} ${m.groupValues[2]} ${operand(m.groupValues[3])});")
                }
                !raw.contains('{') -> {
                    val value = FlowVars.compute(raw).take(FlowVars.MAX_VALUE)
                    line(lv, "vars.set(${quote(name)}, ${if (NUM.matches(value)) value else quote(value)});")
                }
                else -> line(lv, "vars.set(${quote(name)}, av.fmt(${quote(raw)}));")
            }
        }
    }
}

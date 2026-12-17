package savah.assistant.logic

import savah.assistant.core.Condition
import savah.assistant.core.ConditionType
import savah.assistant.core.FlowVars
import savah.assistant.core.VarType
import savah.assistant.core.toCondition
import savah.assistant.core.toJson
import savah.assistant.vars.VarRules
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

// =====================================================================================================
// Advanced logic (v0.0.5): condition groups, reusable blocks, expressions. Everything in this file is pure
// Kotlin (no Android), so it is unit-tested on a plain JVM. Nothing here ever holds a variable's value in
// a message, a note or a log line: a problem is described, never quoted.
// =====================================================================================================

val ConditionType.isVariableCheck: Boolean get() = name.startsWith("VAR_")
val ConditionType.isLogic: Boolean get() = this == ConditionType.EXPR || this == ConditionType.LOGIC
/** Checks that look at the screen (an element, text, the app in front). They cannot be answered without the accessibility service. */
val ConditionType.isScreenCheck: Boolean get() = !isVariableCheck && !isLogic

// ------------------------------------------------------------------------------------------------ blocks

enum class BlockKind(val label: String) {
    CONDITION("Condition group"),
    EXPRESSION("Expression")
}

object LogicLimits {
    const val MAX_BLOCKS = 24
    const val MAX_BODY = 2000
    const val MAX_PARAMS = 4
    const val MAX_DESC = 120
    const val MAX_BLOCK_DEPTH = 8
    const val MAX_STEPS = 4000
}

/**
 * A named, reusable piece of logic that belongs to a flow and travels with it.
 * A CONDITION block holds a condition group ([body] is the group as text) and answers yes or no.
 * An EXPRESSION block holds an expression ([body]) and may take up to [LogicLimits.MAX_PARAMS] values ([params]), which the body
 * uses by name, like a small function: block "inRange" with values x, lo, hi and body between(x, lo, hi), used as @inRange({n}, 1, 5).
 * Blocks are used from expressions as @name or @name(values), and from condition groups as a reference.
 */
data class LogicBlock(
    val name: String,
    val kind: BlockKind,
    val body: String,
    val params: List<String> = emptyList(),
    val description: String = ""
)

fun LogicBlock.toJson(): JSONObject = JSONObject().put("n", name).put("k", if (kind == BlockKind.CONDITION) "C" else "E").put("b", body)
    .apply {
        if (params.isNotEmpty()) put("p", JSONArray(params))
        if (description.isNotBlank()) put("d", description)
    }

fun logicToJson(list: List<LogicBlock>): JSONArray = JSONArray(list.map { it.toJson() })

/** Null when the object is not a usable block. Never throws. */
fun JSONObject.toLogicBlock(): LogicBlock? = runCatching {
    val n = optString("n")
    if (!FlowVars.isValidName(n)) return@runCatching null
    val kind = if (optString("k") == "C") BlockKind.CONDITION else BlockKind.EXPRESSION
    val p = optJSONArray("p")
    val params = if (p == null) emptyList() else (0 until p.length()).map { p.optString(it) }.filter { FlowVars.isValidName(it) }.distinct().take(LogicLimits.MAX_PARAMS)
    LogicBlock(n, kind, optString("b").take(LogicLimits.MAX_BODY), params, optString("d").take(LogicLimits.MAX_DESC))
}.getOrNull()

/** Reads a list of blocks, dropping unusable ones and repeated names (first wins). */
fun parseLogicBlocks(a: JSONArray?): List<LogicBlock> {
    if (a == null) return emptyList()
    val seen = HashSet<String>()
    val out = ArrayList<LogicBlock>()
    for (i in 0 until a.length()) {
        val b = a.optJSONObject(i)?.toLogicBlock() ?: continue
        if (seen.add(b.name.lowercase()) && out.size < LogicLimits.MAX_BLOCKS) out += b
    }
    return out
}

// ------------------------------------------------------------------------------------------------ groups

/** How a group joins its items. */
enum class GroupOp(val label: String) {
    ALL("All of these"),
    ANY("Any of these"),
    ONE("Exactly one of these"),
    MIN("At least some of these")
}

sealed class LogicNode { abstract val negate: Boolean }
/** A group of checks. [min] only matters for [GroupOp.MIN]. [negate] turns the group's answer around (NOT). */
data class GroupNode(val op: GroupOp, val items: List<LogicNode>, override val negate: Boolean = false, val min: Int = 1) : LogicNode()
/** One check: any condition except a group (groups nest as groups). */
data class LeafNode(val cond: Condition, override val negate: Boolean = false) : LogicNode()
/** A use of a reusable condition group (or a value-less expression block) of the flow. */
data class RefNode(val name: String, override val negate: Boolean = false) : LogicNode()

/** The tree of a condition group, as text. Limits keep a shared flow from carrying something huge. */
object ConditionTree {
    const val MAX_DEPTH = 6
    const val MAX_NODES = 40

    fun empty(op: GroupOp = GroupOp.ALL): GroupNode = GroupNode(op, emptyList())

    fun toJson(n: LogicNode): String = json(n).toString()

    private fun json(n: LogicNode): JSONObject {
        val o = JSONObject()
        when (n) {
            is GroupNode -> {
                o.put("g", n.op.name)
                if (n.op == GroupOp.MIN) o.put("m", n.min)
                o.put("i", JSONArray(n.items.map { json(it) }))
            }
            is LeafNode -> o.put("c", n.cond.toJson())
            is RefNode -> o.put("r", n.name)
        }
        if (n.negate) o.put("x", true)
        return o
    }

    /** Null when the text is not a readable group, is nested more than [MAX_DEPTH] deep, or has more than [MAX_NODES] parts. */
    fun parse(text: String): LogicNode? = runCatching {
        val count = intArrayOf(0)
        node(JSONObject(text), 0, count)
    }.getOrNull()

    private fun node(o: JSONObject, depth: Int, count: IntArray): LogicNode? {
        if (depth > MAX_DEPTH || ++count[0] > MAX_NODES) return null
        val neg = o.optBoolean("x", false)
        if (o.has("g")) {
            val op = runCatching { GroupOp.valueOf(o.getString("g")) }.getOrNull() ?: return null
            val arr = o.optJSONArray("i") ?: return null
            val items = ArrayList<LogicNode>()
            for (i in 0 until arr.length()) {
                val child = arr.optJSONObject(i) ?: return null
                items += node(child, depth + 1, count) ?: return null
            }
            return GroupNode(op, items, neg, o.optInt("m", 1))
        }
        if (o.has("r")) {
            val r = o.optString("r")
            return if (FlowVars.isValidName(r)) RefNode(r, neg) else null
        }
        val c = o.optJSONObject("c") ?: return null
        val cond = runCatching { c.toCondition() }.getOrNull() ?: return null
        if (cond.type == ConditionType.LOGIC) return null
        return LeafNode(cond, neg)
    }

    /** Every check in the tree, outermost first. */
    fun leaves(n: LogicNode): List<Condition> = when (n) {
        is LeafNode -> listOf(n.cond)
        is RefNode -> emptyList()
        is GroupNode -> n.items.flatMap { leaves(it) }
    }

    fun refs(n: LogicNode): List<String> = when (n) {
        is LeafNode -> emptyList()
        is RefNode -> listOf(n.name)
        is GroupNode -> n.items.flatMap { refs(it) }
    }

    /** The number of checks and references in the tree. */
    fun size(n: LogicNode): Int = when (n) {
        is LeafNode -> 1
        is RefNode -> 1
        is GroupNode -> n.items.sumOf { size(it) }
    }

    fun phrase(g: GroupNode): String {
        val k = g.items.size
        val base = when (g.op) {
            GroupOp.ALL -> "all of $k"
            GroupOp.ANY -> "any of $k"
            GroupOp.ONE -> "exactly one of $k"
            GroupOp.MIN -> "at least ${g.min} of $k"
        }
        return if (g.negate) "not $base" else base
    }
}

// ------------------------------------------------------------------------------------------------ evaluation

interface ScreenProbe {
    fun exists(label: String): Boolean
    fun text(label: String): String?
    fun activePackage(): String
}

/** What a check can see while it runs. The flow runner and the editor's "Try it" both provide one. */
interface ExprEnv {
    fun variable(name: String): String?
    fun typeOf(name: String): VarType? = null
    /** The screen, or null when the accessibility service is not connected. */
    fun screen(): ScreenProbe? = null
    fun block(name: String): LogicBlock? = null
    /** Answers a screen or variable condition. Never called with an expression or a group. */
    fun leaf(c: Condition): Boolean
}

class LogicResult(val value: Boolean, val note: String? = null)

/** A simple environment over plain maps, for tests and for "Try it" in the editor. With no [probe] any use of the screen counts as unavailable. */
class MapEnv(
    private val vars: Map<String, String>,
    private val types: (String) -> VarType? = { null },
    private val blocks: List<LogicBlock> = emptyList(),
    private val probe: ScreenProbe? = null
) : ExprEnv {
    override fun variable(name: String): String? = vars[name]
    override fun typeOf(name: String): VarType? = types(name)
    override fun screen(): ScreenProbe? = probe
    override fun block(name: String): LogicBlock? = blocks.firstOrNull { it.name == name }
    override fun leaf(c: Condition): Boolean {
        val op = FlowVars.opOf(c.type)
        if (op != null) return VarRules.test(op, c.value, vars, types)
        val p = probe ?: throw ScreenUnavailable()
        val v = FlowVars.expand(c.value, vars)
        return when (c.type) {
            ConditionType.ELEMENT_EXISTS -> p.exists(v)
            ConditionType.ELEMENT_MISSING -> !p.exists(v)
            ConditionType.TEXT_EQUALS -> p.text(v) == v
            ConditionType.TEXT_CONTAINS -> p.text(v)?.contains(v, true) == true
            ConditionType.APP_ACTIVE -> p.activePackage() == c.value.ifBlank { vars["app"].orEmpty() }
            else -> false
        }
    }
}

/** One evaluation. It carries the budget (steps and block depth) so blocks that call each other cannot run away. */
internal class Run(private val env: ExprEnv) {
    private var steps = 0
    private var depth = 0
    private val scopes = ArrayList<Map<String, Val>>()
    private val parsed = HashMap<String, ExprParse>()
    private val trees = HashMap<String, LogicNode?>()

    private fun tick() { if (++steps > LogicLimits.MAX_STEPS) throw ExprError("That check does too much work.") }

    // ---- conversions

    private fun str(v: Val): String = Expr.str(v)
    private fun numOrNull(v: Val): Double? = when (v) {
        is Val.Num -> v.v
        is Val.Str -> VarRules.parseNumber(v.v)
        is Val.Bool -> null
    }
    private fun num(v: Val): Double = numOrNull(v) ?: throw ExprError("A number was expected.")
    private fun boolOrNull(v: Val): Boolean? = when (v) {
        is Val.Bool -> v.v
        is Val.Str -> VarRules.parseBool(v.v)
        is Val.Num -> if (v.v == 1.0) true else if (v.v == 0.0) false else null
    }
    private fun bool(v: Val): Boolean = boolOrNull(v) ?: throw ExprError("Yes or no was expected (a value that is not set yet counts as neither).")
    private fun number(d: Double): Val {
        if (d.isNaN() || d.isInfinite()) throw ExprError("The result is not a number.")
        return Val.Num(d)
    }

    // ---- reading

    private fun readVar(n: NVar): Val {
        val param = scopes.lastOrNull()?.get(n.name)
        if (param != null) {
            if (n.chain.isEmpty()) return param
            return Val.Str(Transforms.apply(str(param), n.chain) ?: throw ExprError("A transform on ${n.name} could not be applied."))
        }
        val raw = env.variable(n.name).orEmpty()
        if (n.chain.isNotEmpty()) return Val.Str(Transforms.apply(raw, n.chain) ?: throw ExprError("A transform on {${n.name}} could not be applied."))
        return when (env.typeOf(n.name)) {
            VarType.NUMBER -> VarRules.parseNumber(raw)?.let { Val.Num(it) } ?: Val.Str(raw)
            VarType.BOOLEAN -> VarRules.parseBool(raw)?.let { Val.Bool(it) } ?: Val.Str(raw)
            else -> Val.Str(raw)
        }
    }

    private fun probe(): ScreenProbe = env.screen() ?: throw ScreenUnavailable()

    // ---- comparing

    private fun equal(a: Val, b: Val): Boolean {
        if (a is Val.Bool || b is Val.Bool) {
            val x = boolOrNull(a); val y = boolOrNull(b)
            return x != null && y != null && x == y
        }
        val na = numOrNull(a); val nb = numOrNull(b)
        if (na != null && nb != null) return na == nb
        return str(a).trim().equals(str(b).trim(), ignoreCase = true)
    }

    private val timeRx = Regex("^(\\d{1,2}):(\\d{2})$")
    private fun date(s: String): LocalDate? = runCatching { LocalDate.parse(s.trim()) }.getOrNull()
    private fun minutes(s: String): Int? {
        val m = timeRx.matchEntire(s.trim()) ?: return null
        val h = m.groupValues[1].toInt(); val mi = m.groupValues[2].toInt()
        return if (h in 0..23 && mi in 0..59) h * 60 + mi else null
    }

    /** Which comes first, or null when the two cannot be put in order (then every ordering test is No, like before). */
    private fun order(a: Val, b: Val): Int? {
        val na = numOrNull(a); val nb = numOrNull(b)
        if (na != null && nb != null) return na.compareTo(nb)
        val sa = str(a); val sb = str(b)
        val da = date(sa); val db = date(sb)
        if (da != null && db != null) return da.compareTo(db)
        val ma = minutes(sa); val mb = minutes(sb)
        if (ma != null && mb != null) return ma.compareTo(mb)
        return null
    }

    // ---- expressions

    fun evalExpr(src: String): Val {
        val p = parsed.getOrPut(src) { Expr.parse(src) }
        val node = p.node ?: throw ExprError(p.error ?: "The expression is not written correctly.")
        return eval(node)
    }

    private fun eval(n: ExprNode): Val {
        tick()
        return when (n) {
            is NLit -> n.v
            is NVar -> readVar(n)
            is NUn -> if (n.op == "!") Val.Bool(!bool(eval(n.e))) else number(-num(eval(n.e)))
            is NBin -> binary(n)
            is NCall -> call(n)
            is NBlock -> callBlock(n.name, n.args.map { eval(it) })
        }
    }

    private fun binary(n: NBin): Val {
        if (n.op == "||") return Val.Bool(bool(eval(n.l)) || bool(eval(n.r)))
        if (n.op == "&&") return Val.Bool(bool(eval(n.l)) && bool(eval(n.r)))
        val a = eval(n.l); val b = eval(n.r)
        return when (n.op) {
            "==" -> Val.Bool(equal(a, b))
            "!=" -> Val.Bool(!equal(a, b))
            "<" -> Val.Bool(order(a, b)?.let { it < 0 } ?: false)
            "<=" -> Val.Bool(order(a, b)?.let { it <= 0 } ?: false)
            ">" -> Val.Bool(order(a, b)?.let { it > 0 } ?: false)
            ">=" -> Val.Bool(order(a, b)?.let { it >= 0 } ?: false)
            "+" -> {
                val x = numOrNull(a); val y = numOrNull(b)
                if (x != null && y != null) number(x + y) else Val.Str((str(a) + str(b)).take(FlowVars.MAX_VALUE))
            }
            "-" -> number(num(a) - num(b))
            "*" -> number(num(a) * num(b))
            "/" -> { val d = num(b); if (d == 0.0) throw ExprError("Cannot divide by zero."); number(num(a) / d) }
            "%" -> { val d = num(b); if (d == 0.0) throw ExprError("Cannot divide by zero."); number(num(a) % d) }
            else -> throw ExprError("Unknown operator.")
        }
    }

    private fun call(n: NCall): Val {
        if (n.name == "if") return if (bool(eval(n.args[0]))) eval(n.args[1]) else eval(n.args[2])
        val a = n.args.map { eval(it) }
        return when (n.name) {
            "contains" -> Val.Bool(str(a[1]).isNotEmpty() && str(a[0]).contains(str(a[1]), ignoreCase = true))
            "startswith" -> Val.Bool(str(a[1]).isNotEmpty() && str(a[0]).startsWith(str(a[1]), ignoreCase = true))
            "endswith" -> Val.Bool(str(a[1]).isNotEmpty() && str(a[0]).endsWith(str(a[1]), ignoreCase = true))
            "matches" -> Val.Bool(SafeRegex.fullMatch(str(a[1]), str(a[0])) ?: throw ExprError("The pattern could not be used."))
            "isempty" -> Val.Bool(str(a[0]).trim().isEmpty())
            "between" -> {
                val x = num(a[0]); val lo = num(a[1]); val hi = num(a[2])
                Val.Bool(x >= minOf(lo, hi) && x <= maxOf(lo, hi))
            }
            "oneof" -> Val.Bool(a.drop(1).any { equal(a[0], it) })
            "min" -> number(a.minOf { num(it) })
            "max" -> number(a.maxOf { num(it) })
            "num" -> {
                val d = VarRules.extractNumber(str(a[0]))
                if (d == null) Val.Str("") else number(d)
            }
            "bool" -> Val.Bool(bool(a[0]))
            "str" -> Val.Str(str(a[0]).take(FlowVars.MAX_VALUE))
            "hour", "minute" -> {
                val t = if (a.isEmpty()) env.variable("time").orEmpty() else str(a[0])
                val m = minutes(t) ?: throw ExprError("${n.name}() needs a time like 07:30.")
                number((if (n.name == "hour") m / 60 else m % 60).toDouble())
            }
            "dow", "day", "month" -> {
                val d = date(if (a.isEmpty()) env.variable("date").orEmpty() else str(a[0])) ?: throw ExprError("${n.name}() needs a date like 2026-12-31.")
                val part = when (n.name) { "dow" -> d.dayOfWeek.value; "day" -> d.dayOfMonth; else -> d.monthValue }
                number(part.toDouble())
            }
            "onscreen" -> Val.Bool(probe().exists(str(a[0])))
            "screentext" -> Val.Str((probe().text(str(a[0])) ?: "").take(FlowVars.MAX_VALUE))
            "appactive" -> {
                val want = if (a.isEmpty()) env.variable("app").orEmpty() else str(a[0])
                Val.Bool(want.isNotEmpty() && probe().activePackage() == want)
            }
            else -> Val.Str(Transforms.applyOne(n.name, str(a[0]), a.drop(1).map { str(it) }) ?: throw ExprError("${n.name}() could not be applied."))
        }
    }

    // ---- blocks

    private fun callBlock(name: String, args: List<Val>): Val {
        val b = env.block(name) ?: throw ExprError("There is no logic block called @${name.take(24)}.")
        if (args.size != b.params.size) throw ExprError("@${b.name} needs ${b.params.size} value(s).")
        if (depth >= LogicLimits.MAX_BLOCK_DEPTH) throw ExprError("Logic blocks call each other too deeply.")
        depth++
        try {
            if (b.kind == BlockKind.EXPRESSION) {
                val p = parsed.getOrPut(b.body) { Expr.parse(b.body) }
                val node = p.node ?: throw ExprError("@${b.name} is not written correctly.")
                scopes.add(b.params.zip(args).toMap())
                try { return eval(node) } finally { scopes.removeAt(scopes.size - 1) }
            } else {
                val t = trees.getOrPut(b.body) { ConditionTree.parse(b.body) } ?: throw ExprError("@${b.name} could not be read.")
                scopes.add(emptyMap())
                try { return Val.Bool(evalTree(t)) } finally { scopes.removeAt(scopes.size - 1) }
            }
        } finally {
            depth--
        }
    }

    // ---- groups

    fun evalTree(n: LogicNode): Boolean {
        tick()
        val r = when (n) {
            is LeafNode -> evalCondition(n.cond)
            is RefNode -> bool(callBlock(n.name, emptyList()))
            is GroupNode -> group(n)
        }
        return if (n.negate) !r else r
    }

    private fun group(g: GroupNode): Boolean {
        if (g.items.isEmpty()) return false
        return when (g.op) {
            GroupOp.ALL -> g.items.all { evalTree(it) }
            GroupOp.ANY -> g.items.any { evalTree(it) }
            GroupOp.ONE -> {
                var yes = 0
                for (item in g.items) { if (evalTree(item)) yes++; if (yes > 1) break }
                yes == 1
            }
            GroupOp.MIN -> {
                val need = g.min.coerceAtLeast(1)
                var yes = 0
                var left = g.items.size
                for (item in g.items) {
                    if (yes >= need || yes + left < need) break
                    if (evalTree(item)) yes++
                    left--
                }
                yes >= need
            }
        }
    }

    fun evalCondition(c: Condition): Boolean {
        tick()
        return when (c.type) {
            ConditionType.EXPR -> bool(evalExpr(c.value))
            ConditionType.LOGIC -> evalTree(ConditionTree.parse(c.value) ?: throw ExprError("The condition group could not be read."))
            else -> {
                // a check on the screen cannot be answered without the screen, and "not on screen" must not turn into Yes just because it is unavailable
                if (c.type.isScreenCheck && env.screen() == null) throw ScreenUnavailable()
                env.leaf(c)
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ the engine

class LogicIssue(val message: String, val blocking: Boolean = true)

object Logic {
    // ---- running

    /** Answers any condition, including expressions and groups. A problem makes the answer No and says why in [LogicResult.note]. */
    fun evaluate(c: Condition, env: ExprEnv): LogicResult = try {
        LogicResult(Run(env).evalCondition(c))
    } catch (e: ScreenUnavailable) {
        LogicResult(false, "The screen is not available, so this check counted as No.")
    } catch (e: ExprError) {
        LogicResult(false, e.message ?: "The check could not be worked out, so it counted as No.")
    } catch (e: StackOverflowError) {
        LogicResult(false, "The check is too deeply nested, so it counted as No.")
    }

    /** The value of an expression as text (yes/no shows as true/false). The first is null, with a note in the second, when it could not be worked out. */
    fun value(src: String, env: ExprEnv): Pair<String?, String?> = try {
        val v = Run(env).evalExpr(src)
        Pair<String?, String?>(Expr.str(v).take(FlowVars.MAX_VALUE), null)
    } catch (e: ScreenUnavailable) {
        Pair<String?, String?>(null, "The screen is not available.")
    } catch (e: ExprError) {
        Pair<String?, String?>(null, e.message ?: "The expression could not be worked out.")
    } catch (e: StackOverflowError) {
        Pair<String?, String?>(null, "The expression is too deeply nested.")
    }

    // ---- what a check touches

    private fun block(blocks: List<LogicBlock>, name: String): LogicBlock? = blocks.firstOrNull { it.name == name }

    fun needsScreen(c: Condition, blocks: List<LogicBlock>): Boolean = condNeedsScreen(c, blocks, HashSet())

    private fun condNeedsScreen(c: Condition, blocks: List<LogicBlock>, seen: MutableSet<String>): Boolean = when {
        c.type.isScreenCheck -> true
        c.type.isVariableCheck -> false
        c.type == ConditionType.EXPR -> exprNeedsScreen(c.value, blocks, seen)
        else -> ConditionTree.parse(c.value)?.let { treeNeedsScreen(it, blocks, seen) } ?: false
    }

    private fun exprNeedsScreen(src: String, blocks: List<LogicBlock>, seen: MutableSet<String>): Boolean {
        val p = Expr.parse(src)
        if (!p.ok) return false
        return p.info.usesScreen || p.info.blocks.any { blockNeedsScreen(it, blocks, seen) }
    }

    private fun blockNeedsScreen(name: String, blocks: List<LogicBlock>, seen: MutableSet<String>): Boolean {
        if (!seen.add(name)) return false
        val b = block(blocks, name) ?: return false
        return when (b.kind) {
            BlockKind.EXPRESSION -> exprNeedsScreen(b.body, blocks, seen)
            BlockKind.CONDITION -> ConditionTree.parse(b.body)?.let { treeNeedsScreen(it, blocks, seen) } ?: false
        }
    }

    private fun treeNeedsScreen(n: LogicNode, blocks: List<LogicBlock>, seen: MutableSet<String>): Boolean = when (n) {
        is LeafNode -> condNeedsScreen(n.cond, blocks, seen)
        is RefNode -> blockNeedsScreen(n.name, blocks, seen)
        is GroupNode -> n.items.any { treeNeedsScreen(it, blocks, seen) }
    }

    /** Variable names a condition reads, including through the blocks it uses (a block's own values are not counted). */
    fun varsIn(c: Condition, blocks: List<LogicBlock>): Set<String> {
        val out = LinkedHashSet<String>()
        collect(c, blocks, out, HashSet())
        return out
    }

    fun varsInExpr(src: String, blocks: List<LogicBlock>): Set<String> = varsIn(Condition(ConditionType.EXPR, src), blocks)

    /** True when an expression reads text from the screen (directly or through a block), so what it gives counts as read from the screen. */
    fun readsScreenText(src: String, blocks: List<LogicBlock>): Boolean = exprReadsText(src, blocks, HashSet())

    private fun exprReadsText(src: String, blocks: List<LogicBlock>, seen: MutableSet<String>): Boolean {
        val p = Expr.parse(src)
        if (!p.ok) return false
        if (p.info.readsScreenText) return true
        for (name in p.info.blocks) {
            if (!seen.add(name)) continue
            val b = block(blocks, name) ?: continue
            if (b.kind == BlockKind.EXPRESSION && exprReadsText(b.body, blocks, seen)) return true
        }
        return false
    }

    private fun collect(c: Condition, blocks: List<LogicBlock>, out: MutableSet<String>, seen: MutableSet<String>) {
        if (c.type.isVariableCheck) {
            val sp = FlowVars.split(c.value)
            if (sp != null) { out.add(sp.first); out.addAll(FlowVars.names(sp.second)) }
        } else if (c.type == ConditionType.EXPR) {
            collectExpr(c.value, blocks, out, seen, emptySet())
        } else if (c.type == ConditionType.LOGIC) {
            val t = ConditionTree.parse(c.value)
            if (t != null) collectTree(t, blocks, out, seen)
        } else {
            out.addAll(FlowVars.names(c.value))
        }
    }

    private fun collectExpr(src: String, blocks: List<LogicBlock>, out: MutableSet<String>, seen: MutableSet<String>, own: Set<String>) {
        val p = Expr.parse(src)
        if (!p.ok) return
        out.addAll(p.info.vars.filter { it !in own })
        p.info.blocks.forEach { collectBlock(it, blocks, out, seen) }
    }

    private fun collectBlock(name: String, blocks: List<LogicBlock>, out: MutableSet<String>, seen: MutableSet<String>) {
        if (!seen.add(name)) return
        val b = block(blocks, name) ?: return
        if (b.kind == BlockKind.EXPRESSION) collectExpr(b.body, blocks, out, seen, b.params.toSet())
        else ConditionTree.parse(b.body)?.let { collectTree(it, blocks, out, seen) }
    }

    private fun collectTree(n: LogicNode, blocks: List<LogicBlock>, out: MutableSet<String>, seen: MutableSet<String>) {
        when (n) {
            is LeafNode -> collect(n.cond, blocks, out, seen)
            is RefNode -> collectBlock(n.name, blocks, out, seen)
            is GroupNode -> n.items.forEach { collectTree(it, blocks, out, seen) }
        }
    }

    // ---- wording

    /** A short plain-words name for a condition, for titles and lists. Never contains a value read from the screen. */
    fun title(c: Condition): String = when (c.type) {
        ConditionType.LOGIC -> {
            val t = ConditionTree.parse(c.value)
            if (t is GroupNode) "Condition group: ${ConditionTree.phrase(t)}" else "Condition group"
        }
        ConditionType.EXPR -> "Expression" + (c.value.trim().takeIf { it.isNotEmpty() }?.let { ": ${it.take(40)}" } ?: "")
        else -> c.type.label + (c.value.takeIf { it.isNotBlank() }?.let { ": ${it.take(40)}" } ?: "")
    }

    // ---- checking, before a run

    /** Problems with one condition. A blocking problem stops the flow from being switched on, a non-blocking one is a warning. */
    fun issues(c: Condition, targetPackage: String, blocks: List<LogicBlock>): List<LogicIssue> {
        val out = ArrayList<LogicIssue>()
        when (c.type) {
            ConditionType.EXPR -> exprIssues(c.value, blocks, out, "", true)
            ConditionType.LOGIC -> {
                val t = ConditionTree.parse(c.value)
                if (t == null) out.add(LogicIssue("The condition group could not be read. Open it and set it up again."))
                else treeIssues(t, targetPackage, blocks, out, "", cyclic(blocks))
            }
            else -> primitiveIssues(c, targetPackage, out, "")
        }
        return out
    }

    private fun rangeOk(ex: String): Boolean {
        if (FlowVars.range(ex) != null) return true
        val parts = ex.split("..")
        if (parts.size != 2) return false
        val a = parts[0].trim(); val b = parts[1].trim()
        if (a.isEmpty() || b.isEmpty()) return false
        return listOf(VarType.DATE, VarType.TIME).any { t -> VarRules.normalise(t, a).ok && VarRules.normalise(t, b).ok }
    }

    private fun primitiveIssues(c: Condition, pkg: String, out: MutableList<LogicIssue>, prefix: String) {
        if (c.type.isVariableCheck) {
            val sp = FlowVars.split(c.value)
            if (sp == null) { out.add(LogicIssue(prefix + "Enter a variable name and the value to compare it with.")); return }
            val ex = sp.second
            val literal = !ex.contains('{')
            if (c.type == ConditionType.VAR_BETWEEN && literal && !rangeOk(ex)) out.add(LogicIssue(prefix + "Enter the range as two values, like 10..20."))
            if (c.type == ConditionType.VAR_MATCHES && literal) SafeRegex.check(ex)?.let { out.add(LogicIssue(prefix + it)) }
            if (c.type == ConditionType.VAR_IN_LIST && ex.isBlank()) out.add(LogicIssue(prefix + "Enter the values to look for, separated by commas."))
            if ((c.type == ConditionType.VAR_STARTS_WITH || c.type == ConditionType.VAR_ENDS_WITH || c.type == ConditionType.VAR_NOT_CONTAINS) && ex.isBlank())
                out.add(LogicIssue(prefix + "Enter the text to look for."))
            FlowVars.transformProblems(ex).forEach { out.add(LogicIssue(prefix + it)) }
        } else if (c.type != ConditionType.APP_ACTIVE && c.value.isBlank()) {
            out.add(LogicIssue(prefix + "Enter the label or text to check."))
        }
        if (c.type == ConditionType.APP_ACTIVE && c.value.isBlank() && pkg.isBlank()) out.add(LogicIssue(prefix + "Choose which app to check."))
    }

    private val yesNoFns = setOf("contains", "startswith", "endswith", "matches", "isempty", "between", "oneof", "onscreen", "appactive", "bool", "if")
    private val arithmetic = setOf("+", "-", "*", "/", "%")

    private fun exprIssues(src: String, blocks: List<LogicBlock>, out: MutableList<LogicIssue>, prefix: String, yesNo: Boolean) {
        val p = Expr.parse(src)
        val node = p.node
        if (node == null) {
            val where = if (p.pos >= 0) " (at character ${p.pos + 1})" else ""
            out.add(LogicIssue(prefix + (p.error ?: "The expression is not written correctly.") + where))
            return
        }
        for (call in Expr.calls(node)) {
            val b = block(blocks, call.name)
            if (b == null) out.add(LogicIssue(prefix + "@${call.name} is not set up in this flow."))
            else if (b.params.size != call.args.size) out.add(LogicIssue(prefix + "@${call.name} needs ${b.params.size} value(s) but gets ${call.args.size}."))
        }
        if (yesNo) {
            val notYesNo = when (node) {
                is NLit -> node.v !is Val.Bool
                is NBin -> node.op in arithmetic
                is NUn -> node.op == "neg"
                is NCall -> node.name !in yesNoFns
                else -> false
            }
            if (notYesNo) out.add(LogicIssue(prefix + "A check needs a yes or no answer. Compare the result, like (…) > 3."))
        }
    }

    private fun treeIssues(n: LogicNode, pkg: String, blocks: List<LogicBlock>, out: MutableList<LogicIssue>, prefix: String, cycles: Set<String>) {
        if (n is GroupNode) {
            if (n.items.isEmpty()) out.add(LogicIssue(prefix + "A group has nothing in it, so it always counts as No."))
            if (n.op == GroupOp.MIN && (n.min < 1 || n.min > n.items.size)) out.add(LogicIssue(prefix + "\"At least ${n.min}\" does not fit a group of ${n.items.size}."))
            n.items.forEach { treeIssues(it, pkg, blocks, out, prefix, cycles) }
        } else if (n is LeafNode) {
            if (n.cond.type == ConditionType.EXPR) exprIssues(n.cond.value, blocks, out, prefix, true)
            else if (n.cond.type == ConditionType.LOGIC) out.add(LogicIssue(prefix + "A group cannot be placed inside a check. Add it as a group instead."))
            else primitiveIssues(n.cond, pkg, out, prefix)
        } else if (n is RefNode) {
            val b = block(blocks, n.name)
            if (b == null) out.add(LogicIssue(prefix + "@${n.name} is not set up in this flow."))
            else if (b.params.isNotEmpty()) out.add(LogicIssue(prefix + "@${n.name} needs values, so it cannot be used as a check here."))
            else if (n.name in cycles) out.add(LogicIssue(prefix + "@${n.name} is part of a circle of blocks that use each other."))
        }
    }

    // ---- checking the blocks themselves

    private fun deps(b: LogicBlock): Set<String> =
        if (b.kind == BlockKind.EXPRESSION) Expr.parse(b.body).info.blocks
        else ConditionTree.parse(b.body)?.let { treeDeps(it) } ?: emptySet()

    private fun treeDeps(n: LogicNode): Set<String> = when (n) {
        is LeafNode -> if (n.cond.type == ConditionType.EXPR) Expr.parse(n.cond.value).info.blocks else emptySet()
        is RefNode -> setOf(n.name)
        is GroupNode -> n.items.flatMapTo(LinkedHashSet<String>()) { treeDeps(it) }
    }

    /** Names of blocks that (directly or through others) use themselves. Using each other in a circle can never finish, so it is refused. */
    fun cyclic(blocks: List<LogicBlock>): Set<String> {
        val graph = blocks.associate { it.name to deps(it) }
        val out = LinkedHashSet<String>()
        for (start in graph.keys) {
            val seen = HashSet<String>()
            val stack = ArrayDeque<String>()
            graph[start].orEmpty().forEach { stack.addLast(it) }
            var loops = false
            while (stack.isNotEmpty() && !loops) {
                val cur = stack.removeLast()
                if (cur == start) { loops = true; continue }
                if (!seen.add(cur)) continue
                graph[cur].orEmpty().forEach { stack.addLast(it) }
            }
            if (loops) out.add(start)
        }
        return out
    }

    /** Problems in the flow's blocks (names, values, bodies, circles). Blocks that nothing uses are a warning. */
    fun blockIssues(blocks: List<LogicBlock>, used: Set<String> = emptySet()): List<LogicIssue> {
        val out = ArrayList<LogicIssue>()
        if (blocks.size > LogicLimits.MAX_BLOCKS) out.add(LogicIssue("A flow can have at most ${LogicLimits.MAX_BLOCKS} logic blocks."))
        val names = HashSet<String>()
        val cycles = cyclic(blocks)
        if (cycles.isNotEmpty()) out.add(LogicIssue("Logic blocks ${cycles.joinToString(", ") { "@$it" }} use each other in a circle. Break the circle."))
        for (b in blocks) {
            val tag = "@${b.name}: "
            if (!FlowVars.isValidName(b.name)) out.add(LogicIssue(tag + "The name must start with a letter and use letters, digits or _."))
            if (!names.add(b.name.lowercase())) out.add(LogicIssue(tag + "Another block has the same name."))
            if (b.params.size > LogicLimits.MAX_PARAMS) out.add(LogicIssue(tag + "At most ${LogicLimits.MAX_PARAMS} values."))
            if (b.params.any { !FlowVars.isValidName(it) } || b.params.distinct().size != b.params.size) out.add(LogicIssue(tag + "Value names must be different and start with a letter."))
            if (b.body.length > LogicLimits.MAX_BODY) out.add(LogicIssue(tag + "It is longer than ${LogicLimits.MAX_BODY} characters."))
            if (b.kind == BlockKind.EXPRESSION) {
                exprIssues(b.body, blocks, out, tag, false)
            } else {
                if (b.params.isNotEmpty()) out.add(LogicIssue(tag + "A condition group takes no values."))
                val t = ConditionTree.parse(b.body)
                if (t == null) out.add(LogicIssue(tag + "The group could not be read."))
                else treeIssues(t, "", blocks, out, tag, cycles)
            }
            if (b.name !in used) out.add(LogicIssue(tag + "Nothing uses this block.", false))
        }
        return out
    }

    /** Names of blocks that the given conditions and expression texts use (directly or through other blocks). */
    fun usedBlocks(conditions: List<Condition>, expressions: List<String>, blocks: List<LogicBlock>): Set<String> {
        val direct = LinkedHashSet<String>()
        fun fromExpr(src: String) { direct.addAll(Expr.parse(src).info.blocks) }
        for (c in conditions) {
            if (c.type == ConditionType.EXPR) fromExpr(c.value)
            else if (c.type == ConditionType.LOGIC) {
                val t = ConditionTree.parse(c.value)
                if (t != null) {
                    direct.addAll(ConditionTree.refs(t))
                    ConditionTree.leaves(t).filter { it.type == ConditionType.EXPR }.forEach { fromExpr(it.value) }
                }
            }
        }
        expressions.forEach { fromExpr(it) }
        val all = LinkedHashSet<String>()
        val stack = ArrayDeque<String>()
        direct.forEach { stack.addLast(it) }
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            if (!all.add(cur)) continue
            block(blocks, cur)?.let { b -> deps(b).forEach { d -> stack.addLast(d) } }
        }
        return all
    }

    // ---- renaming a variable

    private fun renamePrimitive(c: Condition, from: String, to: String): Condition {
        if (c.type.isVariableCheck) {
            val sp = FlowVars.split(c.value) ?: return c
            return c.copy(value = (if (sp.first == from) to else sp.first) + "=" + FlowVars.rename(sp.second, from, to))
        }
        return c.copy(value = FlowVars.rename(c.value, from, to))
    }

    /** The condition with every use of variable [from] changed to [to]. Works for every kind, including expressions and groups. */
    fun renameVar(c: Condition, from: String, to: String): Condition = when (c.type) {
        ConditionType.EXPR -> c.copy(value = Expr.rename(c.value, from, to))
        ConditionType.LOGIC -> {
            val t = ConditionTree.parse(c.value)
            if (t == null) c else c.copy(value = ConditionTree.toJson(renameTree(t, from, to)))
        }
        else -> renamePrimitive(c, from, to)
    }

    private fun renameTree(n: LogicNode, from: String, to: String): LogicNode = when (n) {
        is LeafNode -> n.copy(cond = renameVar(n.cond, from, to))
        is RefNode -> n
        is GroupNode -> n.copy(items = n.items.map { renameTree(it, from, to) })
    }

    fun renameInBlock(b: LogicBlock, from: String, to: String): LogicBlock {
        if (b.kind == BlockKind.EXPRESSION) return b.copy(body = Expr.rename(b.body, from, to, b.params.toSet()))
        val t = ConditionTree.parse(b.body) ?: return b
        return b.copy(body = ConditionTree.toJson(renameTree(t, from, to)))
    }
}

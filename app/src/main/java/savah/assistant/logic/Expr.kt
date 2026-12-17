package savah.assistant.logic

import savah.assistant.core.FlowVars
import savah.assistant.vars.VarRules

/** A problem in an expression. The message never contains a variable's value. */
class ExprError(message: String, val pos: Int = -1) : Exception(message)

/** Raised when a check needs the screen and the accessibility service is not connected. The whole check then counts as No. */
class ScreenUnavailable : Exception("The screen is not available")

/** A value in an expression. Variables arrive as text; their declared type (when they have one) decides how they are read. */
sealed class Val {
    data class Num(val v: Double) : Val()
    data class Str(val v: String) : Val()
    data class Bool(val v: Boolean) : Val()
}

// ------------------------------------------------------------------------------------------------ the tree

sealed class ExprNode
class NLit(val v: Val) : ExprNode()
class NVar(val name: String, val chain: String, val pos: Int) : ExprNode()
class NUn(val op: String, val e: ExprNode) : ExprNode()
class NBin(val op: String, val l: ExprNode, val r: ExprNode) : ExprNode()
class NCall(val name: String, val args: List<ExprNode>, val pos: Int) : ExprNode()
class NBlock(val name: String, val args: List<ExprNode>, val pos: Int) : ExprNode()

/** What an expression touches, found without running it. */
class ExprInfo(
    /** Variable names it reads (a block's own values are not counted). */
    val vars: Set<String>,
    /** Logic blocks it calls, as @name. */
    val blocks: Set<String>,
    /** True when it looks at the screen (onScreen, screenText, appActive). */
    val usesScreen: Boolean,
    /** True when it reads text from the screen, so its result counts as read from the screen. */
    val readsScreenText: Boolean
)

class ExprParse(val node: ExprNode?, val error: String?, val pos: Int, val info: ExprInfo) {
    val ok: Boolean get() = node != null
}

/**
 * The expression language of Savah: true/false conditions and values worked out from variables.
 *
 *     {count} > 3 and ({status} == "done" or contains({title}, "ok"))
 *     between(hour(), 9, 16) and dow() <= 5
 *     ({price|num} * {qty}) * 1.2
 *     onScreen("Continue") and not isEmpty({user})
 *
 * Variables are written {name} (with optional |transforms) or just name. Text goes in "double" or 'single' quotes and is taken
 * exactly as typed (braces inside quotes are not variables). Operators, tightest first: unary minus, * / %, + -, comparisons
 * == != < <= > >=, not, and, or (the words and, or, not work as well as && || !). A single = means ==. Like Python, "not a == b" means
 * not (a == b). Numbers compare as numbers when both sides are numbers; dates (2026-12-31) and times (07:30) compare by when they are;
 * other text compares ignoring case. A problem while running (dividing by zero, a number that is not a number) makes the check No.
 * Limits: [MAX_LEN] characters, [MAX_TOKENS] tokens, [MAX_NODES] parts, [MAX_DEPTH] levels. Pure Kotlin, unit-tested.
 */
object Expr {
    const val MAX_LEN = 400
    const val MAX_TOKENS = 300
    const val MAX_NODES = 150
    const val MAX_DEPTH = 24

    /** A function that is not one of the text transforms. [min] and [max] count its values. */
    class Fn(val min: Int, val max: Int, val hint: String)

    val SPECIAL: Map<String, Fn> = linkedMapOf(
        "if" to Fn(3, 3, "if(test, then, else)"),
        "contains" to Fn(2, 2, "contains(text, part)"),
        "startswith" to Fn(2, 2, "startsWith(text, start)"),
        "endswith" to Fn(2, 2, "endsWith(text, end)"),
        "matches" to Fn(2, 2, "matches(text, pattern): the whole text fits the pattern"),
        "isempty" to Fn(1, 1, "isEmpty(text)"),
        "between" to Fn(3, 3, "between(number, low, high), both ends included"),
        "oneof" to Fn(2, 16, "oneOf(value, a, b, ...)"),
        "min" to Fn(2, 8, "min(a, b, ...)"),
        "max" to Fn(2, 8, "max(a, b, ...)"),
        "num" to Fn(1, 1, "num(text): the one number inside text"),
        "bool" to Fn(1, 1, "bool(text): yes/no/true/false/on/off/1/0"),
        "str" to Fn(1, 1, "str(value)"),
        "hour" to Fn(0, 1, "hour(): hour now, or of a time"),
        "minute" to Fn(0, 1, "minute(): minute now, or of a time"),
        "dow" to Fn(0, 1, "dow(): weekday today, 1 Monday to 7 Sunday, or of a date"),
        "day" to Fn(0, 1, "day(): day of the month, today or of a date"),
        "month" to Fn(0, 1, "month(): month today, or of a date"),
        "onscreen" to Fn(1, 1, "onScreen(label): the element is on screen"),
        "screentext" to Fn(1, 1, "screenText(label): the text of an element"),
        "appactive" to Fn(0, 1, "appActive(): the flow's app (or the one you name) is in front")
    )
    internal val SCREEN_FNS = setOf("onscreen", "screentext", "appactive")

    /** The arity of a function by lower-case name, or null when there is no such function. */
    fun arity(name: String): Pair<Int, Int>? {
        SPECIAL[name]?.let { return it.min to it.max }
        val t = Transforms.spec(name) ?: return null
        return (1 + t.min) to (1 + t.max)
    }

    // ------------------------------------------------------------------ lexer

    internal enum class T { NUM, STR, ID, VAR, OP, LP, RP, COMMA, AT, END }
    internal class Tok(val t: T, val s: String, val pos: Int, val end: Int, val num: Double = 0.0)

    private val BRACED = Regex("^([A-Za-z][A-Za-z0-9_]{0,23})((?:\\|[^{}|]*)*)$")

    internal fun lex(src: String): List<Tok> {
        if (src.length > MAX_LEN) throw ExprError("The expression is longer than $MAX_LEN characters.")
        val out = ArrayList<Tok>()
        var i = 0
        fun add(t: Tok) { if (out.size >= MAX_TOKENS) throw ExprError("The expression is too long.", t.pos); out += t }
        while (i < src.length) {
            val c = src[i]
            when {
                c == ' ' || c == '\t' || c == '\n' || c == '\r' -> i++
                c in '0'..'9' || (c == '.' && i + 1 < src.length && src[i + 1] in '0'..'9') -> {
                    val st = i
                    while (i < src.length && (src[i] in '0'..'9' || src[i] == '.')) i++
                    val d = src.substring(st, i).toDoubleOrNull() ?: throw ExprError("That is not a number.", st)
                    add(Tok(T.NUM, src.substring(st, i), st, i, d))
                }
                c == '"' || c == '\'' -> {
                    val st = i; i++
                    val sb = StringBuilder()
                    var closed = false
                    while (i < src.length) {
                        val ch = src[i]
                        if (ch == '\\' && i + 1 < src.length) {
                            val nx = src[i + 1]
                            sb.append(when (nx) { 'n' -> '\n'; 't' -> '\t'; else -> nx }); i += 2
                        } else if (ch == c) { closed = true; i++; break }
                        else { sb.append(ch); i++ }
                    }
                    if (!closed) throw ExprError("A quote was opened but never closed.", st)
                    add(Tok(T.STR, sb.toString(), st, i))
                }
                c == '{' -> {
                    val st = i
                    val close = src.indexOf('}', i)
                    if (close < 0) throw ExprError("A { was opened but never closed.", st)
                    val inner = src.substring(i + 1, close)
                    if (!BRACED.matches(inner)) throw ExprError("Write a variable as {name} or {name|transform}.", st)
                    i = close + 1
                    add(Tok(T.VAR, inner, st, i))
                }
                c.isLetter() || c == '_' -> {
                    val st = i
                    while (i < src.length && (src[i].isLetterOrDigit() || src[i] == '_')) i++
                    val w = src.substring(st, i)
                    when (w.lowercase()) {
                        "and" -> add(Tok(T.OP, "&&", st, i))
                        "or" -> add(Tok(T.OP, "||", st, i))
                        "not" -> add(Tok(T.OP, "!", st, i))
                        else -> add(Tok(T.ID, w, st, i))
                    }
                }
                c == '@' -> { add(Tok(T.AT, "@", i, i + 1)); i++ }
                c == '(' -> { add(Tok(T.LP, "(", i, i + 1)); i++ }
                c == ')' -> { add(Tok(T.RP, ")", i, i + 1)); i++ }
                c == ',' -> { add(Tok(T.COMMA, ",", i, i + 1)); i++ }
                else -> {
                    val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
                    when {
                        two == "&&" || two == "||" || two == "==" || two == "!=" || two == "<=" || two == ">=" -> { add(Tok(T.OP, two, i, i + 2)); i += 2 }
                        c == '=' -> { add(Tok(T.OP, "==", i, i + 1)); i++ }
                        c == '<' || c == '>' || c == '!' || c == '+' || c == '-' || c == '*' || c == '/' || c == '%' -> { add(Tok(T.OP, c.toString(), i, i + 1)); i++ }
                        c == '&' || c == '|' -> throw ExprError("Use && or the word and (|| or the word or).", i)
                        else -> throw ExprError("This character is not allowed here.", i)
                    }
                }
            }
        }
        out += Tok(T.END, "", src.length, src.length)
        return out
    }

    // ------------------------------------------------------------------ parser

    private class Parser(val toks: List<Tok>) {
        var i = 0
        var depth = 0
        var nodes = 0
        val vars = LinkedHashSet<String>()
        val blocks = LinkedHashSet<String>()
        var screen = false
        var screenText = false

        fun peek() = toks[i]
        fun next() = toks[i++]
        fun isOp(s: String) = peek().t == T.OP && peek().s == s
        fun <N : ExprNode> mk(n: N): N { if (++nodes > MAX_NODES) throw ExprError("The expression is too complicated.", peek().pos); return n }
        fun deeper() { if (++depth > MAX_DEPTH) throw ExprError("The expression is nested too deeply.", peek().pos) }

        fun parseTop(): ExprNode {
            val n = parseOr()
            if (peek().t != T.END) throw ExprError(if (peek().t == T.RP) "A ) has no matching (." else "Something is missing before this.", peek().pos)
            return n
        }

        fun parseOr(): ExprNode { var l = parseAnd(); while (isOp("||")) { next(); l = mk(NBin("||", l, parseAnd())) }; return l }
        fun parseAnd(): ExprNode { var l = parseNot(); while (isOp("&&")) { next(); l = mk(NBin("&&", l, parseNot())) }; return l }
        fun parseNot(): ExprNode {
            if (isOp("!")) { next(); deeper(); val e = parseNot(); depth--; return mk(NUn("!", e)) }
            return parseCmp()
        }
        fun parseCmp(): ExprNode {
            var l = parseAdd()
            while (peek().t == T.OP && peek().s in CMP) { val op = next().s; l = mk(NBin(op, l, parseAdd())) }
            return l
        }
        fun parseAdd(): ExprNode {
            var l = parseMul()
            while (isOp("+") || isOp("-")) { val op = next().s; l = mk(NBin(op, l, parseMul())) }
            return l
        }
        fun parseMul(): ExprNode {
            var l = parseUnary()
            while (isOp("*") || isOp("/") || isOp("%")) { val op = next().s; l = mk(NBin(op, l, parseUnary())) }
            return l
        }
        fun parseUnary(): ExprNode {
            if (isOp("-")) { next(); deeper(); val e = parseUnary(); depth--; return mk(NUn("neg", e)) }
            return parsePrimary()
        }

        fun args(): List<ExprNode> {
            val out = ArrayList<ExprNode>()
            if (peek().t == T.RP) { next(); return out }
            while (true) {
                out += parseOr()
                if (peek().t == T.COMMA) { next(); continue }
                if (peek().t == T.RP) { next(); return out }
                throw ExprError("Expected , or ) here.", peek().pos)
            }
        }

        fun parsePrimary(): ExprNode {
            val t = next()
            when (t.t) {
                T.NUM -> return mk(NLit(Val.Num(t.num)))
                T.STR -> return mk(NLit(Val.Str(t.s)))
                T.VAR -> {
                    val m = BRACED.matchEntire(t.s) ?: throw ExprError("Write a variable as {name} or {name|transform}.", t.pos)
                    val chain = m.groupValues[2]
                    Transforms.check(chain)?.let { throw ExprError(it, t.pos) }
                    vars += m.groupValues[1]
                    return mk(NVar(m.groupValues[1], chain, t.pos))
                }
                T.LP -> { deeper(); val e = parseOr(); if (peek().t != T.RP) throw ExprError("A ( is not closed.", t.pos); next(); depth--; return e }
                T.AT -> {
                    val id = next()
                    if (id.t != T.ID || id.pos != t.end) throw ExprError("Write a logic block as @name.", t.pos)
                    blocks += id.s
                    val a = if (peek().t == T.LP) { next(); deeper(); val r = args(); depth--; r } else emptyList()
                    return mk(NBlock(id.s, a, t.pos))
                }
                T.ID -> {
                    val lower = t.s.lowercase()
                    if (peek().t == T.LP) {
                        next(); deeper(); val a = args(); depth--
                        val ar = arity(lower) ?: throw ExprError("There is no function called \"${t.s.take(20)}\".", t.pos)
                        if (a.size < ar.first || a.size > ar.second) throw ExprError("${t.s} needs " + (if (ar.first == ar.second) "${ar.first}" else "${ar.first} to ${ar.second}") + " value(s).", t.pos)
                        if (lower in SCREEN_FNS) screen = true
                        if (lower == "screentext") screenText = true
                        return mk(NCall(lower, a, t.pos))
                    }
                    if (lower == "true") return mk(NLit(Val.Bool(true)))
                    if (lower == "false") return mk(NLit(Val.Bool(false)))
                    if (!FlowVars.isValidName(t.s)) throw ExprError("\"${t.s.take(20)}\" is not a valid variable name.", t.pos)
                    vars += t.s
                    return mk(NVar(t.s, "", t.pos))
                }
                T.END -> throw ExprError("The expression ends too soon.", t.pos)
                else -> throw ExprError("Something is missing before this.", t.pos)
            }
        }
    }

    private val CMP = setOf("==", "!=", "<", "<=", ">", ">=")
    private val EMPTY = ExprInfo(emptySet(), emptySet(), false, false)

    /** Reads an expression. [ExprParse.error] says what is wrong (with a position) and is null when it is fine. */
    fun parse(src: String): ExprParse {
        if (src.isBlank()) return ExprParse(null, "Write the expression.", 0, EMPTY)
        return try {
            val p = Parser(lex(src))
            val n = p.parseTop()
            ExprParse(n, null, -1, ExprInfo(p.vars, p.blocks, p.screen, p.screenText))
        } catch (e: ExprError) {
            ExprParse(null, e.message ?: "The expression is not written correctly.", e.pos, EMPTY)
        } catch (e: StackOverflowError) {
            ExprParse(null, "The expression is nested too deeply.", -1, EMPTY)
        }
    }

    /** Every logic-block call in a tree, for checking names and the number of values. */
    fun calls(n: ExprNode): List<NBlock> {
        val out = ArrayList<NBlock>()
        fun walk(x: ExprNode) {
            when (x) {
                is NBlock -> { out += x; x.args.forEach { walk(it) } }
                is NCall -> x.args.forEach { walk(it) }
                is NBin -> { walk(x.l); walk(x.r) }
                is NUn -> walk(x.e)
                is NLit, is NVar -> {}
            }
        }
        walk(n)
        return out
    }

    /**
     * Rewrites every use of variable [from] as [to] (in {from}, {from|...} and bare from), leaving function names, words and quoted text alone.
     * Names inside [skip] (a logic block's own values) are not touched. Returns the text unchanged when it cannot be read.
     */
    fun rename(src: String, from: String, to: String, skip: Set<String> = emptySet()): String {
        if (from in skip) return src
        val toks = try { lex(src) } catch (e: ExprError) { return src }
        val sb = StringBuilder(src)
        for (k in toks.indices.reversed()) {
            val t = toks[k]
            when (t.t) {
                T.VAR -> {
                    val m = BRACED.matchEntire(t.s) ?: continue
                    if (m.groupValues[1] == from) sb.replace(t.pos, t.end, "{" + to + m.groupValues[2] + "}")
                }
                T.ID -> {
                    val called = toks.getOrNull(k + 1)?.t == T.LP
                    val isBlock = k > 0 && toks[k - 1].t == T.AT
                    if (!called && !isBlock && t.s == from && t.s.lowercase() != "true" && t.s.lowercase() != "false") sb.replace(t.pos, t.end, to)
                }
                else -> {}
            }
        }
        return sb.toString()
    }

    /** Evaluation helpers shared with the engine. */
    internal fun str(v: Val): String = when (v) { is Val.Str -> v.v; is Val.Num -> VarRules.fmt(v.v); is Val.Bool -> v.v.toString() }
}

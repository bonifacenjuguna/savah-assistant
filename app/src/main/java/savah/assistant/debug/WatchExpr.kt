package savah.assistant.debug

import savah.assistant.core.FlowVars

/** The variables an expression is looked at against: their values, and which of them came from the screen. */
class VarView(val values: Map<String, String>, val tainted: Set<String> = emptySet()) {
    companion object { val EMPTY = VarView(emptyMap()) }
}

/** What a watch expression gave. [tainted] means a value from the screen went into it, so it is masked unless revealed. */
data class WatchValue(val text: String, val tainted: Boolean = false, val bool: Boolean? = null, val error: String? = null) {
    val isError: Boolean get() = error != null
}

/**
 * The small expression language for Watch Expressions, conditional breakpoints and log points. It reuses the rules of the flow's own
 * variables (FlowVars), so "n > 3" means exactly what an *If variable is greater than* condition would mean.
 *
 *   n                    the value of a variable            ->  "3"
 *   {n}+1   n*2          a sum, difference, product, quotient
 *   price contains USD   a text check                        ->  true / false
 *   n > 3   n >= 3       numbers (both sides must be numbers; otherwise false)
 *   a == b  a != b       equal / different (numbers compare as numbers, text ignores case)
 *   len(name)            number of characters
 *   isset(name)          whether the variable has been set
 *
 * On the left of a comparison a bare name is a variable (an unset one is empty). On the right, a bare word that is not a variable is plain text.
 * Anything that cannot be worked out comes back as an error value, never as an exception.
 */
object WatchExpr {
    const val MAX_LENGTH = 120

    private val IDENT = Regex("^[A-Za-z][A-Za-z0-9_]{0,23}$")
    private val FUNC = Regex("^(isset|len)\\(\\s*([A-Za-z][A-Za-z0-9_]{0,23})\\s*\\)$")
    private val CONTAINS = Regex("^(.*?)\\s+contains\\s+(.*)$", RegexOption.IGNORE_CASE)
    private val COMPARE = Regex("^(.*?)\\s*(==|!=|>=|<=|=|>|<)\\s*(.*)$")
    private val ARITH_ID = Regex("^\\s*([A-Za-z][A-Za-z0-9_]{0,23}|-?\\d+(?:\\.\\d+)?)\\s*([+\\-*/])\\s*([A-Za-z][A-Za-z0-9_]{0,23}|-?\\d+(?:\\.\\d+)?)\\s*$")

    fun isValid(expr: String): Boolean = expr.isNotBlank() && expr.length <= MAX_LENGTH

    fun evaluate(expr: String, vars: VarView): WatchValue {
        val e = expr.trim()
        if (e.isEmpty()) return WatchValue("", error = "Type a variable name or an expression")
        if (e.length > MAX_LENGTH) return WatchValue("", error = "Too long (at most $MAX_LENGTH characters)")
        return runCatching { eval(e, vars) }.getOrElse { WatchValue("", error = "Could not work this out") }
    }

    /** True or false for a condition-like expression; null when it could not be worked out (the caller decides what that means). */
    fun truth(expr: String, vars: VarView): Boolean? {
        val v = evaluate(expr, vars)
        if (v.isError) return null
        v.bool?.let { return it }
        // a bare value counts as true when it is not empty, not "false" and not 0
        val t = v.text.trim()
        return t.isNotEmpty() && !t.equals("false", true) && t != "0"
    }

    /** Fills {placeholders} in a log point message. Values from the screen are masked, so a log point cannot leak them into the trace. */
    fun template(text: String, vars: VarView, maskScreenValues: Boolean = true): String {
        if (!text.contains('{')) return text
        val safe = if (maskScreenValues) vars.values.mapValues { (k, v) -> if (k in vars.tainted) "${VarInfo.MASK}" else v } else vars.values
        return FlowVars.expand(text, safe)
    }

    private fun eval(e: String, vars: VarView): WatchValue {
        FUNC.matchEntire(e)?.let { m ->
            val name = m.groupValues[2]
            val has = vars.values.containsKey(name)
            return if (m.groupValues[1] == "isset") WatchValue(has.toString(), bool = has)
            else WatchValue((vars.values[name]?.length ?: 0).toString())   // a length is not the content, so it is not tainted
        }
        CONTAINS.matchEntire(e)?.let { m ->
            val (a, ta) = operand(m.groupValues[1], vars, left = true)
            val (b, tb) = operand(m.groupValues[2], vars, left = false)
            val r = b.isNotEmpty() && a.contains(b, ignoreCase = true)
            return WatchValue(r.toString(), ta || tb, r)
        }
        COMPARE.matchEntire(e)?.let { m ->
            val op = m.groupValues[2]
            if (m.groupValues[1].isBlank() || m.groupValues[3].isBlank() && op != "==" && op != "=" && op != "!=")
                return WatchValue("", error = "Both sides of \"$op\" need a value")
            val (a, ta) = operand(m.groupValues[1], vars, left = true)
            val (b, tb) = operand(m.groupValues[3], vars, left = false)
            val x = a.trim().toDoubleOrNull(); val y = b.trim().toDoubleOrNull()
            val r = when (op) {
                "==", "=" -> if (x != null && y != null) x == y else a.trim().equals(b.trim(), ignoreCase = true)
                "!=" -> !(if (x != null && y != null) x == y else a.trim().equals(b.trim(), ignoreCase = true))
                ">" -> x != null && y != null && x > y
                "<" -> x != null && y != null && x < y
                ">=" -> x != null && y != null && x >= y
                else -> x != null && y != null && x <= y
            }
            return WatchValue(r.toString(), ta || tb, r)
        }
        val (v, t) = operand(e, vars, left = true, showUnset = true)
        return WatchValue(v, t)
    }

    /** Resolves one side of an expression to text, and says whether a value from the screen went into it. */
    private fun operand(raw: String, vars: VarView, left: Boolean, showUnset: Boolean = false): Pair<String, Boolean> {
        var s = raw.trim()
        if (s.length >= 2 && ((s.startsWith("\"") && s.endsWith("\"")) || (s.startsWith("'") && s.endsWith("'")))) return s.substring(1, s.length - 1) to false
        if (IDENT.matches(s)) {
            vars.values[s]?.let { return it to (s in vars.tainted) }
            if (left) return (if (showUnset) "(unset)" else "") to false
            return s to false
        }
        ARITH_ID.matchEntire(s)?.let { m ->
            val names = listOf(m.groupValues[1], m.groupValues[3]).filter { IDENT.matches(it) }
            if (names.all { vars.values.containsKey(it) }) {
                val sub = listOf(m.groupValues[1], m.groupValues[3]).map { vars.values[it] ?: it }
                val result = FlowVars.compute("${sub[0]}${m.groupValues[2]}${sub[1]}")
                return result to names.any { it in vars.tainted }
            }
        }
        val refs = placeholdersIn(s)
        val out = FlowVars.resolve(s, vars.values)
        return out to refs.any { it in vars.tainted }
    }
}

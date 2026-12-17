package savah.assistant.vars

import savah.assistant.core.FlowVars
import savah.assistant.core.VarDecl
import savah.assistant.core.VarType

/** The result of checking a value against a type: the value in its canonical form, or the reason it was refused. Never holds the refused text. */
data class VarCheck(val value: String, val error: String? = null) {
    val ok: Boolean get() = error == null
}

/**
 * The rules for variable names, types and comparisons. Pure Kotlin, unit-tested.
 * Values are stored as text. A type decides which text is accepted and keeps it in one canonical form, so
 * "yes" and "True" are the same Yes/No value and "3.0" and "3" are the same number.
 * An empty value is always allowed: it means "not set yet".
 */
object VarRules {
    private val STRICT_NUMBER = Regex("^[+-]?(\\d+(\\.\\d*)?|\\.\\d+)([eE][+-]?\\d+)?$")
    private val NUMBER_TOKEN = Regex("[+-]?\\d(?:[\\d.,]*\\d)?")
    private val TIME = Regex("^(\\d{1,2}):(\\d{2})$")
    private val YES = setOf("true", "yes", "y", "on", "1")
    private val NO = setOf("false", "no", "n", "off", "0")

    // ------------------------------------------------------------------ names

    /** Null when [name] can be used, otherwise a sentence saying why not. [taken] are the names already in use in the same place. */
    fun checkName(name: String, taken: Collection<String>): String? = when {
        name.isBlank() -> "Give the variable a name."
        !FlowVars.isValidName(name) -> "Start with a letter, then letters, digits or _ (up to 24 characters)."
        name in FlowVars.SYSTEM -> "{$name} is built in. Choose another name."
        taken.any { it.equals(name, ignoreCase = true) } -> "A variable called $name already exists here."
        else -> null
    }

    // ------------------------------------------------------------------ values

    fun fmt(d: Double): String =
        if (d == Math.rint(d) && Math.abs(d) < 1e15) d.toLong().toString() else d.toString().let { if (it.contains('.') && !it.contains('E')) it.trimEnd('0').trimEnd('.') else it }

    fun parseNumber(text: String): Double? {
        val t = text.trim()
        if (!STRICT_NUMBER.matches(t)) return null
        val d = t.toDoubleOrNull() ?: return null
        return if (d.isNaN() || d.isInfinite()) null else d
    }

    /**
     * Finds the one number in text read from a screen, such as "Total: $1,234.50 USD" (gives 1234.5). Thousands separators and a decimal
     * comma are understood. With no number or more than one, there is no safe answer, so it is null.
     */
    fun extractNumber(text: String): Double? {
        val tokens = NUMBER_TOKEN.findAll(text).map { it.value }.toList()
        if (tokens.size != 1) return null
        val tok = tokens[0]
        val sign = if (tok.startsWith("-")) "-" else ""
        var body = tok.trimStart('+', '-')
        val hasComma = body.contains(','); val hasDot = body.contains('.')
        body = when {
            hasComma && hasDot -> {
                val decimal = if (body.lastIndexOf(',') > body.lastIndexOf('.')) ',' else '.'
                val other = if (decimal == ',') '.' else ','
                body.replace(other.toString(), "").replace(decimal, '.')
            }
            hasComma -> {
                val parts = body.split(',')
                if (parts.size > 2 || parts.last().length == 3) body.replace(",", "") else body.replace(',', '.')
            }
            hasDot -> if (body.count { it == '.' } > 1) body.replace(".", "") else body
            else -> body
        }
        return parseNumber(sign + body)
    }

    fun parseBool(text: String): Boolean? {
        val t = text.trim().lowercase()
        return when (t) { in YES -> true; in NO -> false; else -> null }
    }

    private fun parseDate(text: String): String? = runCatching { java.time.LocalDate.parse(text.trim()).toString() }.getOrNull()

    private fun parseTime(text: String): String? {
        val m = TIME.matchEntire(text.trim()) ?: return null
        val h = m.groupValues[1].toInt(); val mi = m.groupValues[2].toInt()
        return if (h in 0..23 && mi in 0..59) "%02d:%02d".format(h, mi) else null
    }

    /** What a type needs, in words for a message. */
    fun needs(type: VarType): String = when (type) {
        VarType.TEXT -> "text"
        VarType.NUMBER -> "a number"
        VarType.BOOLEAN -> "yes or no"
        VarType.DATE -> "a date like 2026-12-31"
        VarType.TIME -> "a time like 07:30"
    }

    /**
     * Checks [raw] against [type]. [lenient] is for text read from a screen: a number may sit in other words ("Total: $5"),
     * and the word on/off counts as yes/no.
     */
    fun normalise(type: VarType, raw: String, lenient: Boolean = false): VarCheck {
        if (type == VarType.TEXT) return VarCheck(raw.take(FlowVars.MAX_VALUE))
        val t = raw.trim()
        if (t.isEmpty()) return VarCheck("")
        val fail = VarCheck("", "that is not ${needs(type)}")
        return when (type) {
            VarType.NUMBER -> {
                val d = parseNumber(t) ?: (if (lenient) extractNumber(t) else null) ?: return fail
                VarCheck(fmt(d))
            }
            VarType.BOOLEAN -> parseBool(t)?.let { VarCheck(it.toString()) } ?: fail
            VarType.DATE -> parseDate(t)?.let { VarCheck(it) } ?: fail
            VarType.TIME -> parseTime(t)?.let { VarCheck(it) } ?: fail
            VarType.TEXT -> VarCheck(t)
        }
    }

    /** Type and range check for one variable. */
    fun validate(d: VarDecl, raw: String, lenient: Boolean = false): VarCheck {
        val c = normalise(d.type, raw, lenient)
        if (!c.ok || d.type != VarType.NUMBER || c.value.isEmpty()) return c
        val n = c.value.toDouble()
        if (d.min != null && n < d.min) return VarCheck("", "that is below the lowest allowed value (${fmt(d.min)})")
        if (d.max != null && n > d.max) return VarCheck("", "that is above the highest allowed value (${fmt(d.max)})")
        return c
    }

    /** The starting value of a definition, or empty when what was typed does not fit its own type. */
    fun safeInitial(d: VarDecl): String = validate(d, d.initial).let { if (it.ok) it.value else "" }

    /** A sentence for a refused write that names the variable and the rule, never the value. */
    fun refusal(d: VarDecl, check: VarCheck): String = "{${d.name}} refused the value: ${check.error}"

    /** The type that fits a value best (used when a temporary variable is turned into a saved one). */
    fun guessType(value: String): VarType = when {
        value.isBlank() -> VarType.TEXT
        parseNumber(value) != null -> VarType.NUMBER
        parseDate(value) != null -> VarType.DATE
        parseTime(value) != null -> VarType.TIME
        parseBool(value) != null -> VarType.BOOLEAN
        else -> VarType.TEXT
    }

    /** How a value reads in a list. Yes/No reads as Yes or No. */
    fun show(type: VarType, value: String): String = when {
        value.isEmpty() -> "(empty)"
        type == VarType.BOOLEAN -> if (value == "true") "Yes" else if (value == "false") "No" else value
        else -> value
    }

    // ------------------------------------------------------------------ comparing

    /**
     * Like [FlowVars.test], but aware of what type a variable was declared with. Dates and times compare by when they are,
     * and "yes" equals "true". Numbers and text behave exactly as before. [typeOf] gives the declared type of a name, or null.
     */
    fun test(op: FlowVars.Op, spec: String, vars: Map<String, String>, typeOf: (String) -> VarType?): Boolean {
        val (name, rawExpected) = FlowVars.split(spec) ?: return false
        val type = typeOf(name)
        val ordered = op == FlowVars.Op.GREATER || op == FlowVars.Op.LESS || op == FlowVars.Op.GREATER_EQ || op == FlowVars.Op.LESS_EQ || op == FlowVars.Op.BETWEEN
        val equalish = op == FlowVars.Op.EQUALS || op == FlowVars.Op.NOT_EQUALS || op == FlowVars.Op.IN_LIST
        if (type == null || type == VarType.TEXT || type == VarType.NUMBER || !(ordered || equalish)) return FlowVars.test(op, spec, vars)
        val a = normalise(type, vars[name].orEmpty())
        val expected = FlowVars.expand(rawExpected, vars)
        if (op == FlowVars.Op.IN_LIST) {
            val items = FlowVars.list(expected).map { normalise(type, it) }
            if (a.ok && a.value.isNotEmpty() && items.all { it.ok }) return items.any { it.value == a.value }
            return FlowVars.test(op, spec, vars)
        }
        if (op == FlowVars.Op.BETWEEN) {
            if (type == VarType.BOOLEAN) return false
            val parts = expected.split("..")
            if (parts.size != 2) return false
            val lo = normalise(type, parts[0]); val hi = normalise(type, parts[1])
            if (!(a.ok && lo.ok && hi.ok) || a.value.isEmpty() || lo.value.isEmpty() || hi.value.isEmpty()) return false
            val x = minOf(lo.value, hi.value); val y = maxOf(lo.value, hi.value)
            return a.value >= x && a.value <= y
        }
        val b = normalise(type, expected)
        val comparable = a.ok && b.ok && a.value.isNotEmpty() && b.value.isNotEmpty()
        return when (op) {
            FlowVars.Op.EQUALS -> if (comparable) a.value == b.value else FlowVars.test(op, spec, vars)
            FlowVars.Op.NOT_EQUALS -> if (comparable) a.value != b.value else FlowVars.test(op, spec, vars)
            FlowVars.Op.GREATER -> type != VarType.BOOLEAN && comparable && a.value > b.value
            FlowVars.Op.LESS -> type != VarType.BOOLEAN && comparable && a.value < b.value
            FlowVars.Op.GREATER_EQ -> type != VarType.BOOLEAN && comparable && a.value >= b.value
            FlowVars.Op.LESS_EQ -> type != VarType.BOOLEAN && comparable && a.value <= b.value
            else -> FlowVars.test(op, spec, vars)
        }
    }
}

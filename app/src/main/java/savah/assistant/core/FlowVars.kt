package savah.assistant.core

import savah.assistant.logic.SafeRegex
import savah.assistant.logic.Transforms

/**
 * Variables for flows: names, {placeholders} in text, a little arithmetic and the comparisons.
 * Pure Kotlin, unit-tested. Variables live only while one flow runs; nothing here is ever stored.
 *
 * A variable name starts with a letter and has up to 24 letters, digits or underscores.
 * Text can mention a variable as {name}, or change it on the way with transforms: {name|trim|upper} (see [Transforms]).
 * A few are always there: {time} (HH:mm), {date} (yyyy-MM-dd) and {app} (the flow's target app).
 */
object FlowVars {
    const val MAX_VARS = 32
    const val MAX_VALUE = 500

    /** Names Savah fills in for every run. A variable of your own cannot use them. */
    val SYSTEM = setOf("time", "date", "app", "flow", "weekday")

    val NAME = Regex("^[A-Za-z][A-Za-z0-9_]{0,23}$")
    /** {name} or {name|transform|transform:value}. Group 1 is the name, group 2 the transforms (with their leading bar). */
    internal val PLACEHOLDER = Regex("\\{([A-Za-z][A-Za-z0-9_]{0,23})((?:\\|[^{}|]*)*)\\}")
    private val ARITH = Regex("^\\s*(-?\\d+(?:\\.\\d+)?)\\s*([+\\-*/])\\s*(-?\\d+(?:\\.\\d+)?)\\s*$")
    private val RANGE = Regex("^\\s*(-?\\d+(?:\\.\\d+)?)\\s*\\.\\.\\s*(-?\\d+(?:\\.\\d+)?)\\s*$")

    enum class Op {
        EQUALS, CONTAINS, GREATER, LESS,
        NOT_EQUALS, NOT_CONTAINS, STARTS_WITH, ENDS_WITH, GREATER_EQ, LESS_EQ, BETWEEN, IN_LIST, MATCHES, EMPTY, NOT_EMPTY
    }

    /** The comparison a variable condition makes, or null for a condition that is not about a variable. */
    fun opOf(t: ConditionType): Op? = when (t) {
        ConditionType.VAR_EQUALS -> Op.EQUALS
        ConditionType.VAR_CONTAINS -> Op.CONTAINS
        ConditionType.VAR_GREATER -> Op.GREATER
        ConditionType.VAR_LESS -> Op.LESS
        ConditionType.VAR_NOT_EQUALS -> Op.NOT_EQUALS
        ConditionType.VAR_NOT_CONTAINS -> Op.NOT_CONTAINS
        ConditionType.VAR_STARTS_WITH -> Op.STARTS_WITH
        ConditionType.VAR_ENDS_WITH -> Op.ENDS_WITH
        ConditionType.VAR_GREATER_EQ -> Op.GREATER_EQ
        ConditionType.VAR_LESS_EQ -> Op.LESS_EQ
        ConditionType.VAR_BETWEEN -> Op.BETWEEN
        ConditionType.VAR_IN_LIST -> Op.IN_LIST
        ConditionType.VAR_MATCHES -> Op.MATCHES
        ConditionType.VAR_EMPTY -> Op.EMPTY
        ConditionType.VAR_NOT_EMPTY -> Op.NOT_EMPTY
        else -> null
    }

    fun isValidName(n: String) = NAME.matches(n)

    /** Splits "name=value" at the first "=". Null when there is no valid name in front of it. */
    fun split(spec: String): Pair<String, String>? {
        val i = spec.indexOf('=')
        if (i <= 0) return null
        val name = spec.substring(0, i).trim()
        if (!isValidName(name)) return null
        return name to spec.substring(i + 1)
    }

    /**
     * Replaces every known {name}, applying its transforms. Unknown names are left exactly as typed, so a literal "{x}" in a message
     * survives, and so is a placeholder whose transform cannot be applied (the flow checker warns about those before a run).
     */
    fun expand(text: String, vars: Map<String, String>): String {
        if (!text.contains('{')) return text
        return PLACEHOLDER.replace(text) { m ->
            val base = vars[m.groupValues[1]]
            when {
                base == null -> m.value
                m.groupValues[2].isEmpty() -> base
                else -> Transforms.apply(base, m.groupValues[2]) ?: m.value
            }
        }
    }

    /** The variable names mentioned as {name} or {name|...} in a text, without expanding it. */
    fun names(text: String): Set<String> =
        if (!text.contains('{')) emptySet() else PLACEHOLDER.findAll(text).map { it.groupValues[1] }.toSet()

    /** Every transform chain written in a text that Savah cannot read, as sentences. Empty when all are fine. */
    fun transformProblems(text: String): List<String> =
        if (!text.contains('{')) emptyList() else PLACEHOLDER.findAll(text).mapNotNull { Transforms.check(it.groupValues[2]) }.distinct().toList()

    /** The text with every use of {from} (and {from|...}) changed to {to}. */
    fun rename(text: String, from: String, to: String): String {
        if (!text.contains('{')) return text
        return PLACEHOLDER.replace(text) { m -> if (m.groupValues[1] == from) "{" + to + m.groupValues[2] + "}" else m.value }
    }

    /** "3 + 4" becomes "7". Anything that is not one simple sum, difference, product or quotient is returned unchanged. */
    fun compute(text: String): String {
        val m = ARITH.matchEntire(text) ?: return text
        val a = m.groupValues[1].toDouble(); val b = m.groupValues[3].toDouble()
        val r = when (m.groupValues[2]) {
            "+" -> a + b
            "-" -> a - b
            "*" -> a * b
            else -> if (b == 0.0) return text else a / b
        }
        if (r.isNaN() || r.isInfinite()) return text
        return if (r == Math.rint(r) && Math.abs(r) < 1e15) r.toLong().toString() else r.toString().trimEnd('0').trimEnd('.')
    }

    /** What SET_VAR stores: placeholders filled in, then arithmetic if the result is one simple sum. Capped in length. */
    fun resolve(valueSpec: String, vars: Map<String, String>): String = compute(expand(valueSpec, vars)).take(MAX_VALUE)

    /** Stores a value, refusing a new name once [MAX_VARS] are in use. Returns false when it was refused. */
    fun put(vars: MutableMap<String, String>, name: String, value: String): Boolean {
        if (!isValidName(name)) return false
        if (name !in vars && vars.size >= MAX_VARS) return false
        vars[name] = value.take(MAX_VALUE)
        return true
    }

    /** "10..20" as the two numbers (lowest first). Null when it is not a range. */
    fun range(text: String): Pair<Double, Double>? {
        val m = RANGE.matchEntire(text) ?: return null
        val a = m.groupValues[1].toDoubleOrNull() ?: return null
        val b = m.groupValues[2].toDoubleOrNull() ?: return null
        return if (a <= b) a to b else b to a
    }

    /** The values of a list written "a, b, c": trimmed, without empty ones. */
    fun list(text: String): List<String> = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    private fun same(x: String, y: String): Boolean {
        val nx = x.trim().toDoubleOrNull(); val ny = y.trim().toDoubleOrNull()
        return if (nx != null && ny != null) nx == ny else x.trim().equals(y.trim(), ignoreCase = true)
    }

    /**
     * Checks "name=expected" against the variables. Equality ignores case and compares as numbers when both sides are numbers.
     * Greater, less and between need numbers on both sides; otherwise they are false. A variable that was never set is empty.
     * "In list" takes values separated by commas, "matches" takes a pattern that must fit the whole value (see [SafeRegex]).
     */
    fun test(op: Op, spec: String, vars: Map<String, String>): Boolean {
        val (name, rawExpected) = split(spec) ?: return false
        val actual = vars[name].orEmpty()
        val expected = expand(rawExpected, vars)
        val a = actual.trim().toDoubleOrNull(); val b = expected.trim().toDoubleOrNull()
        return when (op) {
            Op.EQUALS -> if (a != null && b != null) a == b else actual.trim().equals(expected.trim(), ignoreCase = true)
            Op.CONTAINS -> expected.isNotEmpty() && actual.contains(expected, ignoreCase = true)
            Op.GREATER -> a != null && b != null && a > b
            Op.LESS -> a != null && b != null && a < b
            Op.NOT_EQUALS -> !test(Op.EQUALS, spec, vars)
            Op.NOT_CONTAINS -> expected.isNotEmpty() && !actual.contains(expected, ignoreCase = true)
            Op.STARTS_WITH -> expected.isNotEmpty() && actual.startsWith(expected, ignoreCase = true)
            Op.ENDS_WITH -> expected.isNotEmpty() && actual.endsWith(expected, ignoreCase = true)
            Op.GREATER_EQ -> a != null && b != null && a >= b
            Op.LESS_EQ -> a != null && b != null && a <= b
            Op.BETWEEN -> { val r = range(expected); r != null && a != null && a >= r.first && a <= r.second }
            Op.IN_LIST -> list(expected).any { same(actual, it) }
            Op.MATCHES -> expected.isNotEmpty() && SafeRegex.fullMatch(expected, actual) == true
            Op.EMPTY -> actual.trim().isEmpty()
            Op.NOT_EMPTY -> actual.trim().isNotEmpty()
        }
    }
}

package savah.assistant.tools

/** Why a call was rejected. The code is stable (tests and the Brain can rely on it); the message is for people. */
enum class ErrorCode { UNKNOWN_TOOL, MISSING_ARGUMENT, UNKNOWN_ARGUMENT, WRONG_TYPE, OUT_OF_RANGE, NOT_ALLOWED, TOO_LONG, EMPTY }

data class ArgError(val code: ErrorCode, val arg: String?, val message: String)

/** The answer of the validator. A [Valid] call carries cleaned arguments: whole numbers are Long, decimals are Double. */
sealed class Validation {
    data class Valid(val spec: ToolSpec, val args: Map<String, Any?>) : Validation()
    data class Invalid(val tool: String, val errors: List<ArgError>) : Validation()

    val isValid: Boolean get() = this is Valid
}

/** The pure rules that check one call against one spec. No Android, no registry: easy to test. */
object ToolValidator {

    fun check(spec: ToolSpec, rawArgs: Map<String, Any?>): Validation {
        val errors = mutableListOf<ArgError>()
        val clean = LinkedHashMap<String, Any?>()

        for (name in rawArgs.keys.sorted()) {
            if (spec.arg(name) == null) {
                errors += ArgError(ErrorCode.UNKNOWN_ARGUMENT, name, "'${spec.name}' has no argument '$name'" + hint(name, spec.args.map { it.name }))
            }
        }
        for (a in spec.args) {
            val value = rawArgs[a.name]
            if (value == null) {
                if (a.required) errors += ArgError(ErrorCode.MISSING_ARGUMENT, a.name, "Missing required argument '${a.name}' (${a.type.json})")
                continue
            }
            when (val r = checkValue(a, value)) {
                is Checked.Ok -> clean[a.name] = r.value
                is Checked.Bad -> errors += r.error
            }
        }
        return if (errors.isEmpty()) Validation.Valid(spec, clean) else Validation.Invalid(spec.name, errors)
    }

    private sealed class Checked {
        data class Ok(val value: Any) : Checked()
        data class Bad(val error: ArgError) : Checked()
    }

    private fun checkValue(a: ArgSpec, v: Any): Checked = when (a.type) {
        ArgType.STRING -> checkString(a, v)
        ArgType.BOOLEAN -> if (v is Boolean) Checked.Ok(v) else wrongType(a, v)
        ArgType.INTEGER -> checkNumber(a, v, wholeOnly = true)
        ArgType.NUMBER -> checkNumber(a, v, wholeOnly = false)
    }

    private fun checkString(a: ArgSpec, v: Any): Checked {
        if (v !is String) return wrongType(a, v)
        if (a.required && v.isBlank()) return Checked.Bad(ArgError(ErrorCode.EMPTY, a.name, "'${a.name}' must not be empty"))
        if (v.length > a.maxLength) return Checked.Bad(ArgError(ErrorCode.TOO_LONG, a.name, "'${a.name}' is ${v.length} characters; the limit is ${a.maxLength}"))
        val allowed = a.allowed
        if (allowed != null && v !in allowed) {
            return Checked.Bad(ArgError(ErrorCode.NOT_ALLOWED, a.name, "'${a.name}' must be one of ${allowed.joinToString(", ")}; got '${shorten(v)}'"))
        }
        return Checked.Ok(v)
    }

    private fun checkNumber(a: ArgSpec, v: Any, wholeOnly: Boolean): Checked {
        // Booleans and strings are never numbers here: "5" and true are rejected on purpose.
        if (v !is Number) return wrongType(a, v)
        val d = v.toDouble()
        if (d.isNaN() || d.isInfinite()) return Checked.Bad(ArgError(ErrorCode.OUT_OF_RANGE, a.name, "'${a.name}' must be a finite number"))
        if (wholeOnly) {
            val isWhole = v is Int || v is Long || v is Short || v is Byte || (d == Math.floor(d) && Math.abs(d) < 9.0e15)
            if (!isWhole) return Checked.Bad(ArgError(ErrorCode.WRONG_TYPE, a.name, "'${a.name}' must be a whole number; got $d"))
        }
        if (a.min != null && d < a.min) return Checked.Bad(ArgError(ErrorCode.OUT_OF_RANGE, a.name, "'${a.name}' must be at least ${plain(a.min)}; got ${plain(d)}"))
        if (a.max != null && d > a.max) return Checked.Bad(ArgError(ErrorCode.OUT_OF_RANGE, a.name, "'${a.name}' must be at most ${plain(a.max)}; got ${plain(d)}"))
        return Checked.Ok(if (wholeOnly) d.toLong() else d)
    }

    private fun wrongType(a: ArgSpec, v: Any) =
        Checked.Bad(ArgError(ErrorCode.WRONG_TYPE, a.name, "'${a.name}' must be a ${a.type.json}; got ${typeName(v)}"))

    private fun typeName(v: Any) = when (v) {
        is String -> "a string"
        is Boolean -> "a boolean"
        is Number -> "a number"
        else -> "something else (${v.javaClass.simpleName})"
    }

    private fun plain(d: Double) = if (d == Math.floor(d) && Math.abs(d) < 9.0e15) d.toLong().toString() else d.toString()
    private fun shorten(s: String) = if (s.length > 40) s.take(40) + "..." else s

    /** " Did you mean 'x'?" when [word] is one or two typos away from a known name. */
    internal fun hint(word: String, known: Collection<String>): String {
        val best = known.map { it to distance(word, it) }.minByOrNull { it.second } ?: return ""
        return if (best.second in 1..2) " Did you mean '${best.first}'?" else ""
    }

    /** Classic edit distance (insert, delete, change one letter). */
    internal fun distance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1).also { it[0] = i }
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return prev[b.length]
    }
}

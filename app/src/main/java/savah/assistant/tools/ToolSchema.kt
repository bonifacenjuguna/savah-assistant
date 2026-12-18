package savah.assistant.tools

/**
 * Turns a [ToolSpec] into JSON text: the schema that is shown in the Dev Console now and given to a model later (Phase 6).
 * Written by hand on purpose, so it works the same in unit tests and on the phone and the key order never changes.
 */
object ToolSchema {

    fun toJson(spec: ToolSpec): String = buildString {
        append('{')
        field("name", quote(spec.name)); append(',')
        field("description", quote(spec.description)); append(',')
        field("risk", quote(spec.risk.label)); append(',')
        field("needs_confirmation", spec.risk.needsConfirmation.toString()); append(',')
        field("expect", quote(spec.expect)); append(',')
        field("timeout_ms", spec.timeoutMs.toString()); append(',')
        field("retries", spec.retries.toString()); append(',')
        field("undoable", spec.undoable.toString()); append(',')
        field("parameters", parameters(spec))
        append('}')
    }

    fun allToJson(specs: List<ToolSpec>): String = specs.joinToString(",", "[", "]") { toJson(it) }

    private fun parameters(spec: ToolSpec): String = buildString {
        append("{\"type\":\"object\",\"properties\":{")
        append(spec.args.joinToString(",") { "${quote(it.name)}:${property(it)}" })
        append("},\"required\":[")
        append(spec.args.filter { it.required }.joinToString(",") { quote(it.name) })
        append("],\"additionalProperties\":false}")
    }

    private fun property(a: ArgSpec): String = buildString {
        append('{')
        append("\"type\":").append(quote(a.type.json))
        append(",\"description\":").append(quote(a.description))
        a.allowed?.let { append(",\"enum\":").append(it.joinToString(",", "[", "]") { v -> quote(v) }) }
        a.min?.let { append(",\"minimum\":").append(num(it)) }
        a.max?.let { append(",\"maximum\":").append(num(it)) }
        if (a.type == ArgType.STRING) append(",\"maxLength\":").append(a.maxLength)
        append('}')
    }

    private fun StringBuilder.field(key: String, rawValue: String) { append(quote(key)).append(':').append(rawValue) }

    private fun num(d: Double) = if (d == Math.floor(d) && Math.abs(d) < 9.0e15) d.toLong().toString() else d.toString()

    /** A JSON string with every character that needs it escaped. */
    fun quote(s: String): String = buildString {
        append('"')
        for (c in s) when {
            c == '"' -> append("\\\"")
            c == '\\' -> append("\\\\")
            c == '\n' -> append("\\n")
            c == '\r' -> append("\\r")
            c == '\t' -> append("\\t")
            c < ' ' -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
        append('"')
    }
}

package savah.assistant.tools

import org.json.JSONException
import org.json.JSONObject

/** What the Dev Console prints for a checked call, and the reader for `{"tool": "...", "args": {...}}` text. */
object ToolCallParser {

    /** Reads one call from JSON text. Returns the call, or a one-line reason why the text is not a call. */
    fun parse(text: String): Pair<ToolCall?, String?> {
        val trailing = textAfterFirstObject(text.trim())
        if (trailing != null) return null to "There is extra text after the JSON: \"${trailing.take(20)}\". Remove it, a call is only the {...} part"
        val obj = try {
            JSONObject(text.trim())
        } catch (e: JSONException) {
            return null to "That is not valid JSON: ${e.message?.lineSequence()?.firstOrNull().orEmpty()}"
        }
        val tool = obj.opt("tool")
        if (tool !is String || tool.isBlank()) return null to "The call needs a \"tool\" with the tool's name"
        val rawArgs = obj.opt("args")
        if (rawArgs != null && rawArgs != JSONObject.NULL && rawArgs !is JSONObject) return null to "\"args\" must be an object like {\"text\": \"hi\"}"
        val args = LinkedHashMap<String, Any?>()
        (rawArgs as? JSONObject)?.let { o ->
            for (key in o.keys()) args[key] = o.get(key).takeIf { it != JSONObject.NULL }
        }
        return ToolCall(tool, args) to null
    }

    /**
     * Returns whatever non-blank text follows the first complete `{...}` object, or null when nothing does (or when the text is
     * not an object at all: the JSON reader then explains the problem). Android's JSON reader ignores such text, so we look here.
     * Counts braces and skips over strings and their escapes.
     */
    internal fun textAfterFirstObject(text: String): String? {
        if (!text.startsWith("{")) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in text.indices) {
            val c = text[i]
            if (inString) {
                if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') inString = false
                continue
            }
            when (c) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> { depth--; if (depth == 0) return text.substring(i + 1).trim().ifEmpty { null } }
            }
        }
        return null
    }

    /** A short, plain verdict for a validation result. */
    fun describe(v: Validation): String = when (v) {
        is Validation.Valid -> {
            val gate = if (v.spec.risk.needsConfirmation) "It would ask for your confirmation first, and does nothing if you say no." else "It would run without asking."
            "OK: '${v.spec.name}' (${v.spec.risk.label} risk). $gate"
        }
        is Validation.Invalid -> "REJECTED '${v.tool}':\n" + v.errors.joinToString("\n") { "- ${it.message}" }
    }
}

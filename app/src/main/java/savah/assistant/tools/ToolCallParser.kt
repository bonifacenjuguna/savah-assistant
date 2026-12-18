package savah.assistant.tools

import org.json.JSONException
import org.json.JSONObject

/** What the Dev Console prints for a checked call, and the reader for `{"tool": "...", "args": {...}}` text. */
object ToolCallParser {

    /** Reads one call from JSON text. Returns the call, or a one-line reason why the text is not a call. */
    fun parse(text: String): Pair<ToolCall?, String?> {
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

    /** A short, plain verdict for a validation result. */
    fun describe(v: Validation): String = when (v) {
        is Validation.Valid -> {
            val gate = if (v.spec.risk.needsConfirmation) "It would need your confirmation before it runs." else "It would run without asking."
            "OK: '${v.spec.name}' (${v.spec.risk.label} risk). $gate"
        }
        is Validation.Invalid -> "REJECTED '${v.tool}':\n" + v.errors.joinToString("\n") { "- ${it.message}" }
    }
}

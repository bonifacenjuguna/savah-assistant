package savah.assistant.tools

import savah.assistant.core.FlowVars

/** The "Run tool" flow step: its target is a call in JSON, or name={...} to keep the answer in a variable. */
object ToolStep {
    fun variable(target: String): String? {
        val t = target.trim()
        if (t.startsWith("{") || !t.contains('=')) return null
        return t.substringBefore('=').trim()
    }

    fun json(target: String): String = if (variable(target) == null) target.trim() else target.substringAfter('=').trim()

    /** "#{name}" asks for a number: the first one in the filled text ("12 workdays" gives 12). Anything else stays text. */
    fun value(template: String, filled: String): Any {
        if (!template.startsWith("#{") || !template.endsWith("}") || template == filled) return filled
        val found = Regex("-?\\d+(\\.\\d+)?").find(filled.drop(1).replace(Regex("(?<=\\d),(?=\\d{3})"), ""))?.value ?: return filled
        return found.toLongOrNull() ?: found.toDouble()
    }

    /** Why this step cannot work, or null. */
    fun problem(target: String): String? {
        val name = variable(target)
        if (name != null && !FlowVars.isValidName(name)) return "The variable name before = is not valid."
        return ToolCallParser.parse(json(target)).second
    }
}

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

    /** Why this step cannot work, or null. */
    fun problem(target: String): String? {
        val name = variable(target)
        if (name != null && !FlowVars.isValidName(name)) return "The variable name before = is not valid."
        return ToolCallParser.parse(json(target)).second
    }
}

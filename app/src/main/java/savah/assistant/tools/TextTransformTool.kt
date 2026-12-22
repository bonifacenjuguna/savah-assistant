package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Upper, lower, title, reverse, trim, word count. */
object TextTransformTool : Tool {
    override val spec = ToolSpec(
        name = "text_transform",
        description = "Changes or counts a text.",
        args = listOf(ArgSpec("text", ArgType.STRING, "The text", maxLength = 500), ArgSpec("how", ArgType.STRING, "What to do", allowed = listOf("upper", "lower", "title", "reverse", "trim", "count_words"))),
        risk = RiskLevel.LOW,
        expect = "The changed text."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val t = args["text"] as String
            ToolResult.Success(when (args["how"] as String) {
                "upper" -> t.uppercase()
                "lower" -> t.lowercase()
                "title" -> t.split(" ").joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }
                "reverse" -> t.reversed()
                "trim" -> t.trim()
                else -> t.split(Regex("\\s+")).count { it.isNotEmpty() }.toString()
            })
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}

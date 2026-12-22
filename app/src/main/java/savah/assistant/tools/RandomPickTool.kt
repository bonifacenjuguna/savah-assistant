package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Random choice. */
object RandomPickTool : Tool {
    override val spec = ToolSpec(
        name = "random_pick",
        description = "Picks one choice at random.",
        args = listOf(ArgSpec("options", ArgType.STRING, "Choices separated by commas", maxLength = 500)),
        risk = RiskLevel.LOW,
        expect = "One of the choices."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val list = (args["options"] as String).let { if (',' in it) it.split(",") else it.split(" or ") }.map { it.trim() }.filter { it.isNotEmpty() }
            if (list.isEmpty()) ToolResult.Failure("No choices given.") else ToolResult.Success(list.random())
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}

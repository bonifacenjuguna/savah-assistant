package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Calculator. */
object CalculateTool : Tool {
    override val spec = ToolSpec(
        name = "calculate",
        description = "Works out a sum with + - * / % ^ brackets, sqrt(), abs(), round() and pi.",
        args = listOf(ArgSpec("sum", ArgType.STRING, "For example (12+3)*4/5", maxLength = 200)),
        risk = RiskLevel.LOW,
        expect = "The result is the number."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(Sums.show(Sums.evaluate(args["sum"] as String)))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}

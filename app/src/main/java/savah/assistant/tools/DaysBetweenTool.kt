package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Days between two dates. */
object DaysBetweenTool : Tool {
    override val spec = ToolSpec(
        name = "days_between",
        description = "Counts the days between two dates.",
        args = listOf(ArgSpec("from", ArgType.STRING, "Date 2026-12-31", maxLength = 10), ArgSpec("to", ArgType.STRING, "Date 2026-12-31", maxLength = 10)),
        risk = RiskLevel.LOW,
        expect = "The number of days."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success("${java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.parse(args["from"] as String), java.time.LocalDate.parse(args["to"] as String))} day(s)")
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}

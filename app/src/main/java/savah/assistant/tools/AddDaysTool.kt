package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

object AddDaysTool : Tool {
    override val spec = ToolSpec(
        name = "add_days",
        description = "The date some days after (or before) a date.",
        args = listOf(ArgSpec("date", ArgType.STRING, "Date as 2026-12-31"), ArgSpec("days", ArgType.INTEGER, "Days to add, negative to go back", min = -36500.0, max = 36500.0)),
        risk = RiskLevel.LOW,
        expect = "The answer is shown."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val a = args
            val d = LocalDate.parse((a["date"] as String).trim()).plusDays((a["days"] as Number).toLong())
            ToolResult.Success("$d is a ${d.dayOfWeek.name.lowercase()}")
        } catch (e: Exception) {
            ToolResult.Failure(e.message ?: "Could not read the input.")
        }
    }
}

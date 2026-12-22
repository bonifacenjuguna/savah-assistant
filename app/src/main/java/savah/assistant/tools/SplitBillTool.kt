package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object SplitBillTool : Tool {
    override val spec = ToolSpec(
        name = "split_bill",
        description = "Splits a bill between people, with an optional tip.",
        args = listOf(ArgSpec("total", ArgType.NUMBER, "Bill amount", min = 0.0, max = 1000000000.0), ArgSpec("people", ArgType.INTEGER, "Number of people", min = 1.0, max = 1000.0), ArgSpec("tip_percent", ArgType.NUMBER, "Tip in percent", required = false, min = 0.0, max = 100.0)),
        risk = RiskLevel.LOW,
        expect = "The answer is shown."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val a = args
            val sum = (a["total"] as Number).toDouble() * (1 + ((a["tip_percent"] as? Number)?.toDouble() ?: 0.0) / 100)
            ToolResult.Success("Total ${two(sum)}, each pays ${two(sum / (a["people"] as Number).toDouble())}")
        } catch (e: Exception) {
            ToolResult.Failure(e.message ?: "Could not read the input.")
        }
    }

    private fun two(v: Double) = String.format(java.util.Locale.ROOT, "%.2f", v)
}

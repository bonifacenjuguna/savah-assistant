package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AverageTool : Tool {
    override val spec = ToolSpec(
        name = "number_stats",
        description = "Count, sum, average, lowest and highest of a list of numbers.",
        args = listOf(ArgSpec("numbers", ArgType.STRING, "Numbers separated by spaces or commas")),
        risk = RiskLevel.LOW,
        expect = "The answer is shown."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val a = args
            val x = (a["numbers"] as String).split(Regex("[,;\\s]+")).filter { it.isNotEmpty() }.map { it.toDouble() }
            require(x.isNotEmpty()) { "Give at least one number" }
            ToolResult.Success("Count ${x.size}, sum ${two(x.sum())}, average ${two(x.average())}, lowest ${two(x.minOf { it })}, highest ${two(x.maxOf { it })}")
        } catch (e: Exception) {
            ToolResult.Failure(e.message ?: "Could not read the input.")
        }
    }

    private fun two(v: Double) = String.format(java.util.Locale.ROOT, "%.2f", v)
}

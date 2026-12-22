package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object DiscountTool : Tool {
    override val spec = ToolSpec(
        name = "discount_price",
        description = "Price after a percentage discount.",
        args = listOf(ArgSpec("price", ArgType.NUMBER, "Original price", min = 0.0, max = 1000000000.0), ArgSpec("percent", ArgType.NUMBER, "Discount in percent", min = 0.0, max = 100.0)),
        risk = RiskLevel.LOW,
        expect = "The answer is shown."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val a = args
            val off = (a["price"] as Number).toDouble() * (a["percent"] as Number).toDouble() / 100
            ToolResult.Success("You pay ${two((a["price"] as Number).toDouble() - off)} and save ${two(off)}")
        } catch (e: Exception) {
            ToolResult.Failure(e.message ?: "Could not read the input.")
        }
    }

    private fun two(v: Double) = String.format(java.util.Locale.ROOT, "%.2f", v)
}

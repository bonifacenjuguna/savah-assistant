package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object FuelCostTool : Tool {
    override val spec = ToolSpec(
        name = "fuel_cost",
        description = "Fuel cost of a trip.",
        args = listOf(ArgSpec("km", ArgType.NUMBER, "Distance in km", min = 0.0, max = 1000000000.0), ArgSpec("litres_per_100km", ArgType.NUMBER, "Consumption", min = 0.0, max = 100.0), ArgSpec("price_per_litre", ArgType.NUMBER, "Price of one litre", min = 0.0, max = 1000000000.0)),
        risk = RiskLevel.LOW,
        expect = "The answer is shown."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val a = args
            val litres = (a["km"] as Number).toDouble() * (a["litres_per_100km"] as Number).toDouble() / 100
            ToolResult.Success("${two(litres)} litres, cost ${two(litres * (a["price_per_litre"] as Number).toDouble())}")
        } catch (e: Exception) {
            ToolResult.Failure(e.message ?: "Could not read the input.")
        }
    }

    private fun two(v: Double) = String.format(java.util.Locale.ROOT, "%.2f", v)
}

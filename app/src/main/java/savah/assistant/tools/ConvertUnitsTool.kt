package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Unit converter. */
object ConvertUnitsTool : Tool {
    override val spec = ToolSpec(
        name = "convert_units",
        description = "Converts between common units.",
        args = listOf(ArgSpec("value", ArgType.STRING, "The number", maxLength = 30), ArgSpec("from", ArgType.STRING, "Unit", allowed = listOf("km", "mi", "m", "ft", "kg", "lb", "c", "f", "l", "gal")), ArgSpec("to", ArgType.STRING, "Unit", allowed = listOf("km", "mi", "m", "ft", "kg", "lb", "c", "f", "l", "gal"))),
        risk = RiskLevel.LOW,
        expect = "The converted number."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val value = (args["value"] as String).toDouble()
            ToolResult.Success("${Sums.show(Sums.convert(value, args["from"] as String, args["to"] as String))} ${args["to"] as String}")
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}

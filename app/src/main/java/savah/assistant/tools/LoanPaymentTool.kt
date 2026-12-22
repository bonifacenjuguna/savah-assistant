package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object LoanPaymentTool : Tool {
    override val spec = ToolSpec(
        name = "loan_payment",
        description = "Monthly payment of a loan.",
        args = listOf(ArgSpec("amount", ArgType.NUMBER, "Amount borrowed", min = 0.0, max = 1000000000.0), ArgSpec("yearly_rate", ArgType.NUMBER, "Interest per year in percent", min = 0.0, max = 100.0), ArgSpec("months", ArgType.INTEGER, "Number of months", min = 1.0, max = 600.0)),
        risk = RiskLevel.LOW,
        expect = "The answer is shown."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val a = args
            val r = (a["yearly_rate"] as Number).toDouble() / 1200
            val m = (a["months"] as Number).toDouble()
            val pay = if (r == 0.0) (a["amount"] as Number).toDouble() / m else (a["amount"] as Number).toDouble() * r / (1 - Math.pow(1 + r, -m))
            ToolResult.Success("Monthly ${two(pay)}, total ${two(pay * m)}")
        } catch (e: Exception) {
            ToolResult.Failure(e.message ?: "Could not read the input.")
        }
    }

    private fun two(v: Double) = String.format(java.util.Locale.ROOT, "%.2f", v)
}

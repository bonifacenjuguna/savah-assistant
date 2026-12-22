package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class EverydayToolsTest {
    private fun run(t: Tool, args: Map<String, Any?>) = runBlocking { t.execute(args) }.toString()

    @Test fun moneyAndTimeSumsAreRight() {
        assertTrue("27.50" in run(SplitBillTool, mapOf("total" to 100.0, "people" to 4L, "tip_percent" to 10.0)))
        assertTrue("80.00" in run(DiscountTool, mapOf("price" to 100.0, "percent" to 20.0)))
        assertTrue("100.00" in run(LoanPaymentTool, mapOf("amount" to 1200.0, "yearly_rate" to 0.0, "months" to 12L)))
        assertTrue("8 h 25 min" in run(TimeBetweenTool, mapOf("start" to "09:15", "end" to "17:40")))
        assertTrue("2027-01-01" in run(AddDaysTool, mapOf("date" to "2026-12-31", "days" to 1L)))
    }
}

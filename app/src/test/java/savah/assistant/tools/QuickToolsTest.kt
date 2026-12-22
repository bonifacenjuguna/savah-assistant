package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class QuickToolsTest {
    private fun run(name: String, vararg args: Pair<String, Any?>) =
        runBlocking { QuickTools.all().first { it.spec.name == name }.execute(mapOf(*args)) }

    @Test fun answers() {
        assertEquals(ToolResult.Success("MMXXVI"), run("roman_numeral", "number" to 2026L))
        assertEquals(ToolResult.Success("2 x 2 x 3"), run("prime_factors", "number" to 12L))
        assertEquals(ToolResult.Success("Tuesday"), run("weekday_of", "date" to "2026-12-22"))
    }

    @Test fun calculatorReadsPhoneSymbols() = assertEquals(2000.0, Sums.evaluate("1,000 × 2"), 0.0)
}

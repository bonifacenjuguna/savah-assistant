package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class AccuracyTest {
    private val tools = (QuickTools.all() + MoreQuickTools.all()).associateBy { it.spec.name }
    private fun run(name: String, vararg args: Pair<String, Any?>) = runBlocking { (tools.getValue(name).execute(args.toMap()) as ToolResult.Success).message }

    @Test fun sums() {
        assertEquals(100000.0, Sums.evaluate("1,00,000"), 0.0)
        assertEquals(6.0, Sums.evaluate("2x3"), 0.0)
        assertEquals(20.0, Sums.evaluate("200*10%"), 1e-9)
        assertEquals(1.0, Sums.evaluate("10%3"), 0.0)
    }

    @Test fun quickTools() {
        assertEquals("3 months", run("savings_goal", "goal" to 2.1, "monthly" to 0.7))
        assertEquals("a%20b", run("url_encode", "text" to "a b"))
        assertEquals("1,200\n10\n20", run("extract_numbers", "text" to "1,200 and 10-20"))
        assertEquals("none found", run("extract_phones", "text" to "due 2026-12-22"))
    }

    @Test fun looseTimes() {
        val zone = java.time.ZoneOffset.UTC
        assertEquals("1970-01-01 00:10", savah.assistant.brain.WhenParser.loose("in 10 minutes", 0, zone))
        assertEquals("tomorrow", savah.assistant.brain.WhenParser.loose("tomorrow", 0, zone))
        assertEquals("2026-12-31", savah.assistant.brain.WhenParser.loose("2026-12-31", 0, zone))
    }

    @Test fun dates() {
        val day = LocalDate.of(2026, 3, 5)
        listOf("2026-3-5", "5/3/2026", "05-03-2026").forEach { assertEquals(day, Dates.read(it)) }
    }
}

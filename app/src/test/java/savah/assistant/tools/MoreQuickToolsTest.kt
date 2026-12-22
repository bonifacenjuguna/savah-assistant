package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class MoreQuickToolsTest {
    private fun run(name: String, vararg args: Pair<String, Any?>) =
        runBlocking { MoreQuickTools.all().first { it.spec.name == name }.execute(mapOf(*args)) }

    @Test fun answers() {
        assertEquals(ToolResult.Success("116.00"), run("tax_add", "price" to 100.0, "percent" to 16.0))
        assertEquals(ToolResult.Success("2 h 30 min"), run("travel_time", "km" to 250.0, "kmh" to 100.0))
        assertEquals(ToolResult.Success("yes"), run("leap_year", "year" to 2028.0))
        assertEquals(ToolResult.Success("my-new-app"), run("slugify", "text" to "My New App!"))
    }
}

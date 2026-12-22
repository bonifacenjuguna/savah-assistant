package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneToolsTest {
    private val pretend = object : PhoneControl {
        override fun link(url: String) = "opened"
    }

    @Test fun aLinkMustBeAWebAddress() = runBlocking {
        val tool = OpenLinkTool(pretend)
        assertTrue(tool.execute(mapOf("url" to "file:///x")) is ToolResult.Failure)
        assertTrue(tool.execute(mapOf("url" to "https://example.com")) is ToolResult.Success)
    }

    @Test fun aMissingPhoneFailsCleanly() = runBlocking {
        assertTrue(BatteryStatusTool(PhoneControl.Unavailable).execute(emptyMap()) is ToolResult.Failure)
    }
}

package savah.assistant.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommandParserTest {
    private fun tool(s: String) = CommandParser.parse(s)?.first

    @Test fun sentencesPickTheRightTool() {
        assertEquals("split_bill", tool("split 1,200 between 4 with 10% tip"))
        assertEquals("discount_price", tool("20% off 500"))
        assertEquals("convert_units", tool("convert 5 miles to km"))
        assertEquals("calculate", tool("what is 6*7?"))
        assertEquals("search_everything", tool("find milk"))
        assertEquals("suggest_next_task", tool("what next"))
        assertNull(tool("sing me a song"))
    }
}

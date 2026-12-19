package savah.assistant.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Step 1.3 fix: a call is only the {...} part. Text after it is rejected (found on the phone: `{...} ok you` showed OK). */
class ToolCallParserTest {
    private fun parse(t: String) = ToolCallParser.parse(t)

    @Test fun aCleanCallIsAccepted() {
        val (call, problem) = parse("""{"tool": "echo", "args": {"text": "hi"}}""")
        assertNull(problem)
        assertEquals("echo", call!!.tool)
    }
    @Test fun spacesAndNewlinesAroundACallAreFine() {
        assertNotNull(parse("  \n{\"tool\": \"get_time\"}\n\n  ").first)
    }
    @Test fun textAfterTheJsonIsRejected() {
        val (call, problem) = parse("""{"tool": "echo", "args": {"text": "hi"}} ok you""")
        assertNull(call)
        assertTrue(problem, problem!!.contains("extra text") && problem.contains("ok you"))
    }
    @Test fun aSecondObjectAfterTheFirstIsRejected() {
        assertNull(parse("""{"tool": "echo"}{"tool": "echo"}""").first)
    }
    @Test fun trailingPunctuationIsRejected() {
        assertNull(parse("""{"tool": "get_time"};""").first)
        assertNull(parse("""{"tool": "get_time"},""").first)
    }
    @Test fun bracesAndQuotesInsideStringsDoNotConfuseIt() {
        val (call, problem) = parse("""{"tool": "echo", "args": {"text": "a } b { \" c } d"}}""")
        assertNull(problem)
        assertEquals("a } b { \" c } d", call!!.args["text"])
    }
    @Test fun aBackslashAtTheEndOfAStringIsHandled() {
        val (call, problem) = parse("""{"tool": "echo", "args": {"text": "end\\"}}""")
        assertNull(problem)
        assertEquals("end\\", call!!.args["text"])
    }
    @Test fun textBeforeTheJsonStillGetsTheJsonReadersMessage() {
        val (call, problem) = parse("""please {"tool": "echo"}""")
        assertNull(call)
        assertTrue(problem, problem!!.contains("not valid JSON"))
    }
    @Test fun helperFindsNothingAfterACleanObject() {
        assertNull(ToolCallParser.textAfterFirstObject("""{"a": 1}"""))
        assertEquals("x", ToolCallParser.textAfterFirstObject("""{"a": {"b": 2}} x"""))
    }
}

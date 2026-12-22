package savah.assistant.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ToolStepTest {
    private val call = """{"tool": "echo", "args": {"text": "a=b"}}"""

    @Test fun plainCallHasNoVariable() {
        assertNull(ToolStep.variable(call))
        assertEquals(call, ToolStep.json(call))
        assertNull(ToolStep.problem(call))
    }

    @Test fun nameBeforeTheCallKeepsTheAnswer() {
        assertEquals("said", ToolStep.variable("said=$call"))
        assertEquals(call, ToolStep.json("said=$call"))
    }

    @Test fun badTextIsAProblem() {
        assertNotNull(ToolStep.problem("hello"))
    }
}

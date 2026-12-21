package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import savah.assistant.core.UiNode
import savah.assistant.screen.ScreenRead
import savah.assistant.screen.ScreenReader
import savah.assistant.screen.ScreenTree

class ReadScreenToolTest {
    private fun node(depth: Int, text: String? = null, clickable: Boolean = false, visible: Boolean = true) =
        UiNode(depth, "View", text, null, null, clickable, false, "0 0 1 1", visible)

    private class Fake(var next: ScreenRead) : ScreenReader {
        var waited = -1L
        var shown = ""
        override fun read() = next
        override suspend fun pause(ms: Long) { waited = ms }
        override fun show(text: String) { shown = text }
    }

    private fun run(fake: Fake, args: Map<String, Any?> = emptyMap()) = runBlocking { ReadScreenTool(fake).execute(args) }

    @Test fun treeSkipsEmptyAndHiddenNodesAndIndentsByKeptParents() {
        val t = ScreenTree.build(listOf(node(0), node(1, "Title"), node(2), node(3, "Send", clickable = true), node(1, "Secret", visible = false)))
        assertEquals(listOf("View \"Title\"", "  View \"Send\" [tap]"), t.lines)
        assertEquals(5, t.total)
    }
    @Test fun aNearlyEmptyTreeIsWeak() {
        assertTrue(ScreenTree.build(listOf(node(0), node(1, "x"))).weak)
    }
    @Test fun longScreensAreCut() {
        val t = ScreenTree.build(List(10) { node(0, "n$it") }, maxLines = 4)
        assertEquals(4, t.lines.size)
        assertEquals(10, t.useful)
    }
    @Test fun waitsThenReturnsTheTreeButKeepsItOutOfTheHistory() {
        val fake = Fake(ScreenRead.Ok("com.example", listOf(node(0, "private words"))))
        val r = run(fake, mapOf("delay_seconds" to 5L)) as ToolResult.Success
        assertEquals(5000L, fake.waited)
        assertTrue(r.message.contains("private words"))
        assertEquals(r.message, fake.shown)
        assertFalse(r.historyMessage!!.contains("private words"))
    }
    @Test fun everyProblemIsAPlainFailure() {
        for (read in listOf(ScreenRead.ServiceOff, ScreenRead.EngineOff, ScreenRead.NoWindow, ScreenRead.OwnApp, ScreenRead.NotSupported("a.b")))
            assertTrue(run(Fake(read)) is ToolResult.Failure)
    }
}

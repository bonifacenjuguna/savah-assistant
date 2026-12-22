package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import savah.assistant.core.UiNode
import savah.assistant.screen.ScreenMatch
import savah.assistant.screen.ScreenRead
import savah.assistant.screen.ScreenReader

/** Steps 4.1 and 4.2: matching, the observe-act-verify loop and the risky tap. */
class ScreenToolsTest {
    private fun row(label: String, on: Boolean) = listOf(
        UiNode(0, "Frame", null, null, null, false, false, "0 0 9 9"),
        UiNode(1, "Row", null, null, null, true, false, "0 0 9 1"),
        UiNode(2, "TextView", label, null, null, false, false, "0 0 5 1"),
        UiNode(2, "Switch", null, null, null, false, false, "6 0 9 1", checked = on)
    )

    private class Fake(var nodes: List<UiNode>, val onTap: (Fake) -> Unit = {}) : ScreenReader {
        var taps = 0
        override fun read(): ScreenRead = ScreenRead.Ok("com.android.settings", nodes)
        override suspend fun pause(ms: Long) {}
        override fun tap(selector: String): Boolean { taps++; onTap(this); return true }
    }

    private fun run(tool: Tool, vararg args: Pair<String, Any?>) = runBlocking {
        ToolRunner.run(ToolRegistry().apply { register(tool) }, ToolCall(tool.spec.name, args.toMap()))
    }

    @Test fun findsByExactWordsAndReadsTheSwitchInTheSameRow() {
        assertEquals(2, ScreenMatch.find(row("Auto-rotate", true), "auto-rotate"))
        assertEquals(true, ScreenMatch.switchState(row("Auto-rotate", true), "Auto-rotate"))
    }

    @Test fun aSwitchThatFlipsIsVerified() {
        val fake = Fake(row("Auto-rotate", false)) { it.nodes = row("Auto-rotate", true) }
        assertTrue(run(TapTool(fake), "target" to "Auto-rotate", "switch" to "on").ok)
        assertEquals(1, fake.taps)
    }

    @Test fun aSwitchAlreadySetIsNotTapped() {
        val fake = Fake(row("Auto-rotate", true))
        assertTrue(run(TapTool(fake), "target" to "Auto-rotate", "switch" to "on").ok)
        assertEquals(0, fake.taps)
    }

    @Test fun aMissingChangeIsNotVerifiedAndTheTapIsNotRepeated() {
        val fake = Fake(row("Auto-rotate", false))
        assertTrue(!run(TapTool(fake), "target" to "Auto-rotate").ok)
        assertEquals(1, fake.taps)
    }

    @Test fun aWrongExpectationStops() {
        val fake = Fake(row("Wifi", false)) { it.nodes = row("Wifi", true) }
        assertTrue(!run(TapTool(fake), "target" to "Wifi", "expect" to "Not there").ok)
    }

    @Test fun wordsThatWereAlreadyThereProveNothing() {
        val fake = Fake(row("Wifi", false))
        assertTrue(!run(TapTool(fake), "target" to "Wifi", "expect" to "Wifi").ok)
    }

    @Test fun aRiskyButtonIsRefusedAndTheConfirmedTapNeedsAYes() {
        val fake = Fake(row("Send", false))
        assertTrue(!run(TapTool(fake), "target" to "Send").ok)
        assertTrue(!run(TapConfirmedTool(fake), "target" to "Send").ok)
        assertEquals(0, fake.taps)
    }

    @Test fun aNeighbouringRowsSwitchIsNotTaken() {
        val nodes = listOf(
            UiNode(0, "List", null, null, null, false, true, "0 0 100 100"),
            UiNode(1, "TextView", "No switch here", null, null, false, false, "0 0 50 10"),
            UiNode(1, "Switch", null, null, null, true, false, "60 60 90 70", checked = true)
        )
        assertEquals(null, ScreenMatch.switchState(nodes, "No switch here"))
    }

    @Test fun theRoundButtonUnderTheWordsBelongsToThem() {
        // "Dark theme" at x 465..587, y 632..660
        assertEquals(15, ScreenMatch.columnGap(465, 632, 587, 660, 508, 675, 544, 711))
        // the Light theme button is in the other column
        assertEquals(null, ScreenMatch.columnGap(465, 632, 587, 660, 176, 675, 212, 711))
        // a box far down the page is not ours
        assertEquals(null, ScreenMatch.columnGap(465, 632, 587, 660, 500, 1232, 660, 1276))
    }

    @Test fun waitForGivesUp() {
        assertTrue(!run(WaitForTool(Fake(row("Wifi", false))), "text" to "Bluetooth", "timeout_seconds" to 1L).ok)
    }
}

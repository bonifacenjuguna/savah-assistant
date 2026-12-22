package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import savah.assistant.shizuku.Shell
import savah.assistant.shizuku.ShellCommands
import savah.assistant.shizuku.ShellResult
import savah.assistant.shizuku.ShizukuState

class ShizukuCommandToolTest {
    private class Fake(
        var now: ShizukuState = ShizukuState.READY,
        var answer: ShellResult? = ShellResult(0, "uid=2000(shell)"),
        var fallback: Boolean? = true
    ) : Shell {
        val ran = mutableListOf<List<String>>()
        val pressed = mutableListOf<String>()
        override fun state() = now
        override suspend fun run(argv: List<String>): ShellResult? { ran.add(argv); return answer }
        override fun accessibilityKey(key: String): Boolean? { pressed.add(key); return fallback }
    }

    private fun run(fake: Fake, vararg args: Pair<String, Any?>) = runBlocking { ShizukuCommandTool(fake).execute(mapOf(*args)) }

    @Test fun onlyListedCommandsBecomeArguments() {
        assertEquals(listOf("id"), ShellCommands.argv("whoami", null, null))
        assertEquals(listOf("settings", "get", "global", "wifi_on"), ShellCommands.argv("get_setting", null, "wifi_on"))
        assertEquals(listOf("input", "keyevent", "3"), ShellCommands.argv("key", "home", null))
        assertNull(ShellCommands.argv("get_setting", null, "x; reboot"))
        assertNull(ShellCommands.argv("key", "power", null))
        assertNull(ShellCommands.argv("reboot", null, null))
    }
    @Test fun runsThroughShizukuWhenReady() {
        val fake = Fake()
        val r = run(fake, "command" to "whoami") as ToolResult.Success
        assertTrue(r.message.contains("uid=2000"))
        assertEquals(listOf(listOf("id")), fake.ran)
    }
    @Test fun aFailingCommandIsAFailureAndIsNotRepeatedByTheFallback() {
        val fake = Fake(answer = ShellResult(1, "no"))
        assertTrue(run(fake, "command" to "key", "key" to "home") is ToolResult.Failure)
        assertTrue(fake.pressed.isEmpty())
    }
    @Test fun keysFallBackToAccessibility() {
        val fake = Fake(now = ShizukuState.NOT_RUNNING)
        val r = run(fake, "command" to "key", "key" to "back") as ToolResult.Success
        assertTrue(r.message.contains("Accessibility"))
        assertTrue(fake.ran.isEmpty())
        assertEquals(listOf("back"), fake.pressed)
    }
    @Test fun aFailedConnectionAlsoFallsBack() {
        val fake = Fake(answer = null)
        assertTrue(run(fake, "command" to "key", "key" to "home") is ToolResult.Success)
        assertEquals(listOf("home"), fake.pressed)
    }
    @Test fun otherCommandsSayWhyTheyCannotRun() {
        val r = run(Fake(now = ShizukuState.NO_PERMISSION), "command" to "whoami") as ToolResult.Failure
        assertEquals(ShizukuState.NO_PERMISSION.help, r.reason)
    }
    @Test fun bothOffIsAFailure() {
        assertTrue(run(Fake(now = ShizukuState.NOT_INSTALLED, fallback = null), "command" to "key", "key" to "home") is ToolResult.Failure)
    }
    @Test fun aMissingSecondArgumentRunsNothing() {
        val fake = Fake()
        assertTrue(run(fake, "command" to "key") is ToolResult.Failure)
        assertTrue(fake.ran.isEmpty())
    }
}

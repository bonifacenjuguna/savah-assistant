package savah.assistant.tools

import savah.assistant.screen.ScreenReader
import savah.assistant.screen.ScreenMatch
import savah.assistant.screen.ScreenRead

/** Step 4.1: waits until words appear, or go away. Changes nothing. */
class WaitForTool(private val screen: ScreenReader) : Tool {
    override val spec = ToolSpec(
        name = "wait_for",
        description = "Waits until words are on the screen (or gone). Changes nothing.",
        args = listOf(ArgSpec("text", ArgType.STRING, "The words", maxLength = 80), ArgSpec("gone", ArgType.BOOLEAN, "Wait for them to disappear instead", required = false), ArgSpec("timeout_seconds", ArgType.INTEGER, "Give up after (1 to 30, default 10)", required = false, min = 1.0, max = 30.0), ScreenAct.DELAY),
        risk = RiskLevel.LOW,
        expect = "The words appear (or go) in time.",
        timeoutMs = 45_000
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val text = args["text"] as String
        val gone = args["gone"] == true
        val seconds = (args["timeout_seconds"] as? Long) ?: 10L
        ScreenAct.pauseFirst(screen, args)
        var problem: String? = null
        for (poll in 0..seconds * 1000 / ScreenAct.POLL_MS) {
            val read = screen.read()
            problem = ScreenAct.problem(read)
            if (read is ScreenRead.Ok && ScreenMatch.has(read.nodes, text) != gone)
                return ToolResult.Success(if (gone) "'$text' is gone." else "'$text' is on the screen.")
            screen.pause(ScreenAct.POLL_MS)
        }
        val what = if (gone) "'$text' did not go away" else "'$text' did not appear"
        return ScreenAct.failure(screen, spec.name, "$what in $seconds s." + (problem?.let { " $it" } ?: ""))
    }
}

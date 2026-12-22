package savah.assistant.tools

import savah.assistant.screen.ScreenReader
import savah.assistant.screen.ScreenMatch
import savah.assistant.screen.ScreenRead

/** Step 4.1: one tap on ordinary things. Anything that looks like sending, paying or deleting is refused. */
class TapTool(private val screen: ScreenReader) : Tool {
    override val spec = ToolSpec(
        name = "tap",
        description = "Taps an element on the screen. Refuses things like Send, Pay or Delete.",
        args = listOf(ArgSpec("target", ArgType.STRING, "Words on the element, or its view id", maxLength = 80), ArgSpec("switch", ArgType.STRING, "Make the switch in this row on or off", required = false, allowed = listOf("on", "off")), ScreenAct.EXPECT, ScreenAct.GONE, ScreenAct.DELAY),
        risk = RiskLevel.MEDIUM,
        expect = "The screen changes as expected.",
        timeoutMs = 25_000
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val target = args["target"] as String
        val want = (args["switch"] as? String)?.let { it == "on" }
        ScreenAct.pauseFirst(screen, args)
        val now = screen.read()
        if (want != null && now is ScreenRead.Ok && ScreenMatch.switchState(now.nodes, target) == want)
            return ToolResult.Success("'$target' is already ${args["switch"]}. Nothing was tapped.")
        return ScreenAct.run(screen, spec.name, args - "delay_seconds", "Tapped '$target'.", target, switchOn = want) { seen ->
            val i = ScreenMatch.find(seen.nodes, target)
            when {
                i < 0 -> "'$target' is not on the screen."
                want != null && ScreenMatch.switchState(seen.nodes, target) == null -> "'$target' has no switch."
                ScreenMatch.risky(seen.nodes, i) != null -> "This looks like '${ScreenMatch.risky(seen.nodes, i)}'. Use tap_confirmed, which asks you first."
                !(if (want != null) screen.flip(target) else screen.tap(target)) -> "'$target' could not be tapped."
                else -> null
            }
        }
    }

    override suspend fun verify(args: Map<String, Any?>, result: ToolResult.Success) = ScreenAct.verification(result)
}

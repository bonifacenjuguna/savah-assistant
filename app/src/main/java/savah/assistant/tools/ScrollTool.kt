package savah.assistant.tools

import savah.assistant.screen.ScreenReader

/** Step 4.1: scrolls the screen or one list. */
class ScrollTool(private val screen: ScreenReader) : Tool {
    override val spec = ToolSpec(
        name = "scroll",
        description = "Scrolls the screen, or the list around a target, forward or back.",
        args = listOf(ArgSpec("direction", ArgType.STRING, "Which way", allowed = listOf("forward", "back")), ArgSpec("target", ArgType.STRING, "Something inside the list", required = false, maxLength = 80), ScreenAct.EXPECT, ScreenAct.DELAY),
        risk = RiskLevel.LOW,
        expect = "The list moves.",
        timeoutMs = 25_000
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val forward = args["direction"] == "forward"
        val target = (args["target"] as? String).orEmpty()
        return ScreenAct.run(screen, spec.name, args, "Scrolled ${args["direction"]}.") {
            if (screen.scroll(target, forward)) null else "Nothing could be scrolled ${args["direction"]}."
        }
    }

    override suspend fun verify(args: Map<String, Any?>, result: ToolResult.Success) = ScreenAct.verification(result)
}

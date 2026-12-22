package savah.assistant.tools

import savah.assistant.screen.ScreenReader
import savah.assistant.screen.ScreenMatch
import savah.assistant.screen.ScreenRead

/** Step 4.1: is something on the screen? Changes nothing. */
class FindElementTool(private val screen: ScreenReader) : Tool {
    override val spec = ToolSpec(
        name = "find_element",
        description = "Finds an element on the screen of a supported app by its words or view id. Changes nothing.",
        args = listOf(ArgSpec("target", ArgType.STRING, "Words on the element, or its view id", maxLength = 80), ScreenAct.DELAY),
        risk = RiskLevel.LOW,
        expect = "The element is on the screen.",
        timeoutMs = 25_000
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        ScreenAct.pauseFirst(screen, args)
        val read = screen.read()
        if (read !is ScreenRead.Ok) return ScreenAct.failure(screen, spec.name, ScreenAct.problem(read)!!)
        val target = args["target"] as String
        val i = ScreenMatch.find(read.nodes, target)
        if (i < 0) return ScreenAct.failure(screen, spec.name, "'$target' is not on the screen.")
        val row = ScreenMatch.row(read.nodes, i)
        val state = ScreenMatch.switchState(read.nodes, target)?.let { if (it) ", switch on" else ", switch off" }.orEmpty()
        val tappable = if (row.first().clickable) ", can be tapped" else ""
        return ToolResult.Success("Found '$target'$tappable$state.")
    }
}

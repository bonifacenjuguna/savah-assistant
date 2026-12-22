package savah.assistant.tools

import savah.assistant.screen.ScreenReader

/** Step 4.1: the system buttons. */
class PressKeyTool(private val screen: ScreenReader) : Tool {
    override val spec = ToolSpec(
        name = "press_key",
        description = "Presses back, home, recents, notifications or quick settings.",
        args = listOf(ArgSpec("key", ArgType.STRING, "Which button", allowed = listOf("back", "home", "recents", "notifications", "quick_settings")), ScreenAct.EXPECT, ScreenAct.GONE, ScreenAct.DELAY),
        risk = RiskLevel.MEDIUM,
        expect = "The screen changes as expected.",
        timeoutMs = 25_000
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val key = args["key"] as String
        return ScreenAct.run(screen, spec.name, args, "Pressed $key.") { if (screen.key(key)) null else "Android refused the $key button." }
    }

    override suspend fun verify(args: Map<String, Any?>, result: ToolResult.Success) = ScreenAct.verification(result)
}

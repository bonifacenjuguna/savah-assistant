package savah.assistant.tools

import savah.assistant.screen.ScreenReader
import savah.assistant.screen.TypeOutcome

/** Step 4.1: types into a text field. Never into a password field. */
class TypeTextTool(private val screen: ScreenReader) : Tool {
    override val spec = ToolSpec(
        name = "type_text",
        description = "Types text into a field (the focused one when no target is given). Never into passwords.",
        args = listOf(ArgSpec("text", ArgType.STRING, "What to type", maxLength = 500), ArgSpec("target", ArgType.STRING, "Words or view id of the field", required = false, maxLength = 80), ScreenAct.EXPECT, ScreenAct.DELAY),
        risk = RiskLevel.MEDIUM,
        expect = "The typed text is in the field.",
        timeoutMs = 25_000
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val text = args["text"] as String
        val target = (args["target"] as? String).orEmpty()
        return ScreenAct.run(screen, spec.name, args, "Typed ${text.length} character(s).", typed = text) {
            when (screen.type(target, text)) {
                TypeOutcome.TYPED -> null
                TypeOutcome.PASSWORD -> "Savah never types into password fields."
                TypeOutcome.NO_FIELD -> "No text field found. Tap the field first, or give target."
                TypeOutcome.REFUSED -> "The app did not accept the text."
            }
        }
    }

    override suspend fun verify(args: Map<String, Any?>, result: ToolResult.Success) = ScreenAct.verification(result)
}

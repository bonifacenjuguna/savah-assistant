package savah.assistant.tools

import savah.assistant.understand.Grammar

class FixGrammarTool : Tool {
    override val spec = ToolSpec(
        name = "fix_grammar",
        description = "Fixes capitals, apostrophes, doubled words and a/an in a text.",
        args = listOf(ArgSpec("text", ArgType.STRING, "The text to fix", maxLength = 500)),
        risk = RiskLevel.LOW,
        expect = "The fixed text."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = ToolResult.Success(Grammar.tidy(args["text"] as String))
}

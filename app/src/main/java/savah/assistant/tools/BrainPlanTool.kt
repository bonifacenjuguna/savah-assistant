package savah.assistant.tools

import savah.assistant.brain.Brain
import savah.assistant.brain.FakeBrain
import savah.assistant.brain.RuleBrain

/** Shows what a brain would do with a sentence. Runs nothing. */
class BrainPlanTool(private val tools: () -> List<Tool>) : Tool {
    override val spec = ToolSpec(
        name = "brain_plan",
        description = "Preview the tool calls for a sentence, without running them.",
        args = listOf(
            ArgSpec("text", ArgType.STRING, "What you want", maxLength = 200),
            ArgSpec("brain", ArgType.STRING, "Which brain", required = false, allowed = listOf("rule", "fake"))
        ),
        risk = RiskLevel.LOW,
        expect = "A numbered plan or a question."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val brain: Brain = if (args["brain"] == "fake") FakeBrain() else RuleBrain()
        val plan = brain.think(args["text"] as String)
        plan.question?.let { return ToolResult.Success(it) }
        val all = tools()
        val lines = plan.steps.mapIndexed { i, p ->
            val spec = all.firstOrNull { it.spec.name == p.tool }?.spec
            val state = when {
                spec == null -> "unknown tool"
                ToolValidator.check(spec, p.args) is Validation.Invalid -> "invalid: " + (ToolValidator.check(spec, p.args) as Validation.Invalid).errors.first().message
                spec.risk.needsConfirmation -> "needs your confirmation"
                else -> "ready, ${spec.risk.label} risk"
            }
            "${i + 1}. ${p.tool} ${p.args} - $state, ${(p.confidence * 100).toInt()}% sure" + (p.note?.let { " ($it)" } ?: "")
        }
        return ToolResult.Success(lines.joinToString("\n"))
    }
}

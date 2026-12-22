package savah.assistant.tools

typealias ToolSource = () -> List<Tool>

/** Runs the golden scenarios, so a flow can check the phone on a schedule. */
class RunScenariosTool(private val tools: ToolSource) : Tool {
    override val spec = ToolSpec(
        name = "run_scenarios",
        description = "Runs the 10 golden scenarios and reports pass or fail. Opens Settings.",
        args = emptyList(),
        risk = RiskLevel.MEDIUM,
        expect = "A pass or fail line per scenario.",
        timeoutMs = 120_000
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val registry = ToolRegistry().apply { tools().forEach { register(it) } }
        val results = Scenarios.run(registry)
        val text = Scenarios.summary(results) + results.joinToString("") { "\n${if (it.passed) "PASS" else "FAIL"} ${it.name}" }
        return ToolResult.Success(text, historyMessage = Scenarios.summary(results))
    }
}

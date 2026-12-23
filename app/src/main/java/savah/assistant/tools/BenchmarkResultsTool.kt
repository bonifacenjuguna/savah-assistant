package savah.assistant.tools

import savah.assistant.llm.ModelBench

class BenchmarkResultsTool(private val bench: ModelBench) : Tool {
    override val spec = ToolSpec(
        name = "benchmark_results",
        description = "Shows the saved speed tests of AI models.",
        risk = RiskLevel.LOW,
        expect = "The result lists the tests."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val all = bench.results()
        val text = if (all.isEmpty()) "No model tests yet." else all.take(10).joinToString("\n") { it.line() }
        val exam = bench.scores().take(10).joinToString("\n")
        return ToolResult.Success(if (exam.isEmpty()) text else "$text\n$exam", historyMessage = "Model tests shown")
    }
}

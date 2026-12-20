package savah.assistant.tools

/** A pretend tool for the action log tests: counts how often it really ran, and its result and check can be changed between runs. */
internal class TestTool(
    override val spec: ToolSpec,
    var next: () -> ToolResult = { ToolResult.Success("ok") },
    var check: Verification = Verification.NotChecked("no check")
) : Tool {
    var runs = 0
    override suspend fun execute(args: Map<String, Any?>): ToolResult { runs++; return next() }
    override suspend fun verify(args: Map<String, Any?>, result: ToolResult.Success): Verification = check
}

internal fun testSpec(name: String = "demo_tool", risk: RiskLevel = RiskLevel.LOW, args: List<ArgSpec> = emptyList()) =
    ToolSpec(name, "A test tool.", args, risk, "It works.")

internal fun registryOf(vararg tools: Tool): ToolRegistry = ToolRegistry().apply { tools.forEach { register(it) } }

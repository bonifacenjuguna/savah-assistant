package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Shares the time you have between open tasks: 25 minute blocks with 5 minute breaks. */
class FocusPlanTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "focus_plan",
        description = "Plans focus blocks for your open tasks.",
        args = listOf(ArgSpec("minutes", ArgType.INTEGER, "Minutes you have", min = 25.0, max = 600.0)),
        risk = RiskLevel.LOW,
        expect = "A block by block plan."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val blocks = (((args["minutes"] as Number).toInt() + 5) / 30).coerceAtLeast(1)
            val open = data.tasks.list().filter { !it.done }.sortedBy { it.dueAt ?: Long.MAX_VALUE }.take(blocks)
            val plan = open.mapIndexed { i, t -> "Minute ${i * 30} to ${i * 30 + 25}: ${t.title}" }
            ToolResult.Success(if (plan.isEmpty()) "No open tasks to plan." else plan.joinToString("\n"), historyMessage = "${plan.size} focus block(s)")
        } catch (e: Exception) {
            ToolResult.Failure("Could not read the tasks.")
        }
    }
}

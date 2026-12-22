package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.Period

object AgeTool : Tool {
    override val spec = ToolSpec(
        name = "age_from_date",
        description = "Age in full years from a birth date.",
        args = listOf(ArgSpec("birth_date", ArgType.STRING, "Date as 1990-05-20")),
        risk = RiskLevel.LOW,
        expect = "The answer is shown."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val a = args
            val b = LocalDate.parse((a["birth_date"] as String).trim())
            require(!b.isAfter(LocalDate.now())) { "That date is in the future" }
            ToolResult.Success("${Period.between(b, LocalDate.now()).years} years old")
        } catch (e: Exception) {
            ToolResult.Failure(e.message ?: "Could not read the input.")
        }
    }
}

package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.Duration

object TimeBetweenTool : Tool {
    override val spec = ToolSpec(
        name = "time_between",
        description = "Hours and minutes from one clock time to another.",
        args = listOf(ArgSpec("start", ArgType.STRING, "Time as 09:15"), ArgSpec("end", ArgType.STRING, "Time as 17:40")),
        risk = RiskLevel.LOW,
        expect = "The answer is shown."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val a = args
            var m = Duration.between(LocalTime.parse((a["start"] as String).trim().padStart(5, '0')), LocalTime.parse((a["end"] as String).trim().padStart(5, '0'))).toMinutes()
            if (m < 0) m += 1440
            ToolResult.Success("${m / 60} h ${m % 60} min")
        } catch (e: Exception) {
            ToolResult.Failure(e.message ?: "Could not read the input.")
        }
    }
}

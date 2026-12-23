package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.calendar.CalResult
import savah.assistant.speech.Words
import savah.assistant.understand.Questions
import java.time.Instant
import java.time.LocalTime

class AskDataTool(private val data: DataAccess, private val words: Words?) : Tool {
    override val spec = ToolSpec(
        name = "ask_data",
        description = "Answers a question about your tasks, notes, reminders, events and lists.",
        args = listOf(ArgSpec("question", ArgType.STRING, "For example: what is due tomorrow", maxLength = 200)),
        risk = RiskLevel.LOW,
        expect = "The result answers the question."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val now = data.nowMs()
            val today = Instant.ofEpochMilli(now).atZone(data.zone).toLocalDate()
            val q = Questions.parse(args["question"] as String, today)
                ?: return@withContext ToolResult.Failure("I cannot answer that yet. Try: what is due tomorrow, or when is my next reminder.")
            val events = runCatching {
                val from = today.atTime(LocalTime.MIDNIGHT).atZone(data.zone).toInstant().toEpochMilli()
                val until = if (q is Questions.Query.OnDays) q.from.plusDays(q.days.toLong() + 1) else today.plusDays(366)
                (data.calendar.between(minOf(from, now), until.atStartOfDay(data.zone).toInstant().toEpochMilli()) as? CalResult.Ok)?.value
            }.getOrNull()
            val facts = Questions.Facts(data.tasks.list(), data.notes.list(), data.reminders.all(), events, words?.lists?.items().orEmpty(), now, data.zone)
            ToolResult.Success(Questions.answer(q, facts), historyMessage = "Question answered")
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}

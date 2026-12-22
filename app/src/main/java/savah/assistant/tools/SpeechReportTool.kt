package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.speech.AccuracyLog

/** Average accuracy and delay of the saved speech tests. */
class SpeechReportTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "speech_report",
        description = "Shows the average accuracy and delay of your saved speech tests, quiet and noisy.",
        risk = RiskLevel.LOW,
        expect = "One line for each condition."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        ToolResult.Success(AccuracyLog.summary(data.notes.list().firstOrNull { it.title == AccuracyLog.TITLE }?.body.orEmpty()))
    }
}

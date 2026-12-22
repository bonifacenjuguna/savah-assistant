package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.speech.SpeechOutput
import savah.assistant.speech.TalkStore

class VoiceOutStatusTool(private val output: SpeechOutput, private val store: TalkStore?) : Tool {
    override val spec = ToolSpec(
        name = "voice_out_status",
        description = "Can Savah speak: the engine, the offline voice and the reply settings.",
        risk = RiskLevel.LOW,
        expect = "Says whether speaking is ready.",
        timeoutMs = 20_000
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val status = output.status()
        val s = withContext(Dispatchers.IO) { store?.settings() }
        return ToolResult.Success(listOfNotNull(
            if (status.ready) "Ready: ${status.voice}" else "Not ready.",
            status.note,
            s?.let { "Replies ${it.reply.id}, trust ${it.trust.id}, follow-up ${if (it.followUp) "on" else "off"}, speed ${it.rate}." }
        ).joinToString("\n"))
    }
}

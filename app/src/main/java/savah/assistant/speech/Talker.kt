package savah.assistant.speech

sealed class SayResult {
    object Spoken : SayResult()
    object Interrupted : SayResult()
    /** Not said on purpose (quiet hours, headphones only, the microphone is open). */
    data class Skipped(val reason: String) : SayResult()
    data class Failed(val reason: String) : SayResult()
}

data class OutputStatus(val ready: Boolean, val engine: String?, val voice: String?, val note: String? = null)

/** Step 5.4: spoken feedback. One sentence at a time: a second caller waits, so Savah never talks over itself. */
interface SpeechOutput {
    /** Returns when the sentence has finished (or was stopped). */
    suspend fun say(text: String): SayResult
    fun stop()
    suspend fun status(): OutputStatus

    companion object {
        val Unavailable: SpeechOutput = object : SpeechOutput {
            override suspend fun say(text: String): SayResult = SayResult.Failed("Speaking is not available in this registry.")
            override fun stop() {}
            override suspend fun status() = OutputStatus(false, null, null, "Speaking is not available in this registry.")
        }
    }
}

/** What the voice tools need: a mouth, and somewhere to keep the settings. */
class VoiceKit(val output: SpeechOutput, val store: TalkStore?) {
    companion object { val Unavailable = VoiceKit(SpeechOutput.Unavailable, null) }
}

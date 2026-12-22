package savah.assistant.speech

data class SpeechStatus(val model: String?, val microphone: Boolean, val listening: Boolean)

/** [manual]: only Send ends it. */
data class ListenOptions(val seconds: Int = 10, val manual: Boolean = false)

/** Step 5.2: what the voice tools need from the phone. */
interface Speech {
    fun status(): SpeechStatus
    suspend fun listen(maxSeconds: Int): ListenOutcome
    suspend fun listen(options: ListenOptions): ListenOutcome = listen(options.seconds)

    companion object {
        val Unavailable: Speech = object : Speech {
            override fun status() = SpeechStatus(null, microphone = false, listening = false)
            override suspend fun listen(maxSeconds: Int): ListenOutcome = ListenOutcome.Failed("Speech is not available in this registry.")
        }
    }
}

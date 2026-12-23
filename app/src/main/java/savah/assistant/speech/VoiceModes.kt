package savah.assistant.speech

/** One-tap ways of talking. A mode never picks the boldest trust, and keeps your voice, speed and quiet hours. */
enum class VoiceMode(val title: String, val about: String) {
    EVERYDAY("Everyday", "Short answers, asks before real changes"),
    CAREFUL("Careful", "Full answers, asks before every change"),
    HANDS_FREE("Hands free", "Keeps listening after each command"),
    SILENT("Silent", "Answers on screen only");

    fun applyTo(s: TalkSettings): TalkSettings = when (this) {
        EVERYDAY -> s.copy(reply = ReplyStyle.SHORT, trust = Trust.BALANCED, followUp = true, keepListening = false)
        CAREFUL -> s.copy(reply = ReplyStyle.FULL, trust = Trust.CAREFUL, followUp = true, keepListening = false)
        HANDS_FREE -> s.copy(reply = ReplyStyle.SHORT, trust = Trust.BALANCED, followUp = true, keepListening = true)
        SILENT -> s.copy(reply = ReplyStyle.OFF, followUp = false, keepListening = false)
    }

    companion object {
        /** The mode these settings match, or null when you have mixed your own. */
        fun of(s: TalkSettings): VoiceMode? = values().firstOrNull { it.applyTo(s) == s }
    }
}

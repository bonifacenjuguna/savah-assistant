package savah.assistant.speech

/** Is everything voice needs in place? Each problem names the button that fixes it. */
object VoiceHealth {
    enum class Fix { MICROPHONE, MODEL, VOICE_ENGINE, NOTIFICATIONS }
    data class Item(val title: String, val detail: String, val ok: Boolean, val fix: Fix?)

    fun check(microphone: Boolean, model: String?, voice: OutputStatus?, notifications: Boolean, speakReminders: Boolean): List<Item> {
        fun item(title: String, ok: Boolean, good: String, bad: String, fix: Fix) = Item(title, if (ok) good else bad, ok, if (ok) null else fix)
        return listOfNotNull(
            item("Microphone", microphone, "Allowed", "Not allowed yet", Fix.MICROPHONE),
            item("Speech model", model != null, model.orEmpty(), "Import a model so Savah can hear you", Fix.MODEL),
            // Null while the engine is still starting: not a problem yet.
            voice?.let { item("Voice", it.ready, listOfNotNull(it.voice, it.note).joinToString(". "), it.note ?: "No voice", Fix.VOICE_ENGINE) },
            if (speakReminders) item("Notifications", notifications, "Allowed", "Reminders cannot show, so they cannot be spoken", Fix.NOTIFICATIONS) else null
        )
    }

    fun headline(items: List<Item>): String = items.count { !it.ok }.let { if (it == 0) "Ready to talk" else if (it == 1) "1 thing to fix" else "$it things to fix" }
}

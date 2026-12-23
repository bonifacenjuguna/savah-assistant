package savah.assistant.speech

import java.io.File

/** How much Savah says back. */
enum class ReplyStyle(val id: String) { OFF("off"), SHORT("short"), FULL("full") }

/** How much may run from a spoken sentence before Savah asks. High-risk tools always need a tap, whatever this says. */
enum class Trust(val id: String) { CAREFUL("careful"), BALANCED("balanced"), BOLD("bold") }

/** Step 5.3 + 5.4: how voice acts and answers. Plain key=value text, so later settings can be added without breaking old files. */
data class TalkSettings(
    val reply: ReplyStyle = ReplyStyle.SHORT,
    val trust: Trust = Trust.BALANCED,
    /** After a question, listen for the answer without a tap. */
    val followUp: Boolean = true,
    /** After an action, keep listening for the next command. */
    val keepListening: Boolean = false,
    val rate: Double = 1.0,
    val pitch: Double = 1.0,
    /** An engine voice name, or empty for the best offline one. */
    val voice: String = "",
    val headphonesOnly: Boolean = false,
    /** Hours 0 to 23, or -1 for none. */
    val quietFrom: Int = -1,
    val quietTo: Int = -1,
    /** Read screen text, passwords and notifications out loud. */
    val readPrivate: Boolean = false,
    /** Say a reminder aloud when it rings. Off by default: others can hear it. */
    val speakReminders: Boolean = false
) {
    fun quietAt(hour: Int): Boolean = when {
        quietFrom < 0 || quietTo < 0 || quietFrom == quietTo -> false
        quietFrom < quietTo -> hour in quietFrom until quietTo
        else -> hour >= quietFrom || hour < quietTo
    }

    /** Why nothing may be spoken right now, or null. */
    fun blocked(hour: Int, headphones: Boolean): String? = when {
        quietAt(hour) -> "Quiet hours are on."
        headphonesOnly && !headphones -> "Replies are set to headphones only."
        else -> null
    }

    fun encode(): String = listOf(
        "reply=${reply.id}", "trust=${trust.id}", "follow_up=$followUp", "keep_listening=$keepListening", "rate=$rate", "pitch=$pitch",
        "voice=${voice.replace("\n", " ")}", "headphones_only=$headphonesOnly", "quiet_from=$quietFrom", "quiet_to=$quietTo", "read_private=$readPrivate", "speak_reminders=$speakReminders"
    ).joinToString("\n", postfix = "\n")

    companion object {
        /** Anything unreadable keeps its default. */
        fun decode(text: String): TalkSettings {
            val m = text.lineSequence().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
            val d = TalkSettings()
            fun flag(k: String, v: Boolean) = m[k]?.toBooleanStrictOrNull() ?: v
            fun hour(k: String) = m[k]?.toIntOrNull()?.takeIf { it in 0..23 } ?: -1
            fun speed(k: String) = m[k]?.toDoubleOrNull()?.takeIf { !it.isNaN() }?.coerceIn(0.5, 2.0) ?: 1.0
            return TalkSettings(
                ReplyStyle.values().firstOrNull { it.id == m["reply"] } ?: d.reply,
                Trust.values().firstOrNull { it.id == m["trust"] } ?: d.trust,
                flag("follow_up", d.followUp), flag("keep_listening", d.keepListening), speed("rate"), speed("pitch"),
                m["voice"].orEmpty(), flag("headphones_only", d.headphonesOnly), hour("quiet_from"), hour("quiet_to"), flag("read_private", d.readPrivate),
                flag("speak_reminders", d.speakReminders)
            )
        }
    }
}

/** Counts and times only, never words. */
data class TalkNumbers(
    val turns: Int = 0, val ran: Int = 0, val failed: Int = 0, val cancelled: Int = 0, val tapped: Int = 0,
    val routeMs: Long = 0, val routed: Int = 0, val actionMs: Long = 0
) {
    fun summary(): String {
        if (turns == 0) return "No voice commands yet."
        val route = if (routed == 0) 0 else routeMs / routed
        val action = if (ran == 0) 0 else actionMs / ran
        return "$turns command(s): $ran action(s) done, $failed failed, $cancelled cancelled, $tapped left for a tap. " +
            "Understanding takes $route ms and an action $action ms on average."
    }
}

/** The two small files next to the dictionary. */
class TalkStore(private val dir: File) {
    private val settingsFile get() = File(dir, "talk.txt")
    private val numbersFile get() = File(dir, "talk_numbers.txt")

    fun settings(): TalkSettings = synchronized(LOCK) { if (settingsFile.isFile) TalkSettings.decode(settingsFile.readText()) else TalkSettings() }

    fun save(s: TalkSettings) = synchronized(LOCK) { write(settingsFile, s.encode()) }

    fun change(edit: (TalkSettings) -> TalkSettings): TalkSettings = synchronized(LOCK) { edit(settings()).also { write(settingsFile, it.encode()) } }

    fun numbers(): TalkNumbers = synchronized(LOCK) {
        val f = runCatching { numbersFile.readText().trim().split(',').map { it.toLong() } }.getOrNull()
        if (f == null || f.size != 8) TalkNumbers()
        else TalkNumbers(f[0].toInt(), f[1].toInt(), f[2].toInt(), f[3].toInt(), f[4].toInt(), f[5], f[6].toInt(), f[7])
    }

    fun count(edit: (TalkNumbers) -> TalkNumbers) = synchronized(LOCK) {
        val n = edit(numbers())
        write(numbersFile, "${n.turns},${n.ran},${n.failed},${n.cancelled},${n.tapped},${n.routeMs},${n.routed},${n.actionMs}")
    }

    fun clearNumbers() = synchronized(LOCK) { numbersFile.delete(); Unit }

    private fun write(file: File, text: String) {
        dir.mkdirs()
        val side = File(dir, file.name + ".tmp")
        side.writeText(text)
        if (!side.renameTo(file)) { file.writeText(text); side.delete() }
    }

    private companion object { val LOCK = Any() }
}

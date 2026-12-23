package savah.assistant.speech

/** Spoken words that steer the conversation itself, in English and a little Swahili and Sheng. Whole sentences only. */
object Replies {
    enum class Control { STOP, REPEAT, HELP, BYE, SLOWER, FASTER }

    private val strongYes = setOf("yes", "yeah", "yep", "yup", "sure", "ok", "okay", "confirm", "confirmed", "proceed", "correct", "ndio", "ndiyo", "sawa", "poa", "endelea", "fanya")
    private val yesPhrases = listOf("do it", "go ahead", "go on")
    private val softYes = setOf("please", "it", "that", "do", "go", "ahead", "on", "thanks", "thank", "you", "savah", "then", "just", "right", "fine")
    private val no = setOf("no", "nope", "nah", "not", "don't", "dont", "cancel", "stop", "never", "hapana", "wacha", "acha", "usifanye", "wrong")

    private fun words(text: String) = text.lowercase().replace('’', '\'').replace(Regex("[^\\p{L}\\p{N}' ]"), " ").split(' ').filter { it.isNotEmpty() }

    /** True or false for a clear answer, null when it is neither. A "no" anywhere wins, so a doubtful answer never runs anything. */
    fun yesNo(text: String): Boolean? {
        val w = words(text)
        if (w.isEmpty() || w.size > 6) return null
        if (w.any { it in no }) return false
        val joined = w.joinToString(" ")
        val strong = w.any { it in strongYes } || yesPhrases.any { joined.contains(it) }
        return if (strong && w.all { it in strongYes || it in softYes }) true else null
    }

    fun control(text: String): Control? = when (words(text).joinToString(" ")) {
        "stop", "cancel", "never mind", "nevermind", "stop listening", "stop talking", "be quiet", "wacha", "acha", "cancel that" -> Control.STOP
        "repeat", "repeat that", "say that again", "say again", "pardon", "what did you say", "rudia" -> Control.REPEAT
        "speak slower", "talk slower", "slower", "slow down", "ongea polepole" -> Control.SLOWER
        "speak faster", "talk faster", "faster", "speed up", "ongea haraka" -> Control.FASTER
        "help", "what can i say", "what can you do", "help me" -> Control.HELP
        "goodbye", "bye", "bye bye", "that's all", "thats all", "that is all", "thank you", "thanks", "asante", "kwaheri" -> Control.BYE
        else -> null
    }

    const val HELP = "You can say: open Chrome. Remind me to call mom at five p m. Torch on. Add task buy milk. What next. Say stop to end."

    /** True when the microphone most likely heard Savah's own voice. */
    fun isEcho(heard: String, said: String): Boolean {
        val a = words(heard)
        val b = words(said)
        if (a.size < 3 || b.isEmpty()) return false
        // The tail of a sentence is what leaks in. Repeating its start ("turn the torch on") is a person answering.
        if ((" " + b.joinToString(" ")).endsWith(" " + a.joinToString(" "))) return true
        return Sounds.alike(a.joinToString(" "), b.joinToString(" ")) >= 0.85
    }
}

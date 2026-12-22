package savah.assistant.speech

/** Raises a quiet voice before any engine hears it, and notes whether the recording was too quiet or too noisy. */
class BoostedSource(private val inner: AudioSource, private val boost: Boolean) : AudioSource {
    private var gain = 1.0
    private var loudest = 0
    private var quietest = Int.MAX_VALUE
    private var reads = 0

    override fun start() = inner.start()
    override fun close() = inner.close()

    override fun read(buffer: ShortArray): Int {
        val n = inner.read(buffer)
        if (n <= 0) return n
        var peak = 0
        for (i in 0 until n) peak = maxOf(peak, kotlin.math.abs(buffer[i].toInt()))
        loudest = maxOf(loudest, peak)
        if (++reads > 2) quietest = minOf(quietest, peak)
        if (boost && peak > NOISE_FLOOR) {
            val wanted = (TARGET.toDouble() / peak).coerceIn(1.0, MAX_GAIN)
            // Down at once so nothing clips, up slowly so noise is not pumped.
            gain = if (wanted < gain) wanted else gain + (wanted - gain) * 0.2
        }
        if (boost && gain > 1.0) for (i in 0 until n) buffer[i] = (buffer[i] * gain).toInt().coerceIn(-32768, 32767).toShort()
        return n
    }

    fun hint(): String? = when {
        reads < 5 -> null
        loudest < 2_500 -> "Your voice was very quiet: hold the phone closer."
        quietest != Int.MAX_VALUE && quietest > 4_000 -> "The room is noisy: move somewhere quieter or speak closer."
        else -> null
    }

    companion object {
        private const val TARGET = 14_000
        private const val NOISE_FLOOR = 500
        private const val MAX_GAIN = 4.0
    }
}

/** Fixes to the sentence itself: "um", stuttered words and "scratch that". */
object VoiceEdits {
    private val fillers = Regex("\\b(?:um+|uh+|erm+|hmm+)\\b ?", RegexOption.IGNORE_CASE)
    private val stutter = Regex("\\b(the|to|a|and|my|i|open|me)( \\1)+\\b", RegexOption.IGNORE_CASE)
    private val scratch = Regex("^.*\\b(?:scratch that|no wait|cancel that)\\b ?", RegexOption.IGNORE_CASE)

    fun apply(text: String): String {
        val cut = scratch.replace(text, "")
        val clean = stutter.replace(fillers.replace(cut, ""), "$1").trim()
        return clean.ifEmpty { text }
    }
}

/** Picks among the engine's guesses the one that makes most sense here. Earlier guesses win ties. */
object Guesses {
    fun pick(guesses: List<String>, isCommand: (String) -> Boolean, familiar: List<String>): String {
        fun score(index: Int, g: String): Double {
            val close = familiar.maxOfOrNull { Sounds.alike(g, it) } ?: 0.0
            return (if (isCommand(g)) 1.0 else 0.0) + (if (close >= 0.85) close else 0.0) - index * 0.15
        }
        return guesses.withIndex().maxByOrNull { score(it.index, it.value) }?.value.orEmpty()
    }
}

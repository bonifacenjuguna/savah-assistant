package savah.assistant.speech

import org.json.JSONObject

/** Step 5.2: 16 kHz mono sound, from the microphone or (in tests) from a script. */
interface AudioSource : AutoCloseable {
    fun start()
    /** Samples written into [buffer], or a negative number when the microphone broke. */
    fun read(buffer: ShortArray): Int
}

/** The part of Vosk a session uses. Every answer is the recogniser's own JSON text. */
interface RecognizerPort : AutoCloseable {
    fun accept(buffer: ShortArray, count: Int): Boolean
    fun result(): String
    fun partial(): String
    fun finish(): String
}

sealed class ListenOutcome {
    /** [confidence] is 0 to 100 when known. [lagMs] is the time from the last new word to the finished text. */
    data class Heard(val text: String, val confidence: Int?, val lagMs: Long) : ListenOutcome() {
        /** Words the engine was unsure of. Empty when the engine does not say. */
        var unsure: List<String> = emptyList()
    }
    data class Failed(val reason: String) : ListenOutcome()
}

/**
 * One spoken command: read sound, feed the recogniser, stop when the person stops. Time is counted from the samples read,
 * so the tests need no clock. Blocking: call it off the main thread.
 */
class SpeechSession(
    private val rate: Int = RATE,
    private val startTimeoutMs: Long = 6_000,
    private val endSilenceMs: Long = 1_500,
    private val nanoTime: () -> Long = System::nanoTime,
    private val manual: Boolean = false,
    private val choose: (List<String>) -> String = { it.firstOrNull().orEmpty() }
) {
    private fun heardIn(json: String): String {
        val guesses = runCatching {
            val a = JSONObject(json).getJSONArray("alternatives")
            (0 until a.length()).map { a.getJSONObject(it).optString("text").trim() }.filter { it.isNotEmpty() }
        }.getOrNull()
        return if (guesses == null) textOf(json, "text") else if (guesses.isEmpty()) "" else choose(guesses)
    }

    fun run(
        source: AudioSource,
        recognizer: RecognizerPort,
        maxMs: Long,
        keepGoing: () -> Boolean = { true },
        onUpdate: (partial: String, level: Float) -> Unit = { _, _ -> },
        paused: () -> Boolean = { false }
    ): ListenOutcome {
        val buffer = ShortArray(rate / 10)
        var samples = 0L
        var ms = 0L
        var lastChange = 0L
        var partial = ""
        var text = ""
        var confidence: Int? = null
        var signal = false
        var unsure = emptyList<String>()
        var emptyReads = 0
        source.start()
        while (ms < maxMs && keepGoing()) {
            val n = source.read(buffer)
            if (n < 0) return ListenOutcome.Failed("The microphone stopped working (code $n). Another app may be using it.")
            if (n == 0) {
                if (++emptyReads > MAX_EMPTY_READS) return ListenOutcome.Failed("The microphone gave no sound. Another app may be using it.")
                continue
            }
            emptyReads = 0
            // While paused the microphone is drained and thrown away, and no time passes.
            if (paused()) { onUpdate(join(text, partial), 0f); continue }
            samples += n
            ms = samples * 1000 / rate
            var sum = 0.0
            for (i in 0 until n) { val v = buffer[i].toDouble(); sum += v * v; if (buffer[i].toInt() != 0) signal = true }
            // Android hands a background app perfect silence instead of an error.
            if (!signal && ms >= MUTED_AFTER_MS) return ListenOutcome.Failed("Only silence came from the microphone. Keep Savah on screen while you speak, and check the microphone is not switched off.")
            val level = (Math.sqrt(sum / n) / FULL_LEVEL).coerceIn(0.0, 1.0).toFloat()
            if (recognizer.accept(buffer, n)) {
                val json = recognizer.result()
                val done = heardIn(json)
                if (done.isNotEmpty()) {
                    text = join(text, done)
                    confidence = confidenceOf(json)
                    unsure = unsure + unsureOf(json)
                    if (!manual) { partial = ""; break }
                    lastChange = ms
                }
                partial = ""
            } else {
                val now = textOf(recognizer.partial(), "partial")
                if (now.isNotEmpty() && now != partial) { partial = now; lastChange = ms }
            }
            onUpdate(join(text, partial), level)
            if (manual) continue
            if (partial.isEmpty() && ms >= startTimeoutMs) break
            if (partial.isNotEmpty() && ms - lastChange >= endSilenceMs) break
        }
        val started = nanoTime()
        if (manual || text.isEmpty()) {
            val json = recognizer.finish()
            val rest = heardIn(json)
            if (rest.isNotEmpty()) {
                text = join(text, rest)
                confidence = confidenceOf(json)
                unsure = unsure + unsureOf(json)
            }
        }
        if (text.isEmpty()) return ListenOutcome.Failed("I heard no words. Speak after tapping, a little closer to the phone.")
        val waited = if (lastChange > 0) ms - lastChange else 0L
        return ListenOutcome.Heard(text, confidence, waited + (nanoTime() - started) / 1_000_000).also { it.unsure = unsure }
    }

    companion object {
        const val RATE = 16_000
        const val MUTED_AFTER_MS = 2_000L
        const val MAX_EMPTY_READS = 200
        private const val FULL_LEVEL = 6_000.0

        private fun join(a: String, b: String) = if (a.isEmpty()) b else if (b.isEmpty()) a else "$a $b"

        fun textOf(json: String, key: String): String = runCatching { JSONObject(json).optString(key).trim() }.getOrDefault("")

        fun unsureOf(json: String): List<String> = runCatching {
            val words = JSONObject(json).getJSONArray("result")
            (0 until words.length()).map { words.getJSONObject(it) }.filter { it.getDouble("conf") < 0.6 }.map { it.getString("word") }
        }.getOrDefault(emptyList())

        /** The average of the per-word confidences Vosk gives when asked for words, as 0 to 100. */
        fun confidenceOf(json: String): Int? = runCatching {
            val words = JSONObject(json).optJSONArray("result") ?: return@runCatching null
            if (words.length() == 0) return@runCatching null
            var total = 0.0
            for (i in 0 until words.length()) total += words.getJSONObject(i).getDouble("conf")
            Math.round(total / words.length() * 100).toInt().coerceIn(0, 100)
        }.getOrNull()
    }
}

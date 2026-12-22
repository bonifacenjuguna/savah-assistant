package savah.assistant.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechSessionTest {
    /** Each read is 100 ms of sound at [level]. */
    private class Mic(private val level: Short = 1000, private val code: Int? = null) : AudioSource {
        var reads = 0
        override fun start() {}
        override fun read(buffer: ShortArray): Int { reads++; buffer.fill(level); return code ?: buffer.size }
        override fun close() {}
    }

    private class Ears(private val partials: (Int) -> String, private val endAt: Int = -1, private val last: String = "") : RecognizerPort {
        private var n = 0
        override fun accept(buffer: ShortArray, count: Int) = ++n == endAt
        override fun result() = """{"result":[{"conf":1.0,"word":"open"},{"conf":0.5,"word":"chrome"}],"text":"open chrome"}"""
        override fun partial() = """{"partial":"${partials(n)}"}"""
        override fun finish() = """{"text":"$last"}"""
        override fun close() {}
    }

    private fun session() = SpeechSession(nanoTime = { 0L })

    @Test fun theRecognisersEndOfSentenceStopsIt() {
        val mic = Mic()
        val r = session().run(mic, Ears({ "open" }, endAt = 8), 10_000)
        assertEquals(ListenOutcome.Heard("open chrome", 75, 700L), r)
        assertEquals(8, mic.reads)
    }

    @Test fun aPauseAfterWordsStopsIt() {
        val mic = Mic()
        val r = session().run(mic, Ears({ "hello" }, last = "hello"), 10_000)
        assertEquals(ListenOutcome.Heard("hello", null, 1_500L), r)
        assertEquals(16, mic.reads)
    }

    @Test fun noWordsGivesUpAfterSixSeconds() {
        val mic = Mic()
        assertTrue(session().run(mic, Ears({ "" }), 10_000) is ListenOutcome.Failed)
        assertEquals(60, mic.reads)
    }

    @Test fun pureSilenceMeansAndroidMutedUs() {
        val mic = Mic(level = 0)
        val r = session().run(mic, Ears({ "" }), 10_000) as ListenOutcome.Failed
        assertTrue(r.reason, "silence" in r.reason)
        assertEquals(20, mic.reads)
    }

    @Test fun aBrokenMicrophoneSaysSo() {
        assertTrue(session().run(Mic(code = -3), Ears({ "" }), 10_000) is ListenOutcome.Failed)
        assertTrue(session().run(Mic(code = 0), Ears({ "" }), 10_000) is ListenOutcome.Failed)
    }

    @Test fun stopKeepsTheWordsSoFar() {
        var reads = 0
        val r = session().run(Mic(), Ears({ "ca" }, last = "call"), 10_000, { ++reads <= 3 })
        assertEquals("call", (r as ListenOutcome.Heard).text)
    }
}

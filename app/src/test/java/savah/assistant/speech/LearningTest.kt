package savah.assistant.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LearningTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun store() = LearnStore(tmp.root) { 1L }

    @Test fun anEditSeenTwiceIsUsed() {
        val s = store()
        s.sent("open chrome", "open crome", 9)
        assertEquals(emptyList<WordBook.Entry>(), s.ready())
        s.sent("open chrome", "open crome", 9)
        assertEquals(listOf(WordBook.Entry("crome", "chrome")), s.ready())
    }

    @Test fun changingBackForgetsAndTeachesNothing() {
        val s = store()
        s.sent("open chrome", "open crome", 9)
        s.sent("open crome", "open chrome", 9)
        assertTrue(s.state().changes.isEmpty())
    }

    @Test fun itFinishesWhatYouUsuallySay() {
        val s = store()
        s.sent("call my mom", null, 18)
        s.sent("call my mom", null, 18)
        assertEquals("call my mom", s.predict("call", 18).first())
        assertEquals(listOf("call my mom"), s.usual(18))
    }

    @Test fun secretsAndASwitchedOffStoreKeepNothing() {
        val s = store()
        s.sent("my password is tiger", null, 1)
        s.setOptions(VoiceOptions(learn = false))
        s.sent("open chrome", null, 1)
        assertTrue(s.state().phrases.isEmpty())
    }

    @Test fun exportAndImportTwiceChangeNothingMore() {
        val s = store()
        s.sent("battery", null, 3)
        val other = LearnStore(tmp.newFolder("b"))
        assertEquals(1, other.merge(s.export()))
        assertEquals(0, other.merge(s.export()))
    }

    @Test fun sentenceRepairs() {
        assertEquals("open chrome", VoiceEdits.apply("um open open chrome"))
        assertEquals("open maps", VoiceEdits.apply("open chrome scratch that open maps"))
    }

    @Test fun theGuessThatIsACommandWins() {
        assertEquals("open chrome", Guesses.pick(listOf("open crow", "open chrome"), { it == "open chrome" }, emptyList()))
    }

    @Test fun aQuietVoiceIsRaisedWithoutClipping() {
        val mic = object : AudioSource {
            override fun start() {}
            override fun read(buffer: ShortArray): Int { buffer.fill(2_000); return buffer.size }
            override fun close() {}
        }
        val buffer = ShortArray(10)
        val boosted = BoostedSource(mic, true)
        repeat(30) { boosted.read(buffer) }
        assertTrue(buffer[0] > 6_000 && buffer[0] <= 8_000)
    }

    @Test fun inSendModeAPauseKeepsRecording() {
        var reads = 0
        val mic = object : AudioSource {
            override fun start() {}
            override fun read(buffer: ShortArray): Int { reads++; buffer.fill(1000); return buffer.size }
            override fun close() {}
        }
        val ears = object : RecognizerPort {
            override fun accept(buffer: ShortArray, count: Int) = reads == 5
            override fun result() = """{"text":"open chrome"}"""
            override fun partial() = """{"partial":""}"""
            override fun finish() = """{"text":"and battery"}"""
            override fun close() {}
        }
        val r = SpeechSession(nanoTime = { 0L }, manual = true).run(mic, ears, 10_000, { reads < 80 }) as ListenOutcome.Heard
        assertEquals("open chrome and battery", r.text)
        assertEquals(80, reads)
    }
}

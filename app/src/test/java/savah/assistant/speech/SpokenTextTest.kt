package savah.assistant.speech

import org.junit.Assert.assertEquals
import org.junit.Test
import savah.assistant.brain.RuleBrain
import java.time.LocalDateTime

class SpokenTextTest {
    @Test fun theSharedLines() {
        val rows = javaClass.classLoader!!.getResource("speech/tidy_vectors.tsv")!!.readText().lines().filter { it.isNotBlank() }
        for (row in rows) {
            val (said, want) = row.split('\t')
            assertEquals(said, want, SpokenText.tidy(said))
        }
    }

    @Test fun tidiedSpeechIsUnderstoodByTheRules() {
        val now = LocalDateTime.of(2026, 12, 22, 9, 0)
        fun tool(said: String) = RuleBrain().think(SpokenText.tidy(said), now).steps.firstOrNull()?.tool
        assertEquals("set_timer", tool("set a timer for ten minutes"))
        assertEquals("set_reminder", tool("remind me at five p m to call mom"))
        assertEquals("set_alarm", tool("wake me up at six fifteen a m"))
        assertEquals("split_bill", tool("split twelve hundred between four"))
        assertEquals("set_volume", tool("set volume to forty"))
        assertEquals("open_app", tool("open you tube"))
    }

    @Test fun wordAccuracy() {
        assertEquals(100, WordAccuracy.score("set a timer for ten minutes", "set a timer for 10 minutes").percent)
        assertEquals(WordAccuracy.Score(1, 4), WordAccuracy.score("turn the torch on", "turn the porch on"))
        assertEquals(50, WordAccuracy.score("open chrome", "open").percent)
        assertEquals(0, WordAccuracy.score("open chrome", "").percent)
    }

    @Test fun theLogKeepsNewestFirstAndAverages() {
        var body = AccuracyLog.add("", AccuracyLog.line("2026-12-22 09:00", "quiet", 100, 1500L, "a|b", "a b"))
        body = AccuracyLog.add(body, AccuracyLog.line("2026-12-22 09:01", "quiet", 50, null, "c", "d"))
        assertEquals("quiet: 75% of words right, 2 test(s), 1500 ms after you stop", AccuracyLog.summary(body))
        repeat(100) { body = AccuracyLog.add(body, AccuracyLog.line("x", "noisy", 10, 1L, "e".repeat(80), "f".repeat(80))) }
        assertEquals(true, body.length <= 4_800)
    }
}

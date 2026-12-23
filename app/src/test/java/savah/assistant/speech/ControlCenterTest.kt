package savah.assistant.speech

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import savah.assistant.brain.Brain
import savah.assistant.brain.RuleBrain
import savah.assistant.tools.ActionCommands
import savah.assistant.tools.Approver
import savah.assistant.tools.Hearing
import savah.assistant.tools.RiskLevel
import savah.assistant.tools.RunReport
import savah.assistant.tools.ToolCall
import savah.assistant.tools.Understand
import savah.assistant.tools.VoiceAgent
import savah.assistant.tools.VoiceIo
import java.time.LocalDateTime

/** Step 5.3 + 5.4, batch 2: the logic behind the Voice Control Center. */
class ControlCenterTest {
    private val now = LocalDateTime.of(2026, 12, 23, 10, 0)

    @Test fun everyExampleInTheGuideIsUnderstood() {
        val lost = VoiceGuide.topics.flatMap { it.examples }.filter {
            Replies.control(it) == null && Understand.read(it, RuleBrain(), emptyMap(), "", now).calls.isEmpty()
        }
        assertEquals(emptyList<String>(), lost)
    }

    @Test fun theGuideCanBeSearched() {
        assertEquals(VoiceGuide.topics, VoiceGuide.search("  "))
        assertTrue(VoiceGuide.search("timer").flatMap { it.examples }.all { "timer" in it })
        assertEquals("Your day", VoiceGuide.search("your day").single().title)
        assertTrue(VoiceGuide.search("zzz").isEmpty())
    }

    @Test fun modesNeverGoBoldAndKeepYourVoice() {
        val mine = TalkSettings(rate = 1.4, voice = "v", quietFrom = 22, quietTo = 6, speakReminders = true)
        VoiceMode.values().forEach { m ->
            val s = m.applyTo(mine)
            assertFalse(s.trust == Trust.BOLD)
            assertEquals(1.4, s.rate, 0.0)
            assertEquals("v", s.voice)
            assertEquals(22, s.quietFrom)
            assertTrue(s.speakReminders)
            assertEquals(m, VoiceMode.of(s))
        }
        assertNull(VoiceMode.of(TalkSettings(trust = Trust.BOLD)))
    }

    @Test fun spokenRemindersAreOffUntilYouAskAndAreSaved() {
        assertFalse(TalkSettings().speakReminders)
        assertTrue(TalkSettings.decode(TalkSettings(speakReminders = true).encode()).speakReminders)
    }

    @Test fun healthNamesTheFix() {
        val bad = VoiceHealth.check(false, null, OutputStatus(false, null, null, "No voice engine."), false, speakReminders = true)
        assertEquals(listOf(VoiceHealth.Fix.MICROPHONE, VoiceHealth.Fix.MODEL, VoiceHealth.Fix.VOICE_ENGINE, VoiceHealth.Fix.NOTIFICATIONS), bad.map { it.fix })
        assertEquals("4 things to fix", VoiceHealth.headline(bad))
        val good = VoiceHealth.check(true, "model", OutputStatus(true, "e", "voice"), false, speakReminders = false)
        assertEquals("Ready to talk", VoiceHealth.headline(good))
        assertEquals(2, VoiceHealth.check(true, "m", null, true, speakReminders = false).size)
    }

    @Test fun aPhraseRunsByItsNameAlone() {
        val calls = ActionCommands.plan("Good night.", now, mapOf("good night" to "torch off then set volume to 0 percent"))
        assertEquals(listOf("flashlight", "set_volume"), calls?.map { it.tool })
    }

    private class Io : VoiceIo {
        var speed = 1.0
        var heard = 0
        val said = mutableListOf<String>()
        override suspend fun hear(): Hearing { heard++; return Hearing.Nothing("quiet") }
        override suspend fun say(text: String): SayResult { said += text; return SayResult.Spoken }
        override fun settings() = TalkSettings()
        override fun brain(): Brain = RuleBrain()
        override suspend fun routines() = emptyMap<String, String>()
        override suspend fun run(call: ToolCall, approver: Approver): RunReport = throw AssertionError("nothing should run")
        override fun risk(tool: String): RiskLevel = RiskLevel.MEDIUM
        override fun faster(step: Double): Double { speed += step; return speed }
    }

    @Test fun askingToSpeakSlowerChangesTheSpeed() = runBlocking {
        val io = Io()
        VoiceAgent(io).converse("speak slower", listenAfter = false)
        assertEquals(0.8, io.speed, 0.001)
        assertEquals("Okay, slower.", io.said.single())
    }

    @Test fun aTypedSentenceNeverOpensTheMicrophone() = runBlocking {
        val io = Io()
        val out = VoiceAgent(io).converse("remind me to stretch", listenAfter = false)
        assertEquals(0, io.heard)
        assertTrue(out.reply.startsWith("When should I remind you"))
    }
}

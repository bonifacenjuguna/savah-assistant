package savah.assistant.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime

/** Step 5.3 + 5.4: spoken replies, what Savah says, and the voice settings. */
class TalkTest {
    private val now = LocalDateTime.of(2026, 12, 22, 14, 0)

    @Test fun clearYes() = listOf("yes", "Yes please", "ok do it", "go ahead", "yeah sure", "ndio", "sawa", "do it", "okay thank you").forEach { assertEquals(it, true, Replies.yesNo(it)) }
    @Test fun clearNo() = listOf("no", "No thanks", "don't", "do not", "cancel", "never mind", "hapana", "yes no", "ok stop", "not now").forEach { assertEquals(it, false, Replies.yesNo(it)) }
    @Test fun doubtfulIsNeither() = listOf("", "maybe", "open chrome", "please", "it", "that", "yes open chrome", "yes yes yes yes yes yes yes").forEach { assertNull(it, Replies.yesNo(it)) }

    @Test fun controlWordsMustBeTheWholeSentence() {
        assertEquals(Replies.Control.STOP, Replies.control("Stop."))
        assertEquals(Replies.Control.REPEAT, Replies.control("say that again"))
        assertEquals(Replies.Control.HELP, Replies.control("what can I say?"))
        assertEquals(Replies.Control.BYE, Replies.control("asante"))
        assertNull(Replies.control("cancel reminder 3"))
        assertNull(Replies.control("add task stop"))
    }

    @Test fun ownVoiceIsRecognised() {
        assertTrue(Replies.isEcho("chrome shall i", "Open Chrome. Shall I?"))
        assertTrue(Replies.isEcho("added the task buy milk", "Added the task buy milk."))
        assertFalse(Replies.isEcho("turn the torch on", "Turn the torch on. Shall I?"))
        assertFalse(Replies.isEcho("yes", "Say yes."))
        assertFalse(Replies.isEcho("remind me at five", "Opening Chrome."))
    }

    @Test fun datesSoundNatural() {
        assertEquals("today at 5 p m", Speakable.dates("2026-12-22 17:00", now))
        assertEquals("tomorrow at 9:05 a m", Speakable.dates("2026-12-23 09:05", now))
        assertEquals("on Friday", Speakable.dates("2026-12-25", now))
        assertEquals("on 3 January 2027", Speakable.dates("2027-01-03", now))
        assertEquals("2026-13-40", Speakable.dates("2026-13-40", now))
        assertEquals("12 a m", Speakable.time(0, 0))
        assertEquals("12:30 p m", Speakable.time(12, 30))
    }

    @Test fun screenTextIsCleanedForSpeaking() {
        assertEquals("Battery 80 percent.", Speakable.clean("Battery 80%. (12 ms)\nVerified: ok", now))
        assertEquals("Due. buy milk. call mom.", Speakable.clean("Due:\n- buy milk\n2. call mom", now))
        assertEquals("See a link.", Speakable.clean("See https://example.com/a?b=1", now))
        assertEquals("Done.", Speakable.clean("", now))
    }

    @Test fun longAnswersAreCutAtASentence() {
        val long = (1..40).joinToString(" ") { "Item number $it is here." }
        val said = Speakable.reply("list_tasks", emptyMap(), true, long, ReplyStyle.SHORT, false, now)
        assertTrue(said, said.length < 200 && said.endsWith("The rest is on screen."))
        assertTrue(Speakable.reply("list_tasks", emptyMap(), true, long, ReplyStyle.FULL, false, now).length > said.length)
    }

    @Test fun secretsAreNotReadOut() {
        assertEquals("It is on your screen.", Speakable.reply("generate_password", emptyMap(), true, "hunter2XYZ", ReplyStyle.FULL, false, now))
        assertEquals("hunter2XYZ.", Speakable.reply("generate_password", emptyMap(), true, "hunter2XYZ", ReplyStyle.FULL, true, now))
    }

    @Test fun actionsHaveTheirOwnWords() {
        assertEquals("Opening Chrome.", Speakable.reply("open_app", mapOf("name" to "Chrome"), true, "Opened Chrome", ReplyStyle.SHORT, false, now))
        assertEquals("Timer set for 1 hour and 5 minutes.", Speakable.reply("set_timer", mapOf("seconds" to 3900L), true, "x", ReplyStyle.SHORT, false, now))
        assertEquals("I will remind you tomorrow at 9 a m: call mom.",
            Speakable.reply("set_reminder", mapOf("title" to "call mom", "at" to "2026-12-23 09:00"), true, "x", ReplyStyle.SHORT, false, now))
        assertEquals("Sorry. No app called Zed.", Speakable.reply("open_app", mapOf("name" to "Zed"), false, "No app called Zed (3 ms)", ReplyStyle.SHORT, false, now))
    }

    @Test fun questionsReadWell() {
        assertEquals("Turn the torch on. Shall I?", Speakable.question(listOf("flashlight" to mapOf<String, Any?>("state" to "on")), now, false))
        assertEquals("Did you mean: open Chrome?", Speakable.question(listOf("open_app" to mapOf<String, Any?>("name" to "Chrome")), now, true))
    }

    @Test fun settingsSurviveSavingAndBadText() {
        val s = TalkSettings(ReplyStyle.FULL, Trust.BOLD, false, true, 1.4, 0.8, "en-gb-x", true, 22, 7, true)
        assertEquals(s, TalkSettings.decode(s.encode()))
        assertEquals(TalkSettings(), TalkSettings.decode("nonsense\nrate=NaN\ntrust=wild\nquiet_from=99"))
        assertEquals(2.0, TalkSettings.decode("rate=50").rate, 0.0)
    }

    @Test fun quietHoursWrapOverMidnight() {
        val s = TalkSettings(quietFrom = 22, quietTo = 7)
        assertNotNull(s.blocked(23, false)); assertNotNull(s.blocked(6, false)); assertNull(s.blocked(7, false)); assertNull(s.blocked(12, false))
        assertNotNull(TalkSettings(headphonesOnly = true).blocked(12, false))
        assertNull(TalkSettings(headphonesOnly = true).blocked(12, true))
    }

    @Test fun numbersAreCounted() {
        val dir = File(System.getProperty("java.io.tmpdir"), "talk-${System.nanoTime()}")
        val store = TalkStore(dir)
        try {
            assertEquals("No voice commands yet.", store.numbers().summary())
            store.count { it.copy(turns = 2, ran = 1, routeMs = 30, routed = 2, actionMs = 200) }
            assertTrue(store.numbers().summary().contains("15 ms"))
            store.change { it.copy(trust = Trust.CAREFUL) }
            assertEquals(Trust.CAREFUL, TalkStore(dir).settings().trust)
        } finally {
            dir.deleteRecursively()
        }
    }
}

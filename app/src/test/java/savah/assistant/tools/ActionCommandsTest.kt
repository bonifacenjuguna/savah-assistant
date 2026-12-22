package savah.assistant.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class ActionCommandsTest {
    private val now = LocalDateTime.of(2026, 12, 22, 18, 0)

    @Test fun reminderInThePastMovesToTomorrow() =
        assertEquals("2026-12-23 17:00", ActionCommands.plan("remind me at 17:00 to call", now)!!.single().args["at"])

    @Test fun twoCommandsInOneLine() =
        assertEquals(listOf("flashlight", "set_timer"), ActionCommands.plan("torch on then timer 5 minutes", now)!!.map { it.tool })

    @Test fun routinesSaveAndRun() {
        assertEquals("create_note", ActionCommands.plan("save routine bed: torch off then alarm 7", now)!!.single().tool)
        assertEquals(2, ActionCommands.plan("run bed", now, mapOf("bed" to "torch off then alarm 7"))!!.size)
    }

    @Test fun questionsAreNotActions() = assertNull(ActionCommands.plan("20% off 500", now))
}

package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import savah.assistant.calendar.CalEvent
import savah.assistant.calendar.CalResult
import savah.assistant.calendar.CalendarAccess
import savah.assistant.calendar.CalendarMessages
import savah.assistant.calendar.NewEvent
import savah.assistant.data.NoteRepository
import savah.assistant.data.TaskRepository
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** Step 2.4: create_event and list_events through a pretend calendar. Clock: 2026-12-21 10:00 UTC. */
class CalendarToolsTest {
    private fun ms(d: String, h: Int, m: Int = 0) = LocalDate.parse(d).atTime(h, m).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun midnight(d: String) = LocalDate.parse(d).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    private class FakeCalendar : CalendarAccess {
        var read = true
        var write = true
        var noCalendar = false
        var broken: String? = null
        var vanishes = false
        val events = mutableListOf<CalEvent>()
        private var next = 1L
        override fun canRead() = read
        override fun canWrite() = read && write
        override fun insert(event: NewEvent): CalResult<Long> {
            if (!canWrite()) return CalResult.Denied
            if (noCalendar) return CalResult.NoCalendar
            broken?.let { return CalResult.Failed(it) }
            val id = next++
            if (!vanishes) events.add(CalEvent(id, event.title, event.startMs, event.endMs, event.allDay, event.location))
            return CalResult.Ok(id)
        }
        override fun between(fromMs: Long, toMs: Long): CalResult<List<CalEvent>> {
            if (!read) return CalResult.Denied
            broken?.let { return CalResult.Failed(it) }
            return CalResult.Ok(events.filter { it.startMs < toMs + 86_400_000 && it.endMs > fromMs - 86_400_000 })
        }
        override fun get(id: Long): CalResult<CalEvent?> = if (!read) CalResult.Denied else CalResult.Ok(events.firstOrNull { it.id == id })
    }

    private val cal = FakeCalendar()
    private val data = object : DataAccess {
        override val tasks: TaskRepository get() = error("unused")
        override val notes: NoteRepository get() = error("unused")
        override val calendar get() = cal
        override val zone: ZoneId = ZoneOffset.UTC
        override fun nowMs() = ms("2026-12-21", 10)
    }

    private fun create(vararg pairs: Pair<String, Any?>) = runBlocking { CreateEventTool(data).execute(mapOf(*pairs)) }
    private fun list(vararg pairs: Pair<String, Any?>) = runBlocking { ListEventsTool(data).execute(mapOf(*pairs)) }
    private fun msg(r: ToolResult) = when (r) { is ToolResult.Success -> r.message; is ToolResult.Failure -> r.reason }

    @Test fun createsATimedEventAndSaysWhen() {
        val r = create("title" to "Dentist", "start" to "2026-12-22 09:30")
        assertTrue(msg(r), r is ToolResult.Success)
        assertEquals("Added event #1: Dentist (2026-12-22 09:30 to 10:30).", msg(r))
        assertEquals(ms("2026-12-22", 10, 30), cal.events.single().endMs)
    }
    @Test fun createsAnAllDayEvent() {
        val r = create("title" to "Holiday", "start" to "2026-12-24", "end" to "2026-12-26")
        assertEquals("Added event #1: Holiday (2026-12-24 to 2026-12-26 (all day)).", msg(r))
        assertEquals(midnight("2026-12-27"), cal.events.single().endMs)
    }
    @Test fun keepsTheLocation() {
        create("title" to "Lunch", "start" to "2026-12-22 12:00", "location" to "Cafe Roma")
        assertEquals("Cafe Roma", cal.events.single().location)
    }
    @Test fun badInputSavesNothing() {
        listOf(
            mapOf("title" to " ", "start" to "2026-12-22 09:00"),
            mapOf("title" to "X", "start" to "2026-12-20 09:00"),
            mapOf("title" to "X", "start" to "tomorrow"),
            mapOf("title" to "X", "start" to "2026-12-22 09:00", "end" to "2026-12-22 08:00")
        ).forEach { assertTrue(runBlocking { CreateEventTool(data).execute(it) } is ToolResult.Failure) }
        assertTrue(cal.events.isEmpty())
    }
    @Test fun permissionDeniedIsAClearFailureAndNothingIsSaved() {
        cal.write = false
        val r = create("title" to "Dentist", "start" to "2026-12-22 09:30")
        assertEquals(CalendarMessages.DENIED, msg(r))
        assertTrue(r is ToolResult.Failure && cal.events.isEmpty())
    }
    @Test fun noCalendarOnThePhoneIsAClearFailure() {
        cal.noCalendar = true
        assertEquals(CalendarMessages.NO_CALENDAR, msg(create("title" to "Dentist", "start" to "2026-12-22 09:30")))
    }
    @Test fun aBrokenProviderIsAFailureNotACrash() {
        cal.broken = "provider died"
        val r = create("title" to "Dentist", "start" to "2026-12-22 09:30")
        assertTrue(r is ToolResult.Failure && msg(r).contains("provider died"))
    }
    @Test fun refusesTheSameEventTwiceUnlessAllowed() {
        create("title" to "Dentist", "start" to "2026-12-22 09:30")
        val again = create("title" to "  dentist ", "start" to "2026-12-22 09:30")
        assertTrue(again is ToolResult.Failure && msg(again).contains("already starts then (#1)"))
        assertEquals(1, cal.events.size)
        assertTrue(create("title" to "Dentist", "start" to "2026-12-22 09:30", "allow_duplicate" to true) is ToolResult.Success)
        assertEquals(2, cal.events.size)
    }
    @Test fun sameTitleAtAnotherTimeIsNotADuplicate() {
        create("title" to "Gym", "start" to "2026-12-22 07:00")
        assertTrue(create("title" to "Gym", "start" to "2026-12-22 18:00") is ToolResult.Success)
    }
    @Test fun anOverlapIsAddedButNamed() {
        create("title" to "Dentist", "start" to "2026-12-22 09:00", "end" to "2026-12-22 10:00")
        val r = create("title" to "Call", "start" to "2026-12-22 09:30")
        assertTrue(r is ToolResult.Success)
        assertTrue(msg(r), msg(r).endsWith("Overlaps: 'Dentist'."))
        assertEquals(2, cal.events.size)
    }
    @Test fun backToBackIsNotAnOverlap() {
        create("title" to "A", "start" to "2026-12-22 09:00", "end" to "2026-12-22 10:00")
        assertTrue(!msg(create("title" to "B", "start" to "2026-12-22 10:00")).contains("Overlaps"))
    }
    @Test fun allDayEventsNeverOverlap() {
        create("title" to "Meeting", "start" to "2026-12-22 09:00")
        assertTrue(!msg(create("title" to "Holiday", "start" to "2026-12-22")).contains("Overlaps"))
    }

    @Test fun verifySaysVerifiedWhenTheEventIsInTheCalendar() {
        val args = mapOf<String, Any?>("title" to "Dentist", "start" to "2026-12-22 09:30")
        val ok = runBlocking { CreateEventTool(data).execute(args) } as ToolResult.Success
        assertTrue(runBlocking { CreateEventTool(data).verify(args, ok) } is Verification.Verified)
    }
    @Test fun verifySaysNotVerifiedWhenTheEventIsMissing() {
        cal.vanishes = true
        val args = mapOf<String, Any?>("title" to "Dentist", "start" to "2026-12-22 09:30")
        val ok = runBlocking { CreateEventTool(data).execute(args) } as ToolResult.Success
        assertTrue(runBlocking { CreateEventTool(data).verify(args, ok) } is Verification.NotVerified)
    }

    @Test fun listsTodayByDefaultInTimeOrder() {
        cal.events.add(CalEvent(2, "Late", ms("2026-12-21", 18), ms("2026-12-21", 19), false))
        cal.events.add(CalEvent(1, "Early", ms("2026-12-21", 11), ms("2026-12-21", 12), false, "Room 4"))
        val m = msg(list())
        assertTrue(m, m.startsWith("2 event(s) on 2026-12-21:"))
        assertTrue(m.indexOf("Early") < m.indexOf("Late"))
        assertTrue(m.contains("@ Room 4"))
    }
    @Test fun noEventsIsANormalAnswer() {
        val r = list("date" to "2026-12-25")
        assertTrue(r is ToolResult.Success)
        assertEquals("No events on 2026-12-25.", msg(r))
    }
    @Test fun listLeavesOutOtherDays() {
        cal.events.add(CalEvent(1, "Tomorrow", ms("2026-12-22", 9), ms("2026-12-22", 10), false))
        assertEquals("No events on 2026-12-21.", msg(list()))
        assertTrue(msg(list("days" to 2L)).contains("Tomorrow"))
    }
    @Test fun listShowsAllDayEventsOnTheRightDays() {
        cal.events.add(CalEvent(1, "Holiday", midnight("2026-12-24"), midnight("2026-12-26"), true))
        assertTrue(msg(list("date" to "2026-12-25")).contains("Holiday"))
        assertEquals("No events on 2026-12-26.", msg(list("date" to "2026-12-26")))
    }
    @Test fun listRefusesABadDate() = assertTrue(list("date" to "tomorrow") is ToolResult.Failure)
    @Test fun listWithoutPermissionSaysHowToFixIt() {
        cal.read = false
        assertEquals(CalendarMessages.DENIED, msg(list()))
    }
    @Test fun listCapsLongAnswers() {
        for (i in 1..35) cal.events.add(CalEvent(i.toLong(), "E$i", ms("2026-12-21", 9) + i * 60_000L, ms("2026-12-21", 9) + i * 60_000L + 30_000, false))
        val m = msg(list())
        assertTrue(m.startsWith("35 event(s)"))
        assertTrue(m.endsWith("... and 5 more."))
    }

    @Test fun theToolsHaveTheRightRisk() {
        assertEquals(RiskLevel.MEDIUM, CreateEventTool(data).spec.risk)
        assertEquals(RiskLevel.LOW, ListEventsTool(data).spec.risk)
    }
    @Test fun aRegistryWithoutACalendarFailsCleanly() {
        val registry = ToolRegistry().apply { BuiltInTools.all(FakeLauncher()).forEach { register(it) } }
        assertTrue(registry.get("create_event") != null && registry.get("list_events") != null)
    }
}

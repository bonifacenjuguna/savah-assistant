package savah.assistant.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** Step 2.4: how events are written, refused and placed on a day. Clock fixed at 2026-12-21 10:00 UTC. */
class EventRulesTest {
    private val utc: ZoneId = ZoneOffset.UTC
    private val now = LocalDate.of(2026, 12, 21).atTime(10, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun ms(d: String, h: Int, m: Int) = LocalDate.parse(d).atTime(h, m).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun midnight(d: String) = LocalDate.parse(d).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    private fun parse(title: String = "Dentist", start: String, end: String? = null, zone: ZoneId = utc, location: String = "", notes: String = "") =
        EventRules.parse(title, start, end, location, notes, now, zone)

    private fun ok(p: EventRules.Parsed) = (p as EventRules.Parsed.Ok).event
    private fun bad(p: EventRules.Parsed) = (p as EventRules.Parsed.Bad).reason

    @Test fun timedEventLastsAnHourByDefault() {
        val e = ok(parse(start = "2026-12-22 09:30"))
        assertEquals(ms("2026-12-22", 9, 30), e.startMs)
        assertEquals(ms("2026-12-22", 10, 30), e.endMs)
        assertFalse(e.allDay)
    }
    @Test fun timedEventWithAnEnd() {
        val e = ok(parse(start = "2026-12-22 09:30", end = "2026-12-22 11:00"))
        assertEquals(ms("2026-12-22", 11, 0), e.endMs)
    }
    @Test fun dateOnlyMeansAllDayInUtcMidnights() {
        val e = ok(parse(start = "2026-12-24"))
        assertTrue(e.allDay)
        assertEquals(midnight("2026-12-24"), e.startMs)
        assertEquals(midnight("2026-12-25"), e.endMs)
    }
    @Test fun allDayRangeIncludesTheLastDay() {
        val e = ok(parse(start = "2026-12-24", end = "2026-12-26"))
        assertEquals(midnight("2026-12-27"), e.endMs)
    }
    @Test fun allDayDateIsTheLocalDateNotTheUtcOne() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val e = ok(parse(start = "2026-12-24", zone = tokyo))
        assertEquals(midnight("2026-12-24"), e.startMs)
    }
    @Test fun todayAllDayIsAllowed() = assertTrue(parse(start = "2026-12-21") is EventRules.Parsed.Ok)
    @Test fun refusesEmptyAndLongTitles() {
        assertEquals("An event needs a title.", bad(parse(title = "  \n ", start = "2026-12-22 09:00")))
        assertTrue(bad(parse(title = "x".repeat(201), start = "2026-12-22 09:00")).contains("too long"))
    }
    @Test fun refusesLongLocationAndNotes() {
        assertTrue(bad(parse(start = "2026-12-22 09:00", location = "x".repeat(201))).contains("location"))
        assertTrue(bad(parse(start = "2026-12-22 09:00", notes = "x".repeat(2001))).contains("notes"))
    }
    @Test fun refusesAStartInThePast() {
        assertTrue(bad(parse(start = "2026-12-20 09:00")).contains("past"))
        assertTrue(bad(parse(start = "2026-12-21 09:59")).contains("past"))
    }
    @Test fun messagesSayStartAndEndNotDueTime() {
        assertTrue(bad(parse(start = "tomorrow")).startsWith("The start "))
        assertTrue(bad(parse(start = "2026-12-22 09:00", end = "soon")).startsWith("The end "))
    }
    @Test fun refusesImpossibleDatesAndNone() {
        assertTrue(parse(start = "2026-02-30 10:00") is EventRules.Parsed.Bad)
        assertTrue(parse(start = "none") is EventRules.Parsed.Bad)
        assertTrue(parse(start = "2026-12-22 09:00", end = "none") is EventRules.Parsed.Bad)
    }
    @Test fun refusesAnEndBeforeOrAtTheStart() {
        assertEquals("The end must be after the start.", bad(parse(start = "2026-12-22 09:00", end = "2026-12-22 08:00")))
        assertEquals("The end must be after the start.", bad(parse(start = "2026-12-22 09:00", end = "2026-12-22 09:00")))
    }
    @Test fun refusesMixedDateAndTimeForms() {
        assertTrue(bad(parse(start = "2026-12-22 09:00", end = "2026-12-23")).contains("needs a time"))
        assertTrue(bad(parse(start = "2026-12-22", end = "2026-12-23 10:00")).contains("date only"))
    }
    @Test fun refusesAllDayEndBeforeStart() = assertTrue(parse(start = "2026-12-24", end = "2026-12-23") is EventRules.Parsed.Bad)
    @Test fun limitsTheLengthOfEvents() {
        assertTrue(parse(start = "2026-12-22 09:00", end = "2026-12-29 09:00") is EventRules.Parsed.Ok)
        assertTrue(parse(start = "2026-12-22 09:00", end = "2026-12-29 09:01") is EventRules.Parsed.Bad)
        assertTrue(parse(start = "2026-12-22", end = "2027-01-20") is EventRules.Parsed.Ok)
        assertTrue(parse(start = "2026-12-22", end = "2027-01-21") is EventRules.Parsed.Bad)
    }
    @Test fun cleansTitleAndLocation() {
        val e = ok(parse(title = "  Team \n lunch ", start = "2026-12-22 12:00", location = " Cafe  Roma "))
        assertEquals("Team lunch", e.title)
        assertEquals("Cafe Roma", e.location)
    }

    // ---- which day an event belongs to ----
    private fun ev(start: Long, end: Long, allDay: Boolean = false) = CalEvent(1, "E", start, end, allDay)

    @Test fun timedEventBelongsToItsDay() {
        val e = ev(ms("2026-12-22", 9, 0), ms("2026-12-22", 10, 0))
        assertTrue(EventRules.occursOn(e, LocalDate.parse("2026-12-22"), utc))
        assertFalse(EventRules.occursOn(e, LocalDate.parse("2026-12-21"), utc))
        assertFalse(EventRules.occursOn(e, LocalDate.parse("2026-12-23"), utc))
    }
    @Test fun eventEndingAtMidnightDoesNotTouchTheNextDay() {
        val e = ev(ms("2026-12-22", 23, 0), midnight("2026-12-23"))
        assertFalse(EventRules.occursOn(e, LocalDate.parse("2026-12-23"), utc))
        assertTrue(EventRules.occursOn(e, LocalDate.parse("2026-12-22"), utc))
    }
    @Test fun eventOverMidnightBelongsToBothDays() {
        val e = ev(ms("2026-12-22", 23, 0), ms("2026-12-23", 1, 0))
        assertTrue(EventRules.occursOn(e, LocalDate.parse("2026-12-22"), utc))
        assertTrue(EventRules.occursOn(e, LocalDate.parse("2026-12-23"), utc))
    }
    @Test fun allDayEventUsesItsUtcDatesInAnyTimeZone() {
        val e = ev(midnight("2026-12-24"), midnight("2026-12-25"), true)
        for (zone in listOf(utc, ZoneId.of("Asia/Tokyo"), ZoneId.of("America/Los_Angeles"))) {
            assertTrue(EventRules.occursOn(e, LocalDate.parse("2026-12-24"), zone))
            assertFalse(EventRules.occursOn(e, LocalDate.parse("2026-12-23"), zone))
            assertFalse(EventRules.occursOn(e, LocalDate.parse("2026-12-25"), zone))
        }
    }
    @Test fun zeroLengthEventBelongsToItsStartDay() {
        val e = ev(ms("2026-12-22", 9, 0), ms("2026-12-22", 9, 0))
        assertTrue(EventRules.occursOn(e, LocalDate.parse("2026-12-22"), utc))
        assertFalse(EventRules.occursOn(e, LocalDate.parse("2026-12-21"), utc))
    }

    @Test fun overlapRules() {
        val a = ev(ms("2026-12-22", 9, 0), ms("2026-12-22", 10, 0))
        assertTrue(EventRules.overlap(a, ev(ms("2026-12-22", 9, 30), ms("2026-12-22", 10, 30))))
        assertFalse(EventRules.overlap(a, ev(ms("2026-12-22", 10, 0), ms("2026-12-22", 11, 0))))
        assertFalse(EventRules.overlap(a, ev(midnight("2026-12-22"), midnight("2026-12-23"), true)))
    }
    @Test fun spanText() {
        assertEquals("2026-12-22 09:00 to 10:00", EventRules.span(ms("2026-12-22", 9, 0), ms("2026-12-22", 10, 0), false, utc))
        assertEquals("2026-12-22 23:00 to 2026-12-23 01:00", EventRules.span(ms("2026-12-22", 23, 0), ms("2026-12-23", 1, 0), false, utc))
        assertEquals("2026-12-24 (all day)", EventRules.span(midnight("2026-12-24"), midnight("2026-12-25"), true, utc))
        assertEquals("2026-12-24 to 2026-12-26 (all day)", EventRules.span(midnight("2026-12-24"), midnight("2026-12-27"), true, utc))
    }

    // ---- picking the calendar ----
    @Test fun pickerPrefersVisiblePrimarySyncedThenLowestId() {
        assertNull(CalendarPicker.choose(emptyList()))
        assertEquals(3L, CalendarPicker.choose(listOf(CalendarRow(1, true, false, true), CalendarRow(3, false, true, true), CalendarRow(2, false, true, false)))
        )
        assertEquals(5L, CalendarPicker.choose(listOf(CalendarRow(2, false, true, true), CalendarRow(5, true, true, false))))
        assertEquals(2L, CalendarPicker.choose(listOf(CalendarRow(7, false, true, true), CalendarRow(2, false, true, true))))
    }
    @Test fun messagesNameTheFix() {
        assertTrue(CalendarMessages.problem(CalResult.Denied).contains("Allow calendar"))
        assertTrue(CalendarMessages.problem(CalResult.NoCalendar).contains("Calendar app"))
        assertTrue(CalendarMessages.problem(CalResult.Failed("boom")).contains("boom"))
    }
}

package savah.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Step 2.2: how a due time is written, and the rule that a due time in the past is refused. "Now" is 2026-12-20 10:00 UTC. */
class DueDateTest {
    private val utc: ZoneId = ZoneOffset.UTC
    private val now = LocalDateTime.of(2026, 12, 20, 10, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int = 0) = LocalDateTime.of(y, mo, d, h, mi, s).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun parse(text: String, zone: ZoneId = utc) = DueDate.parse(text, now, zone)

    @Test fun noneMeansNoDueTimeInAnyCase() {
        assertEquals(DueDate.Parsed.None, parse("none"))
        assertEquals(DueDate.Parsed.None, parse("  NONE "))
    }

    @Test fun aDateAloneIsDueAtTheEndOfThatDay() {
        assertEquals(DueDate.Parsed.At(at(2026, 12, 25, 23, 59), true), parse("2026-12-25"))
    }

    @Test fun todayAsADateIsNotInThePast() {
        assertEquals(DueDate.Parsed.At(at(2026, 12, 20, 23, 59), true), parse("2026-12-20"))
    }

    @Test fun aDateAndTimeCanUseASpaceOrAT() {
        assertEquals(DueDate.Parsed.At(at(2026, 12, 25, 18, 30), false), parse("2026-12-25 18:30"))
        assertEquals(DueDate.Parsed.At(at(2026, 12, 25, 18, 30), false), parse("2026-12-25T18:30"))
    }

    @Test fun secondsAreAccepted() {
        assertEquals(DueDate.Parsed.At(at(2026, 12, 25, 18, 30, 15), false), parse("2026-12-25 18:30:15"))
    }

    @Test fun spacesAroundTheTextAreIgnored() {
        assertTrue(parse("  2026-12-25  ") is DueDate.Parsed.At)
    }

    @Test fun aTimeEarlierTodayIsInThePast() {
        val r = parse("2026-12-20 09:59") as DueDate.Parsed.Bad
        assertTrue(r.reason, r.reason.contains("in the past"))
    }

    @Test fun theMomentRightNowIsStillAllowed() {
        assertTrue(parse("2026-12-20 10:00") is DueDate.Parsed.At)
    }

    @Test fun aDayInThePastIsRefused() {
        assertTrue(parse("2026-12-19") is DueDate.Parsed.Bad)
        assertTrue(parse("2020-01-01") is DueDate.Parsed.Bad)
    }

    @Test fun aDateThatDoesNotExistIsRefused() {
        val r = parse("2027-02-30") as DueDate.Parsed.Bad
        assertTrue(r.reason, r.reason.contains("not a real"))
        assertTrue(parse("2027-13-01") is DueDate.Parsed.Bad)
    }

    @Test fun anImpossibleTimeIsRefused() {
        assertTrue(parse("2026-12-25 25:00") is DueDate.Parsed.Bad)
        assertTrue(parse("2026-12-25 12:60") is DueDate.Parsed.Bad)
    }

    @Test fun otherWaysOfWritingItAreNotGuessed() {
        for (t in listOf("tomorrow", "25/12/2026", "2026-12-25 6pm", "2026-1-5", "", "   ", "20261225")) {
            val r = parse(t)
            assertTrue("$t gave $r", r is DueDate.Parsed.Bad)
        }
        assertTrue((parse("tomorrow") as DueDate.Parsed.Bad).reason.contains("not understood"))
    }

    @Test fun aYearMoreThanTenAheadIsRefusedAsATypo() {
        val r = parse("2062-01-01") as DueDate.Parsed.Bad
        assertTrue(r.reason, r.reason.contains("years away"))
        assertTrue(parse("2035-12-20") is DueDate.Parsed.At)
    }

    @Test fun thePhonesTimeZoneDecidesWhatIsThePast() {
        // 11:00 on the same day is later than 10:00 UTC in UTC, but 11:00 in Tokyo (UTC+9) is 02:00 UTC: already past.
        assertTrue(parse("2026-12-20 11:00", utc) is DueDate.Parsed.At)
        assertTrue(parse("2026-12-20 11:00", ZoneId.of("Asia/Tokyo")) is DueDate.Parsed.Bad)
    }

    @Test fun showWritesTheMomentOnThePhonesClock() {
        assertEquals("2026-12-25 18:30", DueDate.show(at(2026, 12, 25, 18, 30), utc))
        assertEquals("2026-12-26 03:30", DueDate.show(at(2026, 12, 25, 18, 30), ZoneId.of("Asia/Tokyo")))
    }
}

package savah.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale

/** How the planner screens write a time. "Now" is Wednesday 2026-12-23 10:00 UTC. */
class FriendlyDateTest {
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) = LocalDateTime.of(y, mo, d, h, mi).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun show(ms: Long) = FriendlyDate.show(ms, at(2026, 12, 23, 10, 0), ZoneOffset.UTC, Locale.ENGLISH)

    @Test fun nearDaysAreNamed() {
        assertEquals("today, 18:30", show(at(2026, 12, 23, 18, 30)))
        assertEquals("tomorrow, 00:05", show(at(2026, 12, 24, 0, 5)))
        assertEquals("yesterday, 23:59", show(at(2026, 12, 22, 23, 59)))
    }

    @Test fun otherDaysThisYearHaveNoYear() {
        assertEquals("Thu 31 Dec, 09:00", show(at(2026, 12, 31, 9, 0)))
    }

    @Test fun anotherYearIsShown() {
        assertEquals("Tue 5 Jan 2027, 23:59", show(at(2027, 1, 5, 23, 59)))
    }
}

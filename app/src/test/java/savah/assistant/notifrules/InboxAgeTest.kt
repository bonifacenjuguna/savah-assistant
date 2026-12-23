package savah.assistant.notifrules

import org.junit.Assert.assertEquals
import org.junit.Test

class InboxAgeTest {
    @Test fun ageReadsPlainly() {
        val now = 1_000_000_000L
        assertEquals("just now", Inbox.age(now - 59_000, now))
        assertEquals("1 min ago", Inbox.age(now - 60_000, now))
        assertEquals("10 min ago", Inbox.age(now - 600_000, now))
        assertEquals("2 h ago", Inbox.age(now - 7_200_000, now))
        assertEquals("3 d ago", Inbox.age(now - 3 * 86_400_000L, now))
    }
}

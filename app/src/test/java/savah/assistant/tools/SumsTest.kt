package savah.assistant.tools

import org.junit.Assert.assertEquals
import org.junit.Test

class SumsTest {
    @Test fun sumsFollowTheUsualOrder() {
        assertEquals("14", Sums.show(Sums.evaluate("2 + 3 * 4")))
        assertEquals("12", Sums.show(Sums.evaluate("(1+2)*2^2")))
    }

    @Test fun unitsConvert() {
        assertEquals("212", Sums.show(Sums.convert(100.0, "c", "f")))
        assertEquals("1000", Sums.show(Sums.convert(1.0, "km", "m")))
    }

    @Test(expected = IllegalArgumentException::class) fun leftOverTextIsRefused() { Sums.evaluate("2+2)") }
}

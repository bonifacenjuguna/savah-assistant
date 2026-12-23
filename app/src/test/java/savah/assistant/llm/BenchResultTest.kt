package savah.assistant.llm

import org.junit.Assert.assertEquals
import org.junit.Test

class BenchResultTest {
    private fun run(first: Long, total: Long, pieces: Int) = BenchResult("m", 4200, first, total, pieces, 100, 900)

    @Test fun speedCountsOnlyAfterTheFirstPiece() = assertEquals(10.0, run(1000, 3000, 21).perSecond, 0.001)

    @Test fun nothingToMeasureIsZero() {
        assertEquals(0.0, run(0, 0, 0).perSecond, 0.0)
        assertEquals("Too slow", run(500, 500, 1).verdict)
    }

    @Test fun lineReadsPlainly() =
        assertEquals("m on CPU: load 4.2 s, first word 1.0 s, 10.0 per second, +800 MB (Good)", run(1000, 3000, 21).line())
}

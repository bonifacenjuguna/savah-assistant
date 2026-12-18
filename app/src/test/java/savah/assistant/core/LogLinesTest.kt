package savah.assistant.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Dev Console colours lines by level. This is the part that decides which level a line has. */
class LogLinesTest {
    private val log = listOf(
        "2026-12-18 10:47:03.123 D/Net: debug text",
        "2026-12-18 10:47:03.124 I/Console: info text",
        "2026-12-18 10:47:03.125 W/Tool: warn text",
        "2026-12-18 10:47:03.126 E/Crash: Handled error in Dev Console test",
        "java.lang.IllegalStateException: Test error",
        "\tat savah.assistant.ui.DevConsoleScreen(DevConsoleScreen.kt:60)",
        "2026-12-18 10:47:04.000 I/Console: back to normal"
    ).joinToString("\n")

    @Test fun eachLetterGivesItsLevel() {
        val l = LogLines.parse(log)
        assertEquals(listOf(LogLevel.DEBUG, LogLevel.INFO, LogLevel.WARN, LogLevel.ERROR), l.take(4).map { it.level })
    }
    @Test fun stackLinesTakeTheLevelOfTheLineBefore() {
        val l = LogLines.parse(log)
        assertEquals(LogLevel.ERROR, l[4].level); assertEquals(LogLevel.ERROR, l[5].level)
        assertTrue(l[4].isContinuation && l[5].isContinuation)
        assertEquals(LogLevel.INFO, l[6].level)   // and the next real line goes back to its own level
    }
    @Test fun partsAreCutAtTheRightPlaces() {
        val line = LogLines.parse("2026-12-18 10:47:03.126 E/Crash: boom").single()
        assertEquals("2026-12-18 10:47:03.126", line.text.substring(0, line.stampEnd))
        assertEquals(" E/Crash:", line.text.substring(line.stampEnd, line.headEnd))
        assertEquals(" boom", line.text.substring(line.headEnd))
    }
    @Test fun aLineWithoutAStampIsAContinuationNotAnError() {
        val line = LogLines.parse("hello").single()
        assertTrue(line.isContinuation); assertEquals(LogLevel.INFO, line.level)
    }
    @Test fun aMessageThatMentionsErrorStaysInfo() {
        val line = LogLines.parse("2026-12-18 10:47:03.126 I/Net: E/Crash: not a real head").single()
        assertEquals(LogLevel.INFO, line.level)
    }
    @Test fun theRealAppLogFormatIsRecognised() {
        // the same pattern AppLog writes: "yyyy-MM-dd HH:mm:ss.SSS L/Tag: text"
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", java.util.Locale.US).format(java.util.Date())
        for (c in "DIWE") assertFalse(LogLines.parse("$stamp $c/Tag: x").single().isContinuation)
    }
    @Test fun countsIgnoreContinuationLines() {
        val counts = LogLines.counts(LogLines.parse(log))
        assertEquals(1, counts[LogLevel.ERROR]); assertEquals(2, counts[LogLevel.INFO]); assertEquals(1, counts[LogLevel.WARN]); assertEquals(1, counts[LogLevel.DEBUG])
    }
    @Test fun emptyTextGivesNoLines() {
        assertTrue(LogLines.parse("").isEmpty())
    }
}

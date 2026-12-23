package savah.assistant.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class AccuracyTestTest {
    private val light = AccuracyTest.Sample("light", "flashlight", "on")

    @Test fun markingNeedsToolAndDetail() {
        assertTrue(AccuracyTest.right(light, AccuracyTest.Answer("flashlight", "on")))
        assertFalse(AccuracyTest.right(light, AccuracyTest.Answer("flashlight", "off")))
        assertTrue(AccuracyTest.right(AccuracyTest.Sample("hi", ""), AccuracyTest.Answer(null)))
    }

    @Test fun textAnswersAreRead() {
        assertEquals(AccuracyTest.Answer("set_timer", "600"), AccuracyTest.parse("**set_timer|600**"))
        assertEquals(AccuracyTest.Answer("set_volume", "20"), AccuracyTest.parse("set_volume percent: 20"))
        assertEquals(AccuracyTest.Answer(null), AccuracyTest.parse("none"))
    }

    @Test fun theTeamAsksTheModelOnlyWhenTheRulesDoNot() {
        val rules = listOf(AccuracyTest.Answer("open_app", "a"), AccuracyTest.Answer(null))
        val model = listOf(AccuracyTest.Answer("web_search", "b"), AccuracyTest.Answer("flashlight", "on"))
        assertEquals(listOf("open_app", "flashlight"), AccuracyTest.team(rules, model).map { it.tool })
    }

    @Test fun examIsWellFormed() {
        val names = AccuracyTest.tools.map { it.name }
        assertTrue(AccuracyTest.samples.all { it.tool.isEmpty() || it.tool in names })
        assertTrue(AccuracyTest.samples.size > AccuracyTest.QUICK)
    }

    @Test fun scoresAreSavedPerContender() {
        val log = AccuracyLog(Files.createTempDirectory("acc").toFile())
        val old = AccuracyTest.Score("Rules", 8, 1, 1, 0, 1, listOf("x"))
        log.add(listOf(old))
        log.add(listOf(old.copy(right = 5, at = 2)))
        assertEquals(listOf(5), log.items().map { it.right })
        assertEquals(0, log.merge(log.export()))
    }
}

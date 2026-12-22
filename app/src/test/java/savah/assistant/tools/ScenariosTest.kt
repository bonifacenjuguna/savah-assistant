package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ScenariosTest {
    @Test fun passesRightAnswersAndFailsMissingTools() = runBlocking {
        val registry = ToolRegistry().apply { register(CalculateTool) }
        val results = Scenarios.run(registry, Scenarios.all.take(2))
        assertEquals(listOf(true, false), results.map { it.passed })
    }
    @Test fun thereAreTenScenarios() = assertEquals(10, Scenarios.all.size)
}

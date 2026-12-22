package savah.assistant.tools

/** Roadmap Step 4.4: the golden scenarios. Fixed calls, no AI. Every call goes through [ToolRunner]. */
data class Scenario(val name: String, val calls: List<String>, val expect: String = "")

data class ScenarioResult(val name: String, val passed: Boolean, val detail: String, val millis: Long)

object Scenarios {
    private fun call(tool: String, args: String = "") = """{"tool": "$tool", "args": {$args}}"""
    private val settings = call("open_app", "\"name\": \"Settings\"")

    val all = listOf(
        Scenario("Calculate", listOf(call("calculate", "\"sum\": \"(12+3)*4\"")), "60"),
        Scenario("Split a bill", listOf(call("split_bill", "\"total\": 100, \"people\": 4, \"tip_percent\": 10")), "27.50"),
        Scenario("Date sums", listOf(call("add_days", "\"date\": \"2026-12-31\", \"days\": 1")), "2027-01-01"),
        Scenario("Search Savah", listOf(call("search_everything", "\"query\": \"milk\""))),
        Scenario("Overdue tasks", listOf(call("overdue_tasks"))),
        Scenario("Next reminder", listOf(call("next_reminder"))),
        Scenario("Open Settings", listOf(settings)),
        Scenario("Read Settings", listOf(settings, call("read_screen", "\"delay_seconds\": 2"))),
        Scenario("Scroll Settings", listOf(settings, call("scroll", "\"direction\": \"forward\""), call("scroll", "\"direction\": \"back\""))),
        Scenario("Go to the home screen", listOf(settings, call("press_key", "\"key\": \"home\"")))
    )

    /** Stops a scenario at its first failed call. High-risk tools are refused, because nobody is asked. */
    suspend fun run(registry: ToolRegistry, scenarios: List<Scenario> = all, recorder: ActionRecorder = ActionRecorder.None): List<ScenarioResult> =
        scenarios.map { s ->
            val start = System.nanoTime()
            var passed = true
            var detail = ""
            for (json in s.calls) {
                val parsed = ToolCallParser.parse(json).first
                val report = if (parsed == null) null else ToolRunner.run(registry, parsed, recorder = recorder)
                detail = report?.text() ?: "The call could not be read."
                if (report?.ok != true) { passed = false; break }
            }
            if (passed && s.expect !in detail) passed = false
            ScenarioResult(s.name, passed, detail.lineSequence().take(2).joinToString(" "), (System.nanoTime() - start) / 1_000_000)
        }

    fun summary(results: List<ScenarioResult>): String {
        val ok = results.count { it.passed }
        return "$ok of ${results.size} passed (${if (results.isEmpty()) 0 else ok * 100 / results.size}%, target 95%)"
    }
}
